package com.example.homework.entity;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** 作业提交与批改实体，对应 hw_submission 表 */
public class Submission {
    private Long id;
    private Long assignmentId;
    private Long studentId;
    private String assignmentTitle;
    private String courseName;
    private String studentName;
    private String studentNo;
    private String className;
    private String content;
    private String fileName;
    private String filePath;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime submitTime;
    /** SUBMITTED 待批改 / GRADED 已批改 / RETURNED 待重交 */
    private String status;
    private BigDecimal score;
    private String feedback;
    private Long gradedBy;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime gradedTime;
    private Integer resubmitCount;
    /** 是否迟交：1是 0否 */
    private Integer isLate;
    /** 互评评论数（列表查询时带出，非表字段） */
    private Integer commentCount;
    /** 评分细则：逐项得分明细（非表字段） */
    private List<Map<String, Object>> rubricScores;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getAssignmentId() { return assignmentId; }
    public void setAssignmentId(Long assignmentId) { this.assignmentId = assignmentId; }
    public Long getStudentId() { return studentId; }
    public void setStudentId(Long studentId) { this.studentId = studentId; }
    public String getAssignmentTitle() { return assignmentTitle; }
    public void setAssignmentTitle(String assignmentTitle) { this.assignmentTitle = assignmentTitle; }
    public String getCourseName() { return courseName; }
    public void setCourseName(String courseName) { this.courseName = courseName; }
    public String getStudentName() { return studentName; }
    public void setStudentName(String studentName) { this.studentName = studentName; }
    public String getStudentNo() { return studentNo; }
    public void setStudentNo(String studentNo) { this.studentNo = studentNo; }
    public String getClassName() { return className; }
    public void setClassName(String className) { this.className = className; }
    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }
    public String getFileName() { return fileName; }
    public void setFileName(String fileName) { this.fileName = fileName; }
    public String getFilePath() { return filePath; }
    public void setFilePath(String filePath) { this.filePath = filePath; }
    public LocalDateTime getSubmitTime() { return submitTime; }
    public void setSubmitTime(LocalDateTime submitTime) { this.submitTime = submitTime; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public BigDecimal getScore() { return score; }
    public void setScore(BigDecimal score) { this.score = score; }
    public String getFeedback() { return feedback; }
    public void setFeedback(String feedback) { this.feedback = feedback; }
    public Long getGradedBy() { return gradedBy; }
    public void setGradedBy(Long gradedBy) { this.gradedBy = gradedBy; }
    public LocalDateTime getGradedTime() { return gradedTime; }
    public void setGradedTime(LocalDateTime gradedTime) { this.gradedTime = gradedTime; }
    public Integer getResubmitCount() { return resubmitCount; }
    public void setResubmitCount(Integer resubmitCount) { this.resubmitCount = resubmitCount; }
    public Integer getIsLate() { return isLate; }
    public void setIsLate(Integer isLate) { this.isLate = isLate; }
    public Integer getCommentCount() { return commentCount; }
    public void setCommentCount(Integer commentCount) { this.commentCount = commentCount; }
    public List<Map<String, Object>> getRubricScores() { return rubricScores; }
    public void setRubricScores(List<Map<String, Object>> rubricScores) { this.rubricScores = rubricScores; }
}
