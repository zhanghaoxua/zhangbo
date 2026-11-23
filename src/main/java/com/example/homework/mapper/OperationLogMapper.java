package com.example.homework.mapper;

import com.example.homework.entity.OperationLog;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface OperationLogMapper {
    int insert(OperationLog log);
    List<OperationLog> selectList(@Param("keyword") String keyword, @Param("startTime") String startTime,
                                  @Param("endTime") String endTime, @Param("offset") Integer offset,
                                  @Param("pageSize") Integer pageSize);
    Long countList(@Param("keyword") String keyword, @Param("startTime") String startTime,
                   @Param("endTime") String endTime);
}
