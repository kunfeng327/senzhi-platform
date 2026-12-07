/**
 * 专家问答首页（桌面端）：公开问答列表（游客可见）+ 我要提问。
 * 带 fromChat 参数时表示从智能问答转来，自动带入原问题。
 */
(function () {
  'use strict';
  const SZ = window.SZ;
  const esc = SZ.esc;
  const EXP = window.SZ_EXPERT;
  const root = document.getElementById('sz-page');

  root.innerHTML =
    '<div class="d-flex justify-content-between align-items-center mb-2">' +
    '<div><h5 class="mb-0">公开问答</h5><div class="small text-muted">专家已答复且提问人同意公开的问题</div></div>' +
    '<button type="button" class="btn btn-success sx-ask">我要提问</button></div>' +
    '<div class="mb-2 sx-account"></div>' +
    '<div class="sx-public"></div>';

  if (!SZ.me()) {
    // 游客只能浏览公开问答
    root.querySelector('.sx-ask').classList.add('d-none');
    root.querySelector('.sx-account').innerHTML = '<div class="sx-tip">登录后即可向认证专家提问，并可在“我的提问”中补充材料、确认解决。' +
      '<a href="' + SZ.ctx + '/login.jsp?redirect=' + encodeURIComponent('/pages/expert/index') + '">去登录</a></div>';
  } else {
    root.querySelector('.sx-account').innerHTML =
      '<a class="btn btn-sm btn-outline-success me-1" href="' + SZ.ctx + '/pages/expert/mine">我的提问</a>' +
      '<a class="btn btn-sm btn-outline-success me-1" href="' + SZ.ctx + '/pages/expert/apply">专家申请</a>' +
      (SZ.hasRole('EXPERT') ? '<a class="btn btn-sm btn-outline-success" href="' + SZ.ctx + '/pages/expert/questions">专家工作台</a>' : '');
  }

  SZ.list(root.querySelector('.sx-public'), {
    api: '/api/expert/questions',
    fixedParams: { public: 1 },
    keyword: { placeholder: '搜索公开问题' },
    selectable: false,
    canDelete: false,
    typeLabel: '问题',
    columns: [
      { key: 'title', title: '问题', render: (v, row) => '<a href="' + SZ.ctx + '/pages/expert/question?id=' + row.id + '">' + esc(v) + '</a>' },
      { key: 'direction', title: '方向', render: (v) => esc(v || '—') },
      { key: 'species_name', title: '关联物种', render: (v) => esc(v || '—') },
      { key: 'expert_name', title: '答复专家', render: (v) => esc(v || '—') },
      { key: 'reply_count', title: '回复数' },
      { key: 'created_at', title: '提问时间', render: (v) => SZ.fmtTime(v) },
    ],
    rowActions: [{ title: '查看答复', onClick: (row) => EXP.goQuestion(row.id) }],
  });

  root.querySelector('.sx-ask').addEventListener('click', async () => {
    const prefill = {};
    // 从智能问答转来：带入原问题作为标题与背景
    const fromChat = SZ.qs('fromChat');
    if (fromChat) {
      try {
        const msg = await SZ.api.get('/api/chat/messages/' + encodeURIComponent(fromChat));
        const content = String(msg.content || '').trim();
        prefill.chatMessageId = msg.id;
        prefill.background = content;
        prefill.title = content.length > 60 ? content.substring(0, 60) : content;
      } catch (err) {
        SZ.toast(err.message + '，请直接填写问题', 'warning');
      }
    }
    const id = await EXP.openAskForm(prefill);
    if (id) SZ.go('/pages/expert/question?id=' + id);
  });
})();
