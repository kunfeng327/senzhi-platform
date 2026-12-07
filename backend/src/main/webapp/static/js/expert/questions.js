/**
 * 专家工作台（桌面端）：待接收 / 处理中 / 待补充 / 已答复 / 待复核；
 * 管理员额外看到“待分配问题”并可分派专家。
 * 待复核列表与复核提交调用识图模块（M2）的接口，这里只负责页面展示。
 */
(function () {
  'use strict';
  const SZ = window.SZ;
  const esc = SZ.esc;
  const EXP = window.SZ_EXPERT;
  const root = document.getElementById('sz-page');

  if (!SZ.hasRole('EXPERT') && !SZ.isAdmin()) {
    root.innerHTML = '<div class="alert alert-warning">专家工作台仅对认证专家与管理员开放。' +
      '如需成为专家，请先提交<a href="' + SZ.ctx + '/pages/expert/apply">专家申请</a>。</div>';
    return;
  }

  const TABS = [
    { key: 'WAIT_ACCEPT', title: '待接收' },
    { key: 'PROCESSING', title: '处理中' },
    { key: 'WAIT_SUPPLEMENT', title: '待补充' },
    { key: 'ANSWERED', title: '已答复' },
    { key: 'REVIEW', title: '待复核' },
  ];
  if (SZ.isAdmin()) {
    // 管理员的待分配问题放在最前，便于先分派
    TABS.unshift({ key: 'WAIT_ASSIGN', title: '待分配问题' });
  }

  root.innerHTML =
    '<ul class="nav nav-tabs sx-tabs"></ul><div class="sx-panes border border-top-0 p-3"></div>' +
    (SZ.hasRole('EXPERT') ? '' : '<div class="sx-tip mt-2">你当前是管理员身份：可分派待分配问题；“待接收/处理中/已答复”中只显示分派给你本人的问题。</div>');
  const tabEl = root.querySelector('.sx-tabs');
  const paneEl = root.querySelector('.sx-panes');
  const panes = {};
  TABS.forEach((tab, index) => {
    const li = document.createElement('li');
    li.className = 'nav-item';
    const link = document.createElement('a');
    link.className = 'nav-link' + (index === 0 ? ' active' : '');
    link.href = 'javascript:;';
    link.textContent = tab.title;
    link.addEventListener('click', () => {
      tabEl.querySelectorAll('a').forEach((a) => a.classList.remove('active'));
      link.classList.add('active');
      Object.keys(panes).forEach((k) => panes[k].classList.toggle('d-none', k !== tab.key));
      // 切换标签页时刷新，保证看到最新的待办
      if (lists[tab.key]) lists[tab.key].reload();
    });
    li.appendChild(link);
    tabEl.appendChild(li);
    panes[tab.key] = document.createElement('div');
    panes[tab.key].classList.toggle('d-none', index !== 0);
    paneEl.appendChild(panes[tab.key]);
  });

  const lists = {};

  function questionColumns() {
    return [
      { key: 'title', title: '问题', render: (v, row) => '<a href="' + SZ.ctx + '/pages/expert/question?id=' + row.id + '">' + esc(v) + '</a>' },
      { key: 'direction', title: '方向', render: (v) => esc(v || '—') },
      { key: 'species_name', title: '关联物种', render: (v) => esc(v || '—') },
      { key: 'user_name', title: '提问人', render: (v) => esc(v || '—') },
      { key: 'expert_name', title: '受理专家', render: (v) => esc(v || '未分派') },
      { key: 'created_at', title: '提问时间', render: (v) => SZ.fmtTime(v) },
    ];
  }

  TABS.forEach((tab) => {
    if (tab.key === 'REVIEW') {
      lists[tab.key] = SZ.list(panes[tab.key], {
        api: '/api/observations/review-queue',
        title: '待复核的识别结果与观察记录',
        typeLabel: '复核对象',
        nameKey: 'title',
        keyword: { placeholder: '搜索编号、名称或提交人' },
        selectable: false,
        canDelete: false,
        columns: [
          { key: 'title', title: '对象', render: (v, row) => esc(v) },
          { key: 'target_type', title: '类型', render: (v) => SZ.badge(v === 'OBSERVATION' ? '观察记录' : '识别任务', v === 'OBSERVATION' ? 'primary' : 'info') },
          { key: 'submitter_name', title: '提交人', render: (v) => esc(v || '—') },
          { key: 'background', title: '复核申请说明', render: (v) => esc(v || '—') },
          { key: 'request_at', title: '申请时间', render: (v) => SZ.fmtTime(v) },
        ],
        rowActions: [{ title: '复核', onClick: (row) => openReview(row) }],
      });
      return;
    }
    const isAdminQueue = tab.key === 'WAIT_ASSIGN';
    lists[tab.key] = SZ.list(panes[tab.key], {
      api: '/api/expert/questions',
      fixedParams: isAdminQueue ? { scope: 'pending' } : { scope: 'expert', status: tab.key },
      title: tab.title,
      typeLabel: '问题',
      nameKey: 'title',
      selectable: !isAdminQueue,
      // 管理员在待分配页可删除问题；专家只处理，不删除
      canDelete: isAdminQueue ? true : false,
      columns: questionColumns(),
      rowActions: isAdminQueue
        ? [{ title: '查看', onClick: (row) => EXP.goQuestion(row.id) }, { title: '分派', onClick: (row) => openAssign(row) }]
        : [{ title: '查看并处理', onClick: (row) => EXP.goQuestion(row.id) }],
    });
  });

  /** 管理员分派：只能选择具有专家角色的用户（接口由账号模块提供） */
  async function openAssign(row) {
    let options;
    try {
      const rows = await SZ.api.get('/api/auth/options', { role: 'EXPERT', pageNum: 1, pageSize: 100 });
      options = rows.map((u) => ({ value: u.id, label: (u.real_name || u.username) + '（' + u.username + '）' }));
    } catch (err) {
      SZ.toast(err.message, 'danger');
      return;
    }
    if (!options.length) {
      SZ.toast('暂无已认证专家，请先审核专家申请或在账号管理中授权', 'warning');
      return;
    }
    const values = await EXP.form('分派专家', [
      { key: 'title', label: '问题', type: 'static', value: row.title + '（方向：' + (row.direction || '未填写') + '）' },
      { key: 'expertId', label: '受理专家', type: 'select', required: true, options, help: '分派后专家会收到站内通知，可接收或拒收' },
    ], { okText: '确认分派' });
    if (!values) return;
    try {
      await SZ.api.post('/api/expert/questions/' + row.id + '/assign', values);
      SZ.toast('分派成功', 'success');
      lists.WAIT_ASSIGN.reload();
    } catch (err) {
      SZ.toast(err.message, 'danger');
    }
  }

  /** 专家复核：结论三选一 + 结论物种 + 意见，提交到识图模块的复核接口 */
  async function openReview(row) {
    const values = await EXP.form('专家复核', [
      { key: 'target', label: '复核对象', type: 'static', value: (row.target_type === 'OBSERVATION' ? '观察记录 ' : '识别任务 ') + (row.title || row.target_no) },
      { key: 'conclusion', label: '复核结论', type: 'select', required: true, options: [
        ['CONFIRMED', '确认（识别正确）'], ['NEED_MATERIAL', '需补充材料'], ['UNCERTAIN', '暂不能确定']] },
      { key: 'speciesId', label: '专家结论物种（确认时填写）', type: 'species', help: '仅“确认”时需要选择；给出结论物种但现有材料不足时可选“需补充材料”' },
      { key: 'opinion', label: '复核意见', type: 'textarea', rows: 4, maxlength: 1000, help: '“需补充材料”“暂不能确定”时必须填写' },
    ], { size: 'modal-lg', okText: '提交复核' });
    if (!values) return;
    try {
      await SZ.api.post('/api/observations/review', {
        targetType: row.target_type,
        targetId: row.target_id,
        conclusion: values.conclusion,
        speciesId: values.speciesId || null,
        opinion: values.opinion || null,
      });
      SZ.toast('复核已提交', 'success');
      lists.REVIEW.reload();
    } catch (err) {
      SZ.toast(err.message, 'danger');
    }
  }
})();
