package com.example.homework.mapper;

import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

/** 监考风控：提交行为事件只读查询 */
public interface ProctorMapper {

    /** 全部提交行为事件（含学生/作业信息），供 Java 端做规则分析 */
    List<Map<String, Object>> allEvents(@Param("courseId") Long courseId,
                                        @Param("teacherId") Long teacherId);

    /** 提交记录基础信息（含重交次数、时间），用于极速提交/高频重交判定 */
    List<Map<String, Object>> submissions(@Param("courseId") Long courseId,
                                          @Param("teacherId") Long teacherId);

    /** 写入一条提交行为事件（提交时埋点） */
    void insertEvent(@Param("submissionId") Long submissionId,
                     @Param("assignmentId") Long assignmentId,
                     @Param("studentId") Long studentId,
                     @Param("eventType") String eventType,
                     @Param("ip") String ip,
                     @Param("userAgent") String userAgent,
                     @Param("deviceId") String deviceId);
}
