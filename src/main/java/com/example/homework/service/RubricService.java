package com.example.homework.service;

import com.example.homework.entity.RubricItem;
import com.example.homework.entity.User;
import com.example.homework.mapper.RubricMapper;
import com.example.homework.util.AuthContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 评分细则业务：教师配置评分项、批改时逐项打分、细则合计校验 */
@Service
public class RubricService {
    private final RubricMapper rubricMapper;
    private final AssignmentService assignmentService;
    private final LogService logService;

    public RubricService(RubricMapper rubricMapper, AssignmentService assignmentService, LogService logService) {
        this.rubricMapper = rubricMapper;
        this.assignmentService = assignmentService;
        this.logService = logService;
    }

    public List<RubricItem> listItems(Long assignmentId) {
        if (assignmentId == null) {
            throw new IllegalStateException("请指定作业");
        }
        return rubricMapper.selectItems(assignmentId);
    }

    public List<Map<String, Object>> listScores(Long submissionId) {
        return rubricMapper.selectScores(submissionId);
    }

    /** 教师/管理员保存评分细则；各分项满分之和必须等于作业满分 */
    @Transactional
    public List<RubricItem> saveItems(Long assignmentId, List<Map<String, Object>> items) {
        User user = AuthContext.requireRole("TEACHER", "ADMIN");
        if (assignmentId == null || items == null || items.isEmpty()) {
            throw new IllegalStateException("评分细则不能为空");
        }
        assignmentService.getById(assignmentId);
        BigDecimal max = assignmentService.getById(assignmentId).getMaxScore();
        BigDecimal sum = BigDecimal.ZERO;
        List<RubricItem> valid = new ArrayList<>();
        int i = 0;
        for (Map<String, Object> row : items) {
            String name = row.get("itemName") == null ? "" : String.valueOf(row.get("itemName")).trim();
            if (name.isEmpty()) {
                throw new IllegalStateException("第 " + (i + 1) + " 项名称不能为空");
            }
            BigDecimal score = new BigDecimal(String.valueOf(row.get("maxScore") == null ? 0 : row.get("maxScore")));
            if (score.compareTo(BigDecimal.ZERO) < 0) {
                throw new IllegalStateException("分值不能为负：" + name);
            }
            sum = sum.add(score);
            RubricItem item = new RubricItem();
            item.setItemName(name);
            item.setMaxScore(score);
            item.setSortNo(i++);
            valid.add(item);
        }
        if (sum.compareTo(max) != 0) {
            throw new IllegalStateException("评分项满分合计为 " + sum + "，必须等于作业满分 " + max);
        }
        // 先清理该作业下所有提交的细则打分，避免外键约束阻止删除旧评分项
        rubricMapper.deleteScoresByAssignment(assignmentId);
        rubricMapper.deleteItems(assignmentId);
        for (RubricItem item : valid) {
            item.setAssignmentId(assignmentId);
            rubricMapper.insertItem(item);
        }
        logService.record("作业", "修改", "配置评分细则：" + assignmentService.getById(assignmentId).getTitle()
                + "（" + user.getRealName() + "，共 " + valid.size() + " 项）");
        return rubricMapper.selectItems(assignmentId);
    }

    /** 批改时保存逐项得分，返回合计分（不含迟交扣分） */
    @Transactional
    public BigDecimal saveScores(Long submissionId, List<Map<String, Object>> scores) {
        if (scores == null || scores.isEmpty()) {
            return null;
        }
        List<Map<String, Object>> items = rubricMapper.selectScores(submissionId);
        if (items == null || items.isEmpty()) {
            throw new IllegalStateException("该作业未配置评分细则");
        }
        BigDecimal total = BigDecimal.ZERO;
        int matched = 0;
        for (Map<String, Object> row : scores) {
            Long itemId = row.get("itemId") == null ? null : Long.valueOf(String.valueOf(row.get("itemId")));
            BigDecimal value = new BigDecimal(String.valueOf(row.get("score") == null ? 0 : row.get("score")));
            Map<String, Object> def = null;
            for (Map<String, Object> it : items) {
                if (String.valueOf(it.get("itemId")).equals(String.valueOf(itemId))) { def = it; break; }
            }
            if (def == null) {
                throw new IllegalStateException("评分项 ID 无效：" + itemId);
            }
            BigDecimal cap = new BigDecimal(String.valueOf(def.get("maxScore")));
            if (value.compareTo(BigDecimal.ZERO) < 0 || value.compareTo(cap) > 0) {
                throw new IllegalStateException("评分项「" + def.get("itemName") + "」得分需在 0 ~ " + cap + " 之间");
            }
            rubricMapper.insertScore(submissionId, itemId, value);
            total = total.add(value);
            matched++;
        }
        if (matched != items.size()) {
            throw new IllegalStateException("请对所有 " + items.size() + " 个评分项打分");
        }
        return total;
    }
}
