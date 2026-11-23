-- ============================================================
-- 高校学生课程作业提交批改系统 — 数据库初始化脚本
-- MySQL 8.0 / utf8mb4
-- 执行方式：mysql -uroot -p -P3307 < sql/init.sql
-- 说明：脚本可重复执行（先 DROP 再 CREATE），仅用于初始化演示数据
-- ============================================================

CREATE DATABASE IF NOT EXISTS course_homework DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE course_homework;

SET FOREIGN_KEY_CHECKS = 0;
DROP TABLE IF EXISTS hw_operation_log;
DROP TABLE IF EXISTS hw_submission;
DROP TABLE IF EXISTS hw_assignment;
DROP TABLE IF EXISTS hw_course;
DROP TABLE IF EXISTS hw_user;
SET FOREIGN_KEY_CHECKS = 1;

-- 用户表：管理员 / 教师 / 学生
CREATE TABLE hw_user (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    username VARCHAR(50) NOT NULL COMMENT '登录账号',
    password VARCHAR(64) NOT NULL COMMENT '密码（MD5(固定盐+明文)）',
    real_name VARCHAR(50) NOT NULL COMMENT '姓名',
    role VARCHAR(20) NOT NULL COMMENT '角色：ADMIN/TEACHER/STUDENT',
    student_no VARCHAR(30) DEFAULT NULL COMMENT '学号（学生）',
    class_name VARCHAR(50) DEFAULT NULL COMMENT '班级',
    email VARCHAR(100) DEFAULT NULL COMMENT '邮箱',
    phone VARCHAR(20) DEFAULT NULL COMMENT '手机号',
    status TINYINT NOT NULL DEFAULT 1 COMMENT '状态：1正常 0禁用',
    last_login_time DATETIME DEFAULT NULL COMMENT '最后登录时间',
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_username (username),
    KEY idx_user_role (role)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='系统用户表';

-- 课程表
CREATE TABLE hw_course (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    course_name VARCHAR(100) NOT NULL COMMENT '课程名称',
    course_code VARCHAR(50) NOT NULL COMMENT '课程编号',
    teacher_id BIGINT NOT NULL COMMENT '任课教师ID',
    semester VARCHAR(30) NOT NULL COMMENT '学期',
    credit TINYINT DEFAULT 3 COMMENT '学分',
    description TEXT COMMENT '课程简介',
    status TINYINT NOT NULL DEFAULT 1 COMMENT '状态：1开班 0停课',
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_course_code (course_code),
    KEY idx_course_teacher (teacher_id),
    CONSTRAINT fk_course_teacher FOREIGN KEY (teacher_id) REFERENCES hw_user (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='课程信息表';

-- 作业表
CREATE TABLE hw_assignment (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    course_id BIGINT NOT NULL COMMENT '课程ID',
    title VARCHAR(150) NOT NULL COMMENT '作业标题',
    description TEXT COMMENT '作业要求',
    deadline DATETIME NOT NULL COMMENT '截止时间',
    max_score DECIMAL(5,2) NOT NULL DEFAULT 100.00 COMMENT '满分',
    allow_late TINYINT NOT NULL DEFAULT 0 COMMENT '是否允许迟交：1是 0否',
    requirement VARCHAR(200) DEFAULT NULL COMMENT '提交形式要求',
    create_by BIGINT NOT NULL COMMENT '创建人（教师ID）',
    status TINYINT NOT NULL DEFAULT 1 COMMENT '状态：1已发布 0草稿',
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    KEY idx_assignment_course (course_id),
    KEY idx_assignment_deadline (deadline),
    CONSTRAINT fk_assignment_course FOREIGN KEY (course_id) REFERENCES hw_course (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='作业信息表';

-- 作业提交表（一名学生对同一份作业只有一条记录，重交覆盖原记录）
CREATE TABLE hw_submission (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    assignment_id BIGINT NOT NULL COMMENT '作业ID',
    student_id BIGINT NOT NULL COMMENT '学生ID',
    content TEXT COMMENT '作业正文/说明',
    file_name VARCHAR(255) DEFAULT NULL COMMENT '附件原始文件名',
    file_path VARCHAR(500) DEFAULT NULL COMMENT '附件相对存储路径',
    submit_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '提交时间',
    status VARCHAR(20) NOT NULL DEFAULT 'SUBMITTED' COMMENT '状态：SUBMITTED待批改/GRADED已批改/RETURNED待重交',
    score DECIMAL(5,2) DEFAULT NULL COMMENT '得分',
    feedback TEXT COMMENT '教师评语',
    graded_by BIGINT DEFAULT NULL COMMENT '批改教师ID',
    graded_time DATETIME DEFAULT NULL COMMENT '批改时间',
    resubmit_count INT NOT NULL DEFAULT 0 COMMENT '重交次数',
    PRIMARY KEY (id),
    UNIQUE KEY uk_submission_assign_student (assignment_id, student_id),
    KEY idx_submission_status (status),
    KEY idx_submission_student (student_id),
    CONSTRAINT fk_submission_assignment FOREIGN KEY (assignment_id) REFERENCES hw_assignment (id),
    CONSTRAINT fk_submission_student FOREIGN KEY (student_id) REFERENCES hw_user (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='作业提交与批改表';

-- 操作日志表
CREATE TABLE hw_operation_log (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    user_id BIGINT DEFAULT NULL COMMENT '操作人ID',
    username VARCHAR(50) DEFAULT NULL COMMENT '操作人账号',
    module VARCHAR(50) NOT NULL COMMENT '模块：登录/课程/作业/提交/用户/日志',
    operation VARCHAR(50) NOT NULL COMMENT '操作：新增/修改/删除/查询/登录/批改',
    detail VARCHAR(500) DEFAULT NULL COMMENT '操作详情',
    ip VARCHAR(50) DEFAULT NULL COMMENT 'IP地址',
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '操作时间',
    PRIMARY KEY (id),
    KEY idx_log_time (create_time),
    KEY idx_log_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户操作日志表';

-- ============================================================
-- 初始数据：所有演示账号密码均为 123456
-- 密码存储值 = MD5("homework2026" + "123456")
-- ============================================================
INSERT INTO hw_user (username, password, real_name, role, student_no, class_name, email, phone) VALUES
('admin',    '452c1994d95403434353032e642f97cb', '系统管理员', 'ADMIN',   NULL,      NULL,        'admin@campus.edu.cn', '13800000001'),
('teacher1', '452c1994d95403434353032e642f97cb', '张明老师',   'TEACHER', NULL,      NULL,        'zhangming@campus.edu.cn', '13800000002'),
('teacher2', '452c1994d95403434353032e642f97cb', '李静老师',   'TEACHER', NULL,      NULL,        'lijing@campus.edu.cn', '13800000003'),
('20240101', '452c1994d95403434353032e642f97cb', '王雨桐',     'STUDENT', '20240101', '软件工程1班', 'wangyutong@stu.edu.cn', '13900000001'),
('20240102', '452c1994d95403434353032e642f97cb', '陈子轩',     'STUDENT', '20240102', '软件工程1班', 'chenzixuan@stu.edu.cn', '13900000002'),
('20240103', '452c1994d95403434353032e642f97cb', '刘思远',     'STUDENT', '20240103', '软件工程2班', 'liusiyauan@stu.edu.cn', '13900000003'),
('20240104', '452c1994d95403434353032e642f97cb', '赵一诺',     'STUDENT', '20240104', '软件工程2班', 'zhaoyinuo@stu.edu.cn', '13900000004'),
('20240105', '452c1994d95403434353032e642f97cb', '周浩然',     'STUDENT', '20240105', '计算机1班',  'zhouhaoran@stu.edu.cn', '13900000005'),
('20240106', '452c1994d95403434353032e642f97cb', '孙可欣',     'STUDENT', '20240106', '计算机1班',  'sunkexin@stu.edu.cn', '13900000006');

INSERT INTO hw_course (course_name, course_code, teacher_id, semester, credit, description) VALUES
('Java Web 应用开发', 'JAVAWEB-2026-01', 2, '2026-2027学年第一学期', 4, 'Servlet/JSP、Spring Boot、MyBatis 与前后端交互'),
('数据结构与算法',   'DS-2026-01',      3, '2026-2027学年第一学期', 4, '线性表、树、图与常用算法设计'),
('数据库原理',       'DB-2026-01',      2, '2026-2027学年第一学期', 3, '关系模型、SQL、范式与事务'),
('软件工程',         'SE-2026-02',      3, '2026-2027学年第一学期', 3, '软件过程、需求分析与项目管理');

INSERT INTO hw_assignment (course_id, title, description, deadline, max_score, allow_late, requirement, create_by, status) VALUES
(1, '第1次作业：Servlet 表单提交', '实现一个基于 Servlet 的用户注册登录页面，提交源码压缩包与运行截图。', '2026-11-30 23:59:59', 100.00, 0, 'ZIP 压缩包 + 说明文档', 2, 1),
(1, '第2次作业：MyBatis CRUD 练习', '完成图书表的增删改查与分页查询，提交 Java 源码与 mapper XML。', '2026-12-10 23:59:59', 100.00, 1, 'ZIP 压缩包', 2, 1),
(2, '实验二：二叉树的遍历', '实现递归与非递归的先序、中序、后序遍历，提交实验报告。', '2026-11-18 23:59:59', 100.00, 0, 'PDF 报告', 3, 1),
(3, '作业三：SQL 复杂查询', '完成多表连接、分组统计与子查询题目，提交 SQL 文件。', '2026-12-01 23:59:59', 100.00, 0, 'SQL 文件', 2, 1),
(4, '小组项目：需求分析文档', '按团队完成课程项目的需求规格说明书，包含用例图。', '2026-11-25 23:59:59', 100.00, 1, 'DOCX 文档', 3, 1);

INSERT INTO hw_submission (assignment_id, student_id, content, submit_time, status, score, feedback, graded_by, graded_time) VALUES
(1, 4, '已完成 Servlet 注册登录功能，使用 RequestDispatcher 转发，附带运行截图。', '2026-11-20 10:12:00', 'GRADED', 92.00, '功能完整，建议补充输入校验。', 2, '2026-11-21 09:30:00'),
(1, 5, '完成全部功能，并额外实现了验证码校验。', '2026-11-22 15:40:00', 'SUBMITTED', NULL, NULL, NULL, NULL),
(1, 6, 'Servlet 表单提交作业，包含 login.jsp 与 RegisterServlet.java。', '2026-11-21 20:05:00', 'GRADED', 85.00, '基础功能可用，代码注释偏少。', 2, '2026-11-22 11:00:00'),
(1, 7, '已完成，详见附件。', '2026-11-23 08:30:00', 'SUBMITTED', NULL, NULL, NULL, NULL),
(3, 4, '二叉树遍历实验报告，含递归与非递归实现代码。', '2026-11-17 21:10:00', 'GRADED', 88.00, '非递归后序遍历思路正确。', 3, '2026-11-19 14:20:00'),
(3, 5, '实验报告已提交。', '2026-11-17 22:45:00', 'RETURNED', NULL, '报告缺少算法复杂度分析，请修改后重新提交。', 3, '2026-11-18 10:00:00'),
(5, 6, '小组需求规格说明书初稿。', '2026-11-23 09:15:00', 'SUBMITTED', NULL, NULL, NULL, NULL);

INSERT INTO hw_operation_log (user_id, username, module, operation, detail, ip, create_time) VALUES
(1, 'admin', '登录', '登录', '管理员登录系统', '127.0.0.1', '2026-11-23 09:00:00'),
(2, 'teacher1', '登录', '登录', '教师登录系统', '127.0.0.1', '2026-11-23 09:05:00'),
(2, 'teacher1', '作业', '批改', '批改作业：第1次作业：Servlet 表单提交', '127.0.0.1', '2026-11-21 09:30:00'),
(4, '20240101', '提交', '提交', '提交作业：第1次作业：Servlet 表单提交', '127.0.0.1', '2026-11-20 10:12:00');

SELECT '数据库初始化完成' AS result;
