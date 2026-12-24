package com.example.homework.controller;

import com.example.homework.entity.Result;
import com.example.homework.service.AgentService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** 工作台 AI 助手：对话式意图识别 + 能力编排 */
@RestController
@RequestMapping("/api/agent")
public class AgentController {
    private final AgentService agentService;

    public AgentController(AgentService agentService) {
        this.agentService = agentService;
    }

    /** 发送一句话，返回助手答复与可操作卡片 */
    @PostMapping("/chat")
    public Result<Map<String, Object>> chat(@RequestBody Map<String, Object> body) {
        String question = body == null ? null : (String) body.get("question");
        Object historyObj = body == null ? null : body.get("history");
        List<Map<String, Object>> history = null;
        if (historyObj instanceof List) history = (List<Map<String, Object>>) historyObj;
        return Result.ok(agentService.chat(question, history));
    }
}
