package com.example.homework.mapper;

import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

/** AI 助教：学情报告所需的聚合查询（只读，不改动现有业务表） */
public interface AiMapper {

    /** 某学生全部已批改提交，含课程、作业满分、得分、迟交、重交、正文长度 */
    List<Map<String, Object>> gradedByStudent(@Param("studentId") Long studentId);

    /** 某学生全部提交（含未批改），用于统计按时率与提交活跃度 */
    List<Map<String, Object>> allByStudent(@Param("studentId") Long studentId);

    /** 某提交所在作业的其他提交正文，用于本地原创度评估 */
    List<Map<String, Object>> peerContents(@Param("assignmentId") Long assignmentId,
                                           @Param("excludeId") Long excludeId);

    /** 班级共性分析：某教师/全部课程下已批改提交的分项得分率 */
    List<Map<String, Object>> rubricAverages(@Param("teacherId") Long teacherId,
                                             @Param("courseId") Long courseId);

    /** 校验学生是否在该教师课程下有提交，防止越权查看他人学情 */
    int countSharedSubmissions(@Param("teacherId") Long teacherId, @Param("studentId") Long studentId);
}
