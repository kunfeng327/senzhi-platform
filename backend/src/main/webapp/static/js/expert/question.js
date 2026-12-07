/**
 * 问题详情（桌面端）：问题内容、附件、答复时间线，以及按当前用户身份与问题状态显示的操作按钮。
 * 能做什么以服务端返回的 can 为准，服务端在每次操作时仍会再次校验。
 */
(function () {
  'use strict';
  const SZ = window.SZ;
  const esc = SZ.esc;
  const EXP = window.SZ_EXPERT;
  const root = document.getElementById('sz-page');

  const id = SZ.qs('id');
  if (!id) {
    root.innerHTML = '<div class="alert alert-warning">缺少问题编号，请从<a href="' + SZ.ctx + '/pages/expert/index">专家问答</a>进入。</div>';
    return;
  }

  const REPLY_NAMES = { REPLY: '专家答复', REQUEST: '专家请求', SUPPLEMENT: '提问人补充' };

  function attachmentHtml(list) {
    if (!list || !list.length) return '<span class="text-muted">无</span>';
    return list.map((a) => (a.media_type === 'AUDIO'
      ? '<div class="sx-att"><audio controls preload="none" src="' + esc(a.url) + '" style="height:36px"></audio><span class="small text-truncate">' + esc(a.original_name) + '</span></div>'
      : '<div class="sx-att"><a href="' + esc(a.url) + '" target="_blank"><img src="' + esc(a.url) + '" alt="" style="width:96px;height:96px;object-fit:cover;border-radius:8px"></a><span class="small">' + esc(a.original_name) + '</span></div>'
    )).join('');
  }

  function render(d) {
    root.innerHTML = '';
    const back = document.createElement('div');
    back.className = 'mb-2';
    back.innerHTML = '<a href="' + SZ.ctx + '/pages/expert/index">公开问答</a>' +
      (SZ.me() ? ' · <a href="' + SZ.ctx + '/pages/expert/mine">我的提问</a>' +
        (SZ.hasRole('EXPERT') ? ' · <a href="' + SZ.ctx + '/pages/expert/questions">专家工作台</a>' : '') : '');
    root.appendChild(back);

    const head = document.createElement('div');
    head.className = 'd-flex justify-content-between align-items-start flex-wrap gap-2';
    head.innerHTML = '<div><h5 class="mb-1">' + esc(d.title) + '</h5><div class="small text-muted">' + esc(d.questionNo) + ' · ' +
      SZ.fmtTime(d.createdAt) + '</div></div><div>' + SZ.status(d.status) + ' ' +
      SZ.badge(Number(d.isPublic) === 1 ? '公开' : '不公开', Number(d.isPublic) === 1 ? 'success' : 'secondary') + '</div>';
    root.appendChild(head);

    const info = document.createElement('dl');
    info.className = 'row sx-kv small mt-3';
    // 每行三组“标签：值”
    const kv = (k, v) => '<dt class="col-sm-1">' + esc(k) + '</dt><dd class="col-sm-3">' + v + '</dd>';
    info.innerHTML =
      kv('提问人', esc(d.userName || '—')) +
      kv('受理专家', esc(d.expertName || '未分派')) +
      kv('专业方向', esc(d.direction || '—')) +
      kv('关联物种', d.speciesId
        ? '<a target="_blank" href="' + SZ.ctx + '/pages/species/detail?id=' + d.speciesId + '">' + esc(d.speciesName || ('物种 #' + d.speciesId)) + '</a>' : '—') +
      kv('关联观察记录', d.observationId ? '#' + esc(d.observationId) : '—') +
      kv('提问时间', esc(SZ.fmtTime(d.createdAt)));
    root.appendChild(info);

    const body = document.createElement('div');
    body.className = 'border rounded p-3 bg-white';
    body.innerHTML = '<div class="fw-semibold mb-1">问题背景</div><div style="white-space:pre-wrap;word-break:break-word">' + (d.background ? esc(d.background) : '<span class="text-muted">未填写</span>') + '</div>' +
      '<div class="fw-semibold mt-3 mb-1">附件</div>' + attachmentHtml(d.attachments);
    if (d.chatMessage) {
      body.insertAdjacentHTML('beforeend', '<div class="fw-semibold mt-3 mb-1">来源：智能问答原问题（模拟模式 · ' +
        esc(d.chatMessage.answerMode || '') + '）</div><div class="text-muted" style="white-space:pre-wrap">' + esc(d.chatMessage.content) + '</div>');
    }
    root.appendChild(body);

    // 操作区
    const actions = document.createElement('div');
    actions.className = 'd-flex flex-wrap gap-2 my-3';
    const can = d.can || {};
    const btn = (label, cls, handler) => {
      const b = document.createElement('button');
      b.type = 'button';
      b.className = 'btn btn-sm ' + cls;
      b.textContent = label;
      b.addEventListener('click', handler);
      actions.appendChild(b);
    };
    const act = (path, body, okMessage, after) => async () => {
      try {
        await SZ.api.post('/api/expert/questions/' + d.id + '/' + path, body || {});
        SZ.toast(okMessage, 'success');
        if (after) after();
        else load();
      } catch (err) {
        SZ.toast(err.message, 'danger');
      }
    };
    if (can.assign) {
      btn('分派专家', 'btn-success', async () => {
        let options = [];
        try {
          const rows = await SZ.api.get('/api/auth/options', { role: 'EXPERT', pageNum: 1, pageSize: 100 });
          options = rows.map((u) => ({ value: u.id, label: (u.real_name || u.username) + '（' + u.username + '）' }));
        } catch (err) {
          SZ.toast(err.message, 'danger');
          return;
        }
        if (!options.length) {
          SZ.toast('暂无已认证专家，请先在账号管理中授权或审核专家申请', 'warning');
          return;
        }
        const values = await EXP.form('分派专家', [
          { key: 'expertId', label: '受理专家', type: 'select', required: true, options, help: '只能分派给具有专家角色的用户' },
          { key: 'title', label: '问题', type: 'static', value: d.title + '（方向：' + (d.direction || '未填写') + '）' },
        ], { okText: '确认分派' });
        if (values) await act('assign', values, '分派成功')();
      });
    }
    if (can.accept) btn('接收', 'btn-success', async () => {
      if (!SZ.confirm('接收后进入处理中，需要给出答复或要求补充材料。')) return;
      await act('accept', {}, '已接收')();
    });
    if (can.reject) btn('拒收', 'btn-outline-danger', async () => {
      const values = await EXP.promptText('拒收问题', '拒收原因（将通知提问人与管理员）');
      if (values) await act('reject', values, '已拒收，问题回到待分配')();
    });
    if (can.requestSupplement) btn('要求补充材料', 'btn-outline-warning', async () => {
      const values = await EXP.promptText('要求补充材料', '需要提问人补充的内容', { maxlength: 1000 });
      if (values) await act('request-supplement', values, '已通知提问人补充材料')();
    });
    if (can.reply) btn('答复', 'btn-success', async () => {
      const values = await EXP.promptText('专家答复', '答复内容', { rows: 7, maxlength: 5000, help: '答复后提问人可确认解决并选择是否公开' });
      if (values) await act('reply', values, '答复已发布')();
    });
    if (can.supplement) btn('补充材料', 'btn-primary', async () => {
      const values = await EXP.form('补充材料', [
        { key: 'content', label: '补充说明', type: 'textarea', required: true, maxlength: 2000, rows: 4 },
        { key: 'attachmentIds', label: '补充图片或录音', type: 'upload' },
      ], { okText: '提交补充' });
      if (values) await act('supplement', values, '补充材料已提交')();
    });
    if (can.confirm) btn('确认已解决', 'btn-success', async () => {
      if (!SZ.confirm('确认该问题已解决？确认后问题将关闭。')) return;
      await act('confirm', {}, '问题已确认解决')();
    });
    if (can.togglePublic) {
      const makePublic = Number(d.isPublic) !== 1;
      btn(makePublic ? '公开到公开问答' : '取消公开', makePublic ? 'btn-outline-success' : 'btn-outline-secondary', async () => {
        if (makePublic && !SZ.confirm('公开后，问题、答复与附件将对所有用户（含游客）可见。确定公开吗？')) return;
        await act('toggle-public', { isPublic: makePublic ? 1 : 0 }, makePublic ? '已公开' : '已取消公开')();
      });
    }
    if (can.edit) btn('编辑', 'btn-outline-primary', async () => {
      let directions = [];
      try {
        directions = await SZ.api.get('/api/expert/directions');
      } catch (err) {
        /* 方向列表加载失败时仍可手动填写 */
      }
      const values = await EXP.form('编辑问题', [
        { key: 'title', label: '问题标题', required: true, maxlength: 128, value: d.title },
        { key: 'direction', label: '专业方向', maxlength: 64, value: d.direction || '', datalist: directions },
        { key: 'background', label: '问题背景', type: 'textarea', rows: 5, maxlength: 5000, value: d.background || '' },
        { key: 'speciesId', label: '关联物种（可选）', type: 'species', help: d.speciesName ? '当前关联：' + d.speciesName + '；不重新选择将取消关联' : '' },
      ], { size: 'modal-lg' });
      if (values) await act('update', values, '保存成功')();
    });
    if (can.delete) btn('删除', 'btn-outline-danger', async () => {
      if (!SZ.confirm('确定删除这个问题吗？')) return;
      await act('delete', {}, '删除成功', () => SZ.go('/pages/expert/mine'))();
    });
    if (actions.childElementCount) root.appendChild(actions);

    // 答复时间线
    const timeline = document.createElement('div');
    timeline.className = 'card mt-2';
    timeline.innerHTML = '<div class="card-header">沟通记录</div><div class="card-body">' +
      (d.replies && d.replies.length
        ? '<div class="sx-timeline">' + d.replies.map((r) =>
          '<div class="sx-tl-item sx-tl-' + esc(r.replyType) + '">' +
          '<div class="small text-muted"><span class="fw-semibold">' + esc(REPLY_NAMES[r.replyType] || r.replyType) + '</span> · ' +
          esc(r.authorName || '') + (Number(r.authorIsExpert) === 1 ? '（专家）' : '') + ' · ' + SZ.fmtTime(r.createdAt) + '</div>' +
          '<div style="white-space:pre-wrap;word-break:break-word">' + esc(r.content) + '</div>' +
          ((r.attachments && r.attachments.length) ? attachmentHtml(r.attachments) : '') +
          '</div>').join('') + '</div>'
        : '<div class="text-muted">暂无沟通记录</div>') +
      '</div>';
    root.appendChild(timeline);
  }

  async function load() {
    try {
      render(await SZ.api.get('/api/expert/questions/' + id));
    } catch (err) {
      root.innerHTML = '<div class="alert alert-danger">' + esc(err.message) + '</div>' +
        '<a class="btn btn-outline-secondary" href="' + SZ.ctx + '/pages/expert/index">返回公开问答</a>';
    }
  }

  load();
})();
