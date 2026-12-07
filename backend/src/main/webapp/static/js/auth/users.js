/**
 * 账号与权限管理：系统管理员管理全部账号；单位管理者只能管理本单位成员。
 * 角色授权规则在服务端执行：只有超级管理员可授予超级管理员，单位管理者只能授予普通用户、作业人员。
 */
(function () {
  'use strict';
  const me = SZ.me();
  const root = document.querySelector('#sz-page');
  if (!me || !(SZ.isAdmin() || SZ.hasRole('ORG_MANAGER'))) {
    root.innerHTML = '<div class="alert alert-warning">账号管理仅系统管理员或单位管理者可用。</div>';
    return;
  }
  const admin = SZ.isAdmin();
  const ROLE_NAMES = {
    SUPER_ADMIN: ['超级管理员', 'dark'], ADMIN: ['系统管理员', 'primary'], ORG_MANAGER: ['单位管理者', 'success'],
    EXPERT: ['专家', 'warning'], WORKER: ['作业人员', 'info'], USER: ['注册用户', 'secondary'],
  };
  const roleBadges = (codes) => (codes ? String(codes).split(',') : []).map((c) =>
    SZ.badge(ROLE_NAMES[c] ? ROLE_NAMES[c][0] : c, ROLE_NAMES[c] ? ROLE_NAMES[c][1] : 'secondary')).join(' ');
  const roleOptions = () => Object.keys(ROLE_NAMES).filter((c) => admin || c === 'USER' || c === 'WORKER')
    .map((c) => [c, ROLE_NAMES[c][0]]);

  SZ.list(root, {
    api: '/api/admin/users',
    title: '账号与权限',
    typeLabel: '账号',
    nameKey: 'username',
    keyword: { placeholder: '用户名 / 姓名' },
    filters: [{ key: 'role', label: '角色', type: 'select', options: roleOptions() },
      { key: 'status', label: '状态', type: 'select', options: [['ACTIVE', '启用'], ['DISABLED', '禁用']] }],
    columns: [
      { key: 'username', title: '用户名' },
      { key: 'real_name', title: '姓名' },
      { key: 'role_names', title: '角色', render: (v, row) => roleBadges(row.role_codes) },
      { key: 'org_name', title: '所属单位' },
      { key: 'email', title: '邮箱' },
      { key: 'phone', title: '电话' },
      { key: 'status', title: '状态', render: (v) => SZ.status(v) },
      { key: 'created_at', title: '创建时间', render: (v) => SZ.fmtTime(v) },
    ],
    canDelete: (row) => (row.id === me.id ? '不能删除当前登录账号'
      : (admin || row.org_id === me.org_id ? true : '只能管理本单位成员')),
    form: {
      addTitle: '创建账号', editTitle: '编辑账号', size: 'lg',
      fields: [
        { key: 'username', label: '用户名（4-20 位字母、数字或下划线）', required: true, readonlyOnEdit: true },
        { key: 'password', label: '初始密码（留则为 123456）', type: 'password', cols: 6 },
        { key: 'realName', label: '姓名', required: true, cols: 6 },
        { key: 'email', label: '邮箱', maxlength: 64 },
        { key: 'phone', label: '电话', maxlength: 20 },
        { key: 'orgId', label: '所属单位编号（单位管理者创建时固定为本单位）', type: 'number', min: 1 },
        { key: 'roleCodes', label: '角色（创建时授予，之后可在“授权”中调整）', type: 'multiselect', options: roleOptions(), cols: 12 },
      ],
      // 列表行的角色是逗号分隔字符串，编辑时转成数组回显；用户名与密码创建后不可在此修改
      toForm: (row) => ({ roleCodes: row.role_codes, password: '' }),
      beforeSubmit: (v, editing) => {
        const body = { realName: v.realName, email: v.email, phone: v.phone, orgId: v.orgId || null };
        if (!editing) {
          body.username = v.username;
          body.roleCodes = v.roleCodes.join(',');
          if (v.password) body.password = v.password;
        }
        if (!admin) delete body.orgId;
        return body;
      },
    },
    rowActions: [
      { title: '授权', onClick: (row, list) => grant(row, list) },
      { title: '重置密码', onClick: (row) => resetPassword(row) },
      { title: '禁用', cls: 'btn-outline-warning', show: (row) => row.status === 'ACTIVE' && row.id !== me.id,
        onClick: (row, list) => setStatus(row, 'DISABLED', list) },
      { title: '启用', cls: 'btn-outline-success', show: (row) => row.status === 'DISABLED',
        onClick: (row, list) => setStatus(row, 'ACTIVE', list) },
    ],
  });

  function grant(row, list) {
    const current = row.role_codes ? row.role_codes.split(',') : [];
    const allowed = Object.keys(ROLE_NAMES).filter((c) => admin || c === 'USER' || c === 'WORKER');
    const body = document.createElement('div');
    body.innerHTML = '<div class="mb-2">' + roleBadges(row.role_codes) + ' <span class="text-muted small">当前角色</span></div>'
      + allowed.map((c) => '<div class="form-check"><input class="form-check-input" type="checkbox" value="' + c + '"'
        + (current.includes(c) ? ' checked' : '') + ' id="role-' + c + '"><label class="form-check-label" for="role-' + c + '">'
        + ROLE_NAMES[c][0] + '</label></div>').join('')
      + '<div class="form-text">' + (admin ? '只有超级管理员可以授予超级管理员权限。' : '单位管理者只能授予普通用户或作业人员角色。')
      + '禁止撤销最后一个有效超级管理员的权限。</div>';
    SZ.modal({
      title: '角色授权：' + row.username, body, submitText: '保存授权',
      onSubmit: async () => {
        const codes = [...body.querySelectorAll('input:checked')].map((i) => i.value);
        if (!codes.length) throw new Error('至少保留一个角色');
        await SZ.api.post('/api/admin/users/' + row.id + '/roles', { roleCodes: codes.join(',') });
        SZ.toast('授权成功', 'success');
        list.reload();
      },
    });
  }

  function resetPassword(row) {
    const body = document.createElement('div');
    body.innerHTML = '<div class="mb-3"><label class="form-label required">新密码（6-32 位）</label>'
      + '<input class="form-control" type="password" name="pwd" minlength="6" maxlength="32"></div>'
      + '<div class="form-text">重置后请通知 ' + SZ.esc(row.real_name) + ' 使用新密码登录。</div>';
    SZ.modal({
      title: '重置密码：' + row.username, body, size: 'md', submitText: '重置',
      onSubmit: async () => {
        const pwd = body.querySelector('[name=pwd]').value;
        if (pwd.length < 6) throw new Error('密码不能少于 6 位');
        await SZ.api.post('/api/admin/users/' + row.id + '/reset-password', { newPassword: pwd });
        SZ.toast('密码已重置', 'success');
      },
    });
  }

  async function setStatus(row, status, list) {
    const verb = status === 'ACTIVE' ? '启用' : '禁用';
    if (!SZ.confirm('确定' + verb + '账号「' + row.username + '」吗？' + (status === 'ACTIVE' ? '' : '禁用后该用户立即失去访问权限。'))) return;
    try {
      await SZ.api.post('/api/admin/users/' + row.id + '/status', { status });
      SZ.toast('状态已更新', 'success');
      list.reload();
    } catch (err) {
      SZ.toast(err.message, 'danger');
    }
  }
})();
