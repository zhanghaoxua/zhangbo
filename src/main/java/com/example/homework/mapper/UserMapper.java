package com.example.homework.mapper;

import com.example.homework.entity.User;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface UserMapper {
    User selectByUsername(String username);
    User selectById(Long id);
    List<User> selectList(@Param("keyword") String keyword, @Param("role") String role,
                          @Param("offset") Integer offset, @Param("pageSize") Integer pageSize);
    Long countList(@Param("keyword") String keyword, @Param("role") String role);
    List<User> selectByRole(@Param("role") String role);
    int insert(User user);
    int update(User user);
    int updateProfile(User user);
    int updatePassword(@Param("id") Long id, @Param("password") String password);
    int updateStatus(@Param("id") Long id, @Param("status") Integer status);
    int updateLastLogin(@Param("id") Long id);
    int deleteById(Long id);
}
