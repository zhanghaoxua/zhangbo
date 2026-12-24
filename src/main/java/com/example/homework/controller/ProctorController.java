package com.example.homework.controller;

import com.example.homework.entity.Result;
import com.example.homework.service.ProctorService;
import com.example.homework.util.AuthContext;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/** 智能监考风控：教师/管理员查看提交行为异常预警 */
@RestController
@RequestMapping("/api/proctor")
public class ProctorController {
    private final ProctorService proctorService;

    public ProctorController(ProctorService proctorService) {
        this.proctorService = proctorService;
    }

    /** 风控看板：风险统计 + 预警列表 + 时段分布 + 大模型建议 */
    @GetMapping("/dashboard")
    public Result<Map<String, Object>> dashboard(@RequestParam(required = false) Long courseId) {
        AuthContext.requireRole("TEACHER", "ADMIN");
        return Result.ok(proctorService.dashboard(courseId));
    }
}
