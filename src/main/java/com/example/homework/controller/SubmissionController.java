package com.example.homework.controller;

import com.example.homework.entity.PageResult;
import com.example.homework.entity.Result;
import com.example.homework.entity.Submission;
import com.example.homework.service.SubmissionService;
import com.example.homework.util.CsvUtil;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import javax.servlet.http.HttpServletResponse;
import java.math.BigDecimal;
import java.net.URLEncoder;
import java.util.*;

/** 作业提交、批改、查重与导出 REST 接口 */
@RestController
@RequestMapping("/api/submissions")
public class SubmissionController {
    private final SubmissionService submissionService;
    private final com.example.homework.service.RubricService rubricService;

    public SubmissionController(SubmissionService submissionService,
                                com.example.homework.service.RubricService rubricService) {
        this.submissionService = submissionService;
        this.rubricService = rubricService;
    }

    @PostMapping(value = "/submit", consumes = "multipart/form-data")
    public Result<Submission> submit(@RequestParam Long assignmentId,
                                     @RequestParam(required = false) String content,
                                     @RequestPart(required = false) MultipartFile file) {
        return Result.ok(submissionService.submit(assignmentId, content, file));
    }

    @GetMapping
    public Result<PageResult<Submission>> page(@RequestParam(required = false) Long assignmentId,
                                               @RequestParam(required = false) Long studentId,
                                               @RequestParam(required = false) Long courseId,
                                               @RequestParam(required = false) String status,
                                               @RequestParam(required = false) String keyword,
                                               @RequestParam(defaultValue = "1") int pageNum,
                                               @RequestParam(defaultValue = "10") int pageSize) {
        return Result.ok(submissionService.page(assignmentId, studentId, courseId, status, keyword, pageNum, pageSize));
    }

    @GetMapping("/{id}")
    public Result<Submission> get(@PathVariable Long id) {
        Submission submission = submissionService.getById(id);
        submission.setRubricScores(rubricService.listScores(id));
        return Result.ok(submission);
    }

    @PutMapping("/{id}/grade")
    public Result<Void> grade(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        BigDecimal score = body.get("score") == null ? null : new BigDecimal(String.valueOf(body.get("score")));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rubricScores = (List<Map<String, Object>>) body.get("rubricScores");
        submissionService.grade(id, score, String.valueOf(body.get("feedback") == null ? "" : body.get("feedback")),
                String.valueOf(body.get("status")), rubricScores);
        return Result.ok();
    }

    /** 特色功能：全班作业查重报告（两两比对相似度矩阵） */
    @GetMapping("/plagiarism")
    public Result<Map<String, Object>> plagiarism(@RequestParam Long assignmentId) {
        return Result.ok(submissionService.plagiarismReport(assignmentId));
    }

    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        submissionService.delete(id);
        return Result.ok();
    }

    /** 特色功能：提交前内容相似度提示 */
    @PostMapping("/similarity")
    public Result<List<Map<String, Object>>> similarity(@RequestBody Map<String, Object> body) {
        Long assignmentId = body.get("assignmentId") == null ? null : Long.valueOf(String.valueOf(body.get("assignmentId")));
        return Result.ok(submissionService.similarity(assignmentId, String.valueOf(body.get("content") == null ? "" : body.get("content"))));
    }

    @GetMapping("/export.csv")
    public void exportCsv(@RequestParam(required = false) Long assignmentId,
                          @RequestParam(required = false) Long studentId,
                          @RequestParam(required = false) Long courseId,
                          @RequestParam(required = false) String status,
                          @RequestParam(required = false) String keyword,
                          HttpServletResponse response) throws Exception {
        response.setContentType("text/csv;charset=UTF-8");
        response.setHeader("Content-Disposition", "attachment; filename*=UTF-8''"
                + URLEncoder.encode("作业成绩.csv", "UTF-8"));
        List<List<Object>> rows = new ArrayList<>();
        for (Submission s : submissionService.exportRows(assignmentId, studentId, courseId, status, keyword)) {
            rows.add(Arrays.asList(s.getId(), s.getCourseName(), s.getAssignmentTitle(), s.getStudentName(),
                    s.getStudentNo(), s.getClassName(), s.getSubmitTime(), s.getStatus(),
                    s.getScore(), s.getFeedback(), s.getFileName()));
        }
        CsvUtil.write(response.getOutputStream(),
                Arrays.asList("ID", "课程", "作业", "学生", "学号", "班级", "提交时间", "状态", "分数", "评语", "附件"), rows);
    }
}
