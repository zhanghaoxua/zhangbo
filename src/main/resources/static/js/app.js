/* 高校课程作业提交批改系统 —— 前端主逻辑（按角色动态渲染导航与页面） */
let currentUser = null;
let courseOptions = [];
let assignmentOptions = [];
let modalInstance = null;
let chartInstances = [];

const ROLE = { ADMIN: '管理员', TEACHER: '教师', STUDENT: '学生' };
const STATUS = { SUBMITTED: '待批改', GRADED: '已批改', RETURNED: '待重交' };
const NAV = [
    { key: 'dashboard', name: '工作台', icon: '⌂', roles: ['ADMIN', 'TEACHER', 'STUDENT'] },
    { group: '教学管理' },
    { key: 'courses', name: '课程管理', icon: '▦', roles: ['ADMIN', 'TEACHER'] },
    { key: 'assignments', name: '作业管理', icon: '▤', roles: ['ADMIN', 'TEACHER'] },
    { key: 'available', name: '查看作业', icon: '✎', roles: ['STUDENT'] },
    { key: 'submissions', name: '提交批改', icon: '✓', roles: ['ADMIN', 'TEACHER'] },
    { key: 'mySubs', name: '我的提交', icon: '◷', roles: ['STUDENT'] },
    { key: 'plagiarism', name: '查重报告', icon: '⚑', roles: ['ADMIN', 'TEACHER'] },
    { key: 'proctor', name: '监考风控', icon: '⛨', roles: ['ADMIN', 'TEACHER'] },
    { group: '数据与系统' },
    { key: 'grades', name: '成绩分析', icon: '▥', roles: ['ADMIN', 'TEACHER', 'STUDENT'] },
    { key: 'aiReport', name: '学情报告', icon: '✧', roles: ['STUDENT'] },
    { key: 'aiInsights', name: 'AI 班级洞察', icon: '✧', roles: ['ADMIN', 'TEACHER'] },
    { key: 'reviews', name: '作业互评', icon: '✤', roles: ['ADMIN', 'TEACHER', 'STUDENT'] },
    { key: 'users', name: '用户管理', icon: '♙', roles: ['ADMIN'] },
    { key: 'logs', name: '操作日志', icon: '≡', roles: ['ADMIN'] },
    { key: 'profile', name: '个人中心', icon: '☻', roles: ['ADMIN', 'TEACHER', 'STUDENT'] }
];

function esc(v) {
    return v === null || v === undefined ? '' : String(v).replace(/[&<>"']/g, c =>
        ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
}
function fmt(v) { return v ? String(v).replace('T', ' ').substring(0, 19) : '-'; }
function toDatetimeLocal(v) { return v ? String(v).replace(' ', 'T').substring(0, 16) : ''; }
function fromDatetimeLocal(v) { return v ? v.replace('T', ' ') + ':00' : null; }
function toast(msg, type) {
    const box = document.getElementById('toastBox');
    const el = document.createElement('div');
    el.className = 'alert alert-' + (type === 'error' ? 'danger' : 'success') + ' shadow-sm py-2 px-3';
    el.style.minWidth = '220px';
    el.textContent = msg;
    box.appendChild(el);
    setTimeout(() => el.remove(), 3200);
}
function openModal(title, body, footer) {
    document.getElementById('modalTitle').innerHTML = title;
    document.getElementById('modalBody').innerHTML = body;
    document.getElementById('modalFooter').innerHTML = footer || '<button class="btn btn-secondary btn-sm" data-bs-dismiss="modal">关闭</button>';
    if (!modalInstance) modalInstance = new bootstrap.Modal(document.getElementById('modal'));
    modalInstance.show();
}
function closeModal() { if (modalInstance) modalInstance.hide(); }
function confirmAction(title, text, fn) {
    openModal(title, '<p class="mb-0">' + esc(text) + '</p>',
        '<button class="btn btn-secondary btn-sm" data-bs-dismiss="modal">取消</button>' +
        '<button class="btn btn-danger btn-sm" id="confirmOk">确定</button>');
    document.getElementById('confirmOk').onclick = async () => {
        try { await fn(); closeModal(); } catch (e) { toast(e.message, 'error'); }
    };
}
function pager(total, pageNum, pageSize) {
    const pages = Math.max(1, Math.ceil(total / pageSize));
    return '<div class="pagination-bar"><span>共 ' + total + ' 条 / ' + pages + ' 页</span><div>' +
        '<button class="btn btn-sm btn-outline-secondary" data-page="' + Math.max(1, pageNum - 1) + '" ' + (pageNum <= 1 ? 'disabled' : '') + '>上一页</button> ' +
        '<span class="mx-2">第 ' + pageNum + ' / ' + pages + ' 页</span>' +
        '<button class="btn btn-sm btn-outline-secondary" data-page="' + Math.min(pages, pageNum + 1) + '" ' + (pageNum >= pages ? 'disabled' : '') + '>下一页</button></div></div>';
}
function bindPager(root, load) {
    root.querySelectorAll('[data-page]').forEach(btn => btn.onclick = () => { load(Number(btn.dataset.page)); });
}
function emptyRow(cols, text) {
    return '<tr><td colspan="' + cols + '" class="empty">' + (text || '暂无数据') + '</td></tr>';
}
function statusBadge(s) { return '<span class="badge tag-' + esc(s) + '">' + (STATUS[s] || esc(s)) + '</span>'; }
function disposeCharts() { chartInstances.forEach(c => { try { c.dispose(); } catch (e) {} }); chartInstances = []; }
function drawChart(id, option) {
    const el = document.getElementById(id);
    if (!el) return;
    const chart = echarts.init(el);
    chart.setOption(option);
    chartInstances.push(chart);
}
const chartBase = { backgroundColor: 'transparent', textStyle: { color: '#5c6880' },
    grid: { left: 42, right: 16, top: 32, bottom: 28 } };

async function loadCourseOptions() {
    if (!courseOptions.length) courseOptions = await api.get('/api/courses/options');
    return courseOptions;
}
async function loadAssignmentOptions() {
    const page = await api.get('/api/assignments', { pageNum: 1, pageSize: 1000 });
    assignmentOptions = page.list;
    return assignmentOptions;
}
function courseSelect(id, value, includeAll) {
    return '<select class="form-select form-select-sm" id="' + id + '">' +
        (includeAll ? '<option value="">全部课程</option>' : '<option value="">请选择课程</option>') +
        courseOptions.map(c => '<option value="' + c.id + '" ' + (String(value) === String(c.id) ? 'selected' : '') + '>' + esc(c.courseName) + '</option>').join('') + '</select>';
}
function assignmentSelect(id, value, includeAll) {
    return '<select class="form-select form-select-sm" id="' + id + '">' +
        (includeAll ? '<option value="">全部作业</option>' : '<option value="">请选择作业</option>') +
        assignmentOptions.map(a => '<option value="' + a.id + '" ' + (String(value) === String(a.id) ? 'selected' : '') + '>' + esc(a.title) + '</option>').join('') + '</select>';
}

/* ---------------- 导航与路由 ---------------- */
function allowed(item) { return !item.roles || item.roles.includes(currentUser.role); }
function renderNav() {
    document.getElementById('nav').innerHTML = NAV.map(item => {
        if (item.group) return '<div class="nav-group">' + item.group + '</div>';
        if (!allowed(item)) return '';
        return '<a class="nav-item" href="#/' + item.key + '" data-key="' + item.key + '"><span class="ico">' + item.icon + '</span>' + item.name + '</a>';
    }).join('');
    document.getElementById('userInfo').innerHTML = esc(currentUser.realName) +
        ' <span class="badge bg-light text-primary border">' + (ROLE[currentUser.role] || '') + '</span>';
}
async function route() {
    let key = (location.hash || '').replace('#/', '');
    if (!key || !NAV.some(n => n.key === key && allowed(n))) {
        key = NAV.filter(n => n.key && allowed(n))[0].key;
        location.hash = '#/' + key;
        return;
    }
    document.querySelectorAll('.nav-item').forEach(a => a.classList.toggle('active', a.dataset.key === key));
    disposeCharts();
    const page = { dashboard: pageDashboard, courses: pageCourses, assignments: pageAssignments,
        available: pageAvailable, submissions: pageSubmissions, mySubs: pageMySubs,
        grades: pageGrades, reviews: pageReviews, plagiarism: pagePlagiarism,
        aiReport: pageAiReport, aiInsights: pageAiInsights, proctor: pageProctor,
        users: pageUsers, logs: pageLogs, profile: pageProfile }[key];
    document.getElementById('pageTitle').textContent = NAV.find(n => n.key === key).name;
    document.getElementById('content').innerHTML = '<div class="text-center text-secondary py-5">加载中...</div>';
    try { await page(); } catch (e) { toast(e.message, 'error'); }
}

/* ---------------- 待办工作台（按角色） ---------------- */
function todoCard(title, icon, color, list, render, gotoKey) {
    const body = list && list.length
        ? '<ul class="todo-list">' + list.map(render).join('') + '</ul>'
        : '<div class="empty py-2">暂无此类待办</div>';
    return '<div class="col-md-6 col-xl-3"><div class="card-panel h-100">' +
        '<div class="panel-head"><b>' + icon + ' ' + title + '</b>' +
        '<span class="badge bg-' + color + '">' + (list ? list.length : 0) + '</span></div>' +
        '<div class="panel-body" style="max-height:230px;overflow:auto">' + body + '</div>' +
        (gotoKey ? '<div class="panel-foot"><a href="#/' + gotoKey + '" class="small">前往处理 →</a></div>' : '') +
        '</div></div>';
}
function buildTodoHtml(todo) {
    const isStudent = todo.role === 'STUDENT';
    const cards = [];
    if (isStudent) {
        cards.push(todoCard('待提交作业', '✎', 'primary', todo.unsubmitted, x =>
            '<li><a href="#/available">' + esc(x.assignmentTitle) + '</a>' +
            '<div class="small text-secondary">' + esc(x.courseName) + ' · 截止 ' + fmt(x.deadline) +
            (x.overdue ? ' <span class="text-danger">· 已截止（可迟交，扣' + x.latePenalty + '分）</span>' : '') + '</div></li>', 'available'));
        cards.push(todoCard('退回待重交', '↺', 'warning', todo.returned, x =>
            '<li><a href="#/mySubs">' + esc(x.assignmentTitle) + '</a>' +
            '<div class="small text-secondary">' + esc(x.feedback || '请修改后重新提交').substring(0, 50) + '</div></li>', 'mySubs'));
    } else {
        cards.push(todoCard('待批改提交', '✓', 'danger', todo.pendingGrading, x =>
            '<li><a href="#/submissions">' + esc(x.studentName) + ' · ' + esc(x.assignmentTitle) + '</a>' +
            '<div class="small text-secondary">' + esc(x.courseName) + ' · ' + fmt(x.submitTime) +
            (x.isLate === 1 ? ' <span class="text-danger">· 迟交</span>' : '') + '</div></li>', 'submissions'));
    }
    cards.push(todoCard('临近截止作业', '◷', 'info', todo.deadlines, x =>
        '<li><a href="#/' + (isStudent ? 'available' : 'assignments') + '">' + esc(x.assignmentTitle) + '</a>' +
        '<div class="small text-secondary">' + esc(x.courseName) + ' · 截止 ' + fmt(x.deadline) +
        ' · 已交 ' + x.submittedCount + '/' + x.studentCount + '</div></li>', isStudent ? 'available' : 'assignments'));
    return cards.join('');
}

/* ---------------- 工作台 ---------------- */
async function pageDashboard() {
    const [overview, charts, todo] = await Promise.all([
        api.get('/api/stats/overview'), api.get('/api/stats/charts'), api.get('/api/stats/todo')
    ]);
    const cards = [
        ['courseCount', '课程数', '▦'], ['assignmentCount', '作业数', '▤'],
        ['submissionCount', '提交总数', '✓'], ['pendingCount', '待批改', '◷'],
        ['gradedCount', '已批改', '✔'], ['returnedCount', '待重交', '↺']
    ];
    const todoHtml = buildTodoHtml(todo);
    document.getElementById('content').innerHTML =
        '<div class="row g-3 mb-3">' + cards.map(c =>
            '<div class="col-6 col-lg-2"><div class="stat-card d-flex justify-content-between align-items-center">' +
            '<div><div class="stat-value">' + (overview[c[0]] || 0) + '</div><div class="stat-label">' + c[1] + '</div></div>' +
            '<div class="stat-icon">' + c[2] + '</div></div></div>').join('') + '</div>' +
        '<div class="card-panel mb-3"><div class="panel-head"><b>✧ AI 工作台助手</b>' +
        '<span class="small text-secondary">用一句话下达意图，助手自动查询、导航、执行可确认的动作</span>' +
        '<button class="btn btn-sm btn-outline-primary" id="agentAuditBtn" style="margin-left:auto">动作记录</button></div>' +
        '<div class="panel-body"><div class="agent-chat">' +
        '<div class="agent-msg-list" id="agentMsgs"></div>' +
        '<div class="agent-quick" id="agentQuick"></div>' +
        '<div class="agent-input-row"><input id="agentInput" type="text" placeholder="例如：我有哪些作业要交？班级学情怎么样？" ' +
        'onkeydown="if(event.key===\'Enter\'){sendAgent();}"/>' +
        '<button class="btn btn-primary btn-sm" id="agentSend">发送</button></div>' +
        '</div></div></div>' +
        '<div class="card-panel mb-3"><div class="panel-head"><b>待办工作台</b>' +
        '<span class="small text-secondary">根据你的角色自动汇总，点击条目可直接处理</span></div>' +
        '<div class="panel-body"><div class="row g-3">' + todoHtml + '</div></div></div>' +
        '<div class="row g-3"><div class="col-lg-6"><div class="card-panel"><div class="panel-head"><b>成绩分布</b></div>' +
        '<div class="panel-body"><div id="chartScore" class="chart-box"></div></div></div></div>' +
        '<div class="col-lg-6"><div class="card-panel"><div class="panel-head"><b>近 30 天提交趋势</b></div>' +
        '<div class="panel-body"><div id="chartTrend" class="chart-box"></div></div></div></div>' +
        '<div class="col-12"><div class="card-panel"><div class="panel-head"><b>各课程作业完成情况</b></div>' +
        '<div class="panel-body"><div id="chartCompletion" class="chart-box"></div></div></div></div></div>';

    document.querySelectorAll('[data-goto]').forEach(el => el.onclick = () => { location.hash = '#/' + el.dataset.goto; });
    initAgent();

    drawChart('chartScore', Object.assign({}, chartBase, {
        tooltip: { trigger: 'axis' },
        xAxis: { type: 'category', data: (charts.scoreDistribution || []).map(x => x.name) },
        yAxis: { type: 'value', minInterval: 1 },
        series: [{ type: 'bar', barWidth: '45%', itemStyle: { color: '#3b6ef6', borderRadius: [5, 5, 0, 0] },
            data: (charts.scoreDistribution || []).map(x => x.value) }]
    }));
    drawChart('chartTrend', Object.assign({}, chartBase, {
        tooltip: { trigger: 'axis' },
        xAxis: { type: 'category', boundaryGap: false, data: (charts.submissionTrend || []).map(x => x.name) },
        yAxis: { type: 'value', minInterval: 1 },
        series: [{ type: 'line', smooth: true, symbolSize: 6, itemStyle: { color: '#18a37a' },
            areaStyle: { color: 'rgba(24,163,122,.12)' }, data: (charts.submissionTrend || []).map(x => x.value) }]
    }));
    drawChart('chartCompletion', Object.assign({}, chartBase, {
        tooltip: { trigger: 'axis' },
        legend: { data: ['应提交人次', '已提交人次', '完成率(%)'], top: 0 },
        xAxis: { type: 'category', data: (charts.completionByCourse || []).map(x => x.name) },
        yAxis: [{ type: 'value', minInterval: 1 }, { type: 'value', max: 100 }],
        series: [
            { name: '应提交人次', type: 'bar', itemStyle: { color: '#a9bdf8' }, data: (charts.completionByCourse || []).map(x => x.total) },
            { name: '已提交人次', type: 'bar', itemStyle: { color: '#3b6ef6' }, data: (charts.completionByCourse || []).map(x => x.submitted) },
            { name: '完成率(%)', type: 'line', yAxisIndex: 1, itemStyle: { color: '#e69138' }, data: (charts.completionByCourse || []).map(x => x.rate) }
        ]
    }));
}

/* ---------------- AI 工作台助手 ---------------- */
let agentHistory = [];
function agentWelcome() {
    const isStudent = (currentUser && currentUser.role) === 'STUDENT';
    return isStudent
        ? '你好！我是你的工作台助手 ✧ 我可以帮你查待办与截止、看学情报告、做相似度自查，或直接打开任意页面。直接告诉我你想做什么吧。'
        : '你好！我是你的工作台助手 ✧ 我可以帮你查待批改、看班级洞察与统计、打开任意页面，也能用一句话发起可确认的写操作（延长截止、改迟交策略、发布作业等）。所有写操作都会先预演、等你确认后执行。';
}
function initAgent() {
    agentHistory = [];
    appendAgentMsg('assistant', agentWelcome(), [], null);
    const isStudent = (currentUser && currentUser.role) === 'STUDENT';
    const quick = isStudent
        ? ['我有哪些作业要交？', '我的学情怎么样？', '打开我的提交']
        : ['有哪些作业要批改？', '系统概况', '班级学情怎么样？', '把第1次作业截止延长3天'];
    const quickBox = document.getElementById('agentQuick');
    quickBox.innerHTML = quick.map(q => '<button type="button" data-q="' + esc(q) + '">' + esc(q) + '</button>').join('');
    quickBox.querySelectorAll('button').forEach(b => b.onclick = () => {
        document.getElementById('agentInput').value = b.dataset.q;
        sendAgent();
    });
    document.getElementById('agentSend').onclick = sendAgent;
    const auditBtn = document.getElementById('agentAuditBtn');
    if (auditBtn) auditBtn.onclick = showAgentAudit;
}
function appendAgentMsg(role, text, cards, source, action) {
    const list = document.getElementById('agentMsgs');
    if (!list) return;
    const el = document.createElement('div');
    el.className = 'agent-msg ' + (role === 'user' ? 'user' : 'assistant');
    const avatar = role === 'user' ? '我' : '✧';
    let cardsHtml = '';
    if (cards && cards.length) {
        cardsHtml = '<div class="agent-cards">' + cards.map(c =>
            '<a class="agent-card" href="#/' + esc(c.goto || 'dashboard') + '"><b>' + esc(c.title) + '</b>' +
            (c.desc ? '<span>· ' + esc(c.desc) + '</span>' : '') + '</a>').join('') + '</div>';
    }
    let actionHtml = '';
    if (action && action.actionId) {
        actionHtml = '<div class="agent-action" data-action-id="' + action.actionId + '">' +
            '<div class="agent-action-head"><b>待确认动作 · ' + esc(action.toolLabel || action.tool) + '</b>' +
            '<span class="agent-action-flag">未执行</span></div>' +
            '<div class="agent-action-body"><div>' + esc(action.summary || '') + '</div>' +
            '<div class="agent-diff"><span>变更前：' + esc(action.before || '（无）') + '</span>' +
            '<span>变更后：' + esc(action.after || '（无）') + '</span></div>' +
            '<div class="agent-action-note">确认前系统未做任何修改 · 凭据 10 分钟内有效 · 来源：' +
            esc(action.source || '本地规则') + '</div></div>' +
            '<div class="agent-action-foot">' +
            '<button type="button" class="btn btn-sm btn-primary" data-confirm="1">确认执行</button>' +
            '<button type="button" class="btn btn-sm btn-outline-secondary" data-confirm="0">取消</button>' +
            '</div></div>';
    }
    const meta = role === 'assistant' && source
        ? '<div class="agent-meta">' + esc(source) + '</div>' : '';
    el.innerHTML = '<div class="agent-avatar">' + avatar + '</div><div><div class="agent-bubble">' +
        esc(text) + '</div>' + actionHtml + cardsHtml + meta + '</div>';
    list.appendChild(el);
    if (actionHtml) {
        const box = el.querySelector('.agent-action');
        box.querySelectorAll('button[data-confirm]').forEach(b => {
            b.onclick = () => execAgentAction(action.actionId, b.dataset.confirm === '1', box);
        });
    }
    list.scrollTop = list.scrollHeight;
    return el;
}

/** 二次确认：confirm=true 才会由服务端执行写操作，凭据一次性消费 */
async function execAgentAction(actionId, confirm, box) {
    box.querySelectorAll('button').forEach(b => { b.disabled = true; });
    try {
        const r = await api.post('/api/agent/execute', { actionId: actionId, confirm: confirm });
        const flag = box.querySelector('.agent-action-flag');
        if (flag) flag.textContent = !confirm ? '已取消' : (r.ok ? '已执行' : '执行失败');
        box.classList.add(confirm && r.ok ? 'agent-action-done' : 'agent-action-cancel');
        appendAgentMsg('assistant', r.reply || (r.ok ? '动作已处理。' : '动作未能执行。'), [], '动作回执');
    } catch (e) {
        box.querySelectorAll('button').forEach(b => { b.disabled = false; });
        appendAgentMsg('assistant', '出错了：' + e.message, [], null);
    }
}

/** 动作审计：预演 → 确认 → 执行全链路留痕 */
async function showAgentAudit() {
    try {
        const rows = await api.get('/api/agent/actions');
        if (!rows || !rows.length) { openModal('Agent 动作审计', '<p class="mb-0 text-secondary">暂无动作记录。</p>'); return; }
        const statusBadge = s => s === 'EXECUTED' ? 'bg-success' : s === 'FAILED' ? 'bg-danger'
            : s === 'CANCELLED' ? 'bg-secondary' : s === 'EXECUTING' ? 'bg-info' : 'bg-warning text-dark';
        const body = '<div class="table-responsive"><table class="table table-sm table-hover align-middle">' +
            '<thead><tr><th>ID</th><th>时间</th><th>发起人</th><th>工具</th><th>指令</th><th>状态</th><th>结果 / 来源</th></tr></thead><tbody>' +
            rows.map(r => '<tr><td>' + r.id + '</td><td class="small">' + esc(r.createTime || '') + '</td>' +
                '<td>' + esc(r.username || '') + '</td><td>' + esc(r.tool || '') + '</td>' +
                '<td class="small">' + esc((r.question || '').slice(0, 30)) + '</td>' +
                '<td><span class="badge ' + statusBadge(r.status) + '">' + esc(r.status || '') + '</span></td>' +
                '<td class="small">' + esc((r.resultDetail || r.summary || '').slice(0, 60)) +
                '<br><span class="text-secondary">' + esc(r.source || '') + '</span></td></tr>').join('') +
            '</tbody></table></div>';
        openModal('Agent 动作审计（预演 → 确认 → 执行）', body);
    } catch (e) { toast(e.message, 'error'); }
}

async function sendAgent() {
    const input = document.getElementById('agentInput');
    const q = (input.value || '').trim();
    if (!q) { toast('请输入你想做的事', 'error'); return; }
    input.value = '';
    appendAgentMsg('user', q, [], null);
    const typing = appendAgentMsg('assistant', '正在思考…', [], null);
    typing.querySelector('.agent-bubble').className = 'agent-bubble agent-typing';
    try {
        const res = await api.post('/api/agent/chat', { question: q, history: agentHistory });
        typing.remove();
        const d = res || {};
        appendAgentMsg('assistant', d.reply || '抱歉，我没有理解你的问题。', d.cards || [], d.source, d.action);
        agentHistory.push({ role: 'user', content: q }, { role: 'assistant', content: d.reply || '' });
        if (agentHistory.length > 12) agentHistory = agentHistory.slice(-12);
    } catch (e) {
        typing.remove();
        appendAgentMsg('assistant', '出错了：' + e.message, [], null);
    }
}

/* ---------------- 课程管理 ---------------- */
async function pageCourses(pageNum) {
    pageNum = pageNum || 1;
    await loadCourseOptions();
    const teachers = await api.get('/api/users/teachers');
    const data = await api.get('/api/courses', { pageNum, pageSize: 8, keyword: $('#cKeyword').val(), semester: $('#cSemester').val() });
    document.getElementById('content').innerHTML =
        '<div class="card-panel"><div class="panel-head"><div class="d-flex gap-2">' +
        '<input id="cKeyword" class="form-control form-control-sm" style="width:220px" placeholder="课程名称 / 编号 / 教师" value="' + esc($('#cKeyword').val() || '') + '">' +
        '<input id="cSemester" class="form-control form-control-sm" style="width:210px" placeholder="学期" value="' + esc($('#cSemester').val() || '') + '">' +
        '<button class="btn btn-primary btn-sm" id="cSearch">查询</button></div>' +
        '<button class="btn btn-success btn-sm" id="cAdd">+ 新增课程</button></div>' +
        '<div class="panel-body"><table class="table table-hover align-middle"><thead><tr><th>ID</th><th>课程名称</th><th>课程编号</th>' +
        '<th>任课教师</th><th>学期</th><th>学分</th><th>状态</th><th>操作</th></tr></thead><tbody>' +
        (data.list.length ? data.list.map(c => '<tr><td>' + c.id + '</td><td><b>' + esc(c.courseName) + '</b></td><td>' + esc(c.courseCode) +
            '</td><td>' + esc(c.teacherName) + '</td><td>' + esc(c.semester) + '</td><td>' + esc(c.credit) + '</td><td>' +
            (c.status === 1 ? '<span class="badge bg-success">开班</span>' : '<span class="badge bg-secondary">停课</span>') +
            '</td><td><button class="btn btn-sm btn-outline-primary btn-edit" data-id="' + c.id + '">编辑</button> ' +
            '<button class="btn btn-sm btn-outline-danger btn-del" data-id="' + c.id + '">删除</button></td></tr>').join('') : emptyRow(8)) +
        '</tbody></table><div id="cPager">' + pager(data.total, pageNum, 8) + '</div></div></div>';
    $('#cSearch').on('click', () => pageCourses(1));
    $('#cAdd').on('click', () => courseForm(null, teachers));
    document.querySelectorAll('.btn-edit').forEach(b => b.onclick = () => {
        courseForm(data.list.find(x => x.id === Number(b.dataset.id)), teachers);
    });
    document.querySelectorAll('.btn-del').forEach(b => b.onclick = () => confirmAction('删除课程',
        '确认删除该课程？其下作业与提交记录可能受影响。', async () => {
            await api.del('/api/courses/' + b.dataset.id); courseOptions = []; toast('已删除'); pageCourses(pageNum);
        }));
    bindPager(document.getElementById('content'), pageCourses);
}
function courseForm(course, teachers) {
    const c = course || {};
    openModal(course ? '编辑课程' : '新增课程',
        '<form id="courseForm"><div class="row g-3">' +
        '<div class="col-6"><label class="form-label">课程名称 *</label><input id="fName" class="form-control" value="' + esc(c.courseName) + '" required></div>' +
        '<div class="col-6"><label class="form-label">课程编号 *</label><input id="fCode" class="form-control" value="' + esc(c.courseCode) + '" required></div>' +
        '<div class="col-6"><label class="form-label">任课教师 *</label><select id="fTeacher" class="form-select">' +
        teachers.map(t => '<option value="' + t.id + '" ' + (c.teacherId === t.id ? 'selected' : '') + '>' + esc(t.realName) + '（' + esc(t.username) + '）</option>').join('') + '</select></div>' +
        '<div class="col-6"><label class="form-label">学期 *</label><input id="fSemester" class="form-control" value="' + esc(c.semester) + '" placeholder="2026-2027学年第一学期" required></div>' +
        '<div class="col-3"><label class="form-label">学分</label><input id="fCredit" type="number" min="1" max="10" class="form-control" value="' + (c.credit || 3) + '"></div>' +
        '<div class="col-3"><label class="form-label">状态</label><select id="fStatus" class="form-select"><option value="1" ' + (c.status !== 0 ? 'selected' : '') + '>开班</option><option value="0" ' + (c.status === 0 ? 'selected' : '') + '>停课</option></select></div>' +
        '<div class="col-12"><label class="form-label">课程简介</label><textarea id="fDesc" class="form-control" rows="3">' + esc(c.description) + '</textarea></div>' +
        '</div></form>',
        '<button class="btn btn-secondary btn-sm" data-bs-dismiss="modal">取消</button><button class="btn btn-primary btn-sm" id="fSave">保存</button>');
    $('#fSave').on('click', async () => {
        try {
            const payload = { courseName: $('#fName').val().trim(), courseCode: $('#fCode').val().trim(),
                teacherId: Number($('#fTeacher').val()), semester: $('#fSemester').val().trim(),
                credit: Number($('#fCredit').val()), status: Number($('#fStatus').val()), description: $('#fDesc').val() };
            if (course) await api.put('/api/courses/' + course.id, payload); else await api.post('/api/courses', payload);
            courseOptions = []; closeModal(); toast('保存成功'); pageCourses();
        } catch (e) { toast(e.message, 'error'); }
    });
}

/* ---------------- 作业管理 ---------------- */
async function pageAssignments(pageNum) {
    pageNum = pageNum || 1;
    await loadCourseOptions();
    const data = await api.get('/api/assignments', { pageNum, pageSize: 8, keyword: $('#aKeyword').val(),
        courseId: $('#aCourse').val(), status: $('#aStatus').val() });
    document.getElementById('content').innerHTML =
        '<div class="card-panel"><div class="panel-head"><div class="d-flex gap-2 flex-wrap">' +
        '<input id="aKeyword" class="form-control form-control-sm" style="width:190px" placeholder="作业标题" value="' + esc($('#aKeyword').val() || '') + '">' +
        '<div style="width:180px">' + courseSelect('aCourse', $('#aCourse').val(), true) + '</div>' +
        '<select id="aStatus" class="form-select form-select-sm" style="width:110px"><option value="">全部状态</option>' +
        '<option value="1" ' + ($('#aStatus').val() === '1' ? 'selected' : '') + '>已发布</option>' +
        '<option value="0" ' + ($('#aStatus').val() === '0' ? 'selected' : '') + '>草稿</option></select>' +
        '<button class="btn btn-primary btn-sm" id="aSearch">查询</button></div>' +
        '<button class="btn btn-success btn-sm" id="aAdd">+ 发布作业</button></div>' +
        '<div class="panel-body"><table class="table table-hover align-middle"><thead><tr><th>ID</th><th>作业标题</th><th>课程</th>' +
        '<th>截止时间</th><th>满分</th><th>提交数</th><th>状态</th><th>操作</th></tr></thead><tbody>' +
        (data.list.length ? data.list.map(a => '<tr><td>' + a.id + '</td><td><b>' + esc(a.title) + '</b></td><td>' + esc(a.courseName) +
            '</td><td>' + fmt(a.deadline) + '</td><td>' + esc(a.maxScore) + '</td><td>' + (a.submittedCount || 0) + '</td><td>' +
            (a.status === 1 ? '<span class="badge bg-success">已发布</span>' : '<span class="badge bg-secondary">草稿</span>') +
            '</td><td><button class="btn btn-sm btn-outline-primary a-edit" data-id="' + a.id + '">编辑</button> ' +
            '<button class="btn btn-sm btn-outline-info a-rubric" data-id="' + a.id + '">评分细则</button> ' +
            '<button class="btn btn-sm btn-outline-success a-plag" data-id="' + a.id + '">查重</button> ' +
            '<button class="btn btn-sm btn-outline-secondary a-toggle" data-id="' + a.id + '" data-status="' + a.status + '">' + (a.status === 1 ? '撤回' : '发布') + '</button> ' +
            '<button class="btn btn-sm btn-outline-danger a-del" data-id="' + a.id + '">删除</button></td></tr>').join('') : emptyRow(8)) +
        '</tbody></table><div id="aPager">' + pager(data.total, pageNum, 8) + '</div></div></div>';
    $('#aSearch').on('click', () => pageAssignments(1));
    $('#aAdd').on('click', () => assignmentForm(null));
    document.querySelectorAll('.a-edit').forEach(b => b.onclick = () => assignmentForm(data.list.find(x => x.id === Number(b.dataset.id))));
    document.querySelectorAll('.a-rubric').forEach(b => b.onclick = () => rubricForm(data.list.find(x => x.id === Number(b.dataset.id))));
    document.querySelectorAll('.a-plag').forEach(b => b.onclick = () => showPlagiarism(b.dataset.id));
    document.querySelectorAll('.a-toggle').forEach(b => b.onclick = async () => {
        try { await api.put('/api/assignments/' + b.dataset.id + '/status', { status: b.dataset.status === '1' ? 0 : 1 }); toast('状态已更新'); pageAssignments(pageNum); }
        catch (e) { toast(e.message, 'error'); }
    });
    document.querySelectorAll('.a-del').forEach(b => b.onclick = () => confirmAction('删除作业', '确认删除该作业及其提交记录？', async () => {
        await api.del('/api/assignments/' + b.dataset.id); toast('已删除'); pageAssignments(pageNum);
    }));
    bindPager(document.getElementById('content'), pageAssignments);
}
function assignmentForm(assignment) {
    const a = assignment || {};
    openModal(assignment ? '编辑作业' : '发布作业',
        '<form id="assignForm"><div class="row g-3">' +
        '<div class="col-7"><label class="form-label">所属课程 *</label>' + courseSelect('fCourse', a.courseId, false) + '</div>' +
        '<div class="col-5"><label class="form-label">状态</label><select id="fAStatus" class="form-select"><option value="1" ' + (a.status !== 0 ? 'selected' : '') + '>直接发布</option><option value="0" ' + (a.status === 0 ? 'selected' : '') + '>保存草稿</option></select></div>' +
        '<div class="col-12"><label class="form-label">作业标题 *</label><input id="fTitle" class="form-control" value="' + esc(a.title) + '" required></div>' +
        '<div class="col-12"><label class="form-label">作业要求</label><textarea id="fADesc" class="form-control" rows="3">' + esc(a.description) + '</textarea></div>' +
        '<div class="col-5"><label class="form-label">截止时间 *</label><input id="fDeadline" type="datetime-local" class="form-control" value="' + toDatetimeLocal(a.deadline) + '" required></div>' +
        '<div class="col-3"><label class="form-label">满分</label><input id="fMax" type="number" min="1" class="form-control" value="' + (a.maxScore || 100) + '"></div>' +
        '<div class="col-4"><label class="form-label">是否允许迟交</label><select id="fLate" class="form-select"><option value="0" ' + (a.allowLate !== 1 ? 'selected' : '') + '>不允许</option><option value="1" ' + (a.allowLate === 1 ? 'selected' : '') + '>允许</option></select></div>' +
        '<div class="col-4"><label class="form-label">迟交扣分</label><input id="fLatePenalty" type="number" min="0" step="0.5" class="form-control" value="' + (a.latePenalty || 0) + '" placeholder="允许迟交时扣除"></div>' +
        '<div class="col-12"><label class="form-label">提交形式要求</label><input id="fReq" class="form-control" value="' + esc(a.requirement) + '" placeholder="如：ZIP 压缩包 + PDF 报告"></div>' +
        '</div></form>',
        '<button class="btn btn-secondary btn-sm" data-bs-dismiss="modal">取消</button><button class="btn btn-primary btn-sm" id="fASave">保存</button>');
    $('#fASave').on('click', async () => {
        try {
            const payload = { courseId: Number($('#fCourse').val()), title: $('#fTitle').val().trim(),
                description: $('#fADesc').val(), deadline: fromDatetimeLocal($('#fDeadline').val()),
                maxScore: Number($('#fMax').val()), allowLate: Number($('#fLate').val()),
                latePenalty: Number($('#fLatePenalty').val() || 0),
                requirement: $('#fReq').val(), status: Number($('#fAStatus').val()) };
            if (assignment) await api.put('/api/assignments/' + assignment.id, payload); else await api.post('/api/assignments', payload);
            closeModal(); toast('保存成功'); pageAssignments();
        } catch (e) { toast(e.message, 'error'); }
    });
}

/* ---------------- 教师/管理员：提交批改 ---------------- */
async function pageSubmissions(pageNum) {
    pageNum = pageNum || 1;
    await loadAssignmentOptions();
    const data = await api.get('/api/submissions', { pageNum, pageSize: 8, assignmentId: $('#sAssignment').val(),
        status: $('#sStatus').val(), keyword: $('#sKeyword').val() });
    document.getElementById('content').innerHTML =
        '<div class="card-panel"><div class="panel-head"><div class="d-flex gap-2 flex-wrap">' +
        '<div style="width:250px">' + assignmentSelect('sAssignment', $('#sAssignment').val(), true) + '</div>' +
        '<select id="sStatus" class="form-select form-select-sm" style="width:120px"><option value="">全部状态</option>' +
        Object.keys(STATUS).map(k => '<option value="' + k + '" ' + ($('#sStatus').val() === k ? 'selected' : '') + '>' + STATUS[k] + '</option>').join('') + '</select>' +
        '<input id="sKeyword" class="form-control form-control-sm" style="width:180px" placeholder="学生姓名/学号" value="' + esc($('#sKeyword').val() || '') + '">' +
        '<button class="btn btn-primary btn-sm" id="sSearch">查询</button></div>' +
        '<button class="btn btn-outline-success btn-sm" id="sExport">导出成绩 CSV</button></div>' +
        '<div class="panel-body"><table class="table table-hover align-middle"><thead><tr><th>ID</th><th>课程 / 作业</th><th>学生</th>' +
        '<th>提交时间</th><th>状态</th><th>分数</th><th>迟交</th><th>重交</th><th>操作</th></tr></thead><tbody>' +
        (data.list.length ? data.list.map(s => '<tr><td>' + s.id + '</td><td><b>' + esc(s.assignmentTitle) + '</b><br><small class="text-secondary">' + esc(s.courseName) + '</small></td>' +
            '<td>' + esc(s.studentName) + '<br><small class="text-secondary">' + esc(s.studentNo) + ' ' + esc(s.className || '') + '</small></td>' +
            '<td>' + fmt(s.submitTime) + '</td><td>' + statusBadge(s.status) + '</td><td>' + (s.score === null ? '-' : s.score) + '</td><td>' +
            (s.isLate === 1 ? '<span class="badge bg-danger">迟交</span>' : '<span class="badge bg-light border">按时</span>') +
            '</td><td>' + s.resubmitCount + '</td>' +
            '<td><button class="btn btn-sm btn-outline-primary s-view" data-id="' + s.id + '">查看</button> ' +
            '<button class="btn btn-sm btn-outline-success s-grade" data-id="' + s.id + '">批改</button> ' +
            (s.filePath ? '<a class="btn btn-sm btn-outline-secondary" href="/api/files/download/' + s.id + '">下载</a> ' : '') +
            (currentUser.role === 'ADMIN' ? '<button class="btn btn-sm btn-outline-danger s-del" data-id="' + s.id + '">删除</button>' : '') +
            '</td></tr>').join('') : emptyRow(9)) +
        '</tbody></table><div id="sPager">' + pager(data.total, pageNum, 8) + '</div></div></div>';
    $('#sSearch').on('click', () => pageSubmissions(1));
    $('#sExport').on('click', () => location.href = '/api/submissions/export.csv');
    document.querySelectorAll('.s-view').forEach(b => b.onclick = async () => {
        try { const s = await api.get('/api/submissions/' + b.dataset.id);
            openModal('提交详情', '<div class="mb-2"><b>作业：</b>' + esc(s.assignmentTitle) + '　<b>学生：</b>' + esc(s.studentName) +
                '　' + statusBadge(s.status) + '</div><hr><p class="mb-2"><b>提交内容：</b></p><div style="white-space:pre-wrap;background:#f7f9fc;padding:12px;border-radius:8px">' + esc(s.content || '（无正文）') + '</div>' +
                '<p class="mt-3 mb-1"><b>教师评语：</b>' + esc(s.feedback || '暂无') + '</p>');
        } catch (e) { toast(e.message, 'error'); }
    });
    document.querySelectorAll('.s-grade').forEach(b => b.onclick = async () => {
        try { const s = await api.get('/api/submissions/' + b.dataset.id); gradeForm(s, pageNum); }
        catch (e) { toast(e.message, 'error'); }
    });
    document.querySelectorAll('.s-del').forEach(b => b.onclick = () => confirmAction('删除提交', '确认删除该提交记录？', async () => {
        await api.del('/api/submissions/' + b.dataset.id); toast('已删除'); pageSubmissions(pageNum);
    }));
    bindPager(document.getElementById('content'), pageSubmissions);
}
async function gradeForm(s, pageNum) {
    let rubric = [];
    try { rubric = await api.get('/api/rubric/scores', { submissionId: s.id }); } catch (e) { rubric = []; }
    const lateTip = s.isLate === 1
        ? '<div class="alert alert-danger py-2 small mb-3">该生为<b>迟交</b>，批改时将按作业设置的迟交扣分自动扣除。</div>' : '';
    const rubricHtml = rubric.length
        ? '<div class="mb-3"><label class="form-label"><b>评分细则逐项打分</b>（自动汇总为总分）</label>' +
          '<div class="rubric-box">' + rubric.map(r =>
            '<div class="d-flex align-items-center gap-2 mb-2"><span class="flex-grow-1">' + esc(r.itemName) +
            '<small class="text-secondary">（满分 ' + esc(r.maxScore) + '）</small></span>' +
            '<input type="number" min="0" max="' + esc(r.maxScore) + '" step="0.5" class="form-control form-control-sm rubric-input" ' +
            'style="width:90px" data-id="' + esc(r.itemId) + '" value="' + esc(r.score) + '"></div>').join('') +
          '</div></div>' : '';
    openModal('批改作业 - ' + esc(s.studentName),
        '<div class="mb-3 small text-secondary">作业：' + esc(s.assignmentTitle) + '　提交时间：' + fmt(s.submitTime) + '</div>' +
        lateTip +
        '<div class="mb-3" style="white-space:pre-wrap;background:#f7f9fc;padding:12px;border-radius:8px">' + esc(s.content || '（无正文）') + '</div>' +
        (s.filePath ? '<p class="mb-3"><a href="/api/files/download/' + s.id + '">下载附件：' + esc(s.fileName) + '</a></p>' : '') +
        rubricHtml +
        '<div class="row g-3"><div class="col-4"><label class="form-label">批改结果</label><select id="gStatus" class="form-select">' +
        '<option value="GRADED">通过并给分</option><option value="RETURNED">退回重交</option></select></div>' +
        '<div class="col-4"><label class="form-label">分数' + (rubric.length ? '（细则自动汇总）' : '') + '</label>' +
        '<input id="gScore" type="number" min="0" step="0.5" class="form-control" value="' + (s.score === null ? 90 : s.score) + '" ' + (rubric.length ? 'readonly' : '') + '></div>' +
        '<div class="col-12"><label class="form-label d-flex justify-content-between align-items-center">教师评语 *' +
        '<button class="btn btn-sm btn-outline-primary" id="gAi" type="button">✧ AI 生成评语草稿</button></label>' +
        '<div id="gAiBox" class="small text-secondary mb-1" style="display:none"></div>' +
        '<textarea id="gFeedback" class="form-control" rows="3">' + esc(s.feedback) + '</textarea></div></div>',
        '<button class="btn btn-secondary btn-sm" data-bs-dismiss="modal">取消</button><button class="btn btn-primary btn-sm" id="gSave">提交批改</button>');
    $('#gStatus').on('change', () => { $('#gScore').disabled = $('#gStatus').val() === 'RETURNED'; });
    $('#gAi').on('click', async () => {
        const btn = $('#gAi');
        const original = btn.innerHTML;
        btn.disabled = true; btn.textContent = '生成中...';
        try {
            const scores = rubric.map(r => ({ itemId: Number(r.itemId), score: Number(document.querySelector('.rubric-input[data-id="' + r.itemId + '"]')?.value || 0) }));
            const ai = await api.post('/api/ai/feedback/' + s.id, { rubricScores: scores });
            const box = document.getElementById('gAiBox');
            if (!box) {
                $('#gFeedback').before('<div id="gAiBox" class="alert alert-light border py-2 small mb-2"></div>');
            }
            const html = '<div><b>✧ AI 评语草稿</b> <span class="badge bg-light text-secondary border">' + esc(ai.source) + '</span></div>' +
                '<div style="white-space:pre-wrap;margin-top:6px">' + esc(ai.draft) + '</div>' +
                '<div class="mt-2 d-flex gap-2"><button class="btn btn-sm btn-success" id="gAiApply">采纳到评语框</button>' +
                '<button class="btn btn-sm btn-outline-secondary" id="gAiAppend">追加到评语框</button></div>';
            const target = document.getElementById('gAiBox');
            target.innerHTML = html; target.style.display = 'block';
            $('#gAiApply').on('click', () => { $('#gFeedback').val(ai.draft); toast('已采纳 AI 草稿，可继续修改'); });
            $('#gAiAppend').on('click', () => {
                const cur = $('#gFeedback').val().trim();
                $('#gFeedback').val(cur ? cur + '\n' + ai.draft : ai.draft);
                toast('已追加 AI 评语');
            });
            if (ai.suggestedScore !== null && ai.suggestedScore !== undefined && !rubric.length) {
                $('#gScore').val(ai.suggestedScore);
            }
        } catch (e) { toast(e.message, 'error'); }
        finally { btn.disabled = false; btn.innerHTML = original; }
    });
    document.querySelectorAll('.rubric-input').forEach(inp => inp.oninput = () => {
        let sum = 0;
        document.querySelectorAll('.rubric-input').forEach(x => sum += Number(x.value || 0));
        $('#gScore').val(sum.toFixed(2));
    });
    $('#gSave').on('click', async () => {
        try {
            const body = {
                score: $('#gStatus').val() === 'RETURNED' ? null : Number($('#gScore').val()),
                status: $('#gStatus').val(), feedback: $('#gFeedback').val()
            };
            if (rubric.length && $('#gStatus').val() === 'GRADED') {
                body.rubricScores = Array.from(document.querySelectorAll('.rubric-input'))
                    .map(x => ({ itemId: Number(x.dataset.id), score: Number(x.value || 0) }));
            }
            await api.put('/api/submissions/' + s.id + '/grade', body);
            closeModal(); toast('批改已保存'); pageSubmissions(pageNum);
        } catch (e) { toast(e.message, 'error'); }
    });
}

/* ---------------- 学生：查看作业 / 提交 / 我的提交 ---------------- */
async function pageAvailable(pageNum) {
    pageNum = pageNum || 1;
    await loadCourseOptions();
    const data = await api.get('/api/assignments', { pageNum, pageSize: 8, keyword: $('#vKeyword').val() });
    document.getElementById('content').innerHTML =
        '<div class="card-panel"><div class="panel-head"><div class="d-flex gap-2">' +
        '<input id="vKeyword" class="form-control form-control-sm" style="width:240px" placeholder="搜索作业标题" value="' + esc($('#vKeyword').val() || '') + '">' +
        '<button class="btn btn-primary btn-sm" id="vSearch">查询</button></div><span class="small text-secondary">共 ' + data.total + ' 份作业</span></div>' +
        '<div class="panel-body"><div class="row g-3">' +
        (data.list.length ? data.list.map(a => '<div class="col-md-6"><div class="card h-100"><div class="card-body">' +
            '<div class="d-flex justify-content-between"><h6 class="card-title mb-1">' + esc(a.title) + '</h6>' +
            (a.submitted ? '<span class="badge bg-success">已提交</span>' : '<span class="badge bg-primary">待提交</span>') + '</div>' +
            '<div class="small text-secondary mb-2">' + esc(a.courseName) + '　截止：' + fmt(a.deadline) + '</div>' +
            (new Date(a.deadline.replace(' ', 'T')) < new Date()
                ? (a.allowLate === 1
                    ? '<div class="small text-danger mb-2">已截止 · 允许迟交（将扣 ' + esc(a.latePenalty || 0) + ' 分）</div>'
                    : '<div class="small text-danger mb-2">已截止 · 不可提交</div>')
                : '') +
            '<p class="card-text small" style="min-height:40px">' + esc((a.description || '').substring(0, 90)) + '</p>' +
            '<button class="btn btn-sm btn-outline-primary v-detail" data-id="' + a.id + '">查看详情</button> ' +
            (a.submitted ? '' : '<button class="btn btn-sm btn-primary v-submit" data-id="' + a.id + '">提交作业</button>') +
            '</div></div></div>').join('') : '<div class="col-12 empty">暂无作业</div>') +
        '</div><div id="vPager">' + pager(data.total, pageNum, 8) + '</div></div></div>';
    $('#vSearch').on('click', () => pageAvailable(1));
    document.querySelectorAll('.v-detail').forEach(b => b.onclick = async () => {
        try { const a = await api.get('/api/assignments/' + b.dataset.id);
            openModal(esc(a.title), '<p><b>课程：</b>' + esc(a.courseName) + '</p><p><b>截止时间：</b>' + fmt(a.deadline) +
                '</p><p><b>提交要求：</b>' + esc(a.requirement || '无') + '</p><hr><p style="white-space:pre-wrap">' + esc(a.description || '无') + '</p>');
        } catch (e) { toast(e.message, 'error'); }
    });
    document.querySelectorAll('.v-submit').forEach(b => b.onclick = () => submitForm(data.list.find(x => x.id === Number(b.dataset.id)), pageNum));
    bindPager(document.getElementById('content'), pageAvailable);
}
function submitForm(assignment, pageNum) {
    openModal('提交作业 - ' + esc(assignment.title),
        '<div class="mb-3"><label class="form-label">作业内容 / 说明</label>' +
        '<textarea id="subContent" class="form-control" rows="7" placeholder="可粘贴作业正文，或仅上传附件"></textarea></div>' +
        '<div class="mb-3"><label class="form-label">附件（ZIP / PDF / DOCX / 图片等，≤20MB）</label>' +
        '<input id="subFile" type="file" class="form-control"></div>' +
        '<div class="d-flex align-items-center gap-2 mb-2"><button class="btn btn-sm btn-outline-warning" id="btnSimilarity">内容相似度自查</button>' +
        '<span class="small text-secondary">提交前检测与已有作业的相似程度</span></div><div id="similarityResult"></div>',
        '<button class="btn btn-secondary btn-sm" data-bs-dismiss="modal">取消</button><button class="btn btn-primary btn-sm" id="subSave">确认提交</button>');
    $('#btnSimilarity').on('click', async () => {
        try {
            const list = await api.post('/api/submissions/similarity', { assignmentId: assignment.id, content: $('#subContent').val() });
            $('#similarityResult').innerHTML = list.length
                ? list.map(x => '<div class="similarity-item">与 ' + esc(x.studentName) + ' 的提交相似度约 <b>' + x.similarity + '%</b>，建议检查引用与原创性。</div>').join('')
                : '<div class="small text-success">未发现明显相似内容。</div>';
        } catch (e) { toast(e.message, 'error'); }
    });
    $('#subSave').on('click', async () => {
        try {
            const fd = new FormData();
            fd.append('assignmentId', assignment.id);
            fd.append('content', $('#subContent').val());
            const file = $('#subFile').get(0).files[0];
            if (file) fd.append('file', file);
            await api.upload('/api/submissions/submit', fd);
            closeModal(); toast('提交成功'); if (pageNum) pageNum(); else pageMySubs();
        } catch (e) { toast(e.message, 'error'); }
    });
}
async function pageMySubs(pageNum) {
    pageNum = pageNum || 1;
    const data = await api.get('/api/submissions', { pageNum, pageSize: 8, status: $('#mStatus').val() });
    document.getElementById('content').innerHTML =
        '<div class="card-panel"><div class="panel-head"><div class="d-flex gap-2">' +
        '<select id="mStatus" class="form-select form-select-sm" style="width:150px"><option value="">全部状态</option>' +
        Object.keys(STATUS).map(k => '<option value="' + k + '" ' + ($('#mStatus').val() === k ? 'selected' : '') + '>' + STATUS[k] + '</option>').join('') + '</select>' +
        '<button class="btn btn-primary btn-sm" id="mSearch">查询</button></div>' +
        '<button class="btn btn-outline-success btn-sm" id="mExport">导出成绩 CSV</button></div>' +
        '<div class="panel-body"><table class="table table-hover align-middle"><thead><tr><th>作业</th><th>提交时间</th><th>状态</th><th>分数</th><th>评语</th><th>操作</th></tr></thead><tbody>' +
        (data.list.length ? data.list.map(s => '<tr><td><b>' + esc(s.assignmentTitle) + '</b><br><small class="text-secondary">' + esc(s.courseName) + '</small></td>' +
            '<td>' + fmt(s.submitTime) + '</td><td>' + statusBadge(s.status) + '</td><td>' + (s.score === null ? '-' : s.score) + '</td>' +
            '<td style="max-width:260px">' + esc((s.feedback || '-').substring(0, 60)) + '</td><td>' +
            (s.filePath ? '<a class="btn btn-sm btn-outline-secondary" href="/api/files/download/' + s.id + '">下载</a> ' : '') +
            (s.status === 'RETURNED' ? '<button class="btn btn-sm btn-primary m-re" data-id="' + s.id + '">重交</button> ' : '') +
            (s.status === 'SUBMITTED' ? '<button class="btn btn-sm btn-outline-danger m-del" data-id="' + s.id + '">撤销</button>' : '') +
            '</td></tr>').join('') : emptyRow(6)) + '</tbody></table><div id="mPager">' + pager(data.total, pageNum, 8) + '</div></div></div>';
    $('#mSearch').on('click', () => pageMySubs(1));
    $('#mExport').on('click', () => location.href = '/api/submissions/export.csv');
    document.querySelectorAll('.m-re').forEach(b => b.onclick = async () => {
        try {
            const s = await api.get('/api/submissions/' + b.dataset.id);
            const assignment = await api.get('/api/assignments/' + s.assignmentId);
            submitForm(assignment, pageNum);
        } catch (e) { toast(e.message, 'error'); }
    });
    document.querySelectorAll('.m-del').forEach(b => b.onclick = () => confirmAction('撤销提交', '确认撤销该次提交？', async () => {
        await api.del('/api/submissions/' + b.dataset.id); toast('已撤销'); pageMySubs(pageNum);
    }));
    bindPager(document.getElementById('content'), pageMySubs);
}

/* ---------------- 评分细则配置 ---------------- */
async function rubricForm(assignment) {
    if (!assignment) { toast('请先选择作业', 'error'); return; }
    let items = [];
    try { items = await api.get('/api/rubric/items', { assignmentId: assignment.id }); } catch (e) { items = []; }
    const rowHtml = (it) =>
        '<div class="rubric-row d-flex align-items-center gap-2 mb-2">' +
        '<input class="form-control form-control-sm r-name" style="flex:1" placeholder="评分项名称" value="' + esc(it ? it.itemName : '') + '">' +
        '<input type="number" min="0" step="0.5" class="form-control form-control-sm r-score" style="width:100px" placeholder="满分" value="' + (it ? esc(it.maxScore) : '') + '">' +
        '<button class="btn btn-sm btn-outline-danger r-remove" title="删除">×</button></div>';
    openModal('评分细则 - ' + esc(assignment.title),
        '<div class="alert alert-info py-2 small">各评分项满分之和必须等于作业满分 <b>' + esc(assignment.maxScore) + '</b> 分。当前合计：<b id="rubricSum">0</b> 分。</div>' +
        '<div id="rubricRows">' + (items.length ? items.map(rowHtml).join('') : rowHtml(null)) + '</div>' +
        '<button class="btn btn-sm btn-outline-primary" id="rubricAdd">+ 添加评分项</button>',
        '<button class="btn btn-secondary btn-sm" data-bs-dismiss="modal">取消</button><button class="btn btn-primary btn-sm" id="rubricSave">保存细则</button>');
    const sum = () => {
        let s = 0;
        document.querySelectorAll('.r-score').forEach(x => s += Number(x.value || 0));
        $('#rubricSum').textContent = s.toFixed(2);
    };
    $('#rubricAdd').on('click', () => { $('#rubricRows').insertAdjacentHTML('beforeend', rowHtml(null)); });
    document.querySelectorAll('.r-remove').forEach(b => b.onclick = () => {
        if (document.querySelectorAll('.rubric-row').length > 1) { b.closest('.rubric-row').remove(); sum(); }
    });
    document.querySelectorAll('.r-score').forEach(x => x.oninput = sum);
    sum();
    $('#rubricSave').on('click', async () => {
        try {
            const rows = Array.from(document.querySelectorAll('.rubric-row'));
            const list = rows.map(r => ({
                itemName: r.querySelector('.r-name').value.trim(),
                maxScore: Number(r.querySelector('.r-score').value || 0),
                sortNo: rows.indexOf(r)
            }));
            await api.put('/api/rubric/items', { assignmentId: assignment.id, items: list });
            closeModal(); toast('评分细则已保存'); pageAssignments();
        } catch (e) { toast(e.message, 'error'); }
    });
}

/* ---------------- 全班查重报告 ---------------- */
async function pagePlagiarism() {
    await loadAssignmentOptions();
    const id = $('#pAssignment').val();
    document.getElementById('content').innerHTML =
        '<div class="card-panel mb-3"><div class="panel-head"><div class="d-flex gap-2 flex-wrap">' +
        '<div style="width:320px">' + assignmentSelect('pAssignment', id, false) + '</div>' +
        '<button class="btn btn-primary btn-sm" id="pRun">生成查重报告</button></div>' +
        '<span class="small text-secondary">基于中文二元组 Jaccard 相似度，两两比对同一作业的正文</span></div></div>' +
        '<div id="pResult"><div class="card-panel"><div class="panel-body empty py-5">请选择作业并点击「生成查重报告」</div></div></div>';
    $('#pRun').on('click', () => showPlagiarism($('#pAssignment').val()));
}
async function showPlagiarism(assignmentId) {
    if (!assignmentId) { toast('请先选择作业', 'error'); return; }
    const box = document.getElementById('pResult') || document.getElementById('modalBody');
    if (box) box.innerHTML = '<div class="card-panel"><div class="panel-body text-center py-5">正在比对，请稍候…</div></div>';
    try {
        const r = await api.get('/api/submissions/plagiarism', { assignmentId });
        const pairs = r.pairs || [];
        const names = (r.submissions || []).map(s => s.studentName || ('提交' + s.id));
        const matrix = r.matrix || [];
        const html =
            '<div class="card-panel mb-3"><div class="panel-head"><b>查重概览</b></div><div class="panel-body">' +
            '<div class="row g-3">' +
            '<div class="col-md-3"><div class="stat-card"><div class="stat-value">' + (r.submissions || []).length + '</div><div class="stat-label">参与比对提交</div></div></div>' +
            '<div class="col-md-3"><div class="stat-card"><div class="stat-value">' + matrix.length + '</div><div class="stat-label">比对总对数</div></div></div>' +
            '<div class="col-md-3"><div class="stat-card"><div class="stat-value text-danger">' + pairs.length + '</div><div class="stat-label">疑似相似对（≥' + r.threshold + '%）</div></div></div>' +
            '<div class="col-md-3"><div class="stat-card"><div class="stat-value">' + (pairs.length ? pairs[0].similarity : 0) + '%</div><div class="stat-label">最高相似度</div></div></div>' +
            '</div></div></div>' +
            '<div class="card-panel"><div class="panel-head"><b>疑似相似配对</b></div><div class="panel-body">' +
            (pairs.length ? '<table class="table table-hover"><thead><tr><th>学生 A</th><th>学生 B</th><th>相似度</th><th>风险</th><th>操作</th></tr></thead><tbody>' +
                pairs.map(p => '<tr><td>' + esc(p.nameA) + '</td><td>' + esc(p.nameB) + '</td>' +
                    '<td><b class="' + (p.similarity >= 70 ? 'text-danger' : 'text-warning') + '">' + p.similarity + '%</b></td>' +
                    '<td>' + (p.similarity >= 70 ? '<span class="badge bg-danger">高度疑似</span>' : '<span class="badge bg-warning text-dark">需关注</span>') + '</td>' +
                    '<td><button class="btn btn-sm btn-outline-primary p-cmp" data-a="' + esc(p.contentA) + '" data-b="' + esc(p.contentB) + '">对比正文</button></td></tr>').join('') +
                '</tbody></table>' : '<div class="empty py-3">未发现达到阈值的相似提交</div>') +
            '</div></div>' +
            (names.length ? '<div class="card-panel mt-3"><div class="panel-head"><b>相似度分布图</b></div>' +
                '<div class="panel-body"><div id="plagChart" class="chart-box" style="height:320px"></div></div></div>' : '');
        if (document.getElementById('content') && box === document.getElementById('pResult')) {
            document.getElementById('pResult').innerHTML = html;
            document.getElementById('pAssignment').value = assignmentId;
        } else {
            openModal('查重报告', html);
        }
        document.querySelectorAll('.p-cmp').forEach(btn => btn.onclick = () => openModal('正文对比',
            '<div class="row g-3"><div class="col-md-6"><h6>提交 A</h6><div class="review-content" style="white-space:pre-wrap;background:#f7f9fc;padding:12px;border-radius:8px">' + esc(btn.dataset.a) + '</div></div>' +
            '<div class="col-md-6"><h6>提交 B</h6><div class="review-content" style="white-space:pre-wrap;background:#f7f9fc;padding:12px;border-radius:8px">' + esc(btn.dataset.b) + '</div></div></div>'));
        if (document.getElementById('plagChart') && typeof echarts !== 'undefined') {
            disposeCharts();
            const pts = matrix.map(m => [m.a, m.b, m.similarity]);
            drawChart('plagChart', Object.assign({}, chartBase, {
                tooltip: { formatter: p => '相似度 ' + p.value[2] + '%' },
                xAxis: { type: 'category', data: names },
                yAxis: { type: 'category', data: names },
                series: [{ type: 'heatmap', data: pts, label: { show: false },
                    itemStyle: { borderColor: '#fff', borderWidth: 1 },
                    visualMap: { min: 0, max: 100, calculable: true, orient: 'vertical', right: 0, top: 'center',
                        inRange: { color: ['#eef2ff', '#a9bdf8', '#e69138', '#d64545'] } } }]
            }));
        }
    } catch (e) { toast(e.message, 'error'); }
}

/* ---------------- 成绩分析 ---------------- */
async function pageGrades() {
    await loadCourseOptions();
    const cid = $('#gradeCourse').val();
    const charts = await api.get('/api/stats/charts', { courseId: cid });
    const rows = charts.gradeSummary || [];
    document.getElementById('content').innerHTML =
        '<div class="card-panel mb-3"><div class="panel-head"><div class="d-flex gap-2">' +
        '<div style="width:240px">' + courseSelect('gradeCourse', cid, true) + '</div>' +
        '<button class="btn btn-primary btn-sm" id="gradeSearch">查询</button></div>' +
        '<button class="btn btn-outline-success btn-sm" id="gradeExport">导出成绩 CSV</button></div>' +
        '<div class="panel-body"><div class="row g-3"><div class="col-lg-6"><div id="gradeDist" class="chart-box"></div></div>' +
        '<div class="col-lg-6"><div id="gradeComplete" class="chart-box"></div></div></div></div></div>' +
        '<div class="card-panel"><div class="panel-head"><b>学生成绩汇总</b></div><div class="panel-body"><table class="table table-hover"><thead>' +
        '<tr><th>学号</th><th>姓名</th><th>已提交</th><th>已批改</th><th>平均分</th><th>最高分</th></tr></thead><tbody>' +
        (rows.length ? rows.map(r => '<tr><td>' + esc(r.studentNo) + '</td><td>' + esc(r.studentName) + '</td><td>' + r.submittedCount +
            '</td><td>' + r.gradedCount + '</td><td><b>' + Number(r.avgScore || 0).toFixed(1) + '</b></td><td>' + esc(r.maxScore) + '</td></tr>').join('')
            : emptyRow(6, '暂无批改成绩')) + '</tbody></table></div></div>';
    $('#gradeSearch').on('click', pageGrades);
    $('#gradeExport').on('click', () => location.href = '/api/submissions/export.csv?courseId=' + (cid || ''));
    drawChart('gradeDist', Object.assign({}, chartBase, {
        title: { text: '成绩分布', left: 'center', textStyle: { fontSize: 14 } },
        tooltip: { trigger: 'axis' },
        xAxis: { type: 'category', data: (charts.scoreDistribution || []).map(x => x.name) },
        yAxis: { type: 'value', minInterval: 1 },
        series: [{ type: 'bar', barWidth: '45%', itemStyle: { color: '#3b6ef6', borderRadius: [5, 5, 0, 0] },
            data: (charts.scoreDistribution || []).map(x => x.value) }]
    }));
    drawChart('gradeComplete', Object.assign({}, chartBase, {
        title: { text: '课程作业完成率(%)', left: 'center', textStyle: { fontSize: 14 } },
        tooltip: { trigger: 'axis' },
        xAxis: { type: 'category', data: (charts.completionByCourse || []).map(x => x.name) },
        yAxis: { type: 'value', max: 100 },
        series: [{ type: 'bar', barWidth: '40%', itemStyle: { color: '#18a37a', borderRadius: [5, 5, 0, 0] },
            data: (charts.completionByCourse || []).map(x => x.rate) }]
    }));
}

/* ---------------- AI 助教：学生学情报告 ---------------- */
async function pageAiReport() {
    const r = await api.get('/api/ai/report');
    if (r.empty) {
        document.getElementById('content').innerHTML =
            '<div class="card-panel"><div class="panel-body text-center text-secondary py-5">' +
            '<div style="font-size:40px">✧</div><p class="mt-3">' + esc(r.message) + '</p></div></div>';
        return;
    }
    const dims = r.dimensions || [];
    document.getElementById('content').innerHTML =
        '<div class="card-panel"><div class="panel-head"><div><b>✧ 我的学情报告</b>' +
        '<span class="badge bg-light text-secondary border ms-2">' + esc(r.source) + '</span></div></div>' +
        '<div class="panel-body"><p class="text-secondary small mb-3">' + esc(r.summary) + '</p>' +
        '<div class="row g-3">' +
        '<div class="col-lg-5"><div id="aiRadar" class="chart-box" style="height:320px"></div></div>' +
        '<div class="col-lg-7"><div id="aiTrend" class="chart-box" style="height:320px"></div></div></div>' +
        '<div class="row g-3 mt-1">' +
        '<div class="col-md-3"><div class="border rounded p-3 text-center"><div class="text-secondary small">已批改作业</div><div class="fs-4 fw-bold">' + r.gradedCount + '</div></div></div>' +
        '<div class="col-md-3"><div class="border rounded p-3 text-center"><div class="text-secondary small">平均得分</div><div class="fs-4 fw-bold">' + r.avgScore + '</div></div></div>' +
        '<div class="col-md-3"><div class="border rounded p-3 text-center"><div class="text-secondary small">按时提交率</div><div class="fs-4 fw-bold">' + r.onTimeRate + '%</div></div></div>' +
        '<div class="col-md-3"><div class="border rounded p-3 text-center"><div class="text-secondary small">平均相似度</div><div class="fs-4 fw-bold">' + r.avgSimilarity + '%</div></div></div>' +
        '</div></div></div>' +
        '<div class="card-panel mt-3"><div class="panel-head"><b>个性化提升建议</b></div><div class="panel-body">' +
        '<ol class="mb-0">' + (r.advice || []).map(x => '<li class="mb-2">' + esc(x) + '</li>').join('') + '</ol>' +
        '<div class="alert alert-light border small mt-3 mb-0">说明：本报告由本地规则引擎基于你的作业数据自动分析生成，仅供学习参考，不作为成绩评定依据。</div>' +
        '</div></div>';
    drawChart('aiRadar', Object.assign({}, chartBase, {
        title: { text: '五维能力画像', left: 'center', textStyle: { fontSize: 14 } },
        radar: { indicator: dims.map(d => ({ name: d.name, max: 100 })), radius: '62%' },
        series: [{ type: 'radar', areaStyle: { color: 'rgba(59,110,246,.25)' },
            lineStyle: { color: '#3b6ef6' }, itemStyle: { color: '#3b6ef6' },
            data: [{ value: dims.map(d => d.value), name: '我的能力' }] }]
    }));
    drawChart('aiTrend', Object.assign({}, chartBase, {
        title: { text: '作业得分率趋势（%）', left: 'center', textStyle: { fontSize: 14 } },
        tooltip: { trigger: 'axis' },
        xAxis: { type: 'category', data: (r.trend || []).map(x => x.name), axisLabel: { rotate: 20 } },
        yAxis: { type: 'value', max: 100 },
        series: [{ type: 'line', smooth: true, symbolSize: 8, itemStyle: { color: '#18a37a' },
            areaStyle: { color: 'rgba(24,163,122,.12)' }, data: (r.trend || []).map(x => x.score) }]
    }));
}

/* ---------------- AI 助教：教师班级共性洞察 ---------------- */
async function pageAiInsights() {
    await loadCourseOptions();
    const cid = $('#aiCourse').val();
    const r = await api.get('/api/ai/class-insights', { courseId: cid });
    const items = r.items || [];
    document.getElementById('content').innerHTML =
        '<div class="card-panel"><div class="panel-head"><div class="d-flex gap-2 align-items-center">' +
        '<b>✧ 班级共性洞察</b><span class="badge bg-light text-secondary border">' + esc(r.source) + '</span>' +
        '<div style="width:220px">' + courseSelect('aiCourse', cid, true) + '</div>' +
        '<button class="btn btn-primary btn-sm" id="aiInsightSearch">查询</button></div></div>' +
        '<div class="panel-body">' +
        (items.length
            ? '<div class="table-responsive"><table class="table table-hover align-middle"><thead><tr>' +
              '<th>评分维度</th><th>平均得分率</th><th>样本数</th><th>情况</th></tr></thead><tbody>' +
              items.map(x => {
                const rate = Number(x.avgRate || 0);
                return '<tr><td>' + esc(x.itemName) + '</td><td>' + rate + '%</td><td>' + x.sampleCount + '</td><td>' +
                    (rate < 75 ? '<span class="badge bg-danger">薄弱</span>' : rate < 85 ? '<span class="badge bg-warning text-dark">待提升</span>' : '<span class="badge bg-success">良好</span>') +
                    '</td></tr>';
              }).join('') + '</tbody></table></div>'
            : '<div class="text-center text-secondary py-4">暂无评分细则数据。请先在「作业管理」中为作业配置评分细则并完成批改。</div>') +
        '<div class="alert alert-light border small mt-3 mb-0"><b>教学建议：</b>' + esc((r.advice || []).join(' ')) + '</div>' +
        '</div></div>';
    $('#aiInsightSearch').on('click', pageAiInsights);
}

/* ---------------- 智能监考风控 ---------------- */
async function pageProctor() {
    await loadCourseOptions();
    const cid = $('#proctorCourse').val() || '';
    const r = await api.get('/api/proctor/dashboard', { courseId: cid || undefined });
    const alerts = r.alerts || [];
    const riskBadge = lv => lv === 'HIGH'
        ? '<span class="badge bg-danger">高风险</span>'
        : lv === 'MEDIUM' ? '<span class="badge bg-warning text-dark">中风险</span>'
        : '<span class="badge bg-secondary">低风险</span>';
    document.getElementById('content').innerHTML =
        '<div class="card-panel mb-3"><div class="panel-head"><div class="d-flex gap-2 align-items-center flex-wrap">' +
        '<b>⛨ 智能监考风控</b><span class="badge bg-light text-secondary border">' + esc(r.source || '') + '</span>' +
        '<span class="small text-secondary">基于提交行为异常检测，结果仅为提示、需人工核实</span></div>' +
        '<div class="d-flex gap-2 align-items-center"><div style="width:200px">' + courseSelect('proctorCourse', cid, true) + '</div>' +
        '<button class="btn btn-primary btn-sm" id="proctorSearch">查询</button></div></div>' +
        '<div class="panel-body"><div class="row g-3">' +
        statCard('高风险', r.high, 'bg-danger') + statCard('中风险', r.medium, 'bg-warning') +
        statCard('低风险', r.low, 'bg-secondary') + statCard('行为事件', r.totalEvents, 'bg-info') +
        '</div></div></div>' +
        '<div class="row g-3 mb-3"><div class="col-lg-8"><div class="card-panel h-100"><div class="panel-head"><b>风险预警列表</b></div>' +
        '<div class="panel-body">' + (alerts.length
            ? '<div class="table-responsive"><table class="table table-hover align-middle"><thead><tr>' +
              '<th>风险</th><th>学生</th><th>作业</th><th>风险分</th><th>异常证据</th></tr></thead><tbody>' +
              alerts.map(a => '<tr><td>' + riskBadge(a.riskLevel) + '</td><td><b>' + esc(a.studentName) +
                  '</b><br><small class="text-secondary">' + esc(a.studentNo) + '</small></td><td>' + esc(a.assignmentTitle) +
                  '</td><td><b class="' + (a.riskScore >= 70 ? 'text-danger' : 'text-warning') + '">' + a.riskScore + '</b></td><td>' +
                  '<small>' + esc(a.reason) + '</small></td></tr>').join('') +
              '</tbody></table></div>'
            : '<div class="text-center text-secondary py-4">未检测到明显异常提交行为。系统持续监测深夜提交、IP 突变、同源 IP 聚集、高频重交等信号。</div>') +
        '</div></div></div>' +
        '<div class="col-lg-4"><div class="card-panel h-100"><div class="panel-head"><b>提交时段分布</b></div>' +
        '<div class="panel-body"><div id="chartProctorTime" style="height:260px"></div></div></div></div></div>' +
        (r.advice ? '<div class="card-panel"><div class="panel-head"><b>✧ 风控排查建议</b></div>' +
          '<div class="panel-body"><div class="alert alert-light border mb-0">' + esc(r.advice) + '</div></div></div>' : '');
    $('#proctorSearch').on('click', pageProctor);
    const td = r.timeDist || {};
    drawChart('chartProctorTime', Object.assign({}, chartBase, {
        tooltip: { trigger: 'item' },
        series: [{ type: 'pie', radius: ['40%', '68%'],
            label: { formatter: '{b}: {c}' },
            data: [
                { name: '凌晨 0-6', value: td.night || 0, itemStyle: { color: '#e74c3c' } },
                { name: '上午 6-12', value: td.morning || 0, itemStyle: { color: '#3498db' } },
                { name: '下午 12-18', value: td.afternoon || 0, itemStyle: { color: '#2ecc71' } },
                { name: '晚上 18-24', value: td.evening || 0, itemStyle: { color: '#9b59b6' } }
            ] }]
    }));
}
function statCard(label, value, color) {
    return '<div class="col-6 col-md-3"><div class="border rounded p-3 d-flex align-items-center gap-3">' +
        '<span class="badge ' + color + '" style="width:12px;height:12px;border-radius:3px"></span>' +
        '<div><div class="small text-secondary">' + esc(label) + '</div><div class="fs-4 fw-bold">' + (value || 0) + '</div></div>' +
        '</div></div>';
}

/* ---------------- 作业评论互评 ---------------- */
async function pageReviews(pageNum) {
    pageNum = pageNum || 1;
    await loadAssignmentOptions();
    const data = await api.get('/api/comments/submissions', {
        pageNum, pageSize: 8, assignmentId: $('#rAssignment').val(), keyword: $('#rKeyword').val()
    });
    document.getElementById('content').innerHTML =
        '<div class="card-panel"><div class="panel-head"><div class="d-flex gap-2 flex-wrap">' +
        '<div style="width:260px">' + assignmentSelect('rAssignment', $('#rAssignment').val(), true) + '</div>' +
        '<input id="rKeyword" class="form-control form-control-sm" style="width:190px" placeholder="学生姓名 / 作业标题" value="' + esc($('#rKeyword').val() || '') + '">' +
        '<button class="btn btn-primary btn-sm" id="rSearch">查询</button></div>' +
        '<span class="small text-secondary">点击「参与互评」查看提交并发表评论或回复</span></div>' +
        '<div class="panel-body"><table class="table table-hover align-middle"><thead><tr><th>ID</th><th>作业 / 课程</th><th>学生</th>' +
        '<th>提交时间</th><th>状态</th><th>评论数</th><th>操作</th></tr></thead><tbody>' +
        (data.list.length ? data.list.map(s => '<tr><td>' + s.id + '</td><td><b>' + esc(s.assignmentTitle) +
            '</b><br><small class="text-secondary">' + esc(s.courseName) + '</small></td>' +
            '<td>' + esc(s.studentName) + '<br><small class="text-secondary">' + esc(s.studentNo) + '</small></td>' +
            '<td>' + fmt(s.submitTime) + '</td><td>' + statusBadge(s.status) + '</td>' +
            '<td><span class="badge bg-light text-primary border">' + (s.commentCount || 0) + ' 条</span></td>' +
            '<td><button class="btn btn-sm btn-outline-primary r-open" data-id="' + s.id + '">参与互评</button></td></tr>').join('')
            : emptyRow(7, '暂无可互评的提交')) +
        '</tbody></table><div id="rPager">' + pager(data.total, pageNum, 8) + '</div></div></div>';
    $('#rSearch').on('click', () => pageReviews(1));
    document.querySelectorAll('.r-open').forEach(b => b.onclick = () => openReview(b.dataset.id));
    bindPager(document.getElementById('content'), pageReviews);
}

async function openReview(submissionId) {
    try {
        const s = await api.get('/api/comments/detail/' + submissionId);
        const comments = await api.get('/api/comments', { submissionId });
        const roleBadge = r => '<span class="badge bg-light border ' +
            (r === 'TEACHER' ? 'text-danger' : r === 'ADMIN' ? 'text-dark' : 'text-primary') + '">' +
            (ROLE[r] || esc(r || '')) + '</span>';
        const buildThread = (parentId) => comments.filter(c => String(c.parentId || '') === String(parentId || ''))
            .map(c =>
                '<div class="comment-item"><div class="d-flex justify-content-between align-items-center">' +
                '<div><b>' + esc(c.realName) + '</b> ' + roleBadge(c.role) + ' <small class="text-secondary">' + fmt(c.createTime) + '</small></div>' +
                '<div>' +
                '<button class="btn btn-sm btn-link p-0 r-reply" data-id="' + c.id + '" data-name="' + esc(c.realName) + '">回复</button>' +
                ((currentUser.role === 'ADMIN' || currentUser.id === c.userId) ?
                    ' <button class="btn btn-sm btn-link p-0 text-danger r-del" data-id="' + c.id + '">删除</button>' : '') +
                '</div></div><div class="comment-content">' + esc(c.content) + '</div>' +
                '<div class="comment-children">' + buildThread(c.id) + '</div></div>').join('');
        openModal('作业互评 - ' + esc(s.assignmentTitle || '提交 #' + submissionId),
            '<div class="small text-secondary mb-2">提交人：<b>' + esc(s.studentName || '-') + '</b>　状态：' + statusBadge(s.status || 'SUBMITTED') + '</div>' +
            '<div class="review-content" style="white-space:pre-wrap;background:#f7f9fc;padding:12px;border-radius:8px;max-height:180px;overflow:auto">' +
            esc(s.content || '（无正文，请下载附件查看）') + '</div>' +
            '<hr><div class="d-flex justify-content-between align-items-center mb-2"><b>评论讨论（' + comments.length + '）</b>' +
            '<small id="replyHint" class="text-secondary"></small></div>' +
            '<div id="commentList">' + (comments.length ? buildThread(null) : '<div class="empty py-3">还没有评论，来说说你的看法吧</div>') + '</div>' +
            '<div class="mt-3"><textarea id="commentContent" class="form-control" rows="2" placeholder="发表你的评论…" maxlength="500"></textarea>' +
            '<div class="d-flex justify-content-end mt-2"><button class="btn btn-primary btn-sm" id="commentSend">发表评论</button></div></div>');
        let replyTo = null;
        const refresh = async () => {
            const list = await api.get('/api/comments', { submissionId });
            const again = (pid) => list.filter(c => String(c.parentId || '') === String(pid || ''))
                .map(c => '<div class="comment-item"><div class="d-flex justify-content-between align-items-center">' +
                    '<div><b>' + esc(c.realName) + '</b> ' + roleBadge(c.role) + ' <small class="text-secondary">' + fmt(c.createTime) + '</small></div>' +
                    '<div><button class="btn btn-sm btn-link p-0 r-reply" data-id="' + c.id + '" data-name="' + esc(c.realName) + '">回复</button>' +
                    ((currentUser.role === 'ADMIN' || currentUser.id === c.userId) ?
                        ' <button class="btn btn-sm btn-link p-0 text-danger r-del" data-id="' + c.id + '">删除</button>' : '') +
                    '</div></div><div class="comment-content">' + esc(c.content) + '</div>' +
                    '<div class="comment-children">' + again(c.id) + '</div></div>').join('');
            $('#commentList').innerHTML = list.length ? again(null) : '<div class="empty py-3">还没有评论，来说说你的看法吧</div>';
            bindCommentButtons();
        };
        const bindCommentButtons = () => {
            document.querySelectorAll('.r-reply').forEach(b => b.onclick = () => {
                replyTo = Number(b.dataset.id);
                $('#replyHint').textContent = '正在回复 ' + b.dataset.name + '（再次点「回复」可取消）';
                $('#commentContent').placeholder = '回复 ' + b.dataset.name + '…';
                $('#commentContent').focus();
            });
            document.querySelectorAll('.r-del').forEach(b => b.onclick = () => confirmAction('删除评论', '确认删除这条评论？', async () => {
                await api.del('/api/comments/' + b.dataset.id); toast('已删除'); await refresh(); pageReviews();
            }));
        };
        bindCommentButtons();
        $('#commentSend').on('click', async () => {
            const text = $('#commentContent').val().trim();
            if (!text) { toast('请输入评论内容', 'error'); return; }
            try {
                await api.post('/api/comments', { submissionId: Number(submissionId), content: text, parentId: replyTo });
                $('#commentContent').val(''); replyTo = null;
                $('#replyHint').textContent = ''; $('#commentContent').placeholder = '发表你的评论…';
                toast('评论已发表'); await refresh(); pageReviews();
            } catch (e) { toast(e.message, 'error'); }
        });
    } catch (e) { toast(e.message, 'error'); }
}

/* ---------------- 用户管理 ---------------- */
async function pageUsers(pageNum) {
    pageNum = pageNum || 1;
    const data = await api.get('/api/users', { pageNum, pageSize: 8, keyword: $('#uKeyword').val(), role: $('#uRole').val() });
    document.getElementById('content').innerHTML =
        '<div class="card-panel"><div class="panel-head"><div class="d-flex gap-2">' +
        '<input id="uKeyword" class="form-control form-control-sm" style="width:200px" placeholder="账号/姓名/学号" value="' + esc($('#uKeyword').val() || '') + '">' +
        '<select id="uRole" class="form-select form-select-sm" style="width:120px"><option value="">全部角色</option>' +
        Object.keys(ROLE).map(k => '<option value="' + k + '" ' + ($('#uRole').val() === k ? 'selected' : '') + '>' + ROLE[k] + '</option>').join('') + '</select>' +
        '<button class="btn btn-primary btn-sm" id="uSearch">查询</button></div><div class="d-flex gap-2">' +
        '<button class="btn btn-outline-secondary btn-sm" id="uImport">CSV 导入学生</button>' +
        '<a class="btn btn-outline-success btn-sm" href="/api/users/export.csv">导出 CSV</a>' +
        '<button class="btn btn-success btn-sm" id="uAdd">+ 新增用户</button></div></div>' +
        '<div class="panel-body"><table class="table table-hover align-middle"><thead><tr><th>ID</th><th>账号</th><th>姓名</th><th>角色</th><th>学号</th>' +
        '<th>班级</th><th>邮箱</th><th>状态</th><th>操作</th></tr></thead><tbody>' +
        (data.list.length ? data.list.map(u => '<tr><td>' + u.id + '</td><td>' + esc(u.username) + '</td><td>' + esc(u.realName) + '</td>' +
            '<td><span class="badge badge-role bg-light border">' + (ROLE[u.role] || esc(u.role)) + '</span></td><td>' + esc(u.studentNo) + '</td><td>' + esc(u.className) +
            '</td><td>' + esc(u.email) + '</td><td>' + (u.status === 1 ? '<span class="badge bg-success">正常</span>' : '<span class="badge bg-secondary">禁用</span>') +
            '</td><td><button class="btn btn-sm btn-outline-primary u-edit" data-id="' + u.id + '">编辑</button> ' +
            '<button class="btn btn-sm btn-outline-secondary u-toggle" data-id="' + u.id + '" data-status="' + u.status + '">' + (u.status === 1 ? '禁用' : '启用') + '</button> ' +
            '<button class="btn btn-sm btn-outline-danger u-del" data-id="' + u.id + '">删除</button></td></tr>').join('') : emptyRow(9)) +
        '</tbody></table><div id="uPager">' + pager(data.total, pageNum, 8) + '</div></div></div>';
    $('#uSearch').on('click', () => pageUsers(1));
    $('#uAdd').on('click', () => userForm(null));
    $('#uImport').on('click', () => {
        openModal('CSV 导入学生', '<p class="small text-secondary">列顺序：账号,密码,姓名,学号,班级,邮箱,手机号（首行可为表头）</p>' +
            '<input id="uFile" type="file" accept=".csv" class="form-control">',
            '<button class="btn btn-secondary btn-sm" data-bs-dismiss="modal">取消</button><button class="btn btn-primary btn-sm" id="uDoImport">开始导入</button>');
        $('#uDoImport').on('click', async () => {
            try {
                const fd = new FormData();
                fd.append('file', $('#uFile').get(0).files[0]);
                const n = await api.upload('/api/users/import.csv', fd);
                closeModal(); toast('成功导入 ' + n + ' 名学生'); pageUsers(pageNum);
            } catch (e) { toast(e.message, 'error'); }
        });
    });
    document.querySelectorAll('.u-edit').forEach(b => b.onclick = () => userForm(data.list.find(x => x.id === Number(b.dataset.id))));
    document.querySelectorAll('.u-toggle').forEach(b => b.onclick = async () => {
        try { await api.put('/api/users/' + b.dataset.id + '/status', { status: b.dataset.status === '1' ? 0 : 1 }); toast('状态已更新'); pageUsers(pageNum); }
        catch (e) { toast(e.message, 'error'); }
    });
    document.querySelectorAll('.u-del').forEach(b => b.onclick = () => confirmAction('删除用户', '确认删除该用户？', async () => {
        await api.del('/api/users/' + b.dataset.id); toast('已删除'); pageUsers(pageNum);
    }));
    bindPager(document.getElementById('content'), pageUsers);
}
function userForm(user) {
    const u = user || {};
    openModal(user ? '编辑用户' : '新增用户',
        '<div class="row g-3">' +
        '<div class="col-6"><label class="form-label">账号 *</label><input id="ufName" class="form-control" value="' + esc(u.username) + '" ' + (user ? 'disabled' : '') + '></div>' +
        '<div class="col-6"><label class="form-label">' + (user ? '重置密码（留空不改）' : '初始密码') + '</label><input id="ufPwd" class="form-control" placeholder="至少 6 位"></div>' +
        '<div class="col-6"><label class="form-label">姓名 *</label><input id="ufReal" class="form-control" value="' + esc(u.realName) + '"></div>' +
        '<div class="col-6"><label class="form-label">角色 *</label><select id="ufRole" class="form-select">' +
        Object.keys(ROLE).map(k => '<option value="' + k + '" ' + (u.role === k ? 'selected' : '') + '>' + ROLE[k] + '</option>').join('') + '</select></div>' +
        '<div class="col-6"><label class="form-label">学号</label><input id="ufNo" class="form-control" value="' + esc(u.studentNo) + '"></div>' +
        '<div class="col-6"><label class="form-label">班级</label><input id="ufClass" class="form-control" value="' + esc(u.className) + '"></div>' +
        '<div class="col-6"><label class="form-label">邮箱</label><input id="ufEmail" class="form-control" value="' + esc(u.email) + '"></div>' +
        '<div class="col-6"><label class="form-label">手机号</label><input id="ufPhone" class="form-control" value="' + esc(u.phone) + '"></div></div>',
        '<button class="btn btn-secondary btn-sm" data-bs-dismiss="modal">取消</button><button class="btn btn-primary btn-sm" id="ufSave">保存</button>');
    $('#ufSave').on('click', async () => {
        try {
            const payload = { username: $('#ufName').val().trim(), password: $('#ufPwd').val(), realName: $('#ufReal').val().trim(),
                role: $('#ufRole').val(), studentNo: $('#ufNo').val().trim(), className: $('#ufClass').val().trim(),
                email: $('#ufEmail').val().trim(), phone: $('#ufPhone').val().trim(), status: user ? user.status : 1 };
            if (user) await api.put('/api/users/' + user.id, payload); else await api.post('/api/users', payload);
            closeModal(); toast('保存成功'); pageUsers();
        } catch (e) { toast(e.message, 'error'); }
    });
}

/* ---------------- 操作日志 ---------------- */
async function pageLogs(pageNum) {
    pageNum = pageNum || 1;
    const q = { pageNum, pageSize: 10, keyword: $('#lKeyword').val(), startTime: $('#lStart').val(), endTime: $('#lEnd').val() };
    const data = await api.get('/api/logs', q);
    const query = Object.keys(q).filter(k => q[k] && k !== 'pageNum' && k !== 'pageSize')
        .map(k => encodeURIComponent(k) + '=' + encodeURIComponent(q[k])).join('&');
    document.getElementById('content').innerHTML =
        '<div class="card-panel"><div class="panel-head"><div class="d-flex gap-2">' +
        '<input id="lKeyword" class="form-control form-control-sm" style="width:200px" placeholder="操作人/模块/详情" value="' + esc($('#lKeyword').val() || '') + '">' +
        '<input id="lStart" type="date" class="form-control form-control-sm" value="' + esc($('#lStart').val() || '') + '">' +
        '<input id="lEnd" type="date" class="form-control form-control-sm" value="' + esc($('#lEnd').val() || '') + '">' +
        '<button class="btn btn-primary btn-sm" id="lSearch">查询</button></div>' +
        '<a class="btn btn-outline-success btn-sm" href="/api/logs/export.csv?' + query + '">导出日志 CSV</a></div>' +
        '<div class="panel-body"><table class="table table-hover"><thead><tr><th>ID</th><th>操作人</th><th>模块</th><th>操作</th><th>详情</th><th>IP</th><th>时间</th></tr></thead><tbody>' +
        (data.list.length ? data.list.map(l => '<tr><td>' + l.id + '</td><td>' + esc(l.username) + '</td><td>' + esc(l.module) +
            '</td><td>' + esc(l.operation) + '</td><td>' + esc(l.detail) + '</td><td>' + esc(l.ip) + '</td><td>' + fmt(l.createTime) + '</td></tr>').join('')
            : emptyRow(7)) + '</tbody></table><div id="lPager">' + pager(data.total, pageNum, 10) + '</div></div></div>';
    $('#lSearch').on('click', () => pageLogs(1));
    bindPager(document.getElementById('content'), pageLogs);
}

/* ---------------- 个人中心 ---------------- */
async function pageProfile() {
    const u = await api.get('/api/auth/current');
    document.getElementById('content').innerHTML =
        '<div class="row g-3"><div class="col-lg-7"><div class="card-panel"><div class="panel-head"><b>个人资料</b></div>' +
        '<div class="panel-body"><div class="row g-3">' +
        '<div class="col-6"><label class="form-label">账号（不可修改）</label><input class="form-control" value="' + esc(u.username) + '" disabled></div>' +
        '<div class="col-6"><label class="form-label">角色</label><input class="form-control" value="' + (ROLE[u.role] || '') + '" disabled></div>' +
        '<div class="col-6"><label class="form-label">姓名 *</label><input id="pName" class="form-control" value="' + esc(u.realName) + '"></div>' +
        '<div class="col-6"><label class="form-label">学号</label><input id="pNo" class="form-control" value="' + esc(u.studentNo) + '"></div>' +
        '<div class="col-6"><label class="form-label">班级</label><input id="pClass" class="form-control" value="' + esc(u.className) + '"></div>' +
        '<div class="col-6"><label class="form-label">邮箱</label><input id="pEmail" class="form-control" value="' + esc(u.email) + '"></div>' +
        '<div class="col-12"><label class="form-label">手机号</label><input id="pPhone" class="form-control" value="' + esc(u.phone) + '"></div>' +
        '</div><button class="btn btn-primary btn-sm mt-3" id="pSave">保存资料</button></div></div></div>' +
        '<div class="col-lg-5"><div class="card-panel"><div class="panel-head"><b>修改密码</b></div><div class="panel-body">' +
        '<div class="mb-3"><label class="form-label">原密码</label><input id="pOld" type="password" class="form-control"></div>' +
        '<div class="mb-3"><label class="form-label">新密码（≥6位）</label><input id="pNew" type="password" class="form-control"></div>' +
        '<button class="btn btn-outline-primary btn-sm" id="pPwd">修改密码</button></div></div></div></div>';
    $('#pSave').on('click', async () => {
        try { await api.put('/api/users/profile', { realName: $('#pName').val(), studentNo: $('#pNo').val(),
            className: $('#pClass').val(), email: $('#pEmail').val(), phone: $('#pPhone').val() });
            toast('资料已更新'); route(); } catch (e) { toast(e.message, 'error'); }
    });
    $('#pPwd').on('click', async () => {
        try { await api.put('/api/users/password', { oldPassword: $('#pOld').val(), newPassword: $('#pNew').val() });
            toast('密码已修改'); $('#pOld').val(''); $('#pNew').val(''); } catch (e) { toast(e.message, 'error'); }
    });
}

/* ---------------- 初始化 ---------------- */
$(function () {
    $('#btnLogout').on('click', async () => {
        try { await api.post('/api/auth/logout'); } catch (e) {}
        location.href = '/login.html';
    });
    (async () => {
        try {
            currentUser = await api.get('/api/auth/current');
            renderNav();
            window.addEventListener('hashchange', route);
            await route();
        } catch (e) {
            if (e.message !== '未登录') toast(e.message, 'error');
        }
    })();
});
