package com.example.homework.service;

import com.example.homework.entity.User;
import com.example.homework.util.AuthContext;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * 工作台 AI Agent：理解自然语言意图，编排系统现有能力完成任务。
 * 能力边界：查询 + 导航 + 生成建议 + 受控写操作（经工具注册白名单、预演、二次确认、审计留痕，见 AgentToolService）。
 * 意图识别：配了大模型 Key 时由大模型理解任意问法与多轮上下文，失败自动降级本地关键词规则；
 * 答复在拿到真实数据后由大模型润色（只改表达不改事实）。两级均可离线演示。
 */
@Service
public class AgentService {
    private final StatsService statsService;
    private final AiService aiService;
    private final AiLlmClient llmClient;
    private final LogService logService;
    private final AgentToolService agentToolService;

    public AgentService(StatsService statsService, AiService aiService,
                        AiLlmClient llmClient, LogService logService,
                        AgentToolService agentToolService) {
        this.statsService = statsService;
        this.aiService = aiService;
        this.llmClient = llmClient;
        this.logService = logService;
        this.agentToolService = agentToolService;
    }

    /** 处理一轮对话，返回给前端的消息对象（支持多轮历史） */
    public Map<String, Object> chat(String question, List<Map<String, Object>> history) {
        User user = AuthContext.currentUser();
        String q = question == null ? "" : question.trim();
        if (q.isEmpty()) {
            return text("请先输入你想做的事，例如「我有哪些作业要交？」", "help", user, null);
        }

        // 可执行 Agent 前置：疑似写指令时先走工具提名 + 预演（不落业务数据），
        // 返回 null 表示是普通查询/导航，继续走下面的意图识别。
        Map<String, Object> toolResult = agentToolService.plan(q, history);
        if (toolResult != null) {
            toolResult.put("question", q);
            return toolResult;
        }

        // 意图识别：大模型优先（理解任意问法 + 多轮上下文），失败降级本地关键词规则
        String intent;
        String navKey = null;
        boolean llmIntent = false;
        if (llmClient.isEnabled()) {
            Map<String, String> ai = llmClient.detectIntent(q, user.getRole(), recentHistory(history));
            if (ai != null) {
                intent = ai.get("intent");
                navKey = ai.get("goto");
                llmIntent = true;
            } else {
                intent = detectIntent(q, user.getRole());
            }
        } else {
            intent = detectIntent(q, user.getRole());
        }
        final String finalIntent = intent;

        Map<String, Object> result;
        try {
            switch (intent) {
                case "todo":       result = handleTodo(user); break;
                case "report":     result = handleReport(user); break;
                case "insights":   result = handleInsights(user); break;
                case "overview":   result = handleOverview(user); break;
                case "charts":     result = handleCharts(user); break;
                case "nav":        result = handleNav(q, user.getRole(), navKey); break;
                case "feedback":   result = handleFeedback(user); break;
                case "plagiarism": result = handlePlagiarism(user); break;
                default:           result = handleHelp(user); break;
            }
        } catch (Exception e) {
            result = text("抱歉，处理这个问题时出错了：" + e.getMessage() + "。你可以换个说法再试。", "error", user, null);
        }
        result.put("intent", finalIntent);
        result.put("intentBy", llmIntent ? llmClient.providerLabel() : "本地规则");
        result.put("question", q);

        // 可选：大模型润色 reply（只改表达，不改事实）；无数据类答复不润色，避免模型自行编造
        Object dsObj = result.get("dataSummary");
        boolean hasData = dsObj != null && !"{}".equals(String.valueOf(dsObj));
        if (llmClient.isEnabled() && hasData && result.get("reply") != null) {
            String polished = llmClient.polishReply(q,
                    String.valueOf(result.get("dataSummary")), String.valueOf(result.get("reply")));
            if (polished != null && !polished.isEmpty()) {
                result.put("reply", polished);
                result.put("source", llmClient.providerLabel() + "（润色）");
            }
        }
        result.remove("dataSummary");
        logService.record("AI 助手", "对话", "意图=" + intent + " 问=" + q.substring(0, Math.min(40, q.length())));
        return result;
    }

    /* ---------------- 意图识别（本地关键词规则） ---------------- */
    private String detectIntent(String q, String role) {
        String s = q.toLowerCase();
        boolean student = "STUDENT".equals(role);
        boolean teacherOrAdmin = "TEACHER".equals(role) || "ADMIN".equals(role);

        if (hit(s, "学情", "我的报告", "能力画像", "薄弱项", "掌握度") && student) return "report";
        if (hit(s, "班级", "全班", "共性", "洞察", "班级薄弱") && teacherOrAdmin) return "insights";
        if (hit(s, "生成评语", "评语草稿", "写评语", "AI评语") && teacherOrAdmin) return "feedback";
        if (hit(s, "查重", "雷同", "相似度", "抄袭")) return "plagiarism";
        if (hit(s, "待办", "我要做", "要做什么", "有哪些作业", "该做什么", "截止", "临近", "ddl")) return "todo";
        if (hit(s, "批改", "待批改", "未批改") && teacherOrAdmin) return "todo";
        if (hit(s, "统计", "概况", "总数", "多少", "数据概览", "总览")) return "overview";
        if (hit(s, "成绩", "分数", "趋势", "分布", "完成率", "图表")) return "charts";
        if (hit(s, "学情", "报告") && teacherOrAdmin) return "report";
        if (hit(s, "打开", "前往", "去", "跳转到", "进入", "看看")) return "nav";
        if (hit(s, "评语") && teacherOrAdmin) return "feedback";
        return "help";
    }

    private static boolean hit(String s, String... keywords) {
        for (String k : keywords) if (s.contains(k)) return true;
        return false;
    }

    /* ---------------- 各意图处理 ---------------- */
    private Map<String, Object> handleTodo(User user) {
        Map<String, Object> todo = statsService.todo();
        boolean student = "STUDENT".equals(user.getRole());
        List<Map<String, Object>> pending = list(todo.get("pendingGrading"));
        List<Map<String, Object>> unsubmitted = list(todo.get("unsubmitted"));
        List<Map<String, Object>> returned = list(todo.get("returned"));
        List<Map<String, Object>> deadlines = list(todo.get("deadlines"));

        StringBuilder reply = new StringBuilder();
        List<Map<String, Object>> cards = new ArrayList<>();
        if (student) {
            reply.append("你目前有 ").append(unsubmitted.size()).append(" 份作业待提交");
            if (!returned.isEmpty()) reply.append("，").append(returned.size()).append(" 份被退回待重交");
            reply.append("，").append(deadlines.size()).append(" 份作业临近截止。");
            if (deadlines.size() > 0) reply.append("建议优先处理临近截止的作业，避免迟交扣分。");
            cards.add(card("待提交作业", unsubmitted.size() + " 份", "available"));
            cards.add(card("退回待重交", returned.size() + " 份", "mySubs"));
            cards.add(card("临近截止", deadlines.size() + " 份", "available"));
        } else {
            reply.append("当前有 ").append(pending.size()).append(" 份提交待你批改");
            if (!deadlines.isEmpty()) reply.append("，").append(deadlines.size()).append(" 份作业临近截止");
            reply.append("。");
            if (pending.size() > 0) reply.append("点击待批改卡片可直接进入批改页面处理。");
            cards.add(card("待批改提交", pending.size() + " 份", "submissions"));
            cards.add(card("临近截止作业", deadlines.size() + " 份", "assignments"));
        }
        Map<String, Object> data = new HashMap<>();
        if (student) {
            data.put("unsubmitted", unsubmitted.size());
            data.put("returned", returned.size());
            data.put("deadlines", deadlines.size());
        } else {
            data.put("pendingGrading", pending.size());
            data.put("deadlines", deadlines.size());
        }
        return cardsResult(reply.toString(), data, cards, "todo");
    }

    private Map<String, Object> handleReport(User user) {
        Map<String, Object> report = aiService.studentReport(null);
        if (Boolean.TRUE.equals(report.get("empty"))) {
            return text("你还没有已批改的作业，完成提交并收到教师评语后，就能生成学情报告了。", "report", user, null);
        }
        Object dimsObj = report.get("dimensions");
        List<?> dims = dimsObj instanceof List ? (List<?>) dimsObj : Collections.emptyList();
        List<String> weak = strings(report.get("weakPoints"));
        StringBuilder ds = new StringBuilder();
        for (Object d : dims) {
            if (d instanceof Map) {
                Map<?, ?> m = (Map<?, ?>) d;
                ds.append(m.get("name")).append(" ").append(m.get("value")).append(" 分；");
            }
        }
        StringBuilder reply = new StringBuilder();
        reply.append("你的学情报告已生成：共 ").append(report.get("gradedCount"))
             .append(" 份已批改作业，平均分 ").append(report.get("avgScore"))
             .append("，按时提交率 ").append(report.get("onTimeRate")).append("%。" );
        if (!weak.isEmpty()) reply.append("需要重点提升：").append(String.join("、", weak)).append("。");
        else reply.append("各项能力表现均衡，继续保持。");
        reply.append("详细雷达图与建议请打开学情报告页面查看。");
        Map<String, Object> data = new HashMap<>();
        data.put("gradedCount", report.get("gradedCount"));
        data.put("avgScore", report.get("avgScore"));
        data.put("weakPoints", weak);
        List<Map<String, Object>> cards = new ArrayList<>();
        cards.add(card("学情报告", "雷达图 + 趋势 + 建议", "aiReport"));
        return cardsResult(reply.toString(), data, cards, "report");
    }

    private Map<String, Object> handleInsights(User user) {
        Map<String, Object> ins = aiService.classInsights(null);
        List<?> rows = ins.get("items") instanceof List ? (List<?>) ins.get("items") : Collections.emptyList();
        List<String> weak = strings(ins.get("weak"));
        StringBuilder reply = new StringBuilder();
        if (rows.isEmpty()) {
            reply.append("当前没有评分细则统计数据。先为作业配置评分细则并完成批改后，班级洞察才有分析结果。" );
        } else {
            reply.append("已分析 ").append(rows.size()).append(" 个评分维度");
            if (!weak.isEmpty()) reply.append("，发现 ").append(weak.size()).append(" 个薄弱维度：")
                    .append(String.join("、", weak)).append("。建议针对这些维度安排专项讲解与练习。");
            else reply.append("，各维度表现均衡，建议布置拓展性任务。");
        }
        Map<String, Object> data = new HashMap<>();
        data.put("items", rows.size());
        data.put("weak", weak);
        List<Map<String, Object>> cards = new ArrayList<>();
        cards.add(card("AI 班级洞察", "薄弱维度与教学建议", "aiInsights"));
        return cardsResult(reply.toString(), data, cards, "insights");
    }

    private Map<String, Object> handleOverview(User user) {
        Map<String, Object> ov = statsService.overview();
        int course = num(ov.get("courseCount")), assignment = num(ov.get("assignmentCount"));
        int submission = num(ov.get("submissionCount")), pending = num(ov.get("pendingCount"));
        int graded = num(ov.get("gradedCount")), returned = num(ov.get("returnedCount"));
        String reply = "系统概况：共 " + course + " 门课程、" + assignment + " 份作业；"
                + "累计 " + submission + " 份提交，其中已批改 " + graded + " 份、待批改 " + pending
                + " 份、待重交 " + returned + " 份。";
        Map<String, Object> data = new HashMap<>();
        data.put("courseCount", course); data.put("assignmentCount", assignment);
        data.put("submissionCount", submission); data.put("pendingCount", pending);
        data.put("gradedCount", graded); data.put("returnedCount", returned);
        return cardsResult(reply, data, new ArrayList<>(), "overview");
    }

    private Map<String, Object> handleCharts(User user) {
        Map<String, Object> charts = statsService.charts(null);
        List<?> dist = charts.get("scoreDistribution") instanceof List
                ? (List<?>) charts.get("scoreDistribution") : Collections.emptyList();
        List<?> trend = charts.get("submissionTrend") instanceof List
                ? (List<?>) charts.get("submissionTrend") : Collections.emptyList();
        String reply = "已为你准备好成绩分布（" + dist.size() + " 个分数段）与近 30 天提交趋势（"
                + trend.size() + " 个时间点）图表，打开工作台即可查看可视化分析。";
        Map<String, Object> data = new HashMap<>();
        data.put("scoreSegments", dist.size()); data.put("trendPoints", trend.size());
        List<Map<String, Object>> cards = new ArrayList<>();
        cards.add(card("工作台图表", "成绩分布 / 提交趋势", "dashboard"));
        return cardsResult(reply, data, cards, "charts");
    }

    private Map<String, Object> handleFeedback(User user) {
        if (!"TEACHER".equals(user.getRole()) && !"ADMIN".equals(user.getRole())) {
            return text("生成评语草稿是教师功能。你可以打开「我的提交」查看老师给你的评语。", "feedback", user, null);
        }
        Map<String, Object> todo = statsService.todo();
        int pending = list(todo.get("pendingGrading")).size();
        String reply = "你有 " + pending + " 份提交待批改。进入「提交批改」，点开任一提交的「批改」，"
                + "在评语框上方点「AI 生成评语草稿」即可生成，支持采纳或追加后手动保存。";
        Map<String, Object> data = new HashMap<>();
        data.put("pendingGrading", pending);
        List<Map<String, Object>> cards = new ArrayList<>();
        cards.add(card("待批改提交", pending + " 份", "submissions"));
        return cardsResult(reply, data, cards, "feedback");
    }

    private Map<String, Object> handlePlagiarism(User user) {
        String reply = "查重报告可以对同一作业的所有提交两两比对，给出相似度矩阵与疑似配对。"
                + "打开「查重报告」页面选择作业即可查看；学生端在提交前也能做相似度自查。";
        List<Map<String, Object>> cards = new ArrayList<>();
        cards.add(card("查重报告", "相似度矩阵 / 疑似配对", "plagiarism"));
        return cardsResult(reply, new HashMap<>(), cards, "plagiarism");
    }

    private Map<String, Object> handleNav(String q, String role, String gotoHint) {
        String s = q.toLowerCase();
        boolean student = "STUDENT".equals(role);
        // 大模型给了合法页面 key 时优先采用，否则回退本地关键词解析
        Set<String> validKeys = new HashSet<>(Arrays.asList(
                "courses", "assignments", "submissions", "grades", "reviews", "users", "logs",
                "profile", "aiReport", "aiInsights", "available", "mySubs", "dashboard"));
        if (gotoHint != null && validKeys.contains(gotoHint)) {
            // 学生端把教师专属页面纠偏到对应学生页面
            if (student && "submissions".equals(gotoHint)) gotoHint = "mySubs";
            if (student && "assignments".equals(gotoHint)) gotoHint = "available";
            if (student && ("users".equals(gotoHint) || "logs".equals(gotoHint) || "aiInsights".equals(gotoHint)))
                gotoHint = "dashboard";
            return navCard(gotoHint);
        }
        String key;
        String label;
        if (hit(s, "课程")) { key = "courses"; label = "课程管理"; }
        else if (hit(s, "作业")) {
            if (student) { key = "available"; label = "查看作业"; }
            else { key = "assignments"; label = "作业管理"; }
        }
        else if (hit(s, "提交")) {
            if (student) { key = "mySubs"; label = "我的提交"; }
            else { key = "submissions"; label = "提交批改"; }
        }
        else if (hit(s, "批改")) { key = "submissions"; label = "提交批改"; }
        else if (hit(s, "成绩")) { key = "grades"; label = "成绩分析"; }
        else if (hit(s, "互评", "评论")) { key = "reviews"; label = "作业互评"; }
        else if (hit(s, "用户", "学生管理")) { key = "users"; label = "用户管理"; }
        else if (hit(s, "日志")) { key = "logs"; label = "操作日志"; }
        else if (hit(s, "个人", "资料")) { key = "profile"; label = "个人中心"; }
        else if (hit(s, "学情")) { key = "aiReport"; label = "学情报告"; }
        else if (hit(s, "班级", "洞察")) { key = "aiInsights"; label = "AI 班级洞察"; }
        else { key = "dashboard"; label = "工作台"; }
        List<Map<String, Object>> cards = new ArrayList<>();
        cards.add(card(label, "点击打开", key));
        return cardsResult("已为你找到「" + label + "」，点击下方卡片即可前往。", new HashMap<>(), cards, "nav");
    }

    private Map<String, Object> handleHelp(User user) {
        boolean student = "STUDENT".equals(user.getRole());
        List<Map<String, Object>> cards = new ArrayList<>();
        String reply;
        if (student) {
            reply = "我是你的工作台助手，可以帮你：查待办与截止、看学情报告、做相似度自查、打开任意页面。试试直接问我：";
            cards.add(card("我有哪些作业要交？", "查询待办", "todo"));
            cards.add(card("我的学情怎么样？", "学情报告", "aiReport"));
            cards.add(card("打开我的提交", "页面导航", "mySubs"));
        } else {
            reply = "我是你的工作台助手，可以帮你：查待批改、看班级洞察与统计、生成评语草稿、打开任意页面。试试直接问我：";
            cards.add(card("有哪些作业要批改？", "查询待办", "todo"));
            cards.add(card("班级学情怎么样？", "班级洞察", "aiInsights"));
            cards.add(card("系统概况", "统计概览", "dashboard"));
        }
        return cardsResult(reply, new HashMap<>(), cards, "help");
    }

    /* ---------------- 工具方法 ---------------- */

    /** 根据页面 key 生成一张跳转卡片（供大模型导航意图使用） */
    private Map<String, Object> navCard(String key) {
        String label;
        switch (key) {
            case "courses": label = "课程管理"; break;
            case "assignments": label = "作业管理"; break;
            case "submissions": label = "提交批改"; break;
            case "grades": label = "成绩分析"; break;
            case "reviews": label = "作业互评"; break;
            case "users": label = "用户管理"; break;
            case "logs": label = "操作日志"; break;
            case "profile": label = "个人中心"; break;
            case "aiReport": label = "学情报告"; break;
            case "aiInsights": label = "AI 班级洞察"; break;
            case "available": label = "查看作业"; break;
            case "mySubs": label = "我的提交"; break;
            default: key = "dashboard"; label = "工作台";
        }
        List<Map<String, Object>> cards = new ArrayList<>();
        cards.add(card(label, "点击打开", key));
        return cardsResult("已为你找到「" + label + "」，点击下方卡片即可前往。", new HashMap<>(), cards, "nav");
    }

    /** 提取最近几轮对话作为大模型意图识别的上下文，避免 token 过大 */
    private static List<String> recentHistory(List<Map<String, Object>> history) {
        List<String> out = new ArrayList<>();
        if (history == null) return out;
        int from = Math.max(0, history.size() - 6);
        for (int i = from; i < history.size(); i++) {
            Map<String, Object> h = history.get(i);
            if (h == null) continue;
            String role = String.valueOf(h.get("role"));
            String content = String.valueOf(h.get("content"));
            if (content.length() > 80) content = content.substring(0, 80);
            out.add(("user".equals(role) ? "用户" : "助手") + "：" + content);
        }
        return out;
    }

    private Map<String, Object> text(String reply, String intent, User user, List<Map<String, Object>> cards) {
        Map<String, Object> m = new HashMap<>();
        m.put("reply", reply);
        m.put("cards", cards == null ? new ArrayList<>() : cards);
        m.put("source", "本地规则引擎");
        m.put("suggestions", suggestions(user == null ? "STUDENT" : user.getRole()));
        return m;
    }

    private Map<String, Object> cardsResult(String reply, Map<String, Object> data,
                                            List<Map<String, Object>> cards, String intent) {
        Map<String, Object> m = new HashMap<>();
        m.put("reply", reply);
        m.put("cards", cards);
        m.put("dataSummary", data.toString());
        m.put("source", "本地规则引擎");
        return m;
    }

    private static Map<String, Object> card(String title, String desc, String gotoKey) {
        Map<String, Object> c = new HashMap<>();
        c.put("title", title);
        c.put("desc", desc);
        c.put("goto", gotoKey);
        return c;
    }

    private static List<String> suggestions(String role) {
        List<String> s = new ArrayList<>();
        if ("STUDENT".equals(role)) {
            s.add("我有哪些作业要交？"); s.add("我的学情怎么样？"); s.add("打开我的提交");
        } else {
            s.add("有哪些作业要批改？"); s.add("系统概况"); s.add("班级学情怎么样？");
        }
        return s;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> list(Object o) {
        return o instanceof List ? (List<Map<String, Object>>) o : Collections.emptyList();
    }

    private static List<String> strings(Object o) {
        List<String> out = new ArrayList<>();
        if (o instanceof List) {
            for (Object x : (List<?>) o) out.add(String.valueOf(x));
        }
        return out;
    }

    private static int num(Object o) {
        if (o instanceof Number) return ((Number) o).intValue();
        try { return Integer.parseInt(String.valueOf(o)); }
        catch (Exception e) { return 0; }
    }
}
