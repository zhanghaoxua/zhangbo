package com.example.homework.mapper;

import com.example.homework.entity.Comment;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/** 作业评论互评 Mapper */
public interface CommentMapper {
    List<Comment> selectBySubmissionId(Long submissionId);
    Comment selectById(Long id);
    int insert(Comment comment);
    int deleteById(Long id);
    int countBySubmissionId(Long submissionId);
}
