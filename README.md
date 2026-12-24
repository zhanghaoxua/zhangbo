# 高校学生课程作业提交批改系统（增强版）

> 2026 软件开发实践课程期末项目 · Java Web（Spring Boot 2.4 + MyBatis + MySQL 8 + Bootstrap 5 + ECharts 5）

本系统面向「课程—作业—提交—批改—统计」全流程，支持管理员、教师、学生三类角色。在基础作业管理之上，增强版提供全班查重报告、评分细则（Rubric）、截止时间与迟交扣分策略、待办工作台、作业互评、AI 助教、对话式 Agent 工作台助手、智能监考风控以及可执行 Agent（预演 + 二次确认闭环）。

## 一、环境要求

| 软件 | 版本 | 说明 |
|---|---|---|
| JDK | 1.8+ | 配置 `JAVA_HOME` |
| Maven | 3.6+ | 构建打包；IDEA 内置 Maven 亦可 |
| MySQL | 8.0 | utf8mb4；默认端口 3308，可通过环境变量覆盖 |
| 浏览器 | Chrome / Edge 等现代浏览器 | 前端依赖已本地化，无需外网 |

## 二、快速启动（现场部署 / 考核推荐）

```bash
# 1. 初始化数据库（按现场 MySQL 端口与账号调整）
mysql -uroot -p -P3308 < sql/init.sql

# 2. 构建
mvn clean package -DskipTests

# 3. 启动（不配置任何 AI 变量即可离线演示）
java -jar target/course-homework-system-1.0.0.jar
```

浏览器访问 <http://localhost:9092/>，自动跳转登录页。所有配置项均通过环境变量覆盖，无本机绝对路径依赖：

| 环境变量 | 默认值 | 说明 |
|---|---|---|
| DB_HOST | localhost | 数据库主机 |
| DB_PORT | 3308 | 数据库端口 |
| DB_NAME | course_homework_enhanced | 数据库名 |
| DB_USERNAME | root | 数据库账号 |
| DB_PASSWORD | 空 | 数据库密码 |
| SERVER_PORT | 9092 | 应用端口 |
| UPLOAD_DIR | ./data/uploads | 附件存储目录（相对路径） |
| AI_API_KEY | 空 | 大模型密钥；**留空即走本地规则引擎**，演示无需配置 |
| AI_BASE_URL | https://api.deepseek.com/chat/completions | OpenAI 兼容聊天接口地址 |
| AI_MODEL | deepseek-chat | 模型名 |
| AI_TIMEOUT_MS | 15000 | 大模型调用超时（毫秒），超时自动降级 |

示例：

```bash
# Linux / macOS
DB_PORT=3306 DB_PASSWORD='your_password' java -jar target/course-homework-system-1.0.0.jar
# Windows PowerShell
$env:DB_PORT="3306"; $env:DB_PASSWORD="your_password"; java -jar target\course-homework-system-1.0.0.jar
```

IDEA 中运行：导入 `pom.xml` → Project SDK 选本机 JDK 1.8 → Maven 自动下载依赖 → 运行 `HomeworkApplication`；如需自定义数据库参数，在运行配置的 Environment variables 中添加上表变量即可。

演示账号密码均为 `123456`：`admin`、`teacher1`~`teacher4`、`20240101`~`20240110`。

## 三、基础功能

1. **用户与权限**：注册、登录、退出、MD5 加盐密码、HttpSession + 角色拦截；管理员维护用户与 CSV 批量导入，个人中心修改资料与密码。
2. **课程与作业**：课程 CRUD；作业发布/草稿、截止时间、满分、允许迟交与迟交扣分；按角色可见范围隔离。
3. **提交与批改**：正文 + 附件上传下载（单文件 ≤20MB）；一人一次唯一约束；教师评分、评语、退回重交；提交前相似度自查。
4. **统计与日志**：ECharts 成绩分布、提交趋势、课程完成率；操作日志入库，支持查询与 CSV 导出。
5. **数据校验与体验**：前后端双重校验、表单提示、分页筛选排序、UTF-8 BOM CSV 导入导出。

## 四、增强版特色功能

### 1. 全班查重报告
教师/管理员可查看同作业全班两两相似度排行，定位疑似雷同提交；支持阈值筛选与证据正文对比，结果仅供教学提示。

### 2. 评分细则（Rubric）
教师为作业配置多维评分项与权重，批改时逐项打分，系统自动汇总得分并写入 `hw_rubric_score`；同时作为 AI 评语草稿与班级洞察的数据来源。

### 3. 截止时间与迟交策略
作业支持设置截止时间、是否允许迟交及迟交扣分；截止后不允许迟交时后端拒绝提交，允许迟交时自动标记「迟交」并在批改得分中扣除设定分数（最低 0 分）。提交批改列表、待办工作台与学生作业页均显示迟交标记。

### 4. 待办工作台
登录后首页顶部按角色展示待办：学生（待提交、退回待重交、临近截止）、教师（待批改、临近截止）、管理员（全局待批改、临近截止），条目可一键直达处理页面。

### 5. 作业互评（评论树）
学生与教师可围绕提交发表评论、回复与查看评论树，按角色与数据归属控制可见与删除权限。

## 创新点：AI 助教（可插拔大模型 + 本地规则自动降级）

> 双引擎设计：配置了大模型 Key 时调用真实大模型（OpenAI 兼容协议，默认 DeepSeek）生成评语与学情总结；
> 未配置 Key、网络失败或调用异常时**自动降级**到本地规则引擎，功能不中断，断网也能完整演示。
> Key 只从环境变量读取，不写入代码或配置文件。返回结果中的 `source` 字段标明本次由哪个引擎生成。

### 1. AI 生成批改评语草稿（教师）
进入「提交批改」→ 点某条提交的「批改」→ 在教师评语框右上角点 **✧ AI 生成评语草稿**。系统结合**评分细则逐项得分率、正文篇幅、与全班提交的原创度、迟交/重交情况**生成草稿，并列出亮点与待改进项。可「采纳到评语框」（覆盖）或「追加到评语框」，教师确认后照常保存批改；评语仅供参考，不直接决定分数。

### 2. 学生学情报告（学生）
左侧菜单「学情报告」，用 ECharts 雷达图展示五维能力：知识掌握 / 内容质量 / 规范程度 / 时间管理 / 原创意识。附作业得分率趋势折线图、已批改数、平均分、按时率、平均相似度，以及针对薄弱维度的个性化提升建议。

### 3. 班级共性洞察（教师/管理员）
左侧菜单「AI 班级洞察」，可按课程筛选。按评分项汇总全班平均得分率，自动标记「薄弱 / 待提升 / 良好」，并给出专项讲解与补充练习建议。

> 三个接口无论大模型是否可用都返回 `code:0`，切换对前端无感。
> **接口**：`POST /api/ai/feedback/{submissionId}`、`GET /api/ai/report?studentId=`、`GET /api/ai/class-insights?courseId=`。
> **实现位置**：`service/AiService.java`（编排与降级）、`service/AiLlmClient.java`（大模型客户端）、`mapper/AiMapper.java` + `mapper/AiMapper.xml`、`controller/AiController.java`。

### 4. ✧ AI 工作台助手（Agent，核心创新）
工作台顶部内嵌对话面板，用自然语言下达意图，如「我有哪些作业要交」「系统概况」「班级学情怎么样」「打开课程管理」。
- **意图识别（双引擎）**：配 Key 时由大模型理解任意问法，支持多轮上下文与指代消解；未配置或调用失败自动降级本地关键词规则，离线可用。按角色区分学生/教师可见能力。
- **工具编排**：自动调用现有能力——待办查询、统计概览、图表、学情报告、班级洞察、查重、评语草稿、页面导航。
- **能力边界**：查询/导航/生成直接执行；写操作升级为受控执行（工具白名单 + 预演 + 二次确认 + 审计留痕）。
- **答复呈现**：自然语言答复 + 可点击操作卡片 + 快捷问题；返回结果含 `intentBy` 标明本次意图由大模型还是本地规则识别。
- **接口**：`POST /api/agent/chat`；**实现位置**：`service/AgentService.java`、`service/AiLlmClient.java`、`controller/AgentController.java`。

### 5. ⛨ 智能监考风控（创新点）
- **行为埋点**：学生每次提交/重交写入 `hw_submit_event`，记录来源 IP、User-Agent 与设备指纹（IP+UA 的哈希），失败不影响主提交流程。
- **五类异常检测**：深夜提交（00:00-05:00）、IP 突变（同人同作业 ≥3 个不同 IP）、同源 IP 聚集（同 IP ≥3 名不同学生）、高频重交（≥2 次）、极速提交（作业发布后 ≤3 分钟内）。
- **风险评分**：多规则命中按对象合并、分数叠加封顶 100，分高/中/低三级，附具体异常证据。
- **大模型建议**：配 Key 时基于异常证据生成人工排查建议（明确「仅作提示、需核实」），失败降级无建议、功能不中断。
- **看板**：教师/管理员菜单「监考风控」，含风险统计卡、预警表、提交时段分布饼图与排查建议。
- **接口**：`GET /api/proctor/dashboard?courseId=`；**实现位置**：`service/ProctorService.java`、`mapper/ProctorMapper.java` + `mapper/ProctorMapper.xml`、`controller/ProctorController.java`。
- **说明**：所有判定仅作教学风控提示，不构成作弊结论，须由教师人工核实。

### 6. ◈ 可执行 Agent（工具注册 + 预演确认闭环，核心创新）
把工作台助手从「只读查询」升级为**可控可信的智能体**：用户用一句话下达写指令，系统先给出可核对的变更预演，用户点「确认执行」后才真正落库。
- **工具注册白名单**：服务端注册 4 个工具——`extend_deadline`（延长截止）、`toggle_assignment_status`（发布/撤回作业）、`set_late_policy`（改迟交策略）、`create_assignment`（自然语言新建作业）。大模型只输出「工具名 + 结构化参数」，不接触数据库、不执行任何操作；工具名不在白名单一律拒绝。
- **三重校验**：角色白名单（仅教师/管理员）、数据归属（教师只能操作自己创建的作业，管理员可操作全部）、参数合法性（天数 1-30、状态 0/1、扣分 0-100、截止时间须晚于当前时间等）。
- **预演不写业务数据**：命中疑似写指令后，先查真实数据生成「变更前 → 变更后 + 影响范围」卡片，只往 `hw_agent_action` 写一条 `PENDING` 审计记录。
- **二次确认与防重放**：`POST /api/agent/execute`（body: `{"actionId":1,"confirm":true}`）；凭据绑定发起用户、限时 10 分钟、`PENDING → EXECUTING → EXECUTED` 状态机一次性消费，取消/重放/越权均被拒绝。
- **全链路留痕**：预演、取消、执行、失败分别写 `hw_operation_log` 与 `hw_agent_action`；助手面板「动作记录」按钮可查看审计表（管理员看全部，教师只看自己）。
- **双引擎降级**：未配置/调用失败时自动降级本地关键词 + 正则解析，离线可完整演示。
- **接口**：`POST /api/agent/execute`、`GET /api/agent/actions`；**实现位置**：`service/AgentToolService.java`、`service/AiLlmClient.java`（`planTool`）、`mapper/AgentActionMapper.java` + `mapper/AgentActionMapper.xml`、`controller/AgentActionController.java`。

## 功能一览

- 管理员：用户管理、CSV 导入学生、日志审计、全局统计、查重报告、评分细则、AI 班级洞察、监考风控、可执行 Agent（含全部动作审计）
- 教师：课程/作业管理、评分细则配置、查重报告、提交批改（逐项打分+迟交扣分）、成绩分析、AI 评语草稿、AI 班级洞察、监考风控、可执行 Agent（预演确认 + 自己的动作记录）
- 学生：查看作业（截止/迟交提示）、正文/附件提交、相似度自查、重交、查看成绩、AI 学情报告
- 全员：待办工作台、作业互评（评论树/回复/权限控制）、注册登录、个人中心、ECharts 图表、CSV 导出

## 目录说明

```
pom.xml                     Maven 构建
sql/init.sql                数据库初始化与演示数据
src/main/java/              后端源码（controller/service/mapper/entity/config/util/interceptor）
src/main/resources/application.yml  环境与数据源配置
src/main/resources/mapper/  MyBatis XML
src/main/resources/static/  前端页面与本地化依赖
docs/                       项目说明文档、AI 使用记录、部署文档（含 DOCX）
deploy/                     服务脚本与配置示例
```

完整设计与部署说明见 `docs/项目说明文档.md` 与 `docs/部署文档.md`。
