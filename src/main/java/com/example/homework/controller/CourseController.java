package com.example.homework.controller;

import com.example.homework.entity.Course;
import com.example.homework.entity.PageResult;
import com.example.homework.entity.Result;
import com.example.homework.service.CourseService;
import com.example.homework.util.AuthContext;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** 课程管理 REST 接口 */
@RestController
@RequestMapping("/api/courses")
public class CourseController {
    private final CourseService courseService;

    public CourseController(CourseService courseService) {
        this.courseService = courseService;
    }

    @GetMapping
    public Result<PageResult<Course>> page(@RequestParam(defaultValue = "1") int pageNum,
                                           @RequestParam(defaultValue = "10") int pageSize,
                                           @RequestParam(required = false) String keyword,
                                           @RequestParam(required = false) String semester) {
        return Result.ok(courseService.page(keyword, semester, pageNum, pageSize));
    }

    @GetMapping("/options")
    public Result<List<Course>> options() {
        return Result.ok(courseService.options());
    }

    @GetMapping("/{id}")
    public Result<Course> get(@PathVariable Long id) {
        return Result.ok(courseService.getById(id));
    }

    @PostMapping
    public Result<Course> create(@RequestBody Course course) {
        AuthContext.requireRole("ADMIN", "TEACHER");
        return Result.ok(courseService.create(course));
    }

    @PutMapping("/{id}")
    public Result<Void> update(@PathVariable Long id, @RequestBody Course course) {
        AuthContext.requireRole("ADMIN", "TEACHER");
        course.setId(id);
        courseService.update(course);
        return Result.ok();
    }

    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        AuthContext.requireRole("ADMIN", "TEACHER");
        courseService.delete(id);
        return Result.ok();
    }

    @PutMapping("/{id}/status")
    public Result<Void> status(@PathVariable Long id, @RequestBody Map<String, Integer> body) {
        AuthContext.requireRole("ADMIN", "TEACHER");
        courseService.updateStatus(id, body.get("status"));
        return Result.ok();
    }
}
