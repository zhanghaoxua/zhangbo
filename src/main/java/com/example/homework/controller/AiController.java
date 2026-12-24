package com.example.homework.controller;

import com.example.homework.entity.Result;
import com.example.homework.service.AiService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** AI 助教 REST 接口：批改评语草稿、学情画像、班级共性分析 */
@RestController
@RequestMapping("/api/ai")
public class AiController {
    private final AiService aiService;

    public AiController(AiService aiService) {
        this.aiService = aiService;
    }

    /** 教师批改页：根据评分细则与提交内容生成评语草稿 */
    @PostMapping("/feedback/{submissionId}")
    public Result<Map<String, Object>> feedback(@PathVariable Long submissionId,
                                                @RequestBody(required = false) Map<String, Object> body) {
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> scores = body == null || body.get("rubricScores") == null
                ? null : (List<Map<String, Object>>) body.get("rubricScores");
        return Result.ok(aiService.generateFeedback(submissionId, scores));
    }

    /** 学生学情报告：教师可传 studentId 查看本人课程下学生 */
    @GetMapping("/report")
    public Result<Map<String, Object>> report(@RequestParam(required = false) Long studentId) {
        return Result.ok(aiService.studentReport(studentId));
    }

    /** 教师/管理员：班级共性薄弱维度 */
    @GetMapping("/class-insights")
    public Result<Map<String, Object>> classInsights(@RequestParam(required = false) Long courseId) {
        return Result.ok(aiService.classInsights(courseId));
    }
}
