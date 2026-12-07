/**
 * 单位管理（桌面端）。
 * - 单位列表：新增、编辑、删除、批量删除仅系统管理员可用；单位管理者只看本单位。
 * - 行操作「成员管理」：成员列表、添加成员、移除成员（系统管理员或本单位管理者）。
 * - 行操作「项目」：跳转到该单位的项目列表。
 */
(function () {
  'use strict';
  const page = document.getElementById('sz-page');
  const esc = SZ.esc;
  const me = SZ.me();
  
  const isAdmin = SZ.isAdmin();
  const isManager = !isAdmin && SZ.hasRole('ORG_MANAGER');

  const NO_RIGHTS = isGuest ? '游客无此权限，请先登录' : '仅系统管理员与单位管理者可使用单位管理';
  const NO_RIGHTS_ADMIN = '仅系统管理员可新增、删除单位';

  /** 通用弹窗：返回 { body, footer, close }，关闭后自动从页面移除 */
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

  function button(label, cls, onClick, disabled, title) {
    const b = document.createElement('button');
    b.type = 'button';
    b.className = 'btn btn-sm ' + cls;
    b.textContent = label;
    if (disabled) {
      b.disabled = true;
      b.title = title || '';
    } else {
      b.addEventListener('click', onClick);
    }
    return b;
  }

  // ------------------------------------------------------------------
  // 成员管理弹窗
  // ------------------------------------------------------------------

  async function openMembers(org) {
    const canEdit = isAdmin || (isManager && me.orgId === org.id);
    const modal = openModal('成员管理 - ' + org.name, 'modal-lg');
    modal.body.innerHTML =
      '<div class="alert alert-secondary small py-2">一个用户同一时间只能属于一个单位；移出单位后该用户不再属于本单位，项目成员关系同步清除。</div>'
      + '<table class="table table-sm align-middle"><thead><tr><th>姓名</th><th>用户名</th><th>职责</th><th>角色</th><th>状态</th><th class="text-end">操作</th></tr></thead>'
      + '<tbody class="sz-members"></tbody></table>';
    const form = document.createElement('form');
    form.className = 'row g-2 align-items-end sz-add';
    form.innerHTML =
      '<div class="col-5"><label class="form-label small mb-0">选择用户</label><select class="form-select form-select-sm sz-user" required><option value="">加载中…</option></select></div>'
      + '<div class="col-4"><label class="form-label small mb-0">成员职责</label><input class="form-control form-control-sm sz-duty" maxlength="64" placeholder="如：地面走查作业人员"></div>'
      + '<div class="col-3"><button type="submit" class="btn btn-sm btn-success w-100">添加成员</button></div>'
      + '<div class="alert alert-danger d-none mt-2"></div>';
    modal.body.appendChild(form);
    if (!canEdit) {
      form.classList.add('d-none');
    }

    const tbody = modal.body.querySelector('.sz-members');
    async function loadMembers() {
      let rows;
      try {
        rows = await SZ.api.get('/api/organizations/' + org.id + '/members');
      } catch (err) {
        SZ.toast(err.message, 'danger');
        rows = [];
      }
      tbody.innerHTML = '';
      if (!rows.length) {
        tbody.innerHTML = '<tr><td colspan="6" class="text-center text-muted py-4">暂无成员</td></tr>';
        return;
      }
      rows.forEach((row) => {
        const tr = document.createElement('tr');
        const roles = String(row.role_codes || '').split(',').filter(Boolean).map((r) => SZ.status(r)).join(' ');
        tr.innerHTML = '<td>' + esc(row.real_name) + '</td><td>' + esc(row.username) + '</td><td>' + esc(row.duty || '—') + '</td>'
          + '<td>' + roles + '</td><td>' + SZ.status(row.status) + (row.user_status === 'DISABLED' ? ' <span class="text-danger small">账号已禁用</span>' : '') + '</td>'
          + '<td class="text-end sz-ops"></td>';
        const ops = tr.querySelector('.sz-ops');
        if (row.status === 'ACTIVE') {
          const reason = !canEdit ? NO_RIGHTS : (row.user_id === me.id ? '不能移出当前登录账号' : true);
          ops.appendChild(button('移出', 'btn-outline-danger', () => remove(row), reason !== true, reason === true ? '' : reason));
        } else {
          ops.appendChild(el('span', 'text-muted small', '已移出'));
        }
        tbody.appendChild(tr);
      });
    }

    function el(tag, cls, text) {
      const node = document.createElement(tag);
      node.className = cls;
      node.textContent = text;
      return node;
    }

    async function remove(row) {
      if (!SZ.confirm('确定将「' + row.real_name + '」移出单位「' + org.name + '」吗？')) return;
      try {
        await SZ.api.post('/api/organizations/' + org.id + '/members/' + row.user_id + '/remove');
        SZ.toast('该成员已移出单位', 'success');
        loadMembers();
        loadUsers();
      } catch (err) {
        SZ.toast(err.message, 'danger');
      }
    }

    // 用户下拉：不带 role 参数，列出可选用户；已在其他单位的用户由服务端拒绝并提示
    const userSelect = form.querySelector('.sz-user');
    async function loadUsers() {
      try {
        const users = await SZ.api.get('/api/auth/options', { pageNum: 1, pageSize: 100 });
        userSelect.innerHTML = '<option value="">请选择用户</option>';
        (users || []).forEach((u) => {
          const opt = document.createElement('option');
          opt.value = u.id;
          opt.textContent = u.real_name + '（' + u.username + '）';
          userSelect.appendChild(opt);
        });
      } catch (err) {
        userSelect.innerHTML = '<option value="">用户列表加载失败</option>';
        SZ.toast(err.message, 'danger');
      }
    }

    form.addEventListener('submit', async (e) => {
      e.preventDefault();
      const alertBox = form.querySelector('.alert');
      alertBox.classList.add('d-none');
      const userId = userSelect.value;
      const duty = form.querySelector('.sz-duty').value.trim();
      if (!userId) {
        alertBox.textContent = '请选择要添加的用户';
        alertBox.classList.remove('d-none');
        return;
      }
      try {
        await SZ.api.post('/api/organizations/' + org.id + '/members', { userId, duty });
        SZ.toast('成员已添加', 'success');
        form.querySelector('.sz-duty').value = '';
        loadMembers();
      } catch (err) {
        alertBox.textContent = err.message;
        alertBox.classList.remove('d-none');
      }
    });

    modal.footer.appendChild(button('关闭', 'btn-secondary', modal.close));
    loadMembers();
    if (canEdit) loadUsers();
    else userSelect.innerHTML = '<option value="">无添加权限</option>';
  }

  // ------------------------------------------------------------------
  // 页面
  // ------------------------------------------------------------------

  if (!isAdmin && !isManager) {
    page.innerHTML = '<div class="alert alert-warning">' + esc(NO_RIGHTS) + '</div>';
    return;
  }

  const STATUS = [['ACTIVE', '启用'], ['DISABLED', '停用']];
  const list = SZ.list(page, {
    api: '/api/organizations',
    title: '单位管理',
    typeLabel: '单位',
    nameKey: 'name',
    deleteNote: '',
    columns: [
      { key: 'name', title: '单位名称' },
      { key: 'intro', title: '简介', render: (v) => esc(v || '—') },
      { key: 'status', title: '状态', render: (v) => SZ.status(v) },
      { key: 'member_count', title: '成员数' },
      { key: 'project_count', title: '项目数' },
      { key: 'area_count', title: '作业区数' },
      { key: 'created_at', title: '创建时间', render: (v) => SZ.fmtTime(v) },
    ],
    filters: [{ key: 'status', label: '状态', type: 'select', options: STATUS }],
    canDelete: () => isAdmin ? true : NO_RIGHTS_ADMIN,
    form: {
      addTitle: '新增单位',
      editTitle: '编辑单位',
      fields: [
        { key: 'name', label: '单位名称', required: true, maxlength: 64 },
        { key: 'intro', label: '单位简介', type: 'textarea', maxlength: 500, cols: 12 },
        { key: 'status', label: '状态', type: 'select', options: STATUS, cols: 12 },
      ],
      defaults: { status: 'ACTIVE' },
      beforeSubmit: (values) => ({ name: values.name, intro: values.intro, status: values.status || 'ACTIVE' }),
    },
    rowActions: [
      { title: '编辑', show: () => isAdmin, onClick: (row, l) => l.openForm(row) },
      { title: '成员管理', onClick: openMembers },
      { title: '项目', onClick: (row) => SZ.go('/pages/area/project?orgId=' + row.id) },
    ],
    onLoaded: syncToolbar,
  });
  if (!isAdmin) {
    // 单位管理者没有删除权限：拦截批量删除，避免勾选后按钮重新变为可用
    list.batchDelete = () => SZ.toast(NO_RIGHTS_ADMIN, 'warning');
  }
  syncToolbar();

  /** 单位管理者只看本单位：新增、编辑、删除仅系统管理员可做 */
  function syncToolbar() {
    if (isAdmin) return;
    page.querySelectorAll('.sz-toolbar-right button').forEach((b) => {
      b.disabled = true;
      b.title = NO_RIGHTS_ADMIN;
    });
  }
})();
