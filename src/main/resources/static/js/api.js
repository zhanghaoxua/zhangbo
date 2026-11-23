/* 统一 AJAX 封装：自动携带会话、统一错误提示 */
const api = {
    async request(url, options = {}) {
        const opts = Object.assign({ credentials: 'same-origin' }, options);
        if (opts.body && !(opts.body instanceof FormData) && typeof opts.body !== 'string') {
            opts.headers = Object.assign({ 'Content-Type': 'application/json' }, opts.headers || {});
            opts.body = JSON.stringify(opts.body);
        }
        const resp = await fetch(url, opts);
        if (resp.status === 401) {
            location.href = '/login.html';
            throw new Error('未登录');
        }
        const data = await resp.json();
        if (data.code !== 0) {
            throw new Error(data.message || '请求失败');
        }
        return data.data;
    },
    get(url, params) {
        if (params) {
            const query = Object.keys(params)
                .filter(k => params[k] !== null && params[k] !== undefined && params[k] !== '')
                .map(k => encodeURIComponent(k) + '=' + encodeURIComponent(params[k])).join('&');
            url += (url.includes('?') ? '&' : '?') + query;
        }
        return this.request(url);
    },
    post(url, body) { return this.request(url, { method: 'POST', body }); },
    put(url, body) { return this.request(url, { method: 'PUT', body }); },
    del(url) { return this.request(url, { method: 'DELETE' }); },
    upload(url, formData) { return this.request(url, { method: 'POST', body: formData }); }
};
