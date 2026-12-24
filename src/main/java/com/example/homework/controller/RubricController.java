package com.example.homework.controller;

import com.example.homework.entity.Result;
import com.example.homework.entity.RubricItem;
import com.example.homework.service.RubricService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** 评分细则 REST 接口 */
@RestController
@RequestMapping("/api/rubric")
public class RubricController {
    private final RubricService rubricService;

    public RubricController(RubricService rubricService) {
        this.rubricService = rubricService;
    }

    @GetMapping("/items")
    public Result<List<RubricItem>> items(@RequestParam Long assignmentId) {
        return Result.ok(rubricService.listItems(assignmentId));
    }

    @PutMapping("/items")
    public Result<List<RubricItem>> saveItems(@RequestBody Map<String, Object> body) {
        Long assignmentId = body.get("assignmentId") == null ? null
                : Long.valueOf(String.valueOf(body.get("assignmentId")));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> items = (List<Map<String, Object>>) body.get("items");
        return Result.ok(rubricService.saveItems(assignmentId, items));
    }

    @GetMapping("/scores")
    public Result<List<Map<String, Object>>> scores(@RequestParam Long submissionId) {
        return Result.ok(rubricService.listScores(submissionId));
    }
}
