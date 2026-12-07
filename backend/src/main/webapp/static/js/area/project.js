/**
 * 项目管理（桌面端）。
 * - 项目列表：系统管理员看全部；单位管理者只看本单位项目；其余用户只看本人负责的项目。
 * - 详情弹窗：项目信息、成员维护（多选）、该项目下的任务列表（任务接口由任务模块提供）。
 * - 支持 ?orgId= 进入，只列该单位的项目。
 */
(function () {
  'use strict';
  const page = document.getElementById('sz-page');
  const esc = SZ.esc;
  const me = SZ.me();
  const isAdmin = SZ.isAdmin();
  const canManage = isAdmin || SZ.hasRole('ORG_MANAGER');
  const fixedOrgId = SZ.qs('orgId');
  const STATUS = [['ACTIVE', '进行中'], ['CLOSED', '已结项']];
  const NO_RIGHTS = '仅系统管理员或本单位管理者可维护项目';

  function openModal(title, size) {
    const wrap = document.createElement('div');
    wrap.innerHTML = '<div class="modal fade" tabindex="-1"><div class="modal-dialog ' + (size || '') + '"><div class="modal-content">'
      + '<div class="modal-header"><h5 class="modal-title"></h5><button type="button" class="btn-close" data-bs-dismiss="modal"></button></div>'
      + '<div class="modal-body"></div><div class="modal-footer"></div></div></div></div>';
    document.body.appendChild(wrap);
    wrap.querySelector('.modal-title').textContent = title;
    const instance = new bootstrap.Modal(wrap.firstChild);
    wrap.firstChild.addEventListener('hidden.bs.modal', () => wrap.remove());
    instance.show();
    return {
      body: wrap.querySelector('.modal-body'),
      footer: wrap.querySelector('.modal-footer'),
      close: () => instance.hide(),
    };
  }

  function button(label, cls, onClick) {
    const b = document.createElement('button');
    b.type = 'button';
    b.className = 'btn btn-sm ' + cls;
    b.textContent = label;
    b.addEventListener('click', onClick);
    return b;
  }

  function day(value) {
    return value ? SZ.fmtDate(value) : '—';
  }

  // ------------------------------------------------------------------
  // 表单：负责人随“所属单位”联动，只列出该单位的有效成员
  // ------------------------------------------------------------------

  async function loadMemberSelect(select, orgId, keep) {
    if (!orgId) {
      select.innerHTML = '<option value="">请先选择所属单位</option>';
      return;
    }
    select.innerHTML = '<option value="">加载中…</option>';
    try {
      const users = await SZ.api.get('/api/organizations/' + orgId + '/member-options');
      select.innerHTML = '<option value="">请选择负责人</option>';
      (users || []).forEach((u) => {
        const opt = document.createElement('option');
        opt.value = u.id;
        opt.textContent = u.name + '（' + u.username + '）' + (u.duty ? ' · ' + u.duty : '');
        select.appendChild(opt);
      });
      if (keep !== undefined && keep !== null && keep !== '') select.value = String(keep);
    } catch (err) {
      select.innerHTML = '<option value="">成员加载失败</option>';
      SZ.toast(err.message, 'danger');
    }
  }

  function leaderField() {
    return {
      key: 'leaderId', label: '项目负责人', type: 'custom', help: '须为项目所属单位的有效成员',
      render: (holder, value, values) => {
        const select = document.createElement('select');
        select.className = 'form-select';
        select.innerHTML = '<option value="">请先选择所属单位</option>';
        holder.appendChild(select);
        return {
          get: () => select.value || null,
          afterShow: () => {
            const form = holder.closest('form');
            const orgSelect = form.querySelector('#f_orgId');
            const initialOrg = (orgSelect && orgSelect.value) || values.orgId || (me && me.orgId) || null;
            loadMemberSelect(select, initialOrg, value);
            if (orgSelect) {
              orgSelect.addEventListener('change', () => {
                select.value = '';
                loadMemberSelect(select, orgSelect.value);
              });
            }
          },
        };
      },
    };
  }

  const fields = [{ key: 'name', label: '项目名称', required: true, maxlength: 64 }];
  if (isAdmin) {
    fields.push({ key: 'orgId', label: '所属单位', type: 'select', required: true, url: '/api/organizations/options' });
  }
  fields.push(leaderField(),
    { key: 'status', label: '状态', type: 'select', options: STATUS },
    { key: 'startDate', label: '开始日期', type: 'date' },
    { key: 'endDate', label: '结束日期', type: 'date' },
    { key: 'description', label: '项目说明', type: 'textarea', cols: 12, maxlength: 500 });

  // ------------------------------------------------------------------
  // 列表（单位筛选的选项先取到，再创建列表，以便按 ?orgId= 回显）
  // ------------------------------------------------------------------

  async function init() {
    let orgOptions = [];
    if (me && (isAdmin || canManage)) {
      try {
        orgOptions = (await SZ.api.get('/api/organizations/options')) || [];
      } catch (err) {
        SZ.toast(err.message, 'danger');
      }
    }
    const list = SZ.list(page, {
      api: '/api/projects',
      title: fixedOrgId ? '单位项目' : '项目管理',
      typeLabel: '项目',
      nameKey: 'name',
      form: canManage ? {
        size: 'lg',
        defaults: { status: 'ACTIVE' },
        fields,
        beforeSubmit: (values) => {
          const body = {
            name: values.name,
            status: values.status || 'ACTIVE',
            leaderId: values.leaderId || null,
            startDate: values.startDate || null,
            endDate: values.endDate || null,
            description: values.description,
          };
          // 单位管理者的项目固定属于本单位，所属单位由服务端决定
          if (isAdmin) body.orgId = values.orgId;
          return body;
        },
      } : false,
      columns: [
        { key: 'name', title: '项目名称', render: (v, row) => '<a href="javascript:void(0)" class="sz-project-link" data-id="' + row.id + '">' + esc(v) + '</a>' },
        { key: 'project_no', title: '项目编号' },
        { key: 'org_name', title: '所属单位' },
        { key: 'leader_name', title: '负责人', render: (v) => esc(v || '—') },
        { key: 'start_date', title: '起止日期', render: (v, row) => day(v) + ' ~ ' + day(row.end_date) },
        { key: 'status', title: '状态', render: (v) => SZ.status(v) },
        { key: 'member_count', title: '成员数' },
        { key: 'task_count', title: '任务数' },
      ],
      filters: [
        { key: 'orgId', label: '单位', type: 'select', options: orgOptions },
        { key: 'status', label: '状态', type: 'select', options: STATUS },
      ],
      canDelete: (row) => {
        if (!me) return '游客无删除权限，请先登录';
        if (isAdmin) return true;
        if (canManage && me.orgId === row.org_id) return true;
        return NO_RIGHTS;
      },
      rowActions: [
        { title: '编辑', show: (row) => isAdmin || (canManage && me.orgId === row.org_id), onClick: (row, l) => l.openForm(row) },
        { title: '详情', onClick: openDetail },
      ],
      onLoaded: () => {
        if (canManage) return;
        page.querySelectorAll('.sz-toolbar-right button').forEach((b) => {
          b.disabled = true;
          b.title = NO_RIGHTS;
        });
      },
    });

    if (!canManage) {
      // 无维护权限：拦截批量删除，避免勾选后按钮重新变为可用
      list.batchDelete = () => SZ.toast(NO_RIGHTS, 'warning');
    }
    page.addEventListener('click', (e) => {
      const link = e.target.closest('.sz-project-link');
      if (!link) return;
      const row = list.rows.find((r) => String(r.id) === link.getAttribute('data-id'));
      if (row) openDetail(row);
    });
  }

  // ------------------------------------------------------------------
  // 详情：项目信息、成员维护、任务列表
  // ------------------------------------------------------------------

  async function openDetail(row) {
    let detail;
    try {
      detail = await SZ.api.get('/api/projects/' + row.id);
    } catch (err) {
      // 403“系统拒绝非授权操作”：不能访问其他单位的项目
      SZ.toast(err.message, 'danger');
      return;
    }
    const modal = openModal('项目详情 - ' + detail.name, 'modal-lg');
    const kv = (label, value) => '<dt class="col-sm-3">' + esc(label) + '</dt><dd class="col-sm-9">' + value + '</dd>';
    const members = detail.members || [];
    modal.body.innerHTML =
      '<dl class="row mb-2">' + [
        kv('项目编号', esc(detail.project_no)),
        kv('所属单位', esc(row.org_name || detail.org_id)),
        kv('负责人', esc(row.leader_name || '—')),
        kv('起止日期', esc(day(detail.start_date) + ' ~ ' + day(detail.end_date))),
        kv('状态', SZ.status(detail.status)),
        kv('项目说明', esc(detail.description || '—')),
      ].join('') + '</dl>'
      + '<hr><h6 class="mb-2">项目成员 <span class="text-muted small">（' + members.length + ' 人）</span></h6>'
      + '<div class="sz-members-box"></div>'
      + '<hr><h6 class="mb-2">项目任务 <span class="text-muted small">（' + (detail.task_count || 0) + ' 个）</span></h6>'
      + '<div class="sz-tasks-box"><div class="text-muted small">加载中…</div></div>';
    renderMembers(modal, detail);
    loadTasks(modal, detail);
    modal.footer.appendChild(button('关闭', 'btn-secondary', modal.close));
  }

  function renderMembers(modal, detail) {
    const box = modal.body.querySelector('.sz-members-box');
    const members = detail.members || [];
    if (!detail.can_manage) {
      box.innerHTML = members.length
        ? members.map((m) => SZ.badge(m.real_name + (m.user_id === detail.leader_id ? '（负责人）' : ''), 'secondary')).join(' ')
        : '<span class="text-muted">暂无成员</span>';
      return;
    }
    const select = document.createElement('select');
    select.className = 'form-select';
    select.multiple = true;
    select.size = 6;
    select.title = '按住 Ctrl 或 Shift 可多选';
    box.appendChild(select);
    box.appendChild(button('保存成员', 'btn-success mt-2', async () => {
      const userIds = Array.from(select.selectedOptions).map((o) => Number(o.value));
      try {
        await SZ.api.post('/api/projects/' + detail.id + '/members', { userIds });
        SZ.toast('项目成员已更新', 'success');
        modal.close();
      } catch (err) {
        SZ.toast(err.message, 'danger');
      }
    }));
    const note = document.createElement('div');
    note.className = 'form-text';
    note.textContent = '按住 Ctrl / Shift 点击可多选；项目负责人自动成为成员。成员须属于项目所属单位。';
    box.appendChild(note);

    const fill = (users) => {
      const seen = new Set();
      // 候选人：已在项目中的成员，加上本单位的有效成员
      const options = members.map((m) => ({ id: m.user_id, name: m.real_name, username: m.username })).concat(users || []);
      options.forEach((u) => {
        const key = String(u.id);
        if (seen.has(key)) return;
        seen.add(key);
        const opt = document.createElement('option');
        opt.value = key;
        opt.textContent = u.name + '（' + u.username + '）' + (key === String(detail.leader_id) ? ' · 负责人' : '');
        opt.selected = members.some((m) => String(m.user_id) === key);
        select.appendChild(opt);
      });
    };
    SZ.api.get('/api/organizations/' + detail.org_id + '/member-options').then(fill).catch(() => fill([]));
  }

  /** 项目下的任务列表由任务模块提供；未登录、无权限或接口未就绪时给出提示 */
  async function loadTasks(modal, detail) {
    const box = modal.body.querySelector('.sz-tasks-box');
    let data;
    try {
      data = await SZ.api.get('/api/tasks', { projectId: detail.id, pageNum: 1, pageSize: 50 });
    } catch (err) {
      const tips = { 401: '请先登录后查看任务', 403: '你没有查看该项目任务的权限', 404: '任务功能尚未开通（接口不存在）' };
      box.innerHTML = '<div class="alert alert-warning py-2 small">' + esc(tips[err.code] || ('任务加载失败：' + err.message)) + '</div>';
      return;
    }
    const tasks = (data && data.list) || [];
    if (!tasks.length) {
      box.innerHTML = '<div class="text-muted small">该项目下暂无调查任务</div>';
      return;
    }
    const th = (t) => '<th>' + esc(t) + '</th>';
    const td = (t) => '<td>' + t + '</td>';
    box.innerHTML = '<div class="table-responsive"><table class="table table-sm align-middle"><thead><tr>'
      + ['任务编号', '执行方式', '优先级', '状态', '起止时间'].map(th).join('') + '</tr></thead><tbody>'
      + tasks.map((t) => '<tr>'
        + td(esc(t.task_no || t.taskNo || t.id))
        + td(SZ.status(t.exec_type || t.execType))
        + td(SZ.status(t.priority))
        + td(SZ.status(t.status))
        + td(esc(SZ.fmtTime(t.start_time || t.startTime) + ' ~ ' + SZ.fmtTime(t.end_time || t.endTime)))
        + '</tr>').join('')
      + '</tbody></table></div>'
      + '<a class="small" href="' + SZ.ctx + '/pages/task/index?projectId=' + detail.id + '">在“调查任务”中查看全部任务 »</a>';
  }

  init();
})();
