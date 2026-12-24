package com.example.homework.service;

import com.example.homework.entity.Assignment;
import com.example.homework.entity.Comment;
import com.example.homework.entity.PageResult;
import com.example.homework.entity.Submission;
import com.example.homework.entity.User;
import com.example.homework.mapper.CommentMapper;
import com.example.homework.mapper.SubmissionMapper;
import com.example.homework.util.AuthContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** 作业评论互评服务：学生互评、教师点评，支持对评论回复 */
@Service
public class CommentService {
    private final CommentMapper commentMapper;
    private final SubmissionMapper submissionMapper;
    private final AssignmentService assignmentService;
    private final LogService logService;

    public CommentService(CommentMapper commentMapper, SubmissionMapper submissionMapper,
                          AssignmentService assignmentService, LogService logService) {
        this.commentMapper = commentMapper;
        this.submissionMapper = submissionMapper;
        this.assignmentService = assignmentService;
        this.logService = logService;
    }

    /** 互评列表：已发布作业下的提交，带评论数 */
    public PageResult<Submission> reviewPage(Long assignmentId, String keyword, int pageNum, int pageSize) {
        AuthContext.currentUser();
        List<Submission> list = submissionMapper.selectReviewList(assignmentId, keyword,
                (pageNum - 1) * pageSize, pageSize);
        Long total = submissionMapper.countReviewList(assignmentId, keyword);
        return new PageResult<>(list, total, pageNum, pageSize);
    }

    /** 互评详情：任意登录用户可查看已发布作业的提交内容 */
    public Submission reviewDetail(Long submissionId) {
        checkReviewable(submissionId);
        return submissionMapper.selectById(submissionId);
    }

    /** 查看某条提交的评论 */
    public List<Comment> listBySubmission(Long submissionId) {
        checkReviewable(submissionId);
        return commentMapper.selectBySubmissionId(submissionId);
    }

    /** 发表评论或回复 */
    @Transactional
    public Comment add(Long submissionId, String content, Long parentId) {
        User user = AuthContext.currentUser();
        checkReviewable(submissionId);
        if (content == null || content.trim().isEmpty()) {
            throw new IllegalStateException("评论内容不能为空");
        }
        if (content.trim().length() > 500) {
            throw new IllegalStateException("评论内容不能超过 500 字");
        }
        if (parentId != null) {
            Comment parent = commentMapper.selectById(parentId);
            if (parent == null || !parent.getSubmissionId().equals(submissionId)) {
                throw new IllegalStateException("被回复的评论不存在或不属于该提交");
            }
        }
        Comment comment = new Comment();
        comment.setSubmissionId(submissionId);
        comment.setUserId(user.getId());
        comment.setContent(content.trim());
        comment.setParentId(parentId);
        commentMapper.insert(comment);
        logService.record("互评", parentId == null ? "评论" : "回复",
                "对提交 #" + submissionId + (parentId == null ? " 发表评论" : " 回复评论 #" + parentId));
        return commentMapper.selectById(comment.getId());
    }

    /** 删除评论：仅评论人或管理员可删除 */
    @Transactional
    public void delete(Long id) {
        User user = AuthContext.currentUser();
        Comment comment = commentMapper.selectById(id);
        if (comment == null) {
            throw new IllegalStateException("评论不存在");
        }
        if (!"ADMIN".equals(user.getRole()) && !user.getId().equals(comment.getUserId())) {
            throw new IllegalStateException("只能删除自己的评论");
        }
        // 连同该评论下的所有回复一并删除，避免悬空引用
        java.util.List<Long> ids = new java.util.ArrayList<>();
        ids.add(id);
        collectReplyIds(comment.getSubmissionId(), id, ids);
        for (Long cid : ids) {
            commentMapper.deleteById(cid);
        }
        logService.record("互评", "删除", "删除评论 #" + id + "（含 " + (ids.size() - 1) + " 条回复）");
    }

    /** 递归收集所有回复的 ID */
    private void collectReplyIds(Long submissionId, Long parentId, java.util.List<Long> ids) {
        for (Comment c : commentMapper.selectBySubmissionId(submissionId)) {
            if (c.getParentId() != null && c.getParentId().equals(parentId)) {
                ids.add(c.getId());
                collectReplyIds(submissionId, c.getId(), ids);
            }
        }
    }

    /** 校验提交存在且所属作业已发布 */
    private void checkReviewable(Long submissionId) {
        if (submissionId == null) {
            throw new IllegalStateException("缺少提交编号");
        }
        Submission submission = submissionMapper.selectById(submissionId);
        if (submission == null) {
            throw new IllegalStateException("提交记录不存在");
        }
        Assignment assignment = assignmentService.getById(submission.getAssignmentId());
        if (assignment.getStatus() == null || assignment.getStatus() != 1) {
            throw new IllegalStateException("该作业尚未发布，暂不能互评");
        }
    }
}
