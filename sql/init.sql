-- ============================================================
-- 高校学生课程作业提交批改系统 — 数据库初始化脚本
-- MySQL 8.0 / utf8mb4
-- 执行方式：mysql -uroot -p -P3308 < sql/init.sql
-- 本副本为「增强版」，新增四大功能：
--   1) 全班查重报告  2) 评分细则 Rubric  3) 截止时间与迟交策略  4) 待办工作台
-- 使用独立数据库 course_homework_enhanced，端口 9092
-- ============================================================

CREATE DATABASE IF NOT EXISTS course_homework_enhanced DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE course_homework_enhanced;

SET FOREIGN_KEY_CHECKS = 0;
DROP TABLE IF EXISTS hw_rubric_score;
DROP TABLE IF EXISTS hw_rubric_item;
DROP TABLE IF EXISTS hw_comment;
DROP TABLE IF EXISTS hw_operation_log;
DROP TABLE IF EXISTS hw_submission;
DROP TABLE IF EXISTS hw_assignment;
DROP TABLE IF EXISTS hw_course;
DROP TABLE IF EXISTS hw_user;
SET FOREIGN_KEY_CHECKS = 1;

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

-- 作业表：新增 late_penalty（允许迟交时扣除的固定分数）
CREATE TABLE hw_assignment (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    course_id BIGINT NOT NULL COMMENT '课程ID',
    title VARCHAR(150) NOT NULL COMMENT '作业标题',
    description TEXT COMMENT '作业要求',
    deadline DATETIME NOT NULL COMMENT '截止时间',
    max_score DECIMAL(5,2) NOT NULL DEFAULT 100.00 COMMENT '满分',
    allow_late TINYINT NOT NULL DEFAULT 0 COMMENT '是否允许迟交：1是 0否',
    late_penalty DECIMAL(5,2) NOT NULL DEFAULT 0.00 COMMENT '迟交扣分（允许迟交时按固定分扣除）',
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

-- 提交表：新增 is_late（是否迟交）
CREATE TABLE hw_submission (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    assignment_id BIGINT NOT NULL COMMENT '作业ID',
    student_id BIGINT NOT NULL COMMENT '学生ID',
    content TEXT COMMENT '作业正文/说明',
    file_name VARCHAR(255) DEFAULT NULL COMMENT '附件原始文件名',
    file_path VARCHAR(500) DEFAULT NULL COMMENT '附件相对存储路径',
    submit_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '提交时间',
    is_late TINYINT NOT NULL DEFAULT 0 COMMENT '是否迟交：1是 0否',
    status VARCHAR(20) NOT NULL DEFAULT 'SUBMITTED' COMMENT '状态：SUBMITTED待批改/GRADED已批改/RETURNED待重交',
    score DECIMAL(5,2) DEFAULT NULL COMMENT '最终得分（已扣迟交分）',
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

-- 评分细则项表
CREATE TABLE hw_rubric_item (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    assignment_id BIGINT NOT NULL COMMENT '作业ID',
    item_name VARCHAR(100) NOT NULL COMMENT '评分项名称',
    max_score DECIMAL(5,2) NOT NULL COMMENT '该项满分',
    sort_no INT NOT NULL DEFAULT 0 COMMENT '排序号',
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (id),
    KEY idx_rubric_assignment (assignment_id),
    CONSTRAINT fk_rubric_assignment FOREIGN KEY (assignment_id) REFERENCES hw_assignment (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='评分细则项表';

-- 评分细则打分表
CREATE TABLE hw_rubric_score (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    submission_id BIGINT NOT NULL COMMENT '提交ID',
    item_id BIGINT NOT NULL COMMENT '评分项ID',
    score DECIMAL(5,2) NOT NULL COMMENT '该项得分',
    PRIMARY KEY (id),
    UNIQUE KEY uk_rubric_sub_item (submission_id, item_id),
    CONSTRAINT fk_rubricscore_submission FOREIGN KEY (submission_id) REFERENCES hw_submission (id),
    CONSTRAINT fk_rubricscore_item FOREIGN KEY (item_id) REFERENCES hw_rubric_item (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='评分细则打分表';

CREATE TABLE hw_comment (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    submission_id BIGINT NOT NULL COMMENT '所属提交ID',
    user_id BIGINT NOT NULL COMMENT '评论人ID',
    parent_id BIGINT DEFAULT NULL COMMENT '回复的评论ID，NULL 表示顶层评论',
    content VARCHAR(500) NOT NULL COMMENT '评论内容',
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '评论时间',
    PRIMARY KEY (id),
    KEY idx_comment_submission (submission_id),
    KEY idx_comment_parent (parent_id),
    CONSTRAINT fk_comment_submission FOREIGN KEY (submission_id) REFERENCES hw_submission (id),
    CONSTRAINT fk_comment_user FOREIGN KEY (user_id) REFERENCES hw_user (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='作业评论互评表';

CREATE TABLE hw_operation_log (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    user_id BIGINT DEFAULT NULL COMMENT '操作人ID',
    username VARCHAR(50) DEFAULT NULL COMMENT '操作人账号',
    module VARCHAR(50) NOT NULL COMMENT '模块',
    operation VARCHAR(50) NOT NULL COMMENT '操作',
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
('20240106', '452c1994d95403434353032e642f97cb', '孙可欣',     'STUDENT', '20240106', '计算机1班',  'sunkexin@stu.edu.cn', '13900000006'),
('teacher3', '452c1994d95403434353032e642f97cb', '陈立老师',   'TEACHER', NULL,      NULL,        'chenli@campus.edu.cn', '13800000004'),
('teacher4', '452c1994d95403434353032e642f97cb', '周敏老师',   'TEACHER', NULL,      NULL,        'zhoumin@campus.edu.cn', '13800000005'),
('20240107', '452c1994d95403434353032e642f97cb', '吴雨泽',     'STUDENT', '20240107', '软件工程1班', 'wuyuze@stu.edu.cn', '13900000007'),
('20240108', '452c1994d95403434353032e642f97cb', '郑思琪',     'STUDENT', '20240108', '软件工程2班', 'zhengsiqi@stu.edu.cn', '13900000008'),
('20240109', '452c1994d95403434353032e642f97cb', '黄子涵',     'STUDENT', '20240109', '计算机1班',  'huangzihan@stu.edu.cn', '13900000009'),
('20240110', '452c1994d95403434353032e642f97cb', '林嘉怡',     'STUDENT', '20240110', '计算机2班',  'linjiayi@stu.edu.cn', '13900000010');

INSERT INTO hw_course (course_name, course_code, teacher_id, semester, credit, description) VALUES
('Java Web 应用开发', 'JAVAWEB-2026-01', 2, '2026-2027学年第一学期', 4, 'Servlet/JSP、Spring Boot、MyBatis 与前后端交互'),
('数据结构与算法',   'DS-2026-01',      3, '2026-2027学年第一学期', 4, '线性表、树、图与常用算法设计'),
('数据库原理',       'DB-2026-01',      2, '2026-2027学年第一学期', 3, '关系模型、SQL、范式与事务'),
('软件工程',         'SE-2026-02',      3, '2026-2027学年第一学期', 3, '软件过程、需求分析与项目管理');

-- 增加 late_penalty 列：课程1作业1=0，作业2=5；课程4作业5=5（用于演示迟交扣分）
INSERT INTO hw_assignment (course_id, title, description, deadline, max_score, allow_late, late_penalty, requirement, create_by, status) VALUES
(1, '第1次作业：Servlet 表单提交', '实现一个基于 Servlet 的用户注册登录页面，提交源码压缩包与运行截图。', '2026-11-30 23:59:59', 100.00, 0, 0.00, 'ZIP 压缩包 + 说明文档', 2, 1),
(1, '第2次作业：MyBatis CRUD 练习', '完成图书表的增删改查与分页查询，提交 Java 源码与 mapper XML。', '2026-12-10 23:59:59', 100.00, 1, 5.00, 'ZIP 压缩包', 2, 1),
(2, '实验二：二叉树的遍历', '实现递归与非递归的先序、中序、后序遍历，提交实验报告。', '2026-11-18 23:59:59', 100.00, 0, 0.00, 'PDF 报告', 3, 1),
(3, '作业三：SQL 复杂查询', '完成多表连接、分组统计与子查询题目，提交 SQL 文件。', '2026-12-01 23:59:59', 100.00, 0, 0.00, 'SQL 文件', 2, 1),
(4, '小组项目：需求分析文档', '按团队完成课程项目的需求规格说明书，包含用例图。', '2026-11-22 23:59:59', 100.00, 1, 5.00, 'DOCX 文档', 3, 1);

-- 含一条迟交记录（提交7，作业5 截止 11-22，实际 11-23 提交，扣 5 分）
INSERT INTO hw_submission (assignment_id, student_id, content, submit_time, is_late, status, score, feedback, graded_by, graded_time) VALUES
(1, 4, '已完成 Servlet 注册登录功能，使用 RequestDispatcher 转发，附带运行截图。', '2026-11-20 10:12:00', 0, 'GRADED', 92.00, '功能完整，建议补充输入校验。', 2, '2026-11-21 09:30:00'),
(1, 5, '完成全部功能，并额外实现了验证码校验。', '2026-11-22 15:40:00', 0, 'SUBMITTED', NULL, NULL, NULL, NULL),
(1, 6, 'Servlet 表单提交作业，包含 login.jsp 与 RegisterServlet.java。', '2026-11-21 20:05:00', 0, 'GRADED', 85.00, '基础功能可用，代码注释偏少。', 2, '2026-11-22 11:00:00'),
(1, 7, '已完成，详见附件。', '2026-11-23 08:30:00', 0, 'SUBMITTED', NULL, NULL, NULL, NULL),
(1, 8, '已完成 Servlet 注册登录功能，使用 RequestDispatcher 转发，附带运行截图。补充说明：登录成功后跳转到欢迎页。', '2026-11-23 11:20:00', 0, 'SUBMITTED', NULL, NULL, NULL, NULL),
(3, 4, '二叉树遍历实验报告，含递归与非递归实现代码。', '2026-11-17 21:10:00', 0, 'GRADED', 88.00, '非递归后序遍历思路正确。', 3, '2026-11-19 14:20:00'),
(3, 5, '实验报告已提交。', '2026-11-17 22:45:00', 0, 'RETURNED', NULL, '报告缺少算法复杂度分析，请修改后重新提交。', 3, '2026-11-18 10:00:00'),
(5, 6, '小组需求规格说明书初稿。', '2026-11-23 09:15:00', 1, 'SUBMITTED', NULL, NULL, NULL, NULL);

-- 评分细则：作业1 四项；作业3 三项
INSERT INTO hw_rubric_item (assignment_id, item_name, max_score, sort_no) VALUES
(1, '功能完整性', 40.00, 1), (1, '代码规范与注释', 20.00, 2), (1, '界面与交互', 20.00, 3), (1, '文档与运行截图', 20.00, 4),
(3, '算法正确性', 50.00, 1), (3, '实验报告完整性', 30.00, 2), (3, '复杂度分析', 20.00, 3);

-- 提交1 的逐项得分（合计 92）
INSERT INTO hw_rubric_score (submission_id, item_id, score) VALUES
(1, 1, 38.00), (1, 2, 18.00), (1, 3, 18.00), (1, 4, 18.00);

INSERT INTO hw_operation_log (user_id, username, module, operation, detail, ip, create_time) VALUES
(1, 'admin', '登录', '登录', '管理员登录系统', '127.0.0.1', '2026-11-23 09:00:00'),
(2, 'teacher1', '登录', '登录', '教师登录系统', '127.0.0.1', '2026-11-23 09:05:00'),
(2, 'teacher1', '作业', '批改', '批改作业：第1次作业：Servlet 表单提交', '127.0.0.1', '2026-11-21 09:30:00'),
(4, '20240101', '提交', '提交', '提交作业：第1次作业：Servlet 表单提交', '127.0.0.1', '2026-11-20 10:12:00');

INSERT INTO hw_comment (submission_id, user_id, parent_id, content, create_time) VALUES
(1, 5, NULL, '代码结构清晰，登录跳转做得很流畅，值得学习！', '2026-11-22 16:10:00'),
(1, 4, 1,      '谢谢！你的验证码校验思路也很好。',           '2026-11-22 17:20:00'),
(1, 2, NULL,   '整体完成度不错，建议补充对空密码的提示。',     '2026-11-23 10:05:00'),
(3, 5, NULL,   '非递归后序遍历的部分我没看太懂，能分享下思路吗？', '2026-11-22 09:30:00'),
(3, 2, 4,      '可以用一个栈模拟递归，关键是第二次出栈时才访问节点。', '2026-11-22 14:15:00');

-- 提交行为事件表（智能监考风控：记录每次提交/重交的来源 IP、UA 与设备指纹）
CREATE TABLE IF NOT EXISTS hw_submit_event (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    submission_id BIGINT NOT NULL COMMENT '提交记录ID',
    assignment_id BIGINT NOT NULL COMMENT '作业ID',
    student_id BIGINT NOT NULL COMMENT '学生ID',
    event_type VARCHAR(20) NOT NULL DEFAULT 'SUBMIT' COMMENT '事件类型：SUBMIT提交/RESUBMIT重交',
    ip VARCHAR(50) DEFAULT NULL COMMENT '来源IP',
    user_agent VARCHAR(300) DEFAULT NULL COMMENT '浏览器UA（设备指纹依据）',
    device_id VARCHAR(100) DEFAULT NULL COMMENT '设备指纹（UA+IP哈希）',
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '事件时间',
    PRIMARY KEY (id),
    KEY idx_event_submission (submission_id),
    KEY idx_event_assign_student (assignment_id, student_id),
    KEY idx_event_time (create_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='提交行为事件表（监考风控埋点）';

-- 演示埋点：构造可识别的风控场景
-- 场景1 深夜提交：学生6 在 02:47 提交作业3
-- 场景2 IP突变：学生8 作业1 先后用 3 个不同 IP
-- 场景3 IP聚集：学生6/7/8 在 09:1x 用同一 IP 提交作业1
-- 场景4 高频重交：学生5 作业3 RETURNED 后多次重交
INSERT INTO hw_submit_event (submission_id, assignment_id, student_id, event_type, ip, user_agent, device_id, create_time) VALUES
(1, 1, 4, 'SUBMIT',   '10.10.20.31', 'Mozilla/5.0 Chrome/120 Win', 'dev-a1', '2026-11-20 10:12:00'),
(2, 1, 5, 'SUBMIT',   '10.10.20.32', 'Mozilla/5.0 Chrome/120 Win', 'dev-b2', '2026-11-22 15:40:00'),
(3, 1, 6, 'SUBMIT',   '10.10.99.88', 'Mozilla/5.0 Chrome/120 Win', 'dev-shared', '2026-11-21 20:05:00'),
(4, 1, 7, 'SUBMIT',   '10.10.99.88', 'Mozilla/5.0 Chrome/120 Win', 'dev-shared', '2026-11-23 08:30:00'),
(5, 1, 8, 'SUBMIT',   '10.10.99.88', 'Mozilla/5.0 Chrome/120 Win', 'dev-shared', '2026-11-23 11:20:00'),
(5, 1, 8, 'RESUBMIT', '172.18.5.10', 'Mozilla/5.0 Firefox/121', 'dev-c3', '2026-11-23 11:25:00'),
(5, 1, 8, 'RESUBMIT', '203.0.113.7', 'Mozilla/5.0 Edge/120', 'dev-d4', '2026-11-23 11:31:00'),
(6, 3, 4, 'SUBMIT',   '10.10.20.31', 'Mozilla/5.0 Chrome/120 Win', 'dev-a1', '2026-11-17 21:10:00'),
(7, 3, 5, 'SUBMIT',   '10.10.20.32', 'Mozilla/5.0 Chrome/120 Win', 'dev-b2', '2026-11-17 22:45:00'),
(7, 3, 5, 'RESUBMIT', '10.10.20.32', 'Mozilla/5.0 Chrome/120 Win', 'dev-b2', '2026-11-18 09:40:00'),
(7, 3, 5, 'RESUBMIT', '10.10.20.32', 'Mozilla/5.0 Chrome/120 Win', 'dev-b2', '2026-11-18 10:20:00'),
(8, 5, 6, 'SUBMIT',   '10.10.30.15', 'Mozilla/5.0 Chrome/120 Win', 'dev-e5', '2026-11-23 02:47:00'),
(3, 1, 6, 'SUBMIT',   '10.10.30.15', 'Mozilla/5.0 Chrome/120 Win', 'dev-night', '2026-11-22 02:47:00');

-- 配合埋点：学生8 作业1 有 2 次重交（高频重交演示）
UPDATE hw_submission SET resubmit_count = 2 WHERE id = 5;

-- ============================================================
-- 可执行 Agent：动作审计表（预演 → 确认 → 执行全链路留痕）
-- 大模型只输出「工具名 + 参数」，不直接执行；服务端白名单 + 角色 + 归属三重校验
-- ============================================================
CREATE TABLE IF NOT EXISTS hw_agent_action (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键，同时作为一次性确认凭据',
    user_id BIGINT NOT NULL COMMENT '发起用户ID',
    username VARCHAR(50) DEFAULT NULL COMMENT '发起用户名',
    role VARCHAR(20) DEFAULT NULL COMMENT '发起时角色',
    tool VARCHAR(40) NOT NULL COMMENT '工具名（注册白名单内）',
    params TEXT DEFAULT NULL COMMENT '结构化参数 JSON',
    question VARCHAR(300) DEFAULT NULL COMMENT '原始自然语言指令',
    summary VARCHAR(500) DEFAULT NULL COMMENT '预演摘要：将执行什么',
    before_value VARCHAR(300) DEFAULT NULL COMMENT '变更前值',
    after_value VARCHAR(300) DEFAULT NULL COMMENT '变更后值',
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING待确认/EXECUTED已执行/CANCELLED已取消/FAILED失败',
    result_detail VARCHAR(500) DEFAULT NULL COMMENT '执行结果或失败原因',
    source VARCHAR(50) DEFAULT NULL COMMENT '工具提名来源：大模型 / 本地规则',
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '预演时间',
    execute_time DATETIME DEFAULT NULL COMMENT '确认/取消时间',
    PRIMARY KEY (id),
    KEY idx_action_user (user_id, status),
    KEY idx_action_time (create_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Agent 动作审计表（可执行 Agent 安全闭环）';

SELECT '数据库初始化完成（增强版：查重/评分细则/迟交/待办/AI助教/Agent/监考风控/可执行Agent）' AS result;
