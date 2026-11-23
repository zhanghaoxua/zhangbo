package com.example.homework.mapper;

import com.example.homework.entity.Assignment;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface AssignmentMapper {
    List<Assignment> selectList(@Param("keyword") String keyword, @Param("courseId") Long courseId,
                                @Param("status") Integer status, @Param("teacherId") Long teacherId,
                                @Param("studentId") Long studentId,
                                @Param("offset") Integer offset, @Param("pageSize") Integer pageSize);
    Long countList(@Param("keyword") String keyword, @Param("courseId") Long courseId,
                   @Param("status") Integer status, @Param("teacherId") Long teacherId,
                   @Param("studentId") Long studentId);
    Assignment selectById(Long id);
    List<Assignment> selectByCourseId(Long courseId);
    int insert(Assignment assignment);
    int update(Assignment assignment);
    int updateStatus(@Param("id") Long id, @Param("status") Integer status);
    int deleteById(Long id);
}
