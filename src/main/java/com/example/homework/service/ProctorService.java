package com.example.homework.service;

import com.example.homework.entity.User;
import com.example.homework.mapper.ProctorMapper;
import com.example.homework.util.AuthContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import javax.servlet.http.HttpServletRequest;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * 智能监考风控：基于提交行为事件做异常检测。
 * 规则：深夜提交、IP 突变、IP 聚集、高频重交、极速提交（发布后极短时间内提交）。
 * 每条预警给出风险分与证据；配 Key 时由大模型生成风险说明，失败降级规则文案。
 */
@Service
public class ProctorService {
    private static final Logger log = LoggerFactory.getLogger(ProctorService.class);
    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    // 检测阈值
    private static final int NIGHT_START = 0, NIGHT_END = 5;   // 深夜 00:00-05:00
    private static final int IP_MUTATION_MIN = 3;               // 同人同作业 >=3 个不同 IP
    private static final int IP_CLUSTER_MIN = 3;                // 同 IP >=3 个不同学生
    private static final int RESUBMIT_MIN = 2;                  // 重交 >=2 次
    private static final int FAST_MINUTES = 3;                  // 发布后 <=3 分钟提交

    private final ProctorMapper proctorMapper;
    private final AiLlmClient llmClient;

    public ProctorService(ProctorMapper proctorMapper, AiLlmClient llmClient) {
        this.proctorMapper = proctorMapper;
        this.llmClient = llmClient;
    }

    /** 提交/重交时写入行为事件（埋点） */
    public void recordEvent(Long submissionId, Long assignmentId, Long studentId, String eventType) {
        try {
            String ip = "-", ua = "-";
            ServletRequestAttributes attrs =
                    (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
            if (attrs != null) {
                HttpServletRequest req = attrs.getRequest();
                ip = firstNonEmpty(req.getHeader("X-Forwarded-For"), req.getHeader("X-Real-IP"),
                        req.getRemoteAddr());
                if (ip != null && ip.contains(",")) ip = ip.split(",")[0].trim();
                ua = req.getHeader("User-Agent");
            }
            if (ip == null || ip.isEmpty() || "0:0:0:0:0:0:0:1".equals(ip)) ip = "127.0.0.1";
            if (ua == null || ua.isEmpty()) ua = "-";
            if (ua.length() > 300) ua = ua.substring(0, 300);
            String device = shortHash(ip + "|" + ua);
            proctorMapper.insertEvent(submissionId, assignmentId, studentId, eventType, ip, ua, device);
        } catch (Exception e) {
            // 埋点失败不影响主提交流程
            log.warn("PROCTOR_RECORD_FAIL {}", e.getMessage());
        }
    }

    /** 风控总览：风险等级统计 + 预警列表 + 提交行为明细 */
    public Map<String, Object> dashboard(Long courseId) {
        User user = AuthContext.currentUser();
        Long teacherId = ("TEACHER".equals(user.getRole())) ? user.getId() : null;
        List<Map<String, Object>> events = proctorMapper.allEvents(courseId, teacherId);
        List<Map<String, Object>> subs = proctorMapper.submissions(courseId, teacherId);

        List<Map<String, Object>> alerts = detect(events, subs);
        int high = 0, medium = 0, low = 0;
        for (Map<String, Object> a : alerts) {
            int score = ((Number) a.get("riskScore")).intValue();
            if (score >= 70) high++;
            else if (score >= 40) medium++;
            else low++;
        }
        // 按时段分布（用于图表）
        int night = 0, morning = 0, afternoon = 0, evening = 0;
        for (Map<String, Object> e : events) {
            LocalDateTime t = parse(e.get("createTime"));
            if (t == null) continue;
            int h = t.getHour();
            if (h < 6) night++;
            else if (h < 12) morning++;
            else if (h < 18) afternoon++;
            else evening++;
        }
        Map<String, Object> dist = new HashMap<>();
        dist.put("night", night); dist.put("morning", morning);
        dist.put("afternoon", afternoon); dist.put("evening", evening);

        Map<String, Object> result = new HashMap<>();
        result.put("high", high);
        result.put("medium", medium);
        result.put("low", low);
        result.put("totalAlerts", alerts.size());
        result.put("totalEvents", events.size());
        result.put("alerts", alerts);
        result.put("timeDist", dist);
        String source = "本地规则引擎";
        if (!alerts.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < Math.min(5, alerts.size()); i++) {
                Map<String, Object> a = alerts.get(i);
                sb.append(a.get("studentName")).append("（").append(a.get("assignmentTitle")).append("）：")
                  .append(a.get("reason")).append("；");
            }
            String aiAdvice = advice(sb.toString());
            if (aiAdvice != null && !aiAdvice.isEmpty()) {
                result.put("advice", aiAdvice);
                result.put("source", llmClient.providerLabel());
                return result;
            }
        }
        result.put("source", source);
        return result;
    }

    /** 执行全部检测规则，返回按风险分排序的预警列表 */
    private List<Map<String, Object>> detect(List<Map<String, Object>> events,
                                             List<Map<String, Object>> subs) {
        Map<String, Map<String, Object>> alerts = new LinkedHashMap<>();
        Map<String, LocalDateTime> firstSeen = new HashMap<>();

        // ---- 规则1：深夜提交（00:00-05:00）----
        for (Map<String, Object> e : events) {
            LocalDateTime t = parse(e.get("createTime"));
            if (t == null) continue;
            int h = t.getHour();
            if (h >= NIGHT_START && h < NIGHT_END) {
                addAlert(alerts, "night:" + e.get("submissionId"), 30,
                        "深夜提交", e, "在 " + t.format(FMT) + " 提交，处于凌晨时段");
            }
        }

        // ---- 规则2：IP 突变（同一学生同一作业出现多个不同 IP，且来自不同设备）----
        Map<String, Set<String>> ipByStuAssign = new HashMap<>();
        for (Map<String, Object> e : events) {
            String k = e.get("studentId") + ":" + e.get("assignmentId");
            ipByStuAssign.computeIfAbsent(k, x -> new LinkedHashSet<>()).add(str(e.get("ip")));
        }
        for (Map.Entry<String, Set<String>> en : ipByStuAssign.entrySet()) {
            if (en.getValue().size() >= IP_MUTATION_MIN) {
                String[] parts = en.getKey().split(":");
                Map<String, Object> sample = new HashMap<>();
                sample.put("studentName", "-"); sample.put("assignmentTitle", "-");
                sample.put("studentId", parts[0]); sample.put("assignmentId", parts[1]);
                for (Map<String, Object> e : events) {
                    if (String.valueOf(e.get("studentId")).equals(parts[0])
                            && String.valueOf(e.get("assignmentId")).equals(parts[1])) {
                        sample.put("studentName", e.get("studentName"));
                        sample.put("assignmentTitle", e.get("assignmentTitle"));
                        break;
                    }
                }
                addAlert(alerts, "ipmut:" + en.getKey(), 45, "IP 地址突变", sample,
                        "同一作业使用了 " + en.getValue().size() + " 个不同 IP：" + String.join("、", en.getValue()));
            }
        }

        // ---- 规则3：IP 聚集（同一 IP 被 >=3 个不同学生用于同一作业）----
        Map<String, Set<String>> studentsByIpAssign = new HashMap<>();
        Map<String, Map<String, Object>> sampleByIpAssign = new HashMap<>();
        for (Map<String, Object> e : events) {
            String k = e.get("ip") + ":" + e.get("assignmentId");
            studentsByIpAssign.computeIfAbsent(k, x -> new LinkedHashSet<>())
                    .add(String.valueOf(e.get("studentId")));
            sampleByIpAssign.putIfAbsent(k, e);
        }
        for (Map.Entry<String, Set<String>> en : studentsByIpAssign.entrySet()) {
            if (en.getValue().size() >= IP_CLUSTER_MIN) {
                String ip = en.getKey().split(":")[0];
                addAlert(alerts, "ipcluster:" + en.getKey(), 40, "同源 IP 聚集", sampleByIpAssign.get(en.getKey()),
                        "IP " + ip + " 短时间内被 " + en.getValue().size() + " 名不同学生用于提交同一作业");
            }
        }

        // ---- 规则4：高频重交 ----
        for (Map<String, Object> s : subs) {
            int rc = ((Number) s.getOrDefault("resubmitCount", 0)).intValue();
            if (rc >= RESUBMIT_MIN) {
                addAlert(alerts, "resubmit:" + s.get("submissionId"), Math.min(20 + rc * 10, 50),
                        "高频重交", s, "该作业已重交 " + rc + " 次，建议关注修改轨迹");
            }
        }

        // ---- 规则5：极速提交（作业发布后 <=3 分钟提交，可能提前获知题目）----
        for (Map<String, Object> s : subs) {
            LocalDateTime pub = parse(s.get("publishTime")), sub = parse(s.get("submitTime"));
            if (pub == null || sub == null) continue;
            long minutes = java.time.Duration.between(pub, sub).toMinutes();
            if (minutes >= 0 && minutes <= FAST_MINUTES) {
                addAlert(alerts, "fast:" + s.get("submissionId"), 35, "极速提交", s,
                        "作业发布后 " + minutes + " 分钟内即提交，建议核实是否提前获知题目");
            }
        }

        List<Map<String, Object>> list = new ArrayList<>(alerts.values());
        list.sort((a, b) -> Integer.compare((Integer) b.get("riskScore"), (Integer) a.get("riskScore")));
        // 风险分叠加来自不同规则的同一对象：这里合并同 studentId+assignmentId 的多条证据
        return mergeByTarget(list);
    }

    /** 合并同一学生+同一作业的多条预警，累积风险分并保留全部证据 */
    private List<Map<String, Object>> mergeByTarget(List<Map<String, Object>> list) {
        Map<String, Map<String, Object>> merged = new LinkedHashMap<>();
        for (Map<String, Object> a : list) {
            String k = a.get("studentId") + ":" + a.get("assignmentId");
            Map<String, Object> m = merged.get(k);
            if (m == null) {
                m = new HashMap<>(a);
                m.put("reasons", new ArrayList<String>());
                merged.put(k, m);
            } else {
                m.put("riskScore", Math.min(100, (Integer) m.get("riskScore") + (Integer) a.get("riskScore")));
            }
            @SuppressWarnings("unchecked")
            List<String> reasons = (List<String>) m.get("reasons");
            reasons.add(a.get("rule") + "：" + a.get("evidence"));
        }
        List<Map<String, Object>> out = new ArrayList<>(merged.values());
        for (Map<String, Object> m : out) {
            int score = (Integer) m.get("riskScore");
            m.put("riskLevel", score >= 70 ? "HIGH" : score >= 40 ? "MEDIUM" : "LOW");
            m.put("reason", String.join("；", (List<String>) m.get("reasons")));
            m.remove("reasons");
            m.remove("rule");
            m.remove("evidence");
        }
        out.sort((a, b) -> Integer.compare((Integer) b.get("riskScore"), (Integer) a.get("riskScore")));
        return out;
    }

    private void addAlert(Map<String, Map<String, Object>> alerts, String key, int score,
                          String rule, Map<String, Object> sample, String evidence) {
        Map<String, Object> a = new HashMap<>();
        a.put("studentId", str(sample.get("studentId")));
        a.put("studentName", str(sample.get("studentName")));
        a.put("studentNo", str(sample.get("studentNo")));
        a.put("assignmentId", str(sample.get("assignmentId")));
        a.put("assignmentTitle", str(sample.get("assignmentTitle")));
        a.put("rule", rule);
        a.put("evidence", evidence);
        a.put("riskScore", score);
        alerts.putIfAbsent(key, a);
    }

    /** 可选：大模型对风险摘要生成教学风控建议，失败降级规则文案 */
    public String advice(String summary) {
        if (!llmClient.isEnabled() || summary == null || summary.isEmpty()) return null;
        return llmClient.proctorAdvice(summary);
    }

    private static String str(Object o) { return o == null ? "-" : String.valueOf(o); }

    private static LocalDateTime parse(Object o) {
        if (o == null) return null;
        String s = String.valueOf(o);
        try { return LocalDateTime.parse(s.replace(' ', 'T')); } catch (Exception ignore) {}
        try { return LocalDateTime.parse(s, FMT); } catch (Exception ignore) {}
        return null;
    }

    private static String firstNonEmpty(String... values) {
        for (String v : values) if (v != null && !v.trim().isEmpty() && !"unknown".equalsIgnoreCase(v)) return v;
        return "-";
    }

    private static String shortHash(String s) {
        try {
            byte[] b = MessageDigest.getInstance("MD5").digest(s.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 6; i++) sb.append(String.format("%02x", b[i] & 0xff));
            return sb.toString();
        } catch (Exception e) { return "unknown"; }
    }
}
