package com.example.homework.mapper;

import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

/** 可执行 Agent：动作审计表访问 + 作业归属查询（供参数解析与预演） */
public interface AgentActionMapper {

    /** 当前用户可操作的作业集合（教师仅自己创建的，管理员全部） */
    List<Map<String, Object>> assignmentsForAction(@Param("teacherId") Long teacherId);

    /** 新建一条待确认动作，id 回写到传入 Map */
    void insertAction(Map<String, Object> action);

    /** 按 id 读取动作 */
    Map<String, Object> selectAction(@Param("id") Long id);

    /** 状态机式变更：仅当处于 fromStatus 时才生效，返回影响行数（0 表示已被消费，防重放） */
    int updateAction(@Param("id") Long id, @Param("fromStatus") String fromStatus,
                     @Param("status") String status, @Param("resultDetail") String resultDetail);

    /** 最近的审计记录 */
    List<Map<String, Object>> recentActions(@Param("userId") Long userId, @Param("limit") Integer limit);
}
