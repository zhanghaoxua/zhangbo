package com.example.homework.mapper;

import com.example.homework.entity.Submission;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

public interface SubmissionMapper {
    List<Submission> selectList(@Param("assignmentId") Long assignmentId, @Param("studentId") Long studentId,
                                @Param("courseId") Long courseId, @Param("status") String status,
                                @Param("keyword") String keyword, @Param("teacherId") Long teacherId,
                                @Param("offset") Integer offset, @Param("pageSize") Integer pageSize);
    Long countList(@Param("assignmentId") Long assignmentId, @Param("studentId") Long studentId,
                   @Param("courseId") Long courseId, @Param("status") String status,
                   @Param("keyword") String keyword, @Param("teacherId") Long teacherId);
    Submission selectById(Long id);
    Submission selectByAssignmentAndStudent(@Param("assignmentId") Long assignmentId, @Param("studentId") Long studentId);
    List<Submission> selectByAssignmentId(Long assignmentId);
    List<Submission> selectAllForSimilarity(@Param("assignmentId") Long assignmentId, @Param("excludeId") Long excludeId);
    int insert(Submission submission);
    int updateResubmit(Submission submission);
    int updateGrade(Submission submission);
    int deleteById(Long id);
    /** 成绩分析：按学生汇总得分 */
    List<Map<String, Object>> selectGradeSummary(@Param("courseId") Long courseId, @Param("teacherId") Long teacherId);

    /** 互评列表：已发布作业下的提交，带评论数 */
    List<Submission> selectReviewList(@Param("assignmentId") Long assignmentId, @Param("keyword") String keyword,
                                      @Param("offset") Integer offset, @Param("pageSize") Integer pageSize);
    Long countReviewList(@Param("assignmentId") Long assignmentId, @Param("keyword") String keyword);
}
