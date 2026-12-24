package com.example.homework.controller;

import com.example.homework.entity.Result;
import com.example.homework.entity.User;
import com.example.homework.service.AgentToolService;
import com.example.homework.util.AuthContext;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** 可执行 Agent：动作二次确认与审计查询 */
@RestController
@RequestMapping("/api/agent")
public class AgentActionController {
    private final AgentToolService agentToolService;

    public AgentActionController(AgentToolService agentToolService) {
        this.agentToolService = agentToolService;
    }

    /**
     * 确认或取消一条预演动作。confirm=true 才会真正写业务数据；
     * 凭据绑定发起用户、限时 10 分钟、状态机一次性消费。
     */
    @PostMapping("/execute")
    public Result<Map<String, Object>> execute(@RequestBody Map<String, Object> body) {
        Long actionId = null;
        if (body != null && body.get("actionId") instanceof Number) {
            actionId = ((Number) body.get("actionId")).longValue();
        } else if (body != null && body.get("actionId") != null) {
            try { actionId = Long.parseLong(String.valueOf(body.get("actionId"))); }
            catch (Exception ignore) { }
        }
        if (actionId == null) return Result.error("缺少动作 ID");
        boolean confirm = body != null && Boolean.TRUE.equals(body.get("confirm"));
        User user = AuthContext.currentUser();
        return Result.ok(agentToolService.execute(actionId, confirm, user));
    }

    /** 动作审计记录：管理员看全部，教师只看自己 */
    @GetMapping("/actions")
    public Result<List<Map<String, Object>>> actions() {
        User user = AuthContext.currentUser();
        return Result.ok(agentToolService.recentActions(user));
    }
}
