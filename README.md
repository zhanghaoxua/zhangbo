# 高校学生课程作业提交批改系统

基于 Java 8 + Spring Boot 2.4 + MyBatis + MySQL 8 的 Java Web 课程项目，实现课程作业从发布、提交、批改到成绩统计的完整流程。

## 快速启动

```bash
# 1. 初始化数据库（按本机 MySQL 端口调整）
mysql -uroot -p -P3307 < sql/init.sql

# 2. 构建
mvn clean package -DskipTests

# 3. 启动（变量按实际环境修改）
DB_PORT=3307 DB_PASSWORD=root java -jar target/course-homework-system-1.0.0.jar
```

浏览器访问 <http://localhost:9090/>。演示账号密码均为 `123456`：`admin`、`teacher1`、`20240101`~`20240106`。

## 功能一览

- 管理员：用户管理、CSV 导入学生、日志审计、全局统计
- 教师：课程/作业管理、提交批改与退回重交、成绩分析、附件下载
- 学生：查看作业、正文/附件提交、相似度自查、查看分数与评语、重交
- 公共：注册/登录/退出、个人资料与密码、ECharts 图表、CSV 导出

## 目录说明

```
pom.xml                     Maven 构建
sql/init.sql                数据库初始化与演示数据
src/main/java/              后端源码（controller/service/mapper/entity/config/util）
src/main/resources/mapper/  MyBatis XML
src/main/resources/static/  前端页面与本地化依赖
docs/                       项目说明文档、AI 使用记录（同时提供 DOCX）
```

## 配置

| 环境变量 | 默认值 | 说明 |
|---|---|---|
| DB_HOST | localhost | 数据库主机 |
| DB_PORT | 3307 | 数据库端口 |
| DB_NAME | course_homework | 数据库名 |
| DB_USERNAME | root | 数据库账号 |
| DB_PASSWORD | root | 数据库密码 |
| SERVER_PORT | 9090 | 应用端口 |
| UPLOAD_DIR | ./data/uploads | 附件存储目录（相对路径） |

完整设计与部署说明见 `docs/项目说明文档.md`。
