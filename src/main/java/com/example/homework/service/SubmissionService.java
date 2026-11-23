package com.example.homework.service;

import com.example.homework.entity.*;
import com.example.homework.mapper.SubmissionMapper;
import com.example.homework.util.AuthContext;
import com.example.homework.util.FileStorageUtil;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;

/** 作业提交、批改、查重与成绩业务服务 */
@Service
public class SubmissionService {
    private final SubmissionMapper submissionMapper;
    private final AssignmentService assignmentService;
    private final FileStorageUtil fileStorage;
    private final LogService logService;

    @Value("${app.similarity-threshold:0.6}")
    private double similarityThreshold;

    public SubmissionService(SubmissionMapper submissionMapper, AssignmentService assignmentService,
                             FileStorageUtil fileStorage, LogService logService) {
        this.submissionMapper = submissionMapper;
        this.assignmentService = assignmentService;
        this.fileStorage = fileStorage;
        this.logService = logService;
    }

    public PageResult<Submission> page(Long assignmentId, Long studentId, Long courseId, String status,
                                       String keyword, int pageNum, int pageSize) {
        User user = AuthContext.currentUser();
        Long teacherId = "TEACHER".equals(user.getRole()) ? user.getId() : null;
        Long ownStudent = "STUDENT".equals(user.getRole()) ? user.getId() : null;
        List<Submission> list = submissionMapper.selectList(assignmentId, mergeStudent(studentId, ownStudent),
                courseId, status, keyword, teacherId, (pageNum - 1) * pageSize, pageSize);
        Long total = submissionMapper.countList(assignmentId, mergeStudent(studentId, ownStudent),
                courseId, status, keyword, teacherId);
        return new PageResult<>(list, total, pageNum, pageSize);
    }

    public Submission getById(Long id) {
        Submission submission = submissionMapper.selectById(id);
        if (submission == null) {
            throw new IllegalStateException("提交记录不存在");
        }
        User user = AuthContext.currentUser();
        if ("STUDENT".equals(user.getRole()) && !user.getId().equals(submission.getStudentId())) {
            throw new IllegalStateException("只能查看自己的提交记录");
        }
        if ("TEACHER".equals(user.getRole())) {
            assignmentService.getById(submission.getAssignmentId());
        }
        return submission;
    }

    /** 学生提交作业；同一作业仅保留一条记录，教师退回后可重交 */
    @Transactional
    public Submission submit(Long assignmentId, String content, MultipartFile file) {
        User user = AuthContext.requireRole("STUDENT");
        Assignment assignment = assignmentService.getById(assignmentId);
        if (assignment.getStatus() == null || assignment.getStatus() != 1) {
            throw new IllegalStateException("该作业尚未发布");
        }
        LocalDateTime now = LocalDateTime.now();
        if (assignment.getDeadline().isBefore(now)
                && (assignment.getAllowLate() == null || assignment.getAllowLate() != 1)) {
            throw new IllegalStateException("作业已截止且不允许迟交");
        }
        if ((content == null || content.trim().isEmpty()) && (file == null || file.isEmpty())) {
            throw new IllegalStateException("请填写作业内容或上传附件");
        }
        Submission existing = submissionMapper.selectByAssignmentAndStudent(assignmentId, user.getId());
        String path = fileStorage.save(file);
        if (existing != null) {
            if (!"RETURNED".equals(existing.getStatus())) {
                fileStorage.deleteIfExists(path);
                throw new IllegalStateException("已提交过该作业；如需重交请等待教师退回");
            }
            fileStorage.deleteIfExists(existing.getFilePath());
            existing.setContent(content);
            existing.setFileName(file == null || file.isEmpty() ? null : file.getOriginalFilename());
            existing.setFilePath(path);
            submissionMapper.updateResubmit(existing);
            logService.record("提交", "重交", "重交作业：" + assignment.getTitle());
            return submissionMapper.selectById(existing.getId());
        }
        Submission submission = new Submission();
        submission.setAssignmentId(assignmentId);
        submission.setStudentId(user.getId());
        submission.setContent(content == null ? "" : content.trim());
        submission.setFileName(file == null || file.isEmpty() ? null : file.getOriginalFilename());
        submission.setFilePath(path);
        submissionMapper.insert(submission);
        logService.record("提交", "提交", "提交作业：" + assignment.getTitle());
        return submissionMapper.selectById(submission.getId());
    }

    /** 教师批改：GRADED=通过并给分，RETURNED=退回重交 */
    @Transactional
    public void grade(Long id, BigDecimal score, String feedback, String status) {
        User user = AuthContext.requireRole("TEACHER", "ADMIN");
        Submission submission = getById(id);
        Assignment assignment = assignmentService.getById(submission.getAssignmentId());
        if (!"GRADED".equals(status) && !"RETURNED".equals(status)) {
            throw new IllegalStateException("批改状态不合法");
        }
        if (feedback == null || feedback.trim().isEmpty()) {
            throw new IllegalStateException("请填写教师评语");
        }
        BigDecimal value = score;
        if ("GRADED".equals(status)) {
            if (value == null || value.compareTo(BigDecimal.ZERO) < 0
                    || value.compareTo(assignment.getMaxScore()) > 0) {
                throw new IllegalStateException("分数需在 0 到 " + assignment.getMaxScore() + " 之间");
            }
        } else {
            value = null;
        }
        Submission update = new Submission();
        update.setId(id);
        update.setScore(value);
        update.setFeedback(feedback.trim());
        update.setStatus(status);
        update.setGradedBy(user.getId());
        submissionMapper.updateGrade(update);
        logService.record("提交", "批改", ("GRADED".equals(status) ? "批改 scored " + value : "退回重交")
                + "：" + assignment.getTitle() + "（学生 " + submission.getStudentName() + "）");
    }

    @Transactional
    public void delete(Long id) {
        Submission submission = getById(id);
        User user = AuthContext.currentUser();
        if (!"ADMIN".equals(user.getRole())
                && !(user.getId().equals(submission.getStudentId()) && "SUBMITTED".equals(submission.getStatus()))) {
            throw new IllegalStateException("当前状态不允许删除该提交");
        }
        submissionMapper.deleteById(id);
        fileStorage.deleteIfExists(submission.getFilePath());
        logService.record("提交", "删除", "删除提交记录 #" + id);
    }

    /** 特色功能：基于中文二元组 Jaccard 相似度的作业内容查重提示 */
    public List<Map<String, Object>> similarity(Long assignmentId, String content) {
        if (content == null || content.trim().length() < 10) {
            return new ArrayList<>();
        }
        Set<String> tokens = tokenize(content);
        List<Map<String, Object>> result = new ArrayList<>();
        for (Submission other : submissionMapper.selectAllForSimilarity(assignmentId, -1L)) {
            if (other.getContent() == null) {
                continue;
            }
            Set<String> otherTokens = tokenize(other.getContent());
            double score = jaccard(tokens, otherTokens);
            if (score >= similarityThreshold) {
                Map<String, Object> item = new HashMap<>();
                item.put("submissionId", other.getId());
                item.put("studentName", other.getStudentName());
                item.put("similarity", Math.round(score * 100));
                result.add(item);
            }
        }
        result.sort((a, b) -> (int) b.get("similarity") - (int) a.get("similarity"));
        return result.size() > 5 ? result.subList(0, 5) : result;
    }

    public List<Submission> exportRows(Long assignmentId, Long studentId, Long courseId, String status, String keyword) {
        User user = AuthContext.currentUser();
        Long teacherId = "TEACHER".equals(user.getRole()) ? user.getId() : null;
        Long ownStudent = "STUDENT".equals(user.getRole()) ? user.getId() : null;
        return submissionMapper.selectList(assignmentId, mergeStudent(studentId, ownStudent), courseId,
                status, keyword, teacherId, 0, 100000);
    }

    private Long mergeStudent(Long requested, Long forced) {
        return forced != null ? forced : requested;
    }

    private Set<String> tokenize(String text) {
        String normalized = text.replaceAll("[\\s\\p{Punct}，。！？；：、（）【】“”‘’]", "").toLowerCase();
        Set<String> set = new HashSet<>();
        for (int i = 0; i + 1 < normalized.length(); i++) {
            set.add(normalized.substring(i, i + 2));
        }
        if (set.isEmpty() && normalized.length() == 1) {
            set.add(normalized);
        }
        return set;
    }

    private double jaccard(Set<String> a, Set<String> b) {
        if (a.isEmpty() || b.isEmpty()) {
            return 0;
        }
        Set<String> intersection = new HashSet<>(a);
        intersection.retainAll(b);
        Set<String> union = new HashSet<>(a);
        union.addAll(b);
        return intersection.size() * 1.0 / union.size();
    }
}
