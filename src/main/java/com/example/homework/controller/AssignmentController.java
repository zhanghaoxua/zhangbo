package com.example.homework.controller;

import com.example.homework.entity.Assignment;
import com.example.homework.entity.PageResult;
import com.example.homework.entity.Result;
import com.example.homework.service.AssignmentService;
import com.example.homework.util.AuthContext;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** 作业管理 REST 接口 */
@RestController
@RequestMapping("/api/assignments")
public class AssignmentController {
    private final AssignmentService assignmentService;

    public AssignmentController(AssignmentService assignmentService) {
        this.assignmentService = assignmentService;
    }

    @GetMapping
    public Result<PageResult<Assignment>> page(@RequestParam(defaultValue = "1") int pageNum,
                                               @RequestParam(defaultValue = "10") int pageSize,
                                               @RequestParam(required = false) String keyword,
                                               @RequestParam(required = false) Long courseId,
                                               @RequestParam(required = false) Integer status) {
        return Result.ok(assignmentService.page(keyword, courseId, status, pageNum, pageSize));
    }

    @GetMapping("/{id}")
    public Result<Assignment> get(@PathVariable Long id) {
        return Result.ok(assignmentService.getById(id));
    }

    @GetMapping("/course/{courseId}")
    public Result<List<Assignment>> byCourse(@PathVariable Long courseId) {
        return Result.ok(assignmentService.byCourse(courseId));
    }

    @PostMapping
    public Result<Assignment> create(@RequestBody Assignment assignment) {
        AuthContext.requireRole("ADMIN", "TEACHER");
        return Result.ok(assignmentService.create(assignment));
    }

    @PutMapping("/{id}")
    public Result<Void> update(@PathVariable Long id, @RequestBody Assignment assignment) {
        AuthContext.requireRole("ADMIN", "TEACHER");
        assignment.setId(id);
        assignmentService.update(assignment);
        return Result.ok();
    }

    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        AuthContext.requireRole("ADMIN", "TEACHER");
        assignmentService.delete(id);
        return Result.ok();
    }

    @PutMapping("/{id}/status")
    public Result<Void> status(@PathVariable Long id, @RequestBody Map<String, Integer> body) {
        AuthContext.requireRole("ADMIN", "TEACHER");
        assignmentService.updateStatus(id, body.get("status"));
        return Result.ok();
    }
}
