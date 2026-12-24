package com.example.homework.service;

import com.example.homework.entity.Assignment;
import com.example.homework.entity.Course;
import com.example.homework.entity.User;
import com.example.homework.mapper.AgentActionMapper;
import com.example.homework.util.AuthContext;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * 可执行 Agent：工具注册层 + 「预演 → 二次确认 → 执行 → 审计留痕」安全闭环。
 *
 * 设计原则（答辩要点）：
 * 1. 大模型只做「工具提名 + 参数抽取」，绝不接触数据库、绝不执行任何写操作；
 * 2. 服务端维护白名单工具注册表，执行前做角色、数据归属、参数合法性三重校验；
 * 3. 预演阶段只读业务数据 + 写审计表（PENDING），不改变任何业务数据；
 * 4. 确认凭据 = 审计表主键，绑定用户、限时 10 分钟、状态机一次性消费，防重放；
 * 5. 执行时二次校验权限，全量写入 hw_operation_log 与 hw_agent_action，可追溯。
 * 6. 无 Key / 大模型失败时自动降级为本地关键词 + 规则解析，功能不中断。
 */
@Service
public class AgentToolService {
    private static final Logger log = LoggerFactory.getLogger(AgentToolService.class);
    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final long ACTION_TTL_MS = 10 * 60 * 1000L;

    private final AgentActionMapper mapper;
    private final AssignmentService assignmentService;
    private final CourseService courseService;
    private final AiLlmClient llmClient;
    private final LogService logService;
    private final ObjectMapper objectMapper;

    public AgentToolService(AgentActionMapper mapper, AssignmentService assignmentService,
                            CourseService courseService, AiLlmClient llmClient,
                            LogService logService, ObjectMapper objectMapper) {
        this.mapper = mapper;
        this.assignmentService = assignmentService;
        this.courseService = courseService;
        this.llmClient = llmClient;
        this.logService = logService;
        this.objectMapper = objectMapper;
    }

    /* ---------------- 工具注册白名单 ---------------- */
    private static final Map<String, ToolSpec> TOOLS = new LinkedHashMap<>();
    static {
        reg("extend_deadline", "延长作业截止时间", "assignmentKeyword:作业标题关键词; days:整数1-30", "TEACHER", "ADMIN");
        reg("toggle_assignment_status", "发布或撤回作业", "assignmentKeyword:作业标题关键词; status:1发布或0撤回", "TEACHER", "ADMIN");
        reg("set_late_policy", "设置迟交策略", "assignmentKeyword:作业标题关键词; allowLate:1或0; latePenalty:0-100", "TEACHER", "ADMIN");
        reg("create_assignment", "新建并发布作业", "courseKeyword:课程名关键词; title:标题; deadline:YYYY-MM-DD HH:mm; maxScore:数字", "TEACHER", "ADMIN");
    }

    private static void reg(String name, String label, String paramSpec, String... roles) {
        TOOLS.put(name, new ToolSpec(name, label, paramSpec, new HashSet<>(Arrays.asList(roles))));
    }

    private static final class ToolSpec {
        final String name, label, paramSpec;
        final Set<String> roles;
        ToolSpec(String name, String label, String paramSpec, Set<String> roles) {
            this.name = name; this.label = label; this.paramSpec = paramSpec; this.roles = roles;
        }
    }

    /** 给大模型的工具清单：只描述工具与参数，不授予任何执行权限 */
    private static String toolSpecText() {
        StringBuilder sb = new StringBuilder();
        for (ToolSpec t : TOOLS.values()) {
            sb.append("- ").append(t.name).append(" ").append(t.label)
              .append("：参数 ").append(t.paramSpec).append("\n");
        }
        sb.append("- none 查询、闲聊、问能力或信息不足\n");
        return sb.toString();
    }

    /** 本地快筛：只有疑似写操作才调用大模型做工具提名，普通查询零额外开销 */
    private static final String[] ACTION_CUES = {
            "延长", "延期", "推迟", "顺延", "延后", "改到", "改成", "改为", "调整为",
            "设置为", "设为", "发布作业", "撤回", "停用", "启用", "允许迟交",
            "不允许迟交", "迟交扣分", "新建作业", "创建作业", "布置", "帮我改", "把作业", "把第"
    };

    private static boolean looksLikeAction(String q) {
        for (String cue : ACTION_CUES) if (q.contains(cue)) return true;
        return false;
    }

    private static boolean hit(String s, String... ks) {
        for (String k : ks) if (s.contains(k)) return true;
        return false;
    }

    /**
     * 预演入口。返回 null 表示「不是动作请求」，交回 AgentService 走原有查询/导航意图；
     * 否则返回一条完整答复（可能带 action 预演卡片，也可能是权限拒绝/参数不足的说明）。
     */
    public Map<String, Object> plan(String question, List<Map<String, Object>> history) {
        String q = question == null ? "" : question.trim();
        if (q.isEmpty() || !looksLikeAction(q)) return null;

        User user = AuthContext.currentUser();
        String role = user.getRole();
        String source;
        String tool;
        Map<String, Object> params;

        Map<String, Object> ai = null;
        if (llmClient.isEnabled()) {
            ai = llmClient.planTool(q, role, toolSpecText(), recentHistory(history));
        }
        if (ai != null) {
            tool = String.valueOf(ai.get("tool") == null ? "none" : ai.get("tool")).trim();
            params = castMap(ai.get("params"));
            source = llmClient.providerLabel() + "（工具提名）";
            if (!"none".equals(tool) && !TOOLS.containsKey(tool)) {
                log.warn("AI_TOOL_NOT_WHITELISTED tool={}（已降级到本地规则）", tool);
                tool = "none";
            }
        } else {
            Map<String, Object> local = localPlan(q);
            tool = local == null ? "none" : String.valueOf(local.get("tool"));
            params = local == null ? new LinkedHashMap<>() : castMap(local.get("params"));
            source = "本地规则（工具提名）";
        }

        if ("none".equals(tool)) {
            // 大模型/本地规则都判定不是可执行的写操作，交回原有查询逻辑
            return null;
        }

        ToolSpec spec = TOOLS.get(tool);
        if (!spec.roles.contains(role)) {
            return plain("当前角色（" + roleLabel(role) + "）无权执行「" + spec.label
                    + "」。系统只允许教师或管理员发起写操作，且需二次确认；我可以帮你查询相关信息。",
                    source, tool);
        }

        try {
            return preview(spec, params, user, q, source);
        } catch (Exception e) {
            log.warn("AGENT_PREVIEW_FAIL tool={} msg={}", tool, e.getMessage());
            return plain("预演没能完成：" + e.getMessage() + "。系统未做任何修改，你可以补充信息后再试。",
                    source, tool);
        }
    }

    /* ---------------- 本地规则降级 ---------------- */
    private Map<String, Object> localPlan(String q) {
        String s = q.toLowerCase();
        Map<String, Object> p = new LinkedHashMap<>();
        String tool = null;

        if (hit(s, "延长", "延期", "推迟", "顺延", "延后") && hit(s, "截止", "deadline", "时间", "天", "周")) {
            tool = "extend_deadline";
            p.put("days", extractDays(s));
            p.put("assignmentKeyword", extractAssignmentKeyword(q));
        } else if (hit(s, "撤回", "停用") && hit(s, "作业")) {
            tool = "toggle_assignment_status";
            p.put("status", 0);
            p.put("assignmentKeyword", extractAssignmentKeyword(q));
        } else if (hit(s, "发布", "启用") && hit(s, "作业") && !hit(s, "新建", "创建", "布置")) {
            tool = "toggle_assignment_status";
            p.put("status", 1);
            p.put("assignmentKeyword", extractAssignmentKeyword(q));
        } else if (hit(s, "迟交") && hit(s, "扣分", "允许", "策略")) {
            tool = "set_late_policy";
            p.put("allowLate", hit(s, "不允许", "禁止", "取消迟交") ? 0 : 1);
            p.put("latePenalty", extractNumber(s, "扣分"));
            p.put("assignmentKeyword", extractAssignmentKeyword(q));
        } else if (hit(s, "新建作业", "创建作业", "布置", "发布一份")) {
            tool = "create_assignment";
            p.put("title", extractTitle(q));
            p.put("courseKeyword", extractCourseKeyword(q));
            p.put("deadline", extractDeadline(q));
            p.put("maxScore", 100);
        }
        if (tool == null) return null;
        Map<String, Object> out = new HashMap<>();
        out.put("tool", tool);
        out.put("params", p);
        return out;
    }

    private static int extractDays(String s) {
        String norm = s.replace("一周", "7天").replace("一星期", "7天")
                .replace("两", "2").replace("二", "2").replace("三", "3")
                .replace("四", "4").replace("五", "5").replace("六", "6").replace("一", "1");
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d+)\\s*(天|日)").matcher(norm);
        if (m.find()) {
            int d = Integer.parseInt(m.group(1));
            return Math.max(1, Math.min(30, d));
        }
        return 3;
    }

    private static int extractNumber(String s, String cue) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d+)\\s*分?").matcher(s);
        while (m.find()) {
            int v = Integer.parseInt(m.group(1));
            if (v >= 0 && v <= 100) return v;
        }
        return 5;
    }

    /** 从自然语言里抽作业标题关键词：引号内容优先，其次「第N次作业」 */
    private static String extractAssignmentKeyword(String q) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("[「『\"]([^」』\"]{2,40})[」』\"]").matcher(q);
        if (m.find()) return m.group(1).trim();
        m = java.util.regex.Pattern.compile("第\\s*\\d+\\s*次作业").matcher(q);
        if (m.find()) return m.group().replaceAll("\\s", "");
        return "";
    }

    private static String extractTitle(String q) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("[「『\"]([^」』\"]{2,60})[」』\"]").matcher(q);
        return m.find() ? m.group(1).trim() : "新建作业";
    }

    private static String extractCourseKeyword(String q) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?:在|给|属于)?([^\\s，。、]{2,20}?)(?:课|课程)(?:里|下|中|上)?").matcher(q);
        if (m.find()) return m.group(1).trim();
        return "";
    }

    private static String extractDeadline(String q) {
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("(20\\d{2}[-/]\\d{1,2}[-/]\\d{1,2})\\s*(\\d{1,2}:\\d{2})?").matcher(q);
        if (m.find()) {
            String d = m.group(1).replace('/', '-');
            String[] parts = d.split("-");
            d = String.format("%s-%02d-%02d", parts[0], Integer.parseInt(parts[1]), Integer.parseInt(parts[2]));
            return d + " " + (m.group(2) == null ? "23:59" : m.group(2));
        }
        return LocalDateTime.now().plusDays(7).format(DT);
    }

    /* ---------------- 预演 ---------------- */
    private Map<String, Object> preview(ToolSpec spec, Map<String, Object> raw, User user,
                                       String question, String source) throws Exception {
        Map<String, Object> params = normalize(spec, raw, user);
        String before, after, summary;
        String tool = spec.name;

        if ("create_assignment".equals(tool)) {
            Long courseId = (Long) params.get("courseId");
            String courseName = String.valueOf(params.get("courseName"));
            String title = String.valueOf(params.get("title"));
            String deadline = String.valueOf(params.get("deadline"));
            before = "（无，将新增 1 条作业）";
            after = title + "｜课程：" + courseName + "｜截止：" + deadline + "｜满分：" + params.get("maxScore");
            summary = "将在「" + courseName + "」下新建并发布作业「" + title + "」，截止时间 " + deadline
                    + "，满分 " + params.get("maxScore") + " 分。当前不影响任何已有提交。";
        } else {
            Map<String, Object> a = findAssignment(String.valueOf(params.get("assignmentId")), user);
            String title = String.valueOf(a.get("title"));
            int submitted = num(a.get("submittedCount"));
            switch (tool) {
                case "extend_deadline": {
                    String old = String.valueOf(a.get("deadline"));
                    LocalDateTime dt = LocalDateTime.parse(old, DT).plusDays(((Number) params.get("days")).longValue());
                    String next = dt.format(DT);
                    before = "截止 " + old;
                    after = "截止 " + next;
                    summary = "将把「" + title + "」的截止时间从 " + old + " 延长 " + params.get("days")
                            + " 天至 " + next + "；当前已有 " + submitted + " 份提交，不会删除或改动任何提交记录。";
                    params.put("newDeadline", next);
                    break;
                }
                case "toggle_assignment_status": {
                    int st = ((Number) params.get("status")).intValue();
                    before = "当前状态：" + statusLabel(num(a.get("status")));
                    after = "变更后状态：" + statusLabel(st);
                    summary = "将把「" + title + "」" + (st == 1 ? "重新发布" : "撤回（学生端将不可见）")
                            + "；当前已有 " + submitted + " 份提交，不会删除任何提交记录。";
                    break;
                }
                case "set_late_policy": {
                    int allow = ((Number) params.get("allowLate")).intValue();
                    BigDecimal pen = (BigDecimal) params.get("latePenalty");
                    before = "允许迟交=" + num(a.get("allowLate")) + "，迟交扣分=" + a.get("latePenalty");
                    after = "允许迟交=" + allow + "，迟交扣分=" + pen;
                    summary = "将把「" + title + "」的迟交策略改为："
                            + (allow == 1 ? "允许迟交，每次扣 " + pen + " 分" : "不允许迟交")
                            + "；当前已有 " + submitted + " 份提交，已产生的成绩不会被重算。";
                    break;
                }
                default: throw new IllegalStateException("未知工具：" + tool);
            }
        }

        // 预演只写审计表（PENDING），业务表不发生任何变化
        Map<String, Object> rec = new LinkedHashMap<>();
        rec.put("userId", user.getId());
        rec.put("username", user.getUsername());
        rec.put("role", user.getRole());
        rec.put("tool", tool);
        rec.put("params", objectMapper.writeValueAsString(params));
        rec.put("question", cut(question, 300));
        rec.put("summary", cut(summary, 500));
        rec.put("beforeValue", cut(before, 300));
        rec.put("afterValue", cut(after, 300));
        rec.put("source", cut(source, 50));
        mapper.insertAction(rec);
        Long actionId = ((Number) rec.get("id")).longValue();

        Map<String, Object> action = new LinkedHashMap<>();
        action.put("actionId", actionId);
        action.put("tool", tool);
        action.put("toolLabel", spec.label);
        action.put("summary", summary);
        action.put("before", before);
        action.put("after", after);
        action.put("source", source);
        action.put("ttlMinutes", 10);

        Map<String, Object> out = new HashMap<>();
        out.put("reply", "我已理解你的指令并完成预演：" + summary
                + " 确认前系统未做任何修改，请核对后点击「确认执行」；不执行可点「取消」。");
        out.put("action", action);
        out.put("cards", new ArrayList<>());
        out.put("source", source);
        out.put("intent", "action");
        out.put("intentBy", source);
        logService.record("AI 助手", "动作预演", "工具=" + tool + " 动作ID=" + actionId + " 问=" + cut(question, 40));
        return out;
    }

    /** 参数归一化 + 合法性 + 数据归属校验（预演与执行共用） */
    private Map<String, Object> normalize(ToolSpec spec, Map<String, Object> raw, User user) {
        Map<String, Object> p = new LinkedHashMap<>();
        String tool = spec.name;
        if ("create_assignment".equals(tool)) {
            String title = str(raw.get("title"));
            if (title.isEmpty()) title = "新建作业";
            if (title.length() > 100) title = title.substring(0, 100);
            p.put("title", title);
            String deadline = str(raw.get("deadline"));
            LocalDateTime dt;
            try { dt = LocalDateTime.parse(deadline, DT); }
            catch (Exception e) { throw new IllegalStateException("截止时间格式应为 YYYY-MM-DD HH:mm"); }
            if (!dt.isAfter(LocalDateTime.now())) throw new IllegalStateException("截止时间必须晚于当前时间");
            p.put("deadline", dt.format(DT));
            BigDecimal max = decimal(raw.get("maxScore"), new BigDecimal("100"));
            if (max.compareTo(BigDecimal.ZERO) <= 0 || max.compareTo(new BigDecimal("1000")) > 0)
                throw new IllegalStateException("满分需在 0-1000 之间");
            p.put("maxScore", max);
            String ck = str(raw.get("courseKeyword"));
            Course course = resolveCourse(ck);
            p.put("courseId", course.getId());
            p.put("courseName", course.getCourseName());
            return p;
        }

        // 其余工具都作用于一份已有作业：把标题关键词解析成真实 id，并校验归属
        Long teacherScope = "ADMIN".equals(user.getRole()) ? null : user.getId();
        List<Map<String, Object>> visible = mapper.assignmentsForAction(teacherScope);
        String keyword = str(raw.get("assignmentKeyword"));
        Map<String, Object> target = null;
        if (!keyword.isEmpty()) {
            for (Map<String, Object> a : visible) {
                if (String.valueOf(a.get("title")).contains(keyword)) { target = a; break; }
            }
        }
        if (target == null && raw.get("assignmentId") != null) {
            String id = str(raw.get("assignmentId")).replaceAll("\\.0$", "");
            for (Map<String, Object> a : visible) {
                if (id.equals(str(a.get("id")))) { target = a; break; }
            }
        }
        if (target == null) {
            if (visible.size() == 1) target = visible.get(0);
            else {
                StringBuilder names = new StringBuilder();
                for (int i = 0; i < Math.min(visible.size(), 5); i++) {
                    if (i > 0) names.append("、");
                    names.append("「").append(visible.get(i).get("title")).append("」");
                }
                throw new IllegalStateException(keyword.isEmpty()
                        ? "请指明是哪份作业（可操作：" + names + "）"
                        : "没找到标题包含「" + keyword + "」且归属你的作业（可操作：" + names + "）");
            }
        }
        p.put("assignmentId", ((Number) target.get("id")).longValue());

        switch (tool) {
            case "extend_deadline": {
                int days = intVal(raw.get("days"), 3);
                if (days < 1 || days > 30) throw new IllegalStateException("延长天数需在 1-30 天之间");
                p.put("days", days);
                break;
            }
            case "toggle_assignment_status": {
                int st = intVal(raw.get("status"), 1);
                if (st != 0 && st != 1) throw new IllegalStateException("status 只能是 1（发布）或 0（撤回）");
                p.put("status", st);
                break;
            }
            case "set_late_policy": {
                int allow = intVal(raw.get("allowLate"), 1);
                if (allow != 0 && allow != 1) throw new IllegalStateException("allowLate 只能是 1 或 0");
                BigDecimal pen = decimal(raw.get("latePenalty"), new BigDecimal("5"));
                if (pen.compareTo(BigDecimal.ZERO) < 0 || pen.compareTo(new BigDecimal("100")) > 0)
                    throw new IllegalStateException("迟交扣分需在 0-100 之间");
                if (allow == 0) pen = BigDecimal.ZERO;
                p.put("allowLate", allow);
                p.put("latePenalty", pen);
                break;
            }
            default: throw new IllegalStateException("未知工具：" + tool);
        }
        return p;
    }

    /* ---------------- 确认执行 ---------------- */
    public Map<String, Object> execute(Long actionId, Boolean confirm, User user) {
        Map<String, Object> out = new HashMap<>();
        if (actionId == null) return receipt(out, false, "缺少动作 ID");
        Map<String, Object> rec = mapper.selectAction(actionId);
        if (rec == null) return receipt(out, false, "动作不存在或已被清理");
        if (!Objects.equals(str(rec.get("userId")), str(user.getId())))
            return receipt(out, false, "只能确认自己发起的动作");
        if (!"PENDING".equals(rec.get("status")))
            return receipt(out, false, "该动作已处理（" + rec.get("status") + "），不可重复执行");

        long created = timestamp(rec.get("createTime"));
        if (created > 0 && System.currentTimeMillis() - created > ACTION_TTL_MS) {
            mapper.updateAction(actionId, "PENDING", "FAILED", "确认超时（超过 10 分钟），凭据已失效");
            return receipt(out, false, "确认超时，请重新发起指令");
        }

        String tool = String.valueOf(rec.get("tool"));
        String question = str(rec.get("question"));
        ToolSpec spec = TOOLS.get(tool);
        if (spec == null) {
            mapper.updateAction(actionId, "PENDING", "FAILED", "工具已不在注册白名单");
            return receipt(out, false, "工具已下线，拒绝执行");
        }
        // 二次权限校验：不信任预演时的角色，重新从会话读取
        if (!spec.roles.contains(user.getRole())) {
            mapper.updateAction(actionId, "PENDING", "FAILED", "执行时角色校验不通过");
            return receipt(out, false, "当前角色无权执行该操作");
        }

        if (!Boolean.TRUE.equals(confirm)) {
            mapper.updateAction(actionId, "PENDING", "CANCELLED", "用户取消，未做任何修改");
            logService.record("AI 助手", "取消动作", "工具=" + tool + " 动作ID=" + actionId);
            return receipt(out, true, "已取消，系统未做任何修改");
        }

        // 状态机预占：只有 PENDING → EXECUTING 成功的一方才能执行，防并发重放
        if (mapper.updateAction(actionId, "PENDING", "EXECUTING", null) == 0)
            return receipt(out, false, "该动作已被处理，不可重复执行");

        try {
            Map<String, Object> params = castMap(objectMapper.readValue(str(rec.get("params")), Map.class));
            // 执行前再做一次归属校验（教师只能改自己创建的作业）
            if (!"create_assignment".equals(tool)) {
                normalize(spec, params, user);
            }
            String detail = runTool(tool, params, user);
            mapper.updateAction(actionId, "EXECUTING", "EXECUTED", cut(detail, 500));
            logService.record("AI 助手", "执行动作", "工具=" + tool + " 动作ID=" + actionId + " 问=" + cut(question, 40));
            return receipt(out, true, detail);
        } catch (Exception e) {
            String msg = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            mapper.updateAction(actionId, "EXECUTING", "FAILED", cut(msg, 500));
            log.warn("AGENT_EXECUTE_FAIL tool={} actionId={} msg={}", tool, actionId, msg);
            return receipt(out, false, "执行失败：" + msg + "（已记录审计，业务数据未受影响）");
        }
    }

    /** 真正调用现有业务 Service 完成写操作 */
    private String runTool(String tool, Map<String, Object> p, User user) {
        switch (tool) {
            case "extend_deadline": {
                Assignment a = assignmentService.getById(((Number) p.get("assignmentId")).longValue());
                a.setDeadline(LocalDateTime.parse(str(p.get("newDeadline")), DT));
                assignmentService.update(a);
                return "已将「" + a.getTitle() + "」截止时间延长至 " + p.get("newDeadline") + "，已有提交未受影响。";
            }
            case "toggle_assignment_status": {
                Long id = ((Number) p.get("assignmentId")).longValue();
                Assignment a = assignmentService.getById(id);
                int st = ((Number) p.get("status")).intValue();
                assignmentService.updateStatus(id, st);
                return "已将「" + a.getTitle() + "」" + (st == 1 ? "重新发布" : "撤回") + "。";
            }
            case "set_late_policy": {
                Assignment a = assignmentService.getById(((Number) p.get("assignmentId")).longValue());
                a.setAllowLate(((Number) p.get("allowLate")).intValue());
                a.setLatePenalty(decimal(p.get("latePenalty"), BigDecimal.ZERO));
                assignmentService.update(a);
                return "已将「" + a.getTitle() + "」迟交策略改为：允许迟交=" + a.getAllowLate()
                        + "，迟交扣分=" + a.getLatePenalty() + "。已产生的成绩不重算。";
            }
            case "create_assignment": {
                Assignment a = new Assignment();
                a.setCourseId(((Number) p.get("courseId")).longValue());
                a.setTitle(str(p.get("title")));
                a.setDescription("由工作台 AI 助手通过自然语言指令创建（已二次确认）");
                a.setDeadline(LocalDateTime.parse(str(p.get("deadline")), DT));
                a.setMaxScore(decimal(p.get("maxScore"), new BigDecimal("100")));
                a.setAllowLate(0);
                a.setLatePenalty(BigDecimal.ZERO);
                a.setRequirement("按课程要求提交");
                a.setStatus(1);
                assignmentService.create(a);
                return "已在「" + p.get("courseName") + "」下发布作业「" + a.getTitle() + "」，截止 "
                        + p.get("deadline") + "。";
            }
            default: throw new IllegalStateException("未知工具：" + tool);
        }
    }

    /** 审计记录：管理员看全部，教师只看自己 */
    public List<Map<String, Object>> recentActions(User user) {
        Long scope = "ADMIN".equals(user.getRole()) ? null : user.getId();
        return mapper.recentActions(scope, 30);
    }

    /* ---------------- 工具方法 ---------------- */
    private Map<String, Object> findAssignment(String id, User user) {
        Long teacherScope = "ADMIN".equals(user.getRole()) ? null : user.getId();
        for (Map<String, Object> a : mapper.assignmentsForAction(teacherScope)) {
            if (String.valueOf(a.get("id")).equals(id)) return a;
        }
        throw new IllegalStateException("作业不存在或不在你的可操作范围内");
    }

    private Course resolveCourse(String keyword) {
        List<Course> courses = courseService.options();
        if (courses == null || courses.isEmpty()) throw new IllegalStateException("当前没有可操作的课程");
        if (keyword != null && !keyword.isEmpty()) {
            for (Course c : courses) {
                if (c.getCourseName() != null && c.getCourseName().contains(keyword)) return c;
            }
        }
        if (courses.size() == 1) return courses.get(0);
        StringBuilder names = new StringBuilder();
        for (int i = 0; i < Math.min(courses.size(), 5); i++) {
            if (i > 0) names.append("、");
            names.append("「").append(courses.get(i).getCourseName()).append("」");
        }
        throw new IllegalStateException("请指明课程（可选：" + names + "）");
    }

    private Map<String, Object> plain(String reply, String source, String tool) {
        Map<String, Object> m = new HashMap<>();
        m.put("reply", reply);
        m.put("action", null);
        m.put("cards", new ArrayList<>());
        m.put("source", source);
        m.put("intent", tool == null ? "action" : "action_denied");
        m.put("intentBy", source);
        return m;
    }

    private static Map<String, Object> receipt(Map<String, Object> out, boolean ok, String text) {
        out.put("ok", ok);
        out.put("reply", text);
        return out;
    }

    private static String statusLabel(int st) { return st == 1 ? "已发布" : "已撤回/停用"; }
    private static String roleLabel(String r) {
        if ("STUDENT".equals(r)) return "学生";
        if ("TEACHER".equals(r)) return "教师";
        if ("ADMIN".equals(r)) return "管理员";
        return r;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> castMap(Object o) {
        return o instanceof Map ? (Map<String, Object>) o : new LinkedHashMap<>();
    }

    private static String str(Object o) { return o == null ? "" : String.valueOf(o); }
    private static String cut(String s, int max) {
        if (s == null) return null;
        return s.length() <= max ? s : s.substring(0, max);
    }
    private static int num(Object o) {
        if (o instanceof Number) return ((Number) o).intValue();
        try { return Integer.parseInt(String.valueOf(o)); } catch (Exception e) { return 0; }
    }
    private static int intVal(Object o, int def) {
        if (o instanceof Number) return ((Number) o).intValue();
        try { return Integer.parseInt(String.valueOf(o)); } catch (Exception e) { return def; }
    }
    private static BigDecimal decimal(Object o, BigDecimal def) {
        if (o == null) return def;
        try { return new BigDecimal(String.valueOf(o)); } catch (Exception e) { return def; }
    }
    private static long timestamp(Object o) {
        if (o instanceof java.sql.Timestamp) return ((java.sql.Timestamp) o).getTime();
        if (o instanceof Date) return ((Date) o).getTime();
        return 0L;
    }
    private static List<String> recentHistory(List<Map<String, Object>> history) {
        List<String> out = new ArrayList<>();
        if (history == null) return out;
        int from = Math.max(0, history.size() - 6);
        for (int i = from; i < history.size(); i++) {
            Map<String, Object> h = history.get(i);
            if (h == null) continue;
            String c = String.valueOf(h.get("content"));
            if (c.length() > 80) c = c.substring(0, 80);
            out.add(("user".equals(String.valueOf(h.get("role"))) ? "用户" : "助手") + "：" + c);
        }
        return out;
    }
}
