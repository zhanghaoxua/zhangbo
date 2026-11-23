package com.example.homework.mapper;

import com.example.homework.entity.Course;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface CourseMapper {
    List<Course> selectList(@Param("keyword") String keyword, @Param("semester") String semester,
                            @Param("teacherId") Long teacherId,
                            @Param("offset") Integer offset, @Param("pageSize") Integer pageSize);
    Long countList(@Param("keyword") String keyword, @Param("semester") String semester,
                   @Param("teacherId") Long teacherId);
    Course selectById(Long id);
    List<Course> selectAll();
    int insert(Course course);
    int update(Course course);
    int updateStatus(@Param("id") Long id, @Param("status") Integer status);
    int deleteById(Long id);
}
