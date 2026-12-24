package com.example.homework.controller;

import com.example.homework.entity.Comment;
import com.example.homework.entity.PageResult;
import com.example.homework.entity.Result;
import com.example.homework.entity.Submission;
import com.example.homework.service.CommentService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** 作业评论互评 REST 接口 */
@RestController
@RequestMapping("/api/comments")
public class CommentController {
    private final CommentService commentService;

    public CommentController(CommentService commentService) {
        this.commentService = commentService;
    }

    /** 互评列表：已发布作业下的所有提交，带评论数 */
    @GetMapping("/submissions")
    public Result<PageResult<Submission>> reviewSubmissions(
            @RequestParam(required = false) Long assignmentId,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "10") int pageSize) {
        return Result.ok(commentService.reviewPage(assignmentId, keyword, pageNum, pageSize));
    }

    /** 互评详情：查看某条提交内容 */
    @GetMapping("/detail/{id}")
    public Result<Submission> detail(@PathVariable Long id) {
        return Result.ok(commentService.reviewDetail(id));
    }

    /** 查看某条提交的评论 */
    @GetMapping
    public Result<List<Comment>> list(@RequestParam Long submissionId) {
        return Result.ok(commentService.listBySubmission(submissionId));
    }

    /** 发表评论 / 回复；parentId 为空表示顶层评论 */
    @PostMapping
    public Result<Comment> add(@RequestBody Map<String, Object> body) {
        Long submissionId = body.get("submissionId") == null ? null
                : Long.valueOf(String.valueOf(body.get("submissionId")));
        Long parentId = body.get("parentId") == null ? null
                : Long.valueOf(String.valueOf(body.get("parentId")));
        String content = body.get("content") == null ? "" : String.valueOf(body.get("content"));
        return Result.ok(commentService.add(submissionId, content, parentId));
    }

    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        commentService.delete(id);
        return Result.ok();
    }
}
