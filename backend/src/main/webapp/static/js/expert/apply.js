/**
 * 专家申请（桌面端）：申请表单 + 我的申请状态；管理员在此审核申请。
 * 专家权限只能由管理员审核通过后在服务端授予，页面上没有任何“自助成为专家”的入口。
 */
(function () {
  'use strict';
  const SZ = window.SZ;
  const esc = SZ.esc;
  const EXP = window.SZ_EXPERT;
  const root = document.getElementById('sz-page');

  root.innerHTML = '<div class="sx-mine"></div><div class="sx-admin"></div>';
  const mineEl = root.querySelector('.sx-mine');
  const adminEl = root.querySelector('.sx-admin');

  function openForm(profile) {
    const editing = !!profile;
    return EXP.form(editing ? '重新提交专家申请' : '专家申请', [
      { key: 'direction', label: '专业方向', required: true, maxlength: 64, value: editing ? profile.direction : '', help: '如：植物、鸟类、兽类、两栖爬行类、昆虫' },
      { key: 'bio', label: '个人简介', type: 'textarea', rows: 4, maxlength: 500, value: editing ? (profile.bio || '') : '', help: '说明研究方向、从业或观测经历' },
      { key: 'attachmentId', label: '证明材料', type: 'upload', required: true, accept: '.jpg,.jpeg,.png', help: '上传资质证书或工作证明图片（JPG、PNG，不超过 10MB）' },
    ], { okText: '提交申请', submit: async (values) => {
      await SZ.api.post('/api/expert/apply', values);
    } }).then((values) => {
      if (values) SZ.toast('申请已提交，请等待管理员审核', 'success');
      return !!values;
    });
  }

  function renderMine(profile) {
    const card = document.createElement('div');
    card.className = 'card';
    let html = '<div class="card-header">我的专家申请</div><div class="card-body">';
    if (!profile) {
      html += '<p class="text-muted mb-2">你还没有提交过专家申请。认证专家可以在专家工作台处理分派的鉴定与问答。</p>' +
        '<button type="button" class="btn btn-success sx-apply">填写申请</button>';
    } else {
      const statusName = { PENDING: '待审核', APPROVED: '已认证', REJECTED: '已退回' }[profile.status] || profile.status;
      const color = { PENDING: 'warning', APPROVED: 'success', REJECTED: 'danger' }[profile.status] || 'secondary';
      html += '<dl class="row sx-kv mb-0">' +
        '<dt class="col-sm-2">专业方向</dt><dd class="col-sm-10">' + esc(profile.direction) + '</dd>' +
        '<dt class="col-sm-2">个人简介</dt><dd class="col-sm-10" style="white-space:pre-wrap">' + esc(profile.bio || '—') + '</dd>' +
        '<dt class="col-sm-2">证明材料</dt><dd class="col-sm-10">' + (profile.proofUrl
          ? '<a href="' + esc(profile.proofUrl) + '" target="_blank">' + esc(profile.proofName || '查看材料') + '</a>' : '—') + '</dd>' +
        '<dt class="col-sm-2">申请状态</dt><dd class="col-sm-10">' + SZ.badge(statusName, color) +
        (profile.reviewedAt ? ' <span class="small text-muted">处理时间 ' + esc(SZ.fmtTime(profile.reviewedAt)) + '</span>' : '') + '</dd>' +
        (profile.reviewOpinion ? '<dt class="col-sm-2">审核意见</dt><dd class="col-sm-10">' + esc(profile.reviewOpinion) + '</dd>' : '') +
        '</dl>';
      if (profile.status === 'REJECTED') {
        html += '<div class="mt-3"><button type="button" class="btn btn-success sx-reapply">修改并重新申请</button></div>';
      } else if (profile.status === 'PENDING') {
        html += '<div class="mt-3"><button type="button" class="btn btn-outline-danger sx-del">撤回申请</button></div>';
      } else if (profile.status === 'APPROVED') {
        html += '<div class="mt-3"><a class="btn btn-success" href="' + SZ.ctx + '/pages/expert/questions">进入专家工作台</a></div>';
      }
    }
    card.innerHTML = html + '</div>';
    mineEl.innerHTML = '';
    mineEl.appendChild(card);
    const applyBtn = card.querySelector('.sx-apply');
    if (applyBtn) {
      applyBtn.addEventListener('click', async () => {
        if (await openForm(null)) loadMine();
      });
    }
    const reapply = card.querySelector('.sx-reapply');
    if (reapply) {
      reapply.addEventListener('click', async () => {
        if (await openForm(profile)) loadMine();
      });
    }
    const del = card.querySelector('.sx-del');
    if (del) {
      del.addEventListener('click', async () => {
        if (!SZ.confirm('确定撤回专家申请吗？撤回后可重新提交。')) return;
        try {
          await SZ.api.post('/api/expert/applications/' + profile.id + '/delete');
          SZ.toast('申请已撤回', 'success');
          loadMine();
        } catch (err) {
          SZ.toast(err.message, 'danger');
        }
      });
    }
  }

  async function loadMine() {
    if (!SZ.me()) {
      mineEl.innerHTML = '<div class="sx-tip">请先<a href="' + SZ.ctx + '/login.jsp?redirect=' + encodeURIComponent('/pages/expert/apply') + '">登录</a>后提交专家申请。</div>';
      return;
    }
    try {
      renderMine(await SZ.api.get('/api/expert/profile'));
    } catch (err) {
      SZ.toast(err.message, 'danger');
    }
  }

  // ---------------------------------------------------------------- 管理员审核

  async function openReview(row, list, action) {
    const approve = action === 'APPROVE';
    const values = await EXP.form(approve ? '通过专家申请' : '退回专家申请', [
      { key: 'who', label: '申请人', type: 'static', value: (row.real_name || '') + '（' + row.username + '）' },
      { key: 'dir', label: '专业方向', type: 'static', value: row.direction },
      { key: 'bio', label: '个人简介', type: 'static', value: row.bio || '—' },
      { key: 'opinion', label: '审核意见', type: 'textarea', rows: 3, maxlength: 500, required: !approve, help: approve ? '通过后将给申请人授予专家权限' : '退回时必须填写原因' },
    ], { okText: approve ? '通过并授予专家权限' : '退回申请' });
    if (!values) return;
    try {
      await SZ.api.post('/api/expert/applications/' + row.id + '/review', { conclusion: action, opinion: values.opinion });
      SZ.toast(approve ? '已通过，申请人已获得专家权限' : '已退回申请', 'success');
      list.reload();
    } catch (err) {
      SZ.toast(err.message, 'danger');
    }
  }

  function renderAdmin() {
    if (!SZ.isAdmin()) return;
    SZ.list(adminEl, {
      api: '/api/expert/applications',
      title: '专家申请审核',
      typeLabel: '申请',
      nameKey: 'username',
      keyword: { placeholder: '搜索姓名、用户名或方向' },
      filters: [{ key: 'status', label: '状态', type: 'select', options: [['PENDING', '待审核'], ['APPROVED', '已认证'], ['REJECTED', '已退回']] }],
      selectable: false,
      canDelete: (row) => row.status === 'PENDING' ? true : '仅待审核的申请可删除',
      batchNote: '仅待审核的申请会被删除，其余会给出原因。',
      columns: [
        { key: 'real_name', title: '姓名', render: (v, row) => esc(v || row.username) },
        { key: 'username', title: '用户名' },
        { key: 'direction', title: '专业方向' },
        { key: 'bio', title: '简介', render: (v) => esc(v || '—') },
        { key: 'proof_url', title: '证明材料', render: (v, row) => (v ? '<a href="' + esc(v) + '" target="_blank">' + esc(row.proof_name || '查看') + '</a>' : '—') },
        { key: 'created_at', title: '申请时间', render: (v) => SZ.fmtTime(v) },
        { key: 'status', title: '状态', render: (v) => SZ.badge({ PENDING: '待审核', APPROVED: '已认证', REJECTED: '已退回' }[v] || v, { PENDING: 'warning', APPROVED: 'success', REJECTED: 'danger' }[v] || 'secondary') },
        { key: 'review_opinion', title: '审核意见', render: (v) => esc(v || '—') },
      ],
      rowActions: [
        {
          title: '通过',
          show: (row) => row.status === 'PENDING',
          onClick: (row, list) => openReview(row, list, 'APPROVE'),
        },
        {
          title: '退回',
          show: (row) => row.status === 'PENDING',
          onClick: (row, list) => openReview(row, list, 'REJECT'),
        },
      ],
    });
  }

  loadMine();
  renderAdmin();
})();
