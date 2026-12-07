/**
 * 森知平台 统一业务列表组件。
 * 所有业务列表共用：关键词查询、条件筛选、分页、复选、批量删除、空数据提示、表单弹窗。
 *
 * 用法：
 *   SZ.list('#box', {
 *     api: '/api/community/posts',            // 列表接口（GET），返回 PageResult
 *     fixedParams: { status: 'PUBLISHED' },   // 固定筛选条件
 *     columns: [{ key: 'title', title: '标题', render: row => html }],
 *     filters: [{ key: 'category', label: '分类', type: 'select', options: [...] }],
 *     canDelete: row => row.status === 'DRAFT' ? true : '仅草稿可删除',
 *     form: { fields: [{ key: 'title', label: '标题', required: true, type: 'text' }] },
 *     rowActions: [{ title: '审核', onClick: row => {} }],
 *   });
 *
 * 接口约定：新增 POST {api}，修改 POST {api}/{id}/update，删除 POST {api}/{id}/delete，
 *          批量删除 POST {api}/batch-delete {ids:[...]}，返回 {success, fail, failures:[{id, reason}]}。
 */
(function (global) {
  'use strict';
  const SZ = global.SZ;
  const esc = SZ.esc;

  function el(tag, cls, html) {
    const node = document.createElement(tag);
    if (cls) node.className = cls;
    if (html !== undefined) node.innerHTML = html;
    return node;
  }

  function badge(text, color) {
    const cls = { success: 'success', danger: 'danger', warning: 'warning', info: 'info', secondary: 'secondary', primary: 'primary', dark: 'dark' }[color] || 'secondary';
    return '<span class="badge text-bg-' + cls + '">' + esc(text) + '</span>';
  }

  const STATUS_COLORS = {
    SUCCESS: 'success', PUBLISHED: 'success', APPROVED: 'success', ACCEPTED: 'success', CONFIRMED: 'success', ACTIVE: 'success', COMPLETED: 'success',
    ANSWERED: 'success', PASS: 'success', HANDLED: 'success', DONE: 'success', ARRIVED: 'success',
    FAIL: 'danger', FAILED: 'danger', DISABLED: 'danger', OFFLINE: 'danger', REJECTED: 'danger', ERROR: 'danger',
    DRAFT: 'secondary', CLOSED: 'secondary', CANCELLED: 'secondary', ARCHIVED: 'secondary',
    PENDING: 'warning', WAIT_ASSIGN: 'warning', WAIT_ACCEPT: 'warning', WAIT_START: 'warning',
    NEED_FIX: 'warning', NEED_MATERIAL: 'warning', WAIT_SUPPLEMENT: 'warning', RETURN: 'warning', OVERDUE: 'warning',
    RUNNING: 'info', PROCESSING: 'info', IN_PROGRESS: 'info', WAIT_ACCEPTANCE: 'info', UNCERTAIN: 'info',
    SUBMITTED: 'primary', GROUND: 'primary', REQUESTED: 'primary', URGENT: 'danger', OUT_OF_RANGE: 'danger', HIGH: 'danger', NORMAL: 'secondary', LOW: 'secondary',
    ANIMAL: 'info', PLANT: 'success', IMAGE: 'primary', AUDIO: 'info',
  };

  function status(text) {
    if (text === undefined || text === null || text === '') return '<span class="text-muted">—</span>';
    const names = {
      DRAFT: '草稿', PENDING: '待审核/待处理', PUBLISHED: '已发布', REJECTED: '退回修改', OFFLINE: '已下架',
      ACTIVE: '启用', DISABLED: '禁用', SUCCESS: '成功', FAILED: '失败', RUNNING: '处理中',
      WAIT_ASSIGN: '待分配', WAIT_ACCEPT: '待接收', PROCESSING: '处理中', WAIT_SUPPLEMENT: '待补充',
      ANSWERED: '已答复', CLOSED: '已关闭', APPROVED: '通过/已认证', NEED_MATERIAL: '需补充材料',
      UNCERTAIN: '暂不能确定', CONFIRMED: '已确认', SUBMITTED: '已提交', NEED_FIX: '需补正',
      WAIT_START: '待开始', IN_PROGRESS: '进行中', WAIT_ACCEPTANCE: '待验收', COMPLETED: '已完成',
      CANCELLED: '已取消', HANDLED: '已处理', PASS: '通过', RETURN: '退回', GROUND: '地面走查',
      DRONE: '无人机巡查', WHOLE: '整个作业区', ZONE: '作业分区', POLYGON: '自绘多边形',
      HIGH: '高', NORMAL: '中', LOW: '低', ANIMAL: '动物', PLANT: '植物', IMAGE: '图像', AUDIO: '音频',
      RECT: '矩形', CIRCLE: '圆形', GPS: 'GPS/系统定位', MAP: '地图选点', MANUAL: '手工输入',
      SIMULATED: '测试模拟', SIMULATE: '测试模拟', TRUE: '是', FALSE: '否', PUBLIC: '公开', PRIVATE: '私有',
      FUZZY: '模糊位置', PRECISE: '精确位置', NOTE: '观察笔记', SCIENCE: '科普分享', ID_HELP: '求鉴定',
      KINGDOM: '界', PHYLUM: '门', CLASS: '纲', ORDER: '目', FAMILY: '科', GENUS: '属', SPECIES: '种',
      ACCEPTED: '已通过', URGENT: '紧急', SURVEY: '普查', MONITOR: '监测', SPECIAL: '专项',
      IDENTIFY: '识图知音', OBSERVE: '观察记录', TASK: '调查任务', REQUESTED: '待复核', NONE: '未申请',
      OUT_OF_RANGE: '超出范围', DUPLICATE: '重复打卡', PHOTO: '照片', VIDEO: '视频', DOC: '文档', DATA: '数据',
      EXPERT: '专家', WORKER: '作业人员', ORG_MANAGER: '单位管理者', SUPER_ADMIN: '超级管理员', ADMIN: '系统管理员', USER: '注册用户',
    };
    return badge(names[text] || String(text), STATUS_COLORS[text] || 'secondary');
  }

  class SzList {
    constructor(target, cfg) {
      this.cfg = Object.assign({ idKey: 'id', pageSize: 10, selectable: true }, cfg || {});
      this.el = typeof target === 'string' ? document.querySelector(target) : target;
      this.params = { pageNum: 1, pageSize: this.initialPageSize() };
      this.rows = [];
      this.total = 0;
      this.selected = new Set();
      this.build();
      this.reload();
    }

    initialPageSize() {
      const saved = SZ.getCookie('sz_page_size');
      return this.cfg.pageSizeCookie === false ? this.cfg.pageSize : parseInt(saved, 10) || this.cfg.pageSize;
    }

    build() {
      const cfg = this.cfg;
      this.el.classList.add('sz-list');
      this.el.innerHTML = '';
      this.el.appendChild(this.buildToolbar());

      const wrap = el('div', 'table-responsive sz-table-wrap');
      this.table = el('table', 'table table-hover align-middle sz-table');
      this.thead = el('thead');
      this.tbody = el('tbody');
      this.table.appendChild(this.thead);
      this.table.appendChild(this.tbody);
      wrap.appendChild(this.table);
      this.el.appendChild(wrap);

      this.foot = el('div', 'sz-list-foot');
      this.el.appendChild(this.foot);

      this.formModalEl = el('div');
      this.formModalEl.innerHTML =
        '<div class="modal fade" tabindex="-1"><div class="modal-dialog"><div class="modal-content">' +
        '<div class="modal-header"><h5 class="modal-title"></h5><button type="button" class="btn-close" data-bs-dismiss="modal"></button></div>' +
        '<div class="modal-body"><form novalidate></form><div class="alert alert-danger d-none"></div></div>' +
        '<div class="modal-footer"><button type="button" class="btn btn-secondary" data-bs-dismiss="modal">取消</button>' +
        '<button type="button" class="btn btn-success sz-submit">确定</button></div></div></div>';
      this.el.appendChild(this.formModalEl);
      this.formModal = new global.bootstrap.Modal(this.formModalEl.firstChild, { backdrop: 'static' });

      this.detailModalEl = el('div');
      this.detailModalEl.innerHTML =
        '<div class="modal fade" tabindex="-1"><div class="modal-dialog modal-lg"><div class="modal-content">' +
        '<div class="modal-header"><h5 class="modal-title"></h5><button type="button" class="btn-close" data-bs-dismiss="modal"></button></div>' +
        '<div class="modal-body"></div></div></div>';
      this.el.appendChild(this.detailModalEl);
      this.detailModal = new global.bootstrap.Modal(this.detailModalEl.firstChild);

      this.resultModalEl = el('div');
      this.resultModalEl.innerHTML =
        '<div class="modal fade" tabindex="-1"><div class="modal-dialog"><div class="modal-content">' +
        '<div class="modal-header"><h5 class="modal-title">批量操作结果</h5><button type="button" class="btn-close" data-bs-dismiss="modal"></button></div>' +
        '<div class="modal-body"></div><div class="modal-footer"><button type="button" class="btn btn-secondary" data-bs-dismiss="modal">关闭</button></div></div></div>';
      this.el.appendChild(this.resultModalEl);
      this.resultModal = new global.bootstrap.Modal(this.resultModalEl.firstChild);
    }

    buildToolbar() {
      const cfg = this.cfg;
      const bar = el('div', 'sz-toolbar');
      const left = el('div', 'sz-toolbar-left');
      if (cfg.title) left.appendChild(el('h5', 'sz-title', esc(cfg.title)));
      if (cfg.keyword !== false) {
        const kw = el('input', 'form-control form-control-sm sz-kw');
        kw.type = 'search';
        kw.placeholder = (cfg.keyword && cfg.keyword.placeholder) || '输入关键词查询';
        kw.value = SZ.qs('kw') || '';
        kw.addEventListener('keydown', (e) => {
          if (e.key === 'Enter') {
            e.preventDefault();
            this.params.kw = kw.value.trim();
            this.params.pageNum = 1;
            this.reload();
          }
        });
        left.appendChild(kw);
      }
      this.filterInputs = [];
      (cfg.filters || []).forEach((f) => {
        let input;
        if (f.type === 'select') {
          input = el('select', 'form-select form-select-sm');
          input.innerHTML = '<option value="">' + esc(f.label + '：全部') + '</option>'
            + SZ.options(f.options).map((o) => '<option value="' + esc(o.value) + '">' + esc(o.label) + '</option>').join('');
        } else {
          input = el('input', 'form-control form-control-sm');
          input.type = f.type || 'text';
          input.placeholder = f.placeholder || f.label;
        }
        const initial = SZ.qs(f.key);
        if (initial !== null && initial !== undefined) input.value = initial;
        input.addEventListener('change', () => this.search());
        this.filterInputs.push({ key: f.key, input });
        left.appendChild(input);
      });
      const search = el('button', 'btn btn-sm btn-success', '查询');
      search.type = 'button';
      search.addEventListener('click', () => this.search());
      left.appendChild(search);
      const reset = el('button', 'btn btn-sm btn-outline-secondary', '重置');
      reset.type = 'button';
      reset.addEventListener('click', () => this.reset());
      left.appendChild(reset);
      bar.appendChild(left);

      const right = el('div', 'sz-toolbar-right');
      (cfg.toolbar || []).forEach((a) => {
        const b = el('button', 'btn btn-sm ' + (a.cls || 'btn-outline-success'), esc(a.title));
        b.type = 'button';
        b.addEventListener('click', () => a.onClick(this));
        right.appendChild(b);
      });
      if (cfg.form) {
        const add = el('button', 'btn btn-sm btn-success', cfg.form.addLabel || '新增');
        add.type = 'button';
        add.addEventListener('click', () => this.openForm(null));
        right.appendChild(add);
      }
      this.batchBtn = el('button', 'btn btn-sm btn-outline-danger', '批量删除');
      this.batchBtn.type = 'button';
      this.batchBtn.title = '未选择时不可用';
      this.batchBtn.addEventListener('click', () => this.batchDelete());
      if (cfg.canDelete !== false) right.appendChild(this.batchBtn);
      bar.appendChild(right);
      return bar;
    }

    async load() {
      const params = Object.assign({}, this.cfg.fixedParams || {}, this.params);
      let data;
      try {
        data = await SZ.api.get(this.cfg.api, params);
      } catch (err) {
        this.rows = [];
        this.total = 0;
        this.renderBody();
        SZ.toast(err.message, 'danger');
        return;
      }
      this.rows = data.list || [];
      this.total = data.total || 0;
      this.params.pageNum = data.pageNum || this.params.pageNum;
      this.render();
      if (this.cfg.onLoaded) this.cfg.onLoaded(this.rows, this);
    }

    /** 重新加载；页码越界时服务端自动返回有效页 */
    reload() {
      return this.load();
    }

    search() {
      this.params.pageNum = 1;
      this.filterInputs.forEach((f) => {
        this.params[f.key] = f.input.value === '' ? undefined : f.input.value;
      });
      const kwInput = this.el.querySelector('.sz-kw');
      if (kwInput) this.params.kw = kwInput.value.trim() || undefined;
      this.reload();
    }

    reset() {
      this.params = { pageNum: 1, pageSize: this.params.pageSize };
      this.filterInputs.forEach((f) => {
        f.input.value = '';
      });
      const kwInput = this.el.querySelector('.sz-kw');
      if (kwInput) kwInput.value = '';
      this.reload();
    }

    canDelete(row) {
      if (this.cfg.canDelete === false) return false;
      if (!SZ.me()) return '游客无删除权限，请先登录';
      if (this.cfg.canDelete) {
        const r = this.cfg.canDelete(row);
        if (r === undefined || r === null || r === true) return true;
        return r === false ? '当前记录不可删除' : r;
      }
      return true;
    }

    render() {
      const cfg = this.cfg;
      // 表头
      let head = '';
      if (cfg.selectable) {
        head += '<th class="sz-check" title="全选本页 / 取消全选"><input type="checkbox" class="form-check-input sz-check-all"></th>';
      }
      (cfg.columns || []).forEach((c) => {
        head += '<th' + (c.width ? ' style="width:' + esc(c.width) + '"' : '') + '>' + esc(c.title) + '</th>';
      });
      if (cfg.rowActions && cfg.rowActions.length) head += '<th class="sz-ops">操作</th>';
      if (cfg.canDelete !== false) head += '<th class="sz-ops">删除</th>';
      this.thead.innerHTML = '<tr>' + head + '</tr>';
      const all = this.thead.querySelector('.sz-check-all');
      if (all) {
        all.addEventListener('change', () => {
          if (all.checked) {
            this.rows.forEach((r) => this.selected.add(r[cfg.idKey]));
          } else {
            this.selected.clear();
          }
          this.renderBody();
        });
      }
      this.renderBody();
    }

    renderBody() {
      const cfg = this.cfg;
      this.tbody.innerHTML = '';
      if (!this.rows.length) {
        this.tbody.appendChild(el('tr', '', '<td class="text-center text-muted py-5" colspan="20">暂无数据</td>'));
      }
      this.rows.forEach((row) => {
        const tr = el('tr');
        if (cfg.rowClass) tr.className = cfg.rowClass(row) || '';
        if (cfg.selectable) {
          const td = el('td', 'sz-check');
          const box = el('input', 'form-check-input');
          box.type = 'checkbox';
          box.checked = this.selected.has(row[cfg.idKey]);
          box.addEventListener('change', () => {
            if (box.checked) this.selected.add(row[cfg.idKey]);
            else this.selected.delete(row[cfg.idKey]);
            this.syncCheckAll();
            this.renderFoot();
          });
          td.appendChild(box);
          tr.appendChild(td);
        }
        (cfg.columns || []).forEach((c) => {
          const value = row[c.key];
          const html = c.render ? c.render(value, row, this) : esc(value === null || value === undefined ? '' : value);
          tr.appendChild(el('td', c.cls || '', html === null || html === undefined ? '' : String(html)));
        });
        if (cfg.rowActions && cfg.rowActions.length) {
          const td = el('td', 'sz-ops text-nowrap');
          cfg.rowActions.forEach((a) => {
            if (a.show && !a.show(row, this)) return;
            const b = el('button', 'btn btn-sm ' + (a.cls || 'btn-outline-primary btn-sm sz-op'), esc(a.title));
            b.type = 'button';
            b.addEventListener('click', () => a.onClick(row, this));
            td.appendChild(b);
          });
          tr.appendChild(td);
        }
        if (cfg.canDelete !== false) {
          const td = el('td', 'sz-ops');
          const reason = this.canDelete(row);
          const b = el('button', 'btn btn-sm btn-outline-danger', '删除');
          b.type = 'button';
          if (reason !== true) {
            b.disabled = true;
            b.title = String(reason);
          } else {
            b.addEventListener('click', () => this.deleteOne(row));
          }
          td.appendChild(b);
          tr.appendChild(td);
        }
        this.tbody.appendChild(tr);
      });
      this.syncCheckAll();
      this.renderFoot();
    }

    syncCheckAll() {
      const all = this.thead.querySelector('.sz-check-all');
      if (!all) return;
      const ids = this.rows.map((r) => r[this.cfg.idKey]);
      all.checked = ids.length > 0 && ids.every((id) => this.selected.has(id));
      all.indeterminate = ids.some((id) => this.selected.has(id)) && !all.checked;
    }

    renderFoot() {
      const cfg = this.cfg;
      const pages = Math.max(1, Math.ceil(this.total / this.params.pageSize));
      const page = this.params.pageNum;
      // 切页或更改筛选条件时清空选择，不暗中删除未展示的记录
      const shown = this.rows.map((r) => r[cfg.idKey]);
      const hidden = [...this.selected].filter((id) => !shown.includes(id));
      let cleared = false;
      if (hidden.length) {
        hidden.forEach((id) => this.selected.delete(id));
        cleared = true;
      }
      this.foot.innerHTML =
        '<div class="sz-foot-info">共 <b>' + this.total + '</b> 条，第 <b>' + page + '</b> / ' + pages + ' 页'
        + (cfg.selectable ? '，已选 <b class="sz-sel-count">' + this.selected.size + '</b> 项' : '') + '</div>'
        + '<div class="sz-foot-pager">'
        + '<button type="button" class="btn btn-sm btn-outline-secondary sz-prev" ' + (page <= 1 ? 'disabled' : '') + '>上一页</button>'
        + '<input type="number" class="form-control form-control-sm sz-page-no" min="1" max="' + pages + '" value="' + page + '" title="页码">'
        + '<button type="button" class="btn btn-sm btn-outline-secondary sz-next" ' + (page >= pages ? 'disabled' : '') + '>下一页</button>'
        + '<select class="form-select form-select-sm sz-size" title="每页条数">'
        + [5, 10, 20, 50].map((n) => '<option value="' + n + '"' + (n === this.params.pageSize ? ' selected' : '') + '>' + n + ' 条/页</option>').join('')
        + '</select></div>';
      this.foot.querySelector('.sz-prev').addEventListener('click', () => this.setPage(page - 1));
      this.foot.querySelector('.sz-next').addEventListener('click', () => this.setPage(page + 1));
      const pageInput = this.foot.querySelector(".sz-page-no");
      pageInput.addEventListener('change', () => this.setPage(parseInt(pageInput.value, 10) || 1));
      this.foot.querySelector('.sz-size').addEventListener('change', (e) => {
        this.params.pageSize = parseInt(e.target.value, 10);
        if (this.cfg.pageSizeCookie !== false) SZ.setCookie('sz_page_size', this.params.pageSize);
        this.params.pageNum = 1;
        this.reload();
      });
      this.batchBtn.disabled = this.selected.size === 0;
      this.batchBtn.textContent = '批量删除' + (this.selected.size ? '（' + this.selected.size + '）' : '');
      this.batchBtn.title = this.selected.size === 0 ? '请先勾选要删除的记录' : '';
      if (cleared) SZ.toast('切换了页面或筛选条件，之前的选择已清空', 'info');
    }

    setPage(page) {
      this.params.pageNum = Math.max(1, page);
      this.reload();
    }

    /** 翻页后保留当前筛选条件，仅更新地址栏，便于返回概览时恢复 */
    updateUrl() {
      const query = Object.keys(this.params)
        .filter((k) => this.params[k] !== undefined && this.params[k] !== null && this.params[k] !== '')
        .map((k) => encodeURIComponent(k) + '=' + encodeURIComponent(this.params[k]))
        .join('&');
      history.replaceState(null, '', SZ.ctx + location.pathname.substring(SZ.ctx.length) + (query ? '?' + query : ''));
    }

    // ---------------------------------------------------------------- 删除

    async deleteOne(row) {
      const label = this.cfg.typeLabel || '记录';
      const name = row[this.cfg.nameKey || 'name'] || row[this.cfg.idKey];
      if (!SZ.confirm('确定删除' + label + '「' + name + '」吗？' + (this.cfg.deleteNote || ''))) return;
      try {
        await SZ.api.post(this.cfg.api + '/' + row[this.cfg.idKey] + '/delete');
        SZ.toast('删除成功', 'success');
        this.selected.delete(row[this.cfg.idKey]);
        this.reload();
      } catch (err) {
        SZ.toast(err.message, 'danger');
      }
    }

    async batchDelete() {
      if (!this.selected.size) return;
      const ids = [...this.selected];
      const label = this.cfg.typeLabel || '记录';
      const ok = SZ.confirm('即将删除 ' + label + ' ' + ids.length + ' 项。\n'
        + (this.cfg.batchNote || '删除前由服务端逐项校验角色、数据归属、状态及关联约束，失败项会给出原因。'));
      if (!ok) return;
      try {
        const result = await SZ.api.post(this.cfg.api + '/batch-delete', { ids });
        this.selected.clear();
        if (result.failures && result.failures.length) {
          this.resultModalEl.querySelector('.modal-body').innerHTML =
            '<p>成功 <b class="text-success">' + result.success + '</b> 项，失败 <b class="text-danger">' + result.fail + '</b> 项：</p>'
            + '<ul class="mb-0">' + result.failures.map((f) => '<li>编号 ' + esc(f.id) + '：' + esc(f.reason) + '</li>').join('') + '</ul>';
          this.resultModal.show();
        } else {
          SZ.toast('批量删除成功，共 ' + result.success + ' 项', 'success');
        }
        this.reload();
      } catch (err) {
        SZ.toast(err.message, 'danger');
      }
    }

    // ---------------------------------------------------------------- 表单

    openForm(row, overrides) {
      const cfg = this.cfg.form;
      if (!cfg) return;
      this.editing = row;
      const title = row ? (cfg.editTitle || '编辑') : (cfg.addTitle || '新增');
      const dialog = this.formModalEl.querySelector('.modal-dialog');
      dialog.className = 'modal-dialog' + (cfg.size ? ' modal-' + cfg.size : '');
      this.formModalEl.querySelector('.modal-title').textContent = title;
      const form = this.formModalEl.querySelector('form');
      const alertBox = this.formModalEl.querySelector('.alert');
      alertBox.classList.add('d-none');
      form.innerHTML = '';
      // form.toForm：把列表行转换成表单字段的值（字段名与列名不一致时使用）
      const values = Object.assign({}, cfg.defaults || {}, row || {},
        row && cfg.toForm ? cfg.toForm(row) : null, overrides || {});
      this.fields = [];
      const grid = el('div', 'row g-3');
      (cfg.fields || []).forEach((f) => {
        const col = el('div', 'col-' + (f.cols || cfg.cols || (cfg.size ? 6 : 12)));
        const body = el('div');
        const hint = f.help ? '<div class="form-text">' + esc(f.help) + '</div>' : '';
        if (f.type !== 'hidden' && f.type !== 'custom') {
          body.innerHTML = '<label class="form-label' + (f.required ? ' required' : '') + '">' + esc(f.label) + '</label>';
        }
        const holder = el('div');
        body.appendChild(holder);
        body.insertAdjacentHTML('beforeend', hint);
        const control = this.buildField(f, values[f.key], values, holder);
        this.fields.push(Object.assign({ control }, f));
        col.appendChild(body);
        grid.appendChild(col);
      });
      form.appendChild(grid);
      form.onsubmit = (e) => e.preventDefault();
      this.formModalEl.querySelector('.sz-submit').onclick = () => this.submitForm();
      this.formModal.show();
      this.fields.forEach((f) => f.control.afterShow && f.control.afterShow());
    }

    buildField(f, value, values, holder) {
      const name = 'f_' + f.key;
      const attr = ' id="' + name + '" data-key="' + esc(f.key) + '"';
      const common = ' class="form-control' + (f.readonly ? ' bg-light' : '') + '"' + (f.readonly ? ' readonly' : '')
        + (f.maxlength ? ' maxlength="' + f.maxlength + '"' : '') + (f.placeholder ? ' placeholder="' + esc(f.placeholder) + '"' : '');
      const control = { value };
      // readonlyOnEdit：新增时可填、编辑时只读（如用户名）
      const locked = f.readonly || (f.readonlyOnEdit && this.editing);
      const set = (node) => {
        holder.appendChild(node);
        return node;
      };
      switch (f.type) {
        case 'hidden': {
          const input = set(el('input'));
          input.type = 'hidden';
          input.value = value === undefined || value === null ? '' : value;
          control.get = () => input.value;
          break;
        }
        case 'static': {
          const div = set(el('div', 'form-control-plaintext'));
          div.textContent = value === undefined || value === null ? '—' : String(value);
          control.get = () => value;
          break;
        }
        case 'select': {
          const select = set(el('select', 'form-select' + (f.readonly ? ' bg-light' : '') + (f.required ? ' required' : '')));
          select.innerHTML = attr + '<option value="">请选择</option>';
          const fill = (opts) => {
            SZ.options(opts).forEach((o) => {
              const opt = el('option', '', esc(o.label));
              opt.value = o.value;
              select.appendChild(opt);
            });
            select.value = value === undefined || value === null ? '' : String(value);
          };
          fill(f.options || []);
          if (f.url) {
            SZ.api.get(f.url).then((data) => fill(data)).catch((err) => SZ.toast(err.message, 'danger'));
          }
          control.get = () => select.value;
          break;
        }
        case 'multiselect': {
          // 多选：一组复选框，取值为数组（如角色、成员）
          const wrap = set(el('div', 'sz-multi'));
          const picked = new Set(Array.isArray(value) ? value
            : (typeof value === 'string' && value !== '' ? value.split(',') : []));
          const fill = (opts) => {
            wrap.innerHTML = SZ.options(opts).map((o) =>
              '<div class="form-check"><input class="form-check-input" type="checkbox" value="' + esc(o.value) + '"'
              + (picked.has(String(o.value)) ? ' checked' : '') + '><label class="form-check-label">' + esc(o.label) + '</label></div>').join('');
            wrap.querySelectorAll('input').forEach((i) => i.addEventListener('change', () => {
              if (i.checked) picked.add(i.value);
              else picked.delete(i.value);
            }));
          };
          fill(f.options || []);
          if (f.url) {
            SZ.api.get(f.url).then((data) => fill(data)).catch((err) => SZ.toast(err.message, 'danger'));
          }
          control.get = () => [...picked];
          break;
        }
        case 'switch': {
          const box = set(el('div', 'form-check form-switch'));
          box.innerHTML = '<input' + attr + ' class="form-check-input" type="checkbox"><label class="form-check-label" for="' + name + '">' + esc(f.text || '是') + '</label>';
          const input = box.querySelector('input');
          input.checked = value === 1 || value === '1' || value === true || value === 'true';
          control.get = () => (input.checked ? 1 : 0);
          break;
        }
        case 'textarea': {
          const ta = set(el('textarea', 'form-control' + (f.required ? ' required' : '')));
          ta.setAttribute('id', name);
          ta.rows = f.rows || 3;
          ta.value = value === undefined || value === null ? '' : value;
          control.get = () => ta.value;
          break;
        }
        case 'point': {
          // 经纬度：手填与地图取点双向同步
          const wrap = set(el('div', 'sz-point'));
          wrap.innerHTML = '<div class="row g-2"><div class="col-6"><label class="form-label small mb-0">经度 longitude</label>'
            + '<input class="form-control form-control-sm sz-lng" type="number" step="0.000001" min="-180" max="180"></div>'
            + '<div class="col-6"><label class="form-label small mb-0">纬度 latitude</label>'
            + '<input class="form-control form-control-sm sz-lat" type="number" step="0.000001" min="-90" max="90"></div></div>'
            + '<div class="sz-map-holder"></div>';
          const lngInput = wrap.querySelector('.sz-lng');
          const latInput = wrap.querySelector('.sz-lat');
          const init = Array.isArray(value) ? value : (typeof value === 'string' && value.includes(',') ? value.split(',') : null);
          let pt = init || (f.defaultPoint || null);
          if (init) {
            lngInput.value = Number(init[0]).toFixed(6);
            latInput.value = Number(init[1]).toFixed(6);
          }
          let map = null;
          control.afterShow = () => {
            map = SZ.map(wrap.querySelector('.sz-map-holder'), {
              center: pt, zoom: f.zoom || 14, draw: 'point',
              onChange: (boundary, point) => {
                if (point) {
                  lngInput.value = Number(point[0]).toFixed(6);
                  latInput.value = Number(point[1]).toFixed(6);
                  control.value = point;
                }
              },
            });
            map.redraw();
          };
          const sync = () => {
            const lng = parseFloat(lngInput.value);
            const lat = parseFloat(latInput.value);
            if (!isFinite(lng) || !isFinite(lat)) return;
            pt = [lng, lat];
            map.setPoint(pt);
          };
          lngInput.addEventListener('change', sync);
          latInput.addEventListener('change', sync);
          control.get = () => {
            if (lngInput.value === '' || latInput.value === '') return null;
            return [parseFloat(lngInput.value), parseFloat(latInput.value)];
          };
          break;
        }
        case 'boundary': {
          // 边界绘制：矩形 / 圆形 / 多边形，可拖动顶点调整，数字修改后地图同步
          const wrap = set(el('div', 'sz-boundary'));
          const modes = f.shapes || ['RECT', 'CIRCLE', 'POLYGON'];
          wrap.innerHTML = '<div class="btn-group btn-group-sm sz-shapes">'
            + modes.map((m) => '<button type="button" class="btn btn-outline-success" data-shape="' + m + '">' + ({ RECT: '矩形', CIRCLE: '圆形', POLYGON: '多边形' }[m]) + '</button>').join('')
            + '</div> <button type="button" class="btn btn-sm btn-outline-danger sz-clear">清除</button>'
            + '<div class="form-text">在地图上绘制边界，拖动顶点可调整；中心点仅用于定位视图。</div>'
            + '<div class="sz-map-holder"></div>';
          let map = null;
          let current = value ? (typeof value === 'string' ? value : JSON.stringify(value)) : null;
          control.afterShow = () => {
            map = SZ.map(wrap.querySelector('.sz-map-holder'), {
              center: f.center, zoom: f.zoom || 14, draw: 'polygon', boundary: current,
              onChange: (boundary) => {
                current = boundary;
              },
            });
            map.redraw();
            if (!current) map.setMode(modes[0].toLowerCase());
          };
          wrap.querySelectorAll('[data-shape]').forEach((b) => {
            b.addEventListener('click', () => {
              map.clearShape();
              map.setMode(b.getAttribute('data-shape').toLowerCase());
            });
          });
          wrap.querySelector('.sz-clear').addEventListener('click', () => {
            current = null;
            map.clearShape();
            map.setMode(map.opts.draw);
          });
          control.get = () => current;
          break;
        }
        case 'upload': {
          const wrap = set(el('div', 'sz-upload'));
          const media = f.media || 'image';
          wrap.innerHTML = '<input class="form-control" type="file" accept="' + (media === 'audio' ? '.wav,.mp3,audio/*' : '.jpg,.jpeg,.png,image/*') + '">'
            + '<div class="progress d-none"><div class="progress-bar"></div></div><div class="sz-upload-preview mt-2"></div>';
          const input = wrap.querySelector('input');
          const bar = wrap.querySelector('.progress');
          const preview = wrap.querySelector('.sz-upload-preview');
          let attachment = value && typeof value === 'object' ? value : null;
          const show = (att) => {
            attachment = att;
            preview.innerHTML = att ? (att.mediaType === 'AUDIO' || media === 'audio'
              ? '<audio controls src="' + esc(att.url) + '" class="w-100"></audio><div class="small text-muted">' + esc(att.originalName) + '</div>'
              : '<img src="' + esc(att.url) + '" class="sz-thumb" alt="预览"><div class="small text-muted">' + esc(att.originalName) + '</div>') : '';
          };
          if (value && typeof value === 'object') show(value);
          else if (value && f.detailUrl) {
            SZ.api.get(f.detailUrl + value).then(show).catch(() => {});
          }
          input.addEventListener('change', async () => {
            const file = input.files[0];
            if (!file) return;
            bar.classList.remove('d-none');
            try {
              const att = await SZ.upload(file, f.visibility || 'PRIVATE', (p) => {
                bar.querySelector('.progress-bar').style.width = p + '%';
              });
              show(att);
              SZ.toast('上传成功', 'success');
            } catch (err) {
              SZ.toast(err.message, 'danger');
            }
            bar.classList.add('d-none');
          });
          control.get = () => (attachment ? attachment.id : null);
          break;
        }
        case 'custom': {
          const api = f.render(holder, value, values) || {};
          control.get = api.get || (() => value);
          control.validate = api.validate;
          control.afterShow = api.afterShow;
          break;
        }
        default: {
          const input = set(el('input', 'form-control' + (f.required ? ' required' : '') + (locked ? ' bg-light' : '')));
          input.readOnly = !!locked;
          input.type = f.type === 'number' ? 'number' : f.type || 'text';
          if (f.type === 'number') {
            if (f.min !== undefined) input.min = f.min;
            if (f.max !== undefined) input.max = f.max;
            input.step = f.step || 'any';
          }
          const text = value === undefined || value === null ? '' : String(value);
          input.value = f.type === 'datetime-local' ? text.replace(' ', 'T').substring(0, 16)
            : f.type === 'date' ? text.substring(0, 10) : text;
          input.setAttribute('id', name);
          if (f.maxlength) input.maxLength = f.maxlength;
          control.get = () => input.value;
        }
      }
      return control;
    }

    async submitForm() {
      const cfg = this.cfg.form;
      const form = this.formModalEl.querySelector('form');
      const alertBox = this.formModalEl.querySelector('.alert');
      const values = {};
      let error = null;
      this.fields.forEach((f) => {
        const v = f.control.get();
        values[f.key] = v;
        if (f.required && (v === undefined || v === null || v === '' || (Array.isArray(v) && !v.length))) {
          error = error || ('请填写' + f.label);
          if (form.querySelector('#f_' + f.key)) form.querySelector('#f_' + f.key).classList.add('is-invalid');
        }
        if (v && f.control.validate) {
          const msg = f.control.validate();
          if (msg) error = error || msg;
        }
        if (typeof v === 'string') {
          if (f.maxlength && v.length > f.maxlength) error = error || (f.label + '不能超过 ' + f.maxlength + ' 个字符');
          if (f.type === 'number' || f.type === undefined || f.type === 'text') {
            const num = f.type === 'number' ? Number(v) : null;
            if (f.type === 'number' && (isFinite(num) === false || (f.min !== undefined && num < f.min) || (f.max !== undefined && num > f.max))) {
              error = error || (f.label + '须在 ' + f.min + ' 至 ' + f.max + ' 之间');
            }
          }
        }
      });
      // 日期时间统一为 yyyy-MM-dd HH:mm:ss
      Object.keys(values).forEach((k) => {
        if (typeof values[k] === 'string' && /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}/.test(values[k])) {
          values[k] = values[k].replace('T', ' ') + (values[k].length === 16 ? ':00' : '');
        }
      });
      if (error) {
        alertBox.textContent = error;
        alertBox.classList.remove('d-none');
        return;
      }
      let body = values;
      if (cfg.beforeSubmit) {
        body = cfg.beforeSubmit(values, this.editing) || values;
      }
      const id = this.editing ? this.editing[this.cfg.idKey] : null;
      const url = id ? (cfg.updateUrl || this.cfg.api + '/' + id + '/update') : (cfg.createUrl || this.cfg.api);
      const btn = this.formModalEl.querySelector('.sz-submit');
      btn.disabled = true;
      try {
        const result = await SZ.api.post(url, body);
        this.formModal.hide();
        SZ.toast(id ? '保存成功' : '新增成功', 'success');
        if (cfg.afterSubmit) cfg.afterSubmit(result, this.editing, this);
        this.reload();
      } catch (err) {
        alertBox.textContent = err.message;
        alertBox.classList.remove('d-none');
      }
      btn.disabled = false;
    }

    // ---------------------------------------------------------------- 详情

    openDetail(row, html) {
      const body = this.detailModalEl.querySelector('.modal-body');
      const title = row[this.cfg.nameKey || 'name'] || this.cfg.typeLabel || '详情';
      this.detailModalEl.querySelector('.modal-title').textContent = title;
      if (html) {
        body.innerHTML = html;
      } else {
        body.innerHTML = '<dl class="row mb-0">' + (this.cfg.columns || []).map((c) =>
          '<dt class="col-sm-3">' + esc(c.title) + '</dt><dd class="col-sm-9">'
          + (c.render ? c.render(row[c.key], row, this) : esc(row[c.key] === null || row[c.key] === undefined ? '—' : row[c.key])) + '</dd>').join('') + '</dl>';
      }
      this.detailModal.show();
    }
  }

  SZ.list = (target, cfg) => new SzList(target, cfg);
  SZ.badge = badge;
  SZ.status = status;
  SZ.el = el;
})(window);
