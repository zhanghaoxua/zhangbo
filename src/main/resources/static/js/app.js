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
    { group: '数据与系统' },
    { key: 'grades', name: '成绩分析', icon: '▥', roles: ['ADMIN', 'TEACHER', 'STUDENT'] },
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
        grades: pageGrades, users: pageUsers, logs: pageLogs, profile: pageProfile }[key];
    document.getElementById('pageTitle').textContent = NAV.find(n => n.key === key).name;
    document.getElementById('content').innerHTML = '<div class="text-center text-secondary py-5">加载中...</div>';
    try { await page(); } catch (e) { toast(e.message, 'error'); }
}

/* ---------------- 工作台 ---------------- */
async function pageDashboard() {
    const [overview, charts] = await Promise.all([api.get('/api/stats/overview'), api.get('/api/stats/charts')]);
    const cards = [
        ['courseCount', '课程数', '▦'], ['assignmentCount', '作业数', '▤'],
        ['submissionCount', '提交总数', '✓'], ['pendingCount', '待批改', '◷'],
        ['gradedCount', '已批改', '✔'], ['returnedCount', '待重交', '↺']
    ];
    document.getElementById('content').innerHTML =
        '<div class="row g-3 mb-3">' + cards.map(c =>
            '<div class="col-6 col-lg-2"><div class="stat-card d-flex justify-content-between align-items-center">' +
            '<div><div class="stat-value">' + (overview[c[0]] || 0) + '</div><div class="stat-label">' + c[1] + '</div></div>' +
            '<div class="stat-icon">' + c[2] + '</div></div></div>').join('') + '</div>' +
        '<div class="row g-3"><div class="col-lg-6"><div class="card-panel"><div class="panel-head"><b>成绩分布</b></div>' +
        '<div class="panel-body"><div id="chartScore" class="chart-box"></div></div></div></div>' +
        '<div class="col-lg-6"><div class="card-panel"><div class="panel-head"><b>近 30 天提交趋势</b></div>' +
        '<div class="panel-body"><div id="chartTrend" class="chart-box"></div></div></div></div>' +
        '<div class="col-12"><div class="card-panel"><div class="panel-head"><b>各课程作业完成情况</b></div>' +
        '<div class="panel-body"><div id="chartCompletion" class="chart-box"></div></div></div></div></div>';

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
            '<button class="btn btn-sm btn-outline-secondary a-toggle" data-id="' + a.id + '" data-status="' + a.status + '">' + (a.status === 1 ? '撤回' : '发布') + '</button> ' +
            '<button class="btn btn-sm btn-outline-danger a-del" data-id="' + a.id + '">删除</button></td></tr>').join('') : emptyRow(8)) +
        '</tbody></table><div id="aPager">' + pager(data.total, pageNum, 8) + '</div></div></div>';
    $('#aSearch').on('click', () => pageAssignments(1));
    $('#aAdd').on('click', () => assignmentForm(null));
    document.querySelectorAll('.a-edit').forEach(b => b.onclick = () => assignmentForm(data.list.find(x => x.id === Number(b.dataset.id))));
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
        '<div class="col-12"><label class="form-label">提交形式要求</label><input id="fReq" class="form-control" value="' + esc(a.requirement) + '" placeholder="如：ZIP 压缩包 + PDF 报告"></div>' +
        '</div></form>',
        '<button class="btn btn-secondary btn-sm" data-bs-dismiss="modal">取消</button><button class="btn btn-primary btn-sm" id="fASave">保存</button>');
    $('#fASave').on('click', async () => {
        try {
            const payload = { courseId: Number($('#fCourse').val()), title: $('#fTitle').val().trim(),
                description: $('#fADesc').val(), deadline: fromDatetimeLocal($('#fDeadline').val()),
                maxScore: Number($('#fMax').val()), allowLate: Number($('#fLate').val()),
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
        '<th>提交时间</th><th>状态</th><th>分数</th><th>重交</th><th>操作</th></tr></thead><tbody>' +
        (data.list.length ? data.list.map(s => '<tr><td>' + s.id + '</td><td><b>' + esc(s.assignmentTitle) + '</b><br><small class="text-secondary">' + esc(s.courseName) + '</small></td>' +
            '<td>' + esc(s.studentName) + '<br><small class="text-secondary">' + esc(s.studentNo) + ' ' + esc(s.className || '') + '</small></td>' +
            '<td>' + fmt(s.submitTime) + '</td><td>' + statusBadge(s.status) + '</td><td>' + (s.score === null ? '-' : s.score) + '</td><td>' + s.resubmitCount + '</td>' +
            '<td><button class="btn btn-sm btn-outline-primary s-view" data-id="' + s.id + '">查看</button> ' +
            '<button class="btn btn-sm btn-outline-success s-grade" data-id="' + s.id + '">批改</button> ' +
            (s.filePath ? '<a class="btn btn-sm btn-outline-secondary" href="/api/files/download/' + s.id + '">下载</a> ' : '') +
            (currentUser.role === 'ADMIN' ? '<button class="btn btn-sm btn-outline-danger s-del" data-id="' + s.id + '">删除</button>' : '') +
            '</td></tr>').join('') : emptyRow(8)) +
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
function gradeForm(s, pageNum) {
    openModal('批改作业 - ' + esc(s.studentName),
        '<div class="mb-3 small text-secondary">作业：' + esc(s.assignmentTitle) + '　提交时间：' + fmt(s.submitTime) + '</div>' +
        '<div class="mb-3" style="white-space:pre-wrap;background:#f7f9fc;padding:12px;border-radius:8px">' + esc(s.content || '（无正文）') + '</div>' +
        (s.filePath ? '<p class="mb-3"><a href="/api/files/download/' + s.id + '">下载附件：' + esc(s.fileName) + '</a></p>' : '') +
        '<div class="row g-3"><div class="col-4"><label class="form-label">批改结果</label><select id="gStatus" class="form-select">' +
        '<option value="GRADED">通过并给分</option><option value="RETURNED">退回重交</option></select></div>' +
        '<div class="col-4"><label class="form-label">分数</label><input id="gScore" type="number" min="0" class="form-control" value="' + (s.score === null ? 90 : s.score) + '"></div>' +
        '<div class="col-12"><label class="form-label">教师评语 *</label><textarea id="gFeedback" class="form-control" rows="3">' + esc(s.feedback) + '</textarea></div></div>',
        '<button class="btn btn-secondary btn-sm" data-bs-dismiss="modal">取消</button><button class="btn btn-primary btn-sm" id="gSave">提交批改</button>');
    $('#gStatus').on('change', () => { $('#gScore').disabled = $('#gStatus').val() === 'RETURNED'; });
    $('#gSave').on('click', async () => {
        try {
            await api.put('/api/submissions/' + s.id + '/grade', {
                score: $('#gStatus').val() === 'RETURNED' ? null : Number($('#gScore').val()),
                status: $('#gStatus').val(), feedback: $('#gFeedback').val()
            });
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
