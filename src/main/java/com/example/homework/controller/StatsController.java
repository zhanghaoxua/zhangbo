package com.example.homework.controller;

import com.example.homework.entity.Result;
import com.example.homework.service.StatsService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** 工作台与图表统计接口 */
@RestController
@RequestMapping("/api/stats")
public class StatsController {
    private final StatsService statsService;

    public StatsController(StatsService statsService) {
        this.statsService = statsService;
    }

    @GetMapping("/overview")
    public Result<Map<String, Object>> overview() {
        return Result.ok(statsService.overview());
    }

    /** 待办工作台 */
    @GetMapping("/todo")
    public Result<Map<String, Object>> todo() {
        return Result.ok(statsService.todo());
    }

    @GetMapping("/charts")
    public Result<Map<String, Object>> charts(@RequestParam(required = false) Long courseId) {
        return Result.ok(statsService.charts(courseId));
    }
}
