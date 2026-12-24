package com.example.homework.mapper;

import com.example.homework.entity.RubricItem;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

/** 评分细则 Mapper */
public interface RubricMapper {
    List<RubricItem> selectItems(@Param("assignmentId") Long assignmentId);
    int deleteItems(@Param("assignmentId") Long assignmentId);
    /** 删除该作业所有提交下的细则打分（重配细则前清理，避免外键冲突） */
    int deleteScoresByAssignment(@Param("assignmentId") Long assignmentId);
    int insertItem(RubricItem item);
    int deleteScores(@Param("submissionId") Long submissionId);
    int insertScore(@Param("submissionId") Long submissionId, @Param("itemId") Long itemId,
                    @Param("score") java.math.BigDecimal score);
    /** 逐项得分明细（含评分项名称、满分） */
    List<Map<String, Object>> selectScores(@Param("submissionId") Long submissionId);
    /** 某作业评分项满分合计 */
    java.math.BigDecimal sumItemMax(@Param("assignmentId") Long assignmentId);
}
