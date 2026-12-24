package com.example.homework.service;

import com.example.homework.entity.User;
import com.example.homework.mapper.StatsMapper;
import com.example.homework.mapper.SubmissionMapper;
import com.example.homework.util.AuthContext;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 统计图表与成绩分析服务 */
@Service
public class StatsService {
    private final StatsMapper statsMapper;
    private final SubmissionMapper submissionMapper;

    public StatsService(StatsMapper statsMapper, SubmissionMapper submissionMapper) {
        this.statsMapper = statsMapper;
        this.submissionMapper = submissionMapper;
    }

    public Map<String, Object> overview() {
        User user = AuthContext.currentUser();
        return statsMapper.overview(user.getId(), user.getRole());
    }

    /** 待办工作台：按角色返回个性化待办事项 */
    public Map<String, Object> todo() {
        User user = AuthContext.currentUser();
        String role = user.getRole();
        Long userId = user.getId();
        Map<String, Object> data = new HashMap<>();
        data.put("role", role);
        data.put("pendingGrading", statsMapper.todoPendingGrading(userId, role));
        data.put("unsubmitted", statsMapper.todoUnsubmitted(userId));
        data.put("returned", statsMapper.todoReturned(userId));
        data.put("deadlines", statsMapper.todoDeadlines(userId, role));
        return data;
    }

    public Map<String, Object> charts(Long courseId) {
        User user = AuthContext.currentUser();
        Long teacherId = "TEACHER".equals(user.getRole()) ? user.getId() : null;
        Long studentId = "STUDENT".equals(user.getRole()) ? user.getId() : null;
        Map<String, Object> data = new HashMap<>();
        data.put("scoreDistribution", statsMapper.scoreDistribution(courseId, teacherId, studentId));
        data.put("submissionTrend", statsMapper.submissionTrend(courseId, teacherId));
        List<Map<String, Object>> completion = statsMapper.completionByCourse(teacherId);
        for (Map<String, Object> row : completion) {
            int total = ((Number) row.get("total")).intValue();
            int submitted = ((Number) row.get("submitted")).intValue();
            row.put("rate", total == 0 ? 0 : Math.round(submitted * 100.0 / total));
        }
        data.put("completionByCourse", completion);
        data.put("gradeSummary", submissionMapper.selectGradeSummary(courseId, teacherId));
        return data;
    }
}
