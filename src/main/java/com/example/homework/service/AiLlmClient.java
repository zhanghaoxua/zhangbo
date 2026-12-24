package com.example.homework.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * 大模型客户端（OpenAI 兼容协议，可插拔 + 自动降级）。
 *
 * 配置全部走环境变量，不写入代码/配置文件，也不会打印到日志：
 *   AI_API_KEY   —— 密钥；为空时 isEnabled()=false，调用方直接使用本地规则引擎
 *   AI_BASE_URL  —— 默认 https://api.deepseek.com/chat/completions
 *   AI_MODEL     —— 默认 deepseek-chat
 *   AI_TIMEOUT_MS—— 默认 15000
 *
 * 任何异常（未配置/超时/网络失败/HTTP 非 2xx/响应无内容）均返回 null，
 * 由调用方自动回退到本地规则引擎，保证功能不中断、答辩可离线演示。
 */
@Component
public class AiLlmClient {
    private static final Logger log = LoggerFactory.getLogger(AiLlmClient.class);
    private final ObjectMapper objectMapper;

    public AiLlmClient(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public boolean isEnabled() {
        String key = env("AI_API_KEY");
        return key != null && !key.trim().isEmpty();
    }

    /** 用于结果中标注来源，便于答辩说明当前是真实大模型还是降级规则 */
    public String providerLabel() {
        return "大模型 · " + model();
    }

    /** 批改评语：把客观评分数据交给大模型润色成自然评语 */
    public String feedback(String title, BigDecimal score, BigDecimal maxScore,
                           int contentLength, int maxSimilarity, boolean late, int resubmitCount,
                           List<String> strengths, List<String> weaknesses) {
        StringBuilder p = new StringBuilder();
        p.append("请为一份课程作业写中文批改评语。\n")
         .append("作业：").append(title == null ? "（未命名）" : title).append("\n")
         .append("总分：").append(score == null ? "教师暂未给出总分" : score + " / " + maxScore).append("\n")
         .append("正文长度：").append(contentLength).append(" 字\n")
         .append("与他人最高相似度：").append(maxSimilarity).append("%\n")
         .append("提交情况：").append(late ? "迟交" : "按时提交")
         .append("，重交 ").append(resubmitCount).append(" 次\n")
         .append("客观亮点：").append(joinOrNone(strengths)).append("\n")
         .append("客观待改进：").append(joinOrNone(weaknesses)).append("\n\n")
         .append("要求：写 150-250 字的一段评语，语气专业温和，先具体肯定亮点，再指出可改进之处并给出可行建议，")
         .append("最后一句鼓励。只输出评语正文，不要 Markdown、标题、分点编号或任何与评语无关的内容。")
         .append("不要编造上面没有提供的数据或事实。");
        return chat(p.toString());
    }

    /** 学情报告：把五维画像与薄弱点交给大模型生成个性化总结 */
    public String reportSummary(String studentName, String metrics, List<String> weakPoints, List<String> advice) {
        StringBuilder p = new StringBuilder();
        p.append("请根据学生的学情数据写一段中文学情总结。\n")
         .append("学生：").append(studentName == null ? "同学" : studentName).append("\n")
         .append("数据：").append(metrics).append("\n")
         .append("薄弱维度：").append(joinOrNone(weakPoints)).append("\n")
         .append("已有建议：").append(joinOrNone(advice)).append("\n\n")
         .append("要求：写 120-180 字，客观指出优势与短板，给出具体可执行的学习建议，语气鼓励。")
         .append("只输出总结正文，不要 Markdown、标题或分点编号，不要编造未提供的数据。");
        return chat(p.toString());
    }

    /** 班级洞察：给教师的教学建议润色 */
    public String classAdvice(String weakDimensions, List<String> advice) {
        StringBuilder p = new StringBuilder();
        p.append("你是教研助手。请根据班级评分数据给教师写一段中文教学建议。\n")
         .append("全班薄弱维度：").append(weakDimensions).append("\n")
         .append("已有建议：").append(joinOrNone(advice)).append("\n\n")
         .append("要求：写 100-160 字，针对薄弱维度给出具体教学改进措施（讲解、练习、答疑安排等），")
         .append("只输出建议正文，不要 Markdown、标题或分点编号，不要编造未提供的数据。");
        return chat(p.toString());
    }

    /** 监考风控：基于客观异常证据给教师写简短排查建议 */
    public String proctorAdvice(String summary) {
        StringBuilder p = new StringBuilder();
        p.append("你是课程作业的教学风控助手。系统检测到以下提交行为异常（客观证据）：\n")
         .append(summary).append("\n\n")
         .append("要求：用 100-150 字中文给教师写一段排查建议，强调这些仅为提示、需人工核实，")
         .append("给出具体的核实动作（如核对身份、查看修改轨迹、当面确认）。")
         .append("只输出建议正文，不要 Markdown、标题或分点编号，不要编造未提供的信息。");
        return chat(p.toString());
    }

    /** Agent 答复润色：把规则引擎基于真实数据生成的答复改写得更自然，不新增任何事实 */
    public String polishReply(String question, String dataSummary, String ruleReply) {
        StringBuilder p = new StringBuilder();
        p.append("你是课程作业系统的智能工作台助手。用户问：").append(question).append("\n")
         .append("系统查询到的客观数据：").append(dataSummary).append("\n")
         .append("系统拟定答复：").append(ruleReply).append("\n\n")
         .append("请把拟定答复改写成一段自然、简洁、友好的中文回复（120 字以内）。")
         .append("严格限制：只能使用上面客观数据中出现的事实与数字，不得编造任何作业名、人名、分数或数量；")
         .append("不要 Markdown、标题或分点编号；不要输出与答复无关的内容。");
        return chat(p.toString());
    }

    /**
     * Agent 意图识别：由大模型理解任意问法（含多轮上下文），输出结构化 intent + goto。
     * 返回 null 表示未配置/调用失败/结果非法，由调用方降级到本地关键词规则。
     */
    public Map<String, String> detectIntent(String question, String role, List<String> recentHistory) {
        StringBuilder p = new StringBuilder();
        p.append("你是课程作业系统工作台助手的意图分类器。请判断用户这句话的真实意图。\n")
         .append("当前用户角色：").append(role == null ? "UNKNOWN" : role).append("\n");
        if (recentHistory != null && !recentHistory.isEmpty()) {
            p.append("最近的对话上下文（仅用于理解“它/刚才那个”等指代）：\n");
            for (String h : recentHistory) p.append("- ").append(h).append("\n");
        }
        p.append("用户这句话：").append(question).append("\n\n")
         .append("可选意图及含义：\n")
         .append("todo=查待办/待提交/待批改/截止/要做什么\n")
         .append("report=学生查自己的学情报告/能力画像/薄弱项/掌握度\n")
         .append("insights=教师查班级学情/全班共性/班级薄弱维度\n")
         .append("overview=查系统概况/统计/总数/数据概览\n")
         .append("charts=成绩/分数/趋势/分布/完成率/图表\n")
         .append("feedback=生成评语草稿/写评语/AI评语\n")
         .append("plagiarism=查重/雷同/相似度/抄袭\n")
         .append("nav=打开或前往某个页面\n")
         .append("help=打招呼/闲聊/问你能做什么/无法归类\n\n")
         .append("可用页面 key（仅 nav 时填写，必须从这些里选）：")
         .append("courses,assignments,submissions,grades,reviews,users,logs,profile,aiReport,aiInsights,available,mySubs,dashboard\n")
         .append("严格只输出一行 JSON，不要 Markdown 或解释，格式：{\"intent\":\"意图代码\",\"goto\":\"页面key或空字符串\"}");
        String resp = chatWith("你是严谨的意图分类器，只输出指定格式的 JSON。", p.toString(), 0.1, 150);
        if (resp == null || resp.trim().isEmpty()) return null;
        try {
            JsonNode node = objectMapper.readTree(resp);
            String intent = node.path("intent").asText("").trim().toLowerCase();
            String gotoKey = node.path("goto").asText("").trim();
            Set<String> valid = new HashSet<>(Arrays.asList(
                    "todo", "report", "insights", "overview", "charts", "feedback", "plagiarism", "nav", "help"));
            if (!valid.contains(intent)) {
                log.warn("AI_INTENT_INVALID intent={}（已降级到本地规则）", intent);
                return null;
            }
            // 角色权限收窄：学生不能触发教师专属意图
            if ("STUDENT".equals(role) && ("insights".equals(intent) || "feedback".equals(intent))) {
                intent = "help";
                gotoKey = "";
            }
            Map<String, String> out = new HashMap<>();
            out.put("intent", intent);
            out.put("goto", gotoKey);
            return out;
        } catch (Exception e) {
            log.warn("AI_INTENT_PARSE_ERROR resp={}（已降级到本地规则）", brief(resp));
            return null;
        }
    }

    /**
     * 可执行 Agent 的工具提名：大模型只输出「工具名 + 结构化参数」，绝不执行任何操作。
     * 返回 {"tool":"...","params":{...}} 或 {"tool":"none","params":{}}；
     * 返回 null 表示未配置/调用失败/格式非法，由调用方降级到本地规则解析。
     */
    public Map<String, Object> planTool(String question, String role, String toolSpec,
                                        List<String> recentHistory) {
        StringBuilder p = new StringBuilder();
        p.append("你是课程作业系统工作台助手的「工具提名器」。判断用户这句话是否要求系统执行一项写操作，")
         .append("并抽取参数。你只负责提名与抽参，绝对不要执行任何操作，也不要编造数据。\n")
         .append("当前用户角色：").append(role == null ? "UNKNOWN" : role).append("\n");
        if (recentHistory != null && !recentHistory.isEmpty()) {
            p.append("最近对话上下文（仅用于理解指代）：\n");
            for (String h : recentHistory) p.append("- ").append(h).append("\n");
        }
        p.append("可用工具（tool 必须从中选择，参数名必须严格一致）：\n").append(toolSpec).append("\n")
         .append("用户这句话：").append(question).append("\n\n")
         .append("规则：是查询/闲聊/问能力时输出 none；信息不足以确定参数时也输出 none，不要猜测。")
         .append("作业请用 assignmentKeyword（标题中的简短关键词，不要编造 ID）。\n")
         .append("严格只输出一行 JSON，不要 Markdown 或解释，格式：")
         .append("{\"tool\":\"工具名或none\",\"params\":{\"参数名\":值}}");
        String resp = chatWith("你是严谨的工具提名与参数抽取器，只输出指定格式的一行 JSON。",
                p.toString(), 0.1, 300);
        if (resp == null || resp.trim().isEmpty()) return null;
        try {
            JsonNode node = objectMapper.readTree(resp);
            String tool = node.path("tool").asText("").trim();
            Map<String, Object> params = new LinkedHashMap<>();
            JsonNode pn = node.path("params");
            if (pn.isObject()) {
                Iterator<Map.Entry<String, JsonNode>> it = pn.fields();
                while (it.hasNext()) {
                    Map.Entry<String, JsonNode> e = it.next();
                    JsonNode v = e.getValue();
                    if (v.isNull()) continue;
                    params.put(e.getKey(), v.isNumber() ? v.numberValue() : v.asText());
                }
            }
            Map<String, Object> out = new HashMap<>();
            out.put("tool", tool);
            out.put("params", params);
            return out;
        } catch (Exception e) {
            log.warn("AI_TOOL_PARSE_ERROR resp={}（已降级到本地规则）", brief(resp));
            return null;
        }
    }

    /** 调用 OpenAI 兼容 chat/completions，成功返回正文，失败一律返回 null */
    private String chat(String prompt) {
        return chatWith("你是严谨、温和的高校课程助教，使用简体中文，语言客观、具体、有建设性。"
                + "不要使用 Markdown 标记，不要输出与任务无关的内容。", prompt, 0.7, 600);
    }

    /** 通用对话调用：可指定 system / temperature / max_tokens */
    private String chatWith(String system, String userPrompt, double temperature, int maxTokens) {
        if (!isEnabled()) return null;
        String base = env("AI_BASE_URL", "https://api.deepseek.com/chat/completions");
        String key = env("AI_API_KEY").trim();
        int timeout = 15000;
        try { timeout = Integer.parseInt(env("AI_TIMEOUT_MS", "15000")); } catch (Exception ignore) {}

        HttpURLConnection conn = null;
        try {
            Map<String, Object> body = new HashMap<>();
            body.put("model", model());
            body.put("temperature", temperature);
            body.put("max_tokens", maxTokens);
            body.put("stream", false);
            List<Map<String, String>> messages = new ArrayList<>();
            messages.add(msg("system", system));
            messages.add(msg("user", userPrompt));
            body.put("messages", messages);

            String json = objectMapper.writeValueAsString(body);
            conn = (HttpURLConnection) new URL(base).openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(timeout);
            conn.setReadTimeout(timeout);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            conn.setRequestProperty("Authorization", "Bearer " + key);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(json.getBytes(StandardCharsets.UTF_8));
            }

            int code = conn.getResponseCode();
            InputStream is = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
            String resp = read(is);
            if (code < 200 || code >= 300) {
                log.warn("AI_LLM_HTTP_ERROR code={} msg={}（已降级到本地规则引擎）", code, brief(resp));
                return null;
            }
            JsonNode root = objectMapper.readTree(resp);
            JsonNode content = root.path("choices").path(0).path("message").path("content");
            if (content.isMissingNode() || content.isNull() || content.asText().trim().isEmpty()) {
                log.warn("AI_LLM_EMPTY_RESPONSE（已降级到本地规则引擎）");
                return null;
            }
            log.info("AI_LLM_OK model={} chars={}", model(), content.asText().length());
            return clean(content.asText());
        } catch (Exception e) {
            log.warn("AI_LLM_ERROR {}（已降级到本地规则引擎）", e.getMessage());
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static Map<String, String> msg(String role, String content) {
        Map<String, String> m = new HashMap<>();
        m.put("role", role);
        m.put("content", content);
        return m;
    }

    private static String joinOrNone(List<String> list) {
        return (list == null || list.isEmpty()) ? "无" : String.join("；", list);
    }

    /** 去掉模型偶尔输出的代码围栏和多余空行 */
    private static String clean(String text) {
        String s = text == null ? "" : text.trim();
        if (s.startsWith("```")) {
            int nl = s.indexOf('\n');
            if (nl > 0) s = s.substring(nl + 1);
            if (s.endsWith("```")) s = s.substring(0, s.length() - 3);
        }
        return s.replaceAll("\\n{3,}", "\n\n").trim();
    }

    private static String read(InputStream in) throws Exception {
        if (in == null) return "";
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int len;
        while ((len = in.read(buf)) != -1) bos.write(buf, 0, len);
        return new String(bos.toByteArray(), StandardCharsets.UTF_8);
    }

    private static String brief(String s) {
        if (s == null) return "";
        return s.length() > 200 ? s.substring(0, 200) : s;
    }

    private static String env(String key) {
        String v = System.getenv(key);
        return v == null ? "" : v;
    }

    private static String env(String key, String def) {
        String v = System.getenv(key);
        return v == null || v.trim().isEmpty() ? def : v;
    }

    private static String model() {
        return env("AI_MODEL", "deepseek-chat");
    }
}
