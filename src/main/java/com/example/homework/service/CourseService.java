package com.example.homework.service;

import com.example.homework.entity.Course;
import com.example.homework.entity.PageResult;
import com.example.homework.entity.User;
import com.example.homework.mapper.CourseMapper;
import com.example.homework.util.AuthContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** 课程业务服务 */
@Service
public class CourseService {
    private final CourseMapper courseMapper;
    private final LogService logService;

    public CourseService(CourseMapper courseMapper, LogService logService) {
        this.courseMapper = courseMapper;
        this.logService = logService;
    }

    public PageResult<Course> page(String keyword, String semester, int pageNum, int pageSize) {
        Long teacherId = scopeTeacherId();
        return new PageResult<>(courseMapper.selectList(keyword, semester, teacherId,
                        (pageNum - 1) * pageSize, pageSize),
                courseMapper.countList(keyword, semester, teacherId), pageNum, pageSize);
    }

    public List<Course> options() {
        Long teacherId = scopeTeacherId();
        if (teacherId != null) {
            return courseMapper.selectList(null, null, teacherId, 0, 1000);
        }
        return courseMapper.selectAll();
    }

    public Course getById(Long id) {
        Course course = courseMapper.selectById(id);
        if (course == null) {
            throw new IllegalStateException("课程不存在");
        }
        checkOwner(course);
        return course;
    }

    @Transactional
    public Course create(Course course) {
        validate(course);
        User user = AuthContext.currentUser();
        if ("TEACHER".equals(user.getRole())) {
            course.setTeacherId(user.getId());
        }
        if (course.getTeacherId() == null) {
            throw new IllegalStateException("请选择任课教师");
        }
        courseMapper.insert(course);
        logService.record("课程", "新增", "新增课程：" + course.getCourseName());
        return course;
    }

    @Transactional
    public void update(Course course) {
        Course existing = getById(course.getId());
        validate(course);
        User user = AuthContext.currentUser();
        if ("TEACHER".equals(user.getRole())) {
            course.setTeacherId(user.getId());
        } else if (course.getTeacherId() == null) {
            course.setTeacherId(existing.getTeacherId());
        }
        courseMapper.update(course);
        logService.record("课程", "修改", "修改课程：" + course.getCourseName());
    }

    @Transactional
    public void updateStatus(Long id, Integer status) {
        Course course = getById(id);
        courseMapper.updateStatus(id, status);
        logService.record("课程", "修改", (status == 1 ? "开启" : "停用") + "课程：" + course.getCourseName());
    }

    @Transactional
    public void delete(Long id) {
        Course course = getById(id);
        courseMapper.deleteById(id);
        logService.record("课程", "删除", "删除课程：" + course.getCourseName());
    }

    private void validate(Course course) {
        if (course.getCourseName() == null || course.getCourseName().trim().isEmpty()) {
            throw new IllegalStateException("课程名称不能为空");
        }
        if (course.getCourseCode() == null || course.getCourseCode().trim().isEmpty()) {
            throw new IllegalStateException("课程编号不能为空");
        }
        if (course.getSemester() == null || course.getSemester().trim().isEmpty()) {
            throw new IllegalStateException("学期不能为空");
        }
    }

    /** 教师只能看到/操作自己的课程；管理员可见全部；学生不做限制 */
    private Long scopeTeacherId() {
        User user = AuthContext.currentUser();
        return "TEACHER".equals(user.getRole()) ? user.getId() : null;
    }

    private void checkOwner(Course course) {
        User user = AuthContext.currentUser();
        if ("TEACHER".equals(user.getRole()) && !user.getId().equals(course.getTeacherId())) {
            throw new IllegalStateException("无权访问其他教师的课程");
        }
    }
}
