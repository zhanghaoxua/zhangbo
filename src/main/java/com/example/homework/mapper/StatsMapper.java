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
}
