package com.example.homework.mapper;

import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

/** 统计图表数据查询 */
public interface StatsMapper {
    Map<String, Object> overview(@Param("userId") Long userId, @Param("role") String role);
    List<Map<String, Object>> scoreDistribution(@Param("courseId") Long courseId, @Param("teacherId") Long teacherId,
                                                 @Param("studentId") Long studentId);
    List<Map<String, Object>> completionByCourse(@Param("teacherId") Long teacherId);
    List<Map<String, Object>> submissionTrend(@Param("courseId") Long courseId, @Param("teacherId") Long teacherId);

    /** 待办：教师待批改列表 */
    List<Map<String, Object>> todoPendingGrading(@Param("userId") Long userId, @Param("role") String role);
    /** 待办：学生未提交的已发布作业 */
    List<Map<String, Object>> todoUnsubmitted(@Param("userId") Long userId);
    /** 待办：学生被退回待重交的作业 */
    List<Map<String, Object>> todoReturned(@Param("userId") Long userId);
    /** 待办：临近截止（7天内）且未截止的作业 */
    List<Map<String, Object>> todoDeadlines(@Param("userId") Long userId, @Param("role") String role);
}
