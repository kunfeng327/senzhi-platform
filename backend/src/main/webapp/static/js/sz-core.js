/**
 * 森知平台 桌面端公共脚本。
 * 提供统一请求、提示、上传、跳转、格式化等基础能力。
 */
(function (global) {
  'use strict';

  const ctx = document.body.getAttribute('data-ctx') || '';
  const USER = global.SZ_USER || null;

  class ApiError extends Error {
    constructor(code, message) {
      super(message);
      this.code = code;
    }
  }

  function buildQuery(params) {
    if (!params) return '';
    const parts = Object.keys(params)
      .filter((k) => params[k] !== undefined && params[k] !== null && params[k] !== '')
      .map((k) => encodeURIComponent(k) + '=' + encodeURIComponent(params[k]));
    return parts.length ? '?' + parts.join('&') : '';
  }

  /** 统一请求：非 200 业务码抛出 ApiError；401 跳转登录页 */
  async function request(method, url, body, query) {
    const opts = { method, headers: {} };
    if (body instanceof FormData) {
      opts.body = body;
    } else if (body !== undefined) {
      opts.headers['Content-Type'] = 'application/json';
      opts.body = JSON.stringify(body);
    }
    let res;
    try {
      res = await fetch(ctx + url + buildQuery(query), Object.assign({ credentials: 'same-origin' }, opts));
    } catch (err) {
      throw new ApiError(0, '网络异常，请稍后重试');
    }
    let data = null;
    try {
      data = await res.json();
    } catch (err) {
      throw new ApiError(res.status, '服务器返回格式错误（HTTP ' + res.status + '）');
    }
    if (res.status === 401 || (data && data.code === 401)) {
      global.location.href = ctx + '/login.jsp?redirect=' + encodeURIComponent(
        global.location.pathname.substring(ctx.length) + global.location.search);
      throw new ApiError(401, data && data.message ? data.message : '请先登录');
    }
    if (!data || data.code !== 200) {
      throw new ApiError(data ? data.code : res.status, data && data.message ? data.message : '操作失败');
    }
    return data.data;
  }

  const api = {
    get: (url, query) => request('GET', url, undefined, query),
    post: (url, body, query) => request('POST', url, body === undefined ? {} : body, query),
    put: (url, body) => request('PUT', url, body),
    del: (url, body) => request('DELETE', url, body),
  };

  function toastEl() {
    let el = document.getElementById('sz-toast-box');
    if (!el) {
      el = document.createElement('div');
      el.id = 'sz-toast-box';
      document.body.appendChild(el);
    }
    return el;
  }

  /** 轻提示：type 为 success / danger / warning / info */
  function toast(message, type, ms) {
    const el = document.createElement('div');
    el.className = 'sz-toast sz-toast-' + (type || 'info');
    el.setAttribute('role', 'status');
    el.innerHTML = '<i class="bi"></i><span></span>';
    el.querySelector('span').textContent = message;
    const icons = { success: 'bi-check-circle-fill', danger: 'bi-x-circle-fill', warning: 'bi-exclamation-triangle-fill', info: 'bi-info-circle-fill' };
    el.querySelector('i').className = 'bi ' + (icons[type] || icons.info);
    toastEl().appendChild(el);
    setTimeout(() => {
      el.classList.add('hide');
      setTimeout(() => el.remove(), 300);
    }, ms || (type === 'danger' ? 5000 : 2600));
  }

  function confirm(message) {
    return global.confirm(message);
  }

  /** HTML 转义，文本输出一律经过此函数，避免脚本注入 */
  function esc(value) {
    if (value === undefined || value === null) return '';
    return String(value)
      .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;').replace(/'/g, '&#39;');
  }

  function pad(n) {
    return n < 10 ? '0' + n : String(n);
  }

  function fmtDate(value, withTime) {
    if (!value) return '';
    const text = String(value);
    if (/^\d{4}-\d{2}-\d{2}/.test(text)) {
      return withTime ? text.substring(0, 16).replace('T', ' ') : text.substring(0, 10);
    }
    const d = new Date(value);
    if (isNaN(d.getTime())) return text;
    const base = d.getFullYear() + '-' + pad(d.getMonth() + 1) + '-' + pad(d.getDate());
    return withTime ? base + ' ' + pad(d.getHours()) + ':' + pad(d.getMinutes()) : base;
  }

  function fmtTime(value) {
    return fmtDate(value, true);
  }

  /** 读取地址栏参数 */
  function qs(name, url) {
    const search = (url || global.location.search).split('?')[1] || '';
    const hit = search.split('&').map((kv) => kv.split('=')).find((kv) => decodeURIComponent(kv[0]) === name);
    return hit ? decodeURIComponent((hit[1] || '').replace(/\+/g, ' ')) : null;
  }

  function go(path) {
    global.location.href = ctx + path;
  }

  // Cookie 仅保存非敏感偏好（每页条数、界面紧凑模式）
  function setCookie(name, value, days) {
    const d = new Date();
    d.setTime(d.getTime() + (days || 30) * 24 * 3600 * 1000);
    document.cookie = name + '=' + encodeURIComponent(value) + '; path=/; expires=' + d.toUTCString();
  }

  function getCookie(name) {
    const hit = document.cookie.split(';').map((s) => s.trim()).find((s) => s.indexOf(name + '=') === 0);
    return hit ? decodeURIComponent(hit.substring(name.length + 1)) : null;
  }

  /**
   * 文件上传：页面与服务端执行一致的类型、大小检查。
   * 图片 JPG/JPEG/PNG ≤ 10MB；音频 WAV/MP3 ≤ 30MB。
   */
  function upload(file, visibility, onProgress) {
    return new Promise((resolve, reject) => {
      const ext = (file.name.split('.').pop() || '').toLowerCase();
      const isImage = ['jpg', 'jpeg', 'png'].includes(ext);
      const isAudio = ['wav', 'mp3'].includes(ext);
      if (!isImage && !isAudio) {
        reject(new ApiError(400, '仅支持 JPG、JPEG、PNG 图片或 WAV、MP3 音频'));
        return;
      }
      const limit = isAudio ? 30 * 1024 * 1024 : 10 * 1024 * 1024;
      if (file.size > limit) {
        reject(new ApiError(400, (isAudio ? '音频' : '图片') + '不能超过 ' + (isAudio ? 30 : 10) + 'MB'));
        return;
      }
      const form = new FormData();
      form.append('file', file);
      form.append('visibility', visibility || 'PRIVATE');
      const xhr = new XMLHttpRequest();
      xhr.open('POST', ctx + '/api/files/upload');
      if (onProgress) {
        xhr.upload.onprogress = (e) => e.lengthComputable && onProgress(Math.round((e.loaded / e.total) * 100));
      }
      xhr.onload = () => {
        let data = null;
        try {
          data = JSON.parse(xhr.responseText);
        } catch (err) {
          reject(new ApiError(500, '服务器返回格式错误'));
          return;
        }
        if (xhr.status === 401) {
          global.location.href = ctx + '/login.jsp';
          return;
        }
        if (!data || data.code !== 200) {
          reject(new ApiError(data ? data.code : xhr.status, data && data.message ? data.message : '上传失败'));
          return;
        }
        resolve(data.data);
      };
      xhr.onerror = () => reject(new ApiError(0, '网络异常，上传失败，请重试'));
      xhr.send(form);
    });
  }

  /** 当前用户：游客为 null */
  function me() {
    return USER;
  }

  function hasRole(code) {
    return !!(USER && (USER.roles || []).includes(code));
  }

  function isAdmin() {
    return hasRole('SUPER_ADMIN') || hasRole('ADMIN');
  }

  /** 把数组转成 {value, label} 选项 */
  function options(list) {
    return (list || []).map((item) => (Array.isArray(item)
      ? { value: item[0], label: item[1] }
      : { value: item.value !== undefined ? item.value : item.id, label: item.label !== undefined ? item.label : item.name }));
  }

  function debounce(fn, ms) {
    let timer = null;
    return function () {
      const args = arguments;
      clearTimeout(timer);
      timer = setTimeout(() => fn.apply(null, args), ms || 300);
    };
  }

  function download(url, query) {
    global.open(ctx + url + buildQuery(query), '_blank');
  }

  /**
   * 通用弹窗：SZ.modal({ title, body, submitText, hideSubmit, size, onSubmit })
   * body 为 HTML 字符串或元素；onSubmit(bodyEl) 抛出的错误显示在弹窗内，正常返回则关闭。
   * 返回 { el, body, close }，返回后可对 body 绑定事件。
   */
  function modal(opts) {
    const opts2 = opts || {};
    const wrap = document.createElement('div');
    wrap.innerHTML = '<div class="modal fade" tabindex="-1"><div class="modal-dialog modal-' + (opts2.size || 'lg') + '">'
      + '<div class="modal-content"><div class="modal-header"><h5 class="modal-title"></h5>'
      + '<button type="button" class="btn-close" data-bs-dismiss="modal"></button></div>'
      + '<div class="modal-body"></div><div class="alert alert-danger m-3 mt-0 d-none"></div>'
      + '<div class="modal-footer"><button type="button" class="btn btn-secondary" data-bs-dismiss="modal">取消</button>'
      + (opts2.hideSubmit ? '' : '<button type="button" class="btn btn-success sz-ok"></button>')
      + '</div></div></div></div>';
    document.body.appendChild(wrap);
    const dialog = wrap.firstChild;
    dialog.querySelector('.modal-title').textContent = opts2.title || '';
    const body = dialog.querySelector('.modal-body');
    if (typeof opts2.body === 'string') body.innerHTML = opts2.body;
    else if (opts2.body) body.appendChild(opts2.body);
    const alertBox = dialog.querySelector('.alert');
    let closed = false;
    const close = () => {
      if (closed) return;
      closed = true;
      global.bootstrap.Modal.getOrCreateInstance(dialog).hide();
    };
    const ok = dialog.querySelector('.sz-ok');
    if (ok) {
      ok.textContent = opts2.submitText || '确定';
      ok.addEventListener('click', async () => {
        alertBox.classList.add('d-none');
        ok.disabled = true;
        try {
          await opts2.onSubmit(body);
          close();
        } catch (err) {
          alertBox.textContent = err.message;
          alertBox.classList.remove('d-none');
        }
        ok.disabled = false;
      });
    }
    dialog.addEventListener('hidden.bs.modal', () => wrap.remove());
    global.bootstrap.Modal.getOrCreateInstance(dialog).show();
    return { el: dialog, body, close };
  }

  global.SZ = {
    ctx, ApiError, api, request, toast, confirm, esc, fmtDate, fmtTime, qs, go,
    setCookie, getCookie, upload, me, hasRole, isAdmin, options, debounce, download, modal,
  };
})(window);
