package com.example.homework.service;

import com.example.homework.entity.User;
import com.example.homework.mapper.AiMapper;
import com.example.homework.mapper.RubricMapper;
import com.example.homework.mapper.SubmissionMapper;
import com.example.homework.util.AuthContext;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.*;

/** AI 助教服务：基于规则引擎生成批改评语草稿与学生学情画像（纯本地计算，无需外部 API） */
@Service
public class AiService {
    private final AiMapper aiMapper;
    private final RubricMapper rubricMapper;
    private final SubmissionMapper submissionMapper;
    private final AssignmentService assignmentService;
    private final LogService logService;
    private final AiLlmClient llmClient;

    public AiService(AiMapper aiMapper, RubricMapper rubricMapper,
                     SubmissionMapper submissionMapper, AssignmentService assignmentService,
                     LogService logService, AiLlmClient llmClient) {
        this.aiMapper = aiMapper;
        this.rubricMapper = rubricMapper;
        this.submissionMapper = submissionMapper;
        this.assignmentService = assignmentService;
        this.logService = logService;
        this.llmClient = llmClient;
    }

    /**
     * 教师批改时生成评语草稿。结合评分细则得分率、正文篇幅、原创度与迟交情况，
     * 输出亮点、待改进点与建议分。结果仅为草稿，教师可修改后采纳。
     */
    public Map<String, Object> generateFeedback(Long submissionId, List<Map<String, Object>> draftScores) {
        User teacher = AuthContext.requireRole("TEACHER", "ADMIN");
        com.example.homework.entity.Submission sub = submissionMapper.selectById(submissionId);
        if (sub == null) {
            throw new IllegalStateException("提交记录不存在");
        }
        com.example.homework.entity.Assignment assignment = assignmentService.getById(sub.getAssignmentId());
        List<Map<String, Object>> scores = (draftScores != null && !draftScores.isEmpty())
                ? draftScores : rubricMapper.selectScores(submissionId);

        List<String> strengths = new ArrayList<>();
        List<String> weaknesses = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        BigDecimal max = assignment.getMaxScore() == null ? new BigDecimal("100") : assignment.getMaxScore();
        boolean rubricScored = false;
        for (Map<String, Object> row : scores) {
            BigDecimal itemMax = num(row.get("maxScore"));
            BigDecimal itemScore = num(row.get("score"));
            total = total.add(itemScore);
            if (itemScore.compareTo(BigDecimal.ZERO) > 0) rubricScored = true;
            if (itemMax.compareTo(BigDecimal.ZERO) <= 0) continue;
            int rate = (int) Math.round(itemScore.doubleValue() / itemMax.doubleValue() * 100);
            String name = String.valueOf(row.get("itemName") == null ? "评分项" : row.get("itemName"));
            if (rate >= 85) {
                strengths.add("「" + name + "」完成出色（" + rate + "%）");
            } else if (rate < 60 && rubricScored) {
                weaknesses.add("「" + name + "」得分率偏低（" + rate + "%），建议对照评分要求补充完善");
            }
        }
        // 细则尚未逐项打分时，不据 0 分判定薄弱，改用整体得分给一句概览
        if (!rubricScored && sub.getScore() != null) {
            int overall = max.compareTo(BigDecimal.ZERO) == 0 ? 0
                    : (int) Math.round(sub.getScore().doubleValue() / max.doubleValue() * 100);
            strengths.add("教师整体评定 " + overall + " 分");
        }

        String content = sub.getContent() == null ? "" : sub.getContent();
        int length = content.length();
        if (length >= 800) {
            strengths.add("论述充分，正文约 " + length + " 字");
        } else if (length > 0 && length < 150) {
            weaknesses.add("正文仅 " + length + " 字，分析展开不足，建议补充论据与过程说明");
        }

        int maxSimilarity = 0;
        String peerName = "";
        for (Map<String, Object> peer : aiMapper.peerContents(sub.getAssignmentId(), submissionId)) {
            String other = String.valueOf(peer.get("content") == null ? "" : peer.get("content"));
            int sim = (int) Math.round(jaccard(content, other) * 100);
            if (sim > maxSimilarity) {
                maxSimilarity = sim;
                peerName = String.valueOf(peer.get("studentName") == null ? "" : peer.get("studentName"));
            }
        }
        if (maxSimilarity >= 60) {
            weaknesses.add("与" + (peerName.isEmpty() ? "其他同学" : peerName)
                    + "的提交相似度约 " + maxSimilarity + "%，建议独立完成并规范引用");
        } else if (length >= 50) {
            strengths.add("内容原创性良好，未发现高度雷同");
        }
        if (sub.getIsLate() != null && sub.getIsLate() == 1) {
            weaknesses.add("本次为迟交，已按作业扣分规则处理，建议留意截止时间");
        }
        if (sub.getResubmitCount() != null && sub.getResubmitCount() > 0) {
            strengths.add("经过 " + sub.getResubmitCount() + " 次修改后重新提交，体现了持续改进");
        }

        int scoreRate = max.compareTo(BigDecimal.ZERO) == 0 ? 0
                : (int) Math.round(sub.getScore() == null ? 0
                    : sub.getScore().doubleValue() / max.doubleValue() * 100);
        StringBuilder ruleDraft = new StringBuilder();
        if (scoreRate >= 90) ruleDraft.append("本次作业完成质量优秀，");
        else if (scoreRate >= 80) ruleDraft.append("整体完成较好，");
        else if (scoreRate >= 70) ruleDraft.append("基本达到作业要求，");
        else if (scoreRate >= 60) ruleDraft.append("作业已基本完成，但仍有明显提升空间，");
        else ruleDraft.append("作业完成度不足，");
        if (!strengths.isEmpty()) ruleDraft.append("亮点在于").append(String.join("；", strengths.subList(0, Math.min(2, strengths.size())))).append("。");
        if (!weaknesses.isEmpty()) ruleDraft.append("需改进：").append(String.join("；", weaknesses.subList(0, Math.min(3, weaknesses.size())))).append("。");
        if (weaknesses.isEmpty()) ruleDraft.append("请继续保持当前的学习状态。");
        else ruleDraft.append("建议对照以上问题修改完善，期待下次更好的表现。");

        // 可插拔大模型：配了 Key 就调用真实模型润色评语，未配置或失败则自动保留本地规则草稿
        String draft = ruleDraft.toString();
        String source = "本地规则引擎（未配置大模型 Key）";
        if (llmClient.isEnabled()) {
            boolean late = sub.getIsLate() != null && sub.getIsLate() == 1;
            int resubmit = sub.getResubmitCount() == null ? 0 : sub.getResubmitCount();
            String llmDraft = llmClient.feedback(assignment.getTitle(), sub.getScore(), max,
                    length, maxSimilarity, late, resubmit, strengths, weaknesses);
            if (llmDraft != null && !llmDraft.isEmpty()) {
                draft = llmDraft;
                source = llmClient.providerLabel();
            } else {
                source = "本地规则引擎（大模型调用失败，已自动降级）";
            }
        }

        Map<String, Object> result = new HashMap<>();
        result.put("draft", draft);
        result.put("strengths", strengths);
        result.put("weaknesses", weaknesses);
        BigDecimal suggested = (scores.isEmpty() || total.compareTo(BigDecimal.ZERO) == 0) ? null : total;
        result.put("suggestedScore", suggested);
        result.put("maxSimilarity", maxSimilarity);
        result.put("contentLength", length);
        result.put("source", source);
        logService.record("作业", "查询", "AI 生成评语草稿：提交 #" + submissionId + "（" + teacher.getRealName() + "，" + source + "）");
        return result;
    }

    /** 学生学情报告：五维能力画像、成绩趋势、薄弱点与个性化建议 */
    public Map<String, Object> studentReport(Long requestedStudentId) {
        User current = AuthContext.currentUser();
        Long studentId;
        if ("STUDENT".equals(current.getRole())) {
            studentId = current.getId();
        } else if ("TEACHER".equals(current.getRole())) {
            if (requestedStudentId == null) throw new IllegalStateException("请选择学生");
            if (aiMapper.countSharedSubmissions(current.getId(), requestedStudentId) == 0) {
                throw new IllegalStateException("只能查看本人课程下学生的学情报告");
            }
            studentId = requestedStudentId;
        } else {
            studentId = requestedStudentId == null ? current.getId() : requestedStudentId;
        }

        List<Map<String, Object>> graded = aiMapper.gradedByStudent(studentId);
        List<Map<String, Object>> allSubs = aiMapper.allByStudent(studentId);
        if (graded.isEmpty()) {
            Map<String, Object> empty = new HashMap<>();
            empty.put("empty", true);
            empty.put("message", "暂无已批改的作业，完成提交并收到教师评语后将生成学情报告");
            return empty;
        }

        double knowledge = 0, quality = 0, norm = 0, timeliness = 0, originality = 0;
        int lateCount = 0, totalResubmit = 0, simSum = 0, simCount = 0;
        int limit = Math.min(graded.size(), 20);
        for (int i = 0; i < limit; i++) {
            Map<String, Object> row = graded.get(i);
            BigDecimal score = num(row.get("score"));
            BigDecimal maxScore = num(row.get("maxScore"));
            double rate = maxScore.compareTo(BigDecimal.ZERO) == 0 ? 0
                    : score.doubleValue() / maxScore.doubleValue() * 100;
            knowledge += rate;

            String content = String.valueOf(row.get("content") == null ? "" : row.get("content"));
            int len = content.length();
            double q = len >= 800 ? 95 : len >= 500 ? 88 : len >= 300 ? 78 : len >= 150 ? 68 : len > 0 ? 52 : 35;
            if (row.get("hasFile") != null && Boolean.parseBoolean(String.valueOf(row.get("hasFile")))) {
                q = Math.min(100, q + 5);
            }
            quality += q;

            int subId = ((Number) row.get("submissionId")).intValue();
            int aid = ((Number) row.get("assignmentId")).intValue();
            List<Map<String, Object>> rubric = rubricMapper.selectScores((long) subId);
            boolean hasNormItem = false;
            for (Map<String, Object> item : rubric) {
                String name = String.valueOf(item.get("itemName") == null ? "" : item.get("itemName"));
                if (name.contains("格式") || name.contains("规范") || name.contains("结构") || name.contains("表达")) {
                    BigDecimal im = num(item.get("maxScore"));
                    if (im.compareTo(BigDecimal.ZERO) > 0) {
                        norm += num(item.get("score")).doubleValue() / im.doubleValue() * 100;
                        hasNormItem = true;
                    }
                }
            }
            if (!hasNormItem) norm += rate;

            int sim = 0;
            for (Map<String, Object> peer : aiMapper.peerContents((long) aid, (long) subId)) {
                String other = String.valueOf(peer.get("content") == null ? "" : peer.get("content"));
                sim = Math.max(sim, (int) Math.round(jaccard(content, other) * 100));
            }
            simSum += sim;
            simCount++;
        }

        for (Map<String, Object> row : allSubs) {
            if (row.get("isLate") != null && Integer.parseInt(String.valueOf(row.get("isLate"))) == 1) lateCount++;
            if (row.get("resubmitCount") != null) totalResubmit += Integer.parseInt(String.valueOf(row.get("resubmitCount")));
        }

        int n = limit;
        int avgSim = simCount == 0 ? 0 : (int) Math.round(simSum * 1.0 / simCount);
        int[] values = {
            clamp(round(knowledge / n)), clamp(round(quality / n)), clamp(round(norm / n)),
            clamp(round(allSubs.isEmpty() ? 100 : (1 - lateCount * 1.0 / allSubs.size()) * 100) - Math.min(15, totalResubmit * 3)),
            clamp(100 - avgSim)
        };
        String[] names = {"知识掌握", "内容质量", "规范程度", "时间管理", "原创意识"};
        List<Map<String, Object>> dimensions = new ArrayList<>();
        for (int i = 0; i < names.length; i++) {
            Map<String, Object> d = new HashMap<>();
            d.put("name", names[i]);
            d.put("value", values[i]);
            dimensions.add(d);
        }

        List<String> weakPoints = new ArrayList<>();
        List<String> advice = new ArrayList<>();
        String[] tips = {
            "知识掌握：建议回看作业要求与课堂讲义，针对低分题目整理错题笔记",
            "内容质量：建议展开论述过程，补充案例分析与数据支撑，正文充实到 500 字以上",
            "规范程度：注意作业格式、段落结构与引用规范，按评分细则逐项自查",
            "时间管理：建议提前规划提交时间，避免迟交和多次重交",
            "原创意识：独立完成作业，引用他人观点时请注明出处"
        };
        for (int i = 0; i < values.length; i++) {
            if (values[i] < 75) {
                weakPoints.add(names[i] + "（" + values[i] + "分）");
                advice.add(tips[i]);
            }
        }
        if (advice.isEmpty()) advice.add("各项能力表现均衡，建议尝试拓展性学习任务，保持当前节奏");

        List<Map<String, Object>> trend = new ArrayList<>();
        for (Map<String, Object> row : graded) {
            Map<String, Object> t = new HashMap<>();
            t.put("name", String.valueOf(row.get("assignmentTitle") == null ? "作业" : row.get("assignmentTitle")));
            BigDecimal s = num(row.get("score"));
            BigDecimal m = num(row.get("maxScore"));
            t.put("score", m.compareTo(BigDecimal.ZERO) == 0 ? 0 : Math.round(s.doubleValue() / m.doubleValue() * 100));
            trend.add(t);
        }

        double avgScore = 0;
        for (Map<String, Object> row : graded) avgScore += num(row.get("score")).doubleValue();
        Map<String, Object> result = new HashMap<>();
        result.put("empty", false);
        result.put("dimensions", dimensions);
        result.put("trend", trend);
        result.put("weakPoints", weakPoints);
        result.put("advice", advice);
        result.put("gradedCount", graded.size());
        result.put("submittedCount", allSubs.size());
        result.put("avgScore", Math.round(avgScore / n * 10) / 10.0);
        result.put("onTimeRate", allSubs.isEmpty() ? 100 : Math.round((allSubs.size() - lateCount) * 100.0 / allSubs.size()));
        result.put("lateCount", lateCount);
        result.put("avgSimilarity", avgSim);
        String ruleSummary = "已完成 " + graded.size() + " 份批改作业，平均得分 "
                + Math.round(avgScore / n * 10) / 10.0 + "，按时提交率 "
                + (allSubs.isEmpty() ? 100 : Math.round((allSubs.size() - lateCount) * 100.0 / allSubs.size()))
                + "%。" + (weakPoints.isEmpty() ? "各项能力表现良好。" : "需重点提升：" + String.join("、", weakPoints) + "。");
        String summary = ruleSummary;
        String source = "本地规则引擎（未配置大模型 Key）";
        if (llmClient.isEnabled()) {
            StringBuilder metrics = new StringBuilder();
            for (Map<String, Object> d : dimensions) {
                metrics.append(d.get("name")).append(" ").append(d.get("value")).append(" 分；");
            }
            String llmSummary = llmClient.reportSummary(current.getRealName(), metrics.toString(), weakPoints, advice);
            if (llmSummary != null && !llmSummary.isEmpty()) {
                summary = llmSummary;
                source = llmClient.providerLabel();
            } else {
                source = "本地规则引擎（大模型调用失败，已自动降级）";
            }
        }
        result.put("summary", summary);
        result.put("ruleSummary", ruleSummary);
        result.put("source", source);
        return result;
    }

    /** 教师端班级共性分析：找出全班普遍薄弱的评分维度 */
    public Map<String, Object> classInsights(Long courseId) {
        User user = AuthContext.requireRole("TEACHER", "ADMIN");
        Long teacherId = "TEACHER".equals(user.getRole()) ? user.getId() : null;
        List<Map<String, Object>> rows = aiMapper.rubricAverages(teacherId, courseId);
        List<String> weak = new ArrayList<>();
        List<String> advice = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Number rate = (Number) row.get("avgRate");
            if (rate != null && rate.doubleValue() < 75) {
                weak.add(String.valueOf(row.get("itemName")) + "（平均 " + rate + "%）");
            }
        }
        if (weak.size() > 5) weak = weak.subList(0, 5);
        if (weak.isEmpty()) advice.add("班级各评分维度表现均衡，建议布置拓展性任务");
        else advice.add("建议针对薄弱维度" + String.join("、", weak) + "安排专项讲解与补充练习");
        String source;
        List<String> adviceOut = advice;
        if (!llmClient.isEnabled()) {
            source = "本地规则引擎（未配置大模型 Key）";
        } else if (rows.isEmpty()) {
            source = "本地规则引擎（暂无评分细则数据）";
        } else {
            String llmAdvice = llmClient.classAdvice(String.join("、", weak), advice);
            if (llmAdvice != null && !llmAdvice.isEmpty()) {
                adviceOut = new ArrayList<>(advice);
                adviceOut.add(0, llmAdvice);
                source = llmClient.providerLabel();
            } else {
                source = "本地规则引擎（大模型调用失败，已自动降级）";
            }
        }
        Map<String, Object> result = new HashMap<>();
        result.put("items", rows);
        result.put("weak", weak);
        result.put("advice", adviceOut);
        result.put("source", source);
        return result;
    }

    private static BigDecimal num(Object o) {
        if (o == null) return BigDecimal.ZERO;
        try { return new BigDecimal(String.valueOf(o)); }
        catch (Exception e) { return BigDecimal.ZERO; }
    }
    private static int round(double v) { return (int) Math.round(v); }
    private static int clamp(int v) { return Math.max(0, Math.min(100, v)); }

    private static Set<String> tokenize(String text) {
        String normalized = text.replaceAll("[\\s\\p{Punct}，。！？；：、（）【】“”‘’]", "").toLowerCase();
        Set<String> set = new HashSet<>();
        for (int i = 0; i + 1 < normalized.length(); i++) set.add(normalized.substring(i, i + 2));
        if (set.isEmpty() && normalized.length() == 1) set.add(normalized);
        return set;
    }

    private static double jaccard(String a, String b) {
        Set<String> ta = tokenize(a == null ? "" : a);
        Set<String> tb = tokenize(b == null ? "" : b);
        if (ta.isEmpty() || tb.isEmpty()) return 0;
        Set<String> inter = new HashSet<>(ta);
        inter.retainAll(tb);
        Set<String> union = new HashSet<>(ta);
        union.addAll(tb);
        return inter.size() * 1.0 / union.size();
    }
}
