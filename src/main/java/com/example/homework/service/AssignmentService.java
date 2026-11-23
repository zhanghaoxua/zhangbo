package com.example.homework.service;

import com.example.homework.entity.Assignment;
import com.example.homework.entity.PageResult;
import com.example.homework.entity.User;
import com.example.homework.mapper.AssignmentMapper;
import com.example.homework.mapper.SubmissionMapper;
import com.example.homework.util.AuthContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** 作业业务服务 */
@Service
public class AssignmentService {
    private final AssignmentMapper assignmentMapper;
    private final CourseService courseService;
    private final SubmissionMapper submissionMapper;
    private final LogService logService;

    public AssignmentService(AssignmentMapper assignmentMapper, CourseService courseService,
                             SubmissionMapper submissionMapper, LogService logService) {
        this.assignmentMapper = assignmentMapper;
        this.courseService = courseService;
        this.submissionMapper = submissionMapper;
        this.logService = logService;
    }

    public PageResult<Assignment> page(String keyword, Long courseId, Integer status,
                                       int pageNum, int pageSize) {
        User user = AuthContext.currentUser();
        boolean student = "STUDENT".equals(user.getRole());
        Long teacherId = "TEACHER".equals(user.getRole()) ? user.getId() : null;
        List<Assignment> list = assignmentMapper.selectList(keyword, courseId, status, teacherId,
                student ? user.getId() : null, (pageNum - 1) * pageSize, pageSize);
        Long total = assignmentMapper.countList(keyword, courseId, status, teacherId,
                student ? user.getId() : null);
        if (student) {
            for (Assignment a : list) {
                a.setSubmitted(submissionMapper.selectByAssignmentAndStudent(a.getId(), user.getId()) != null);
            }
        }
        return new PageResult<>(list, total, pageNum, pageSize);
    }

    public Assignment getById(Long id) {
        Assignment assignment = assignmentMapper.selectById(id);
        if (assignment == null) {
            throw new IllegalStateException("作业不存在");
        }
        User user = AuthContext.currentUser();
        if ("TEACHER".equals(user.getRole())) {
            courseService.getById(assignment.getCourseId());
        }
        if ("STUDENT".equals(user.getRole()) && (assignment.getStatus() == null || assignment.getStatus() != 1)) {
            throw new IllegalStateException("该作业尚未发布");
        }
        return assignment;
    }

    public List<Assignment> byCourse(Long courseId) {
        return assignmentMapper.selectByCourseId(courseId);
    }

    @Transactional
    public Assignment create(Assignment assignment) {
        requireManager();
        validate(assignment);
        courseService.getById(assignment.getCourseId());
        assignment.setCreateBy(AuthContext.currentUser().getId());
        if (assignment.getStatus() == null) {
            assignment.setStatus(1);
        }
        assignmentMapper.insert(assignment);
        logService.record("作业", "新增", "发布作业：" + assignment.getTitle());
        return assignment;
    }

    @Transactional
    public void update(Assignment assignment) {
        requireManager();
        validate(assignment);
        Assignment existing = getById(assignment.getId());
        assignment.setCreateBy(existing.getCreateBy());
        assignmentMapper.update(assignment);
        logService.record("作业", "修改", "修改作业：" + assignment.getTitle());
    }

    @Transactional
    public void updateStatus(Long id, Integer status) {
        requireManager();
        Assignment assignment = getById(id);
        assignmentMapper.updateStatus(id, status);
        logService.record("作业", "修改", (status == 1 ? "发布" : "撤回") + "作业：" + assignment.getTitle());
    }

    @Transactional
    public void delete(Long id) {
        requireManager();
        Assignment assignment = getById(id);
        assignmentMapper.deleteById(id);
        logService.record("作业", "删除", "删除作业：" + assignment.getTitle());
    }

    private void requireManager() {
        User user = AuthContext.currentUser();
        if (!"ADMIN".equals(user.getRole()) && !"TEACHER".equals(user.getRole())) {
            throw new IllegalStateException("只有教师或管理员可以管理作业");
        }
    }

    private void validate(Assignment a) {
        if (a.getCourseId() == null) {
            throw new IllegalStateException("请选择所属课程");
        }
        if (a.getTitle() == null || a.getTitle().trim().isEmpty()) {
            throw new IllegalStateException("作业标题不能为空");
        }
        if (a.getDeadline() == null || a.getDeadline().isBefore(LocalDateTime.now().minusYears(1))) {
            throw new IllegalStateException("截止时间不合法");
        }
        if (a.getMaxScore() == null || a.getMaxScore().compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalStateException("满分必须大于 0");
        }
    }
}
