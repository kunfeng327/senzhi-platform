/**
 * 知道智能问答（桌面端）：左侧会话列表，右侧聊天区。
 * 所有回答均为模拟模式（关键词匹配生成），页面在每条助手消息下方标注并给出真实存在的引用条目。
 */
(function () {
  'use strict';
  const SZ = window.SZ;
  const esc = SZ.esc;
  const root = document.getElementById('sz-page');

  /** 模拟模式的标注文字，与后端 answer_mode 对应 */
  const MODE_NAMES = {
    SPECIES_MATCH: '命中物种档案',
    RULE_MATCH: '命中问答样例关键词',
    NO_MATCH: '未找到匹配内容',
  };
  const SUGGESTIONS = ['麻雀有什么特征？', '如何提交有效的野外观察记录？', '识图支持哪些图片格式？', '如何成为平台专家？'];

  const style = document.createElement('style');
  style.textContent = [
    '.qa-wrap { display:flex; gap:16px; height:calc(100vh - 150px); min-height:480px; }',
    '.qa-side { width:260px; flex-shrink:0; display:flex; flex-direction:column; background:#fff; border:1px solid #e5e7eb; border-radius:10px; overflow:hidden; }',
    '.qa-side-head { padding:12px; border-bottom:1px solid #f0f0f0; }',
    '.qa-sessions { flex:1; overflow:auto; }',
    '.qa-session { display:flex; align-items:center; padding:10px 12px; cursor:pointer; border-bottom:1px solid #f6f6f6; }',
    '.qa-session:hover { background:#f5f8f5; }',
    '.qa-session.active { background:#e8f2ea; }',
    '.qa-session-title { flex:1; min-width:0; overflow:hidden; text-overflow:ellipsis; white-space:nowrap; font-size:14px; }',
    '.qa-session-del { opacity:0; border:0; background:none; color:#9ca3af; }',
    '.qa-session:hover .qa-session-del { opacity:1; }',
    '.qa-main { flex:1; display:flex; flex-direction:column; background:#fff; border:1px solid #e5e7eb; border-radius:10px; overflow:hidden; }',
    '.qa-head { padding:10px 16px; border-bottom:1px solid #f0f0f0; display:flex; justify-content:space-between; align-items:center; gap:8px; }',
    '.qa-msgs { flex:1; overflow:auto; padding:16px; }',
    '.qa-row { display:flex; margin-bottom:14px; }',
    '.qa-row.user { justify-content:flex-end; }',
    '.qa-bubble { max-width:78%; padding:10px 14px; border-radius:12px; font-size:14px; line-height:1.7; white-space:pre-wrap; word-break:break-word; }',
    '.qa-row.assistant .qa-bubble { background:#f3f6f3; }',
    '.qa-row.user .qa-bubble { background:#166534; color:#fff; }',
    '.qa-meta { max-width:78%; margin: -6px 0 14px 0; font-size:12px; color:#6b7280; }',
    '.qa-refs { display:flex; flex-wrap:wrap; gap:6px; margin-top:6px; }',
    '.qa-input { display:flex; gap:8px; padding:12px; border-top:1px solid #f0f0f0; }',
    '.qa-input textarea { resize:none; }',
    '.qa-empty { text-align:center; color:#9ca3af; padding:60px 0; }',
  ].join('\n');
  document.head.appendChild(style);

  const state = { sessions: [], total: 0, pageNum: 1, current: null, messages: [], sending: false };

  root.innerHTML =
    '<div class="qa-wrap">' +
    '<div class="qa-side"><div class="qa-side-head"><button type="button" class="btn btn-success w-100 qa-new">新建会话</button></div>' +
    '<div class="qa-sessions"></div>' +
    '<div class="p-2 text-center"><button type="button" class="btn btn-sm btn-outline-secondary qa-more d-none">加载更多会话</button></div></div>' +
    '<div class="qa-main"><div class="qa-head"><span class="fw-semibold qa-title"></span>' +
    '<span class="badge text-bg-warning">模拟模式 · 关键词匹配生成</span></div>' +
    '<div class="qa-msgs"></div>' +
    '<div class="qa-input"><textarea class="form-control" rows="2" maxlength="1000" placeholder="输入问题，Enter 发送，Shift+Enter 换行"></textarea>' +
    '<button type="button" class="btn btn-success qa-send" style="width:88px">发送</button></div></div></div>';

  const sessionsEl = root.querySelector('.qa-sessions');
  const msgsEl = root.querySelector('.qa-msgs');
  const input = root.querySelector('.qa-input textarea');
  const sendBtn = root.querySelector('.qa-send');

  function scrollBottom() {
    msgsEl.scrollTop = msgsEl.scrollHeight;
  }

  // ---------------------------------------------------------------- 会话列表

  function renderSessions() {
    sessionsEl.innerHTML = '';
    state.sessions.forEach((s) => {
      const item = document.createElement('div');
      item.className = 'qa-session' + (state.current !== null && Number(s.id) === state.current ? ' active' : '');
      const title = document.createElement('span');
      title.className = 'qa-session-title';
      title.textContent = s.title;
      title.title = s.title + (s.last_time ? '（' + SZ.fmtTime(s.last_time) + '）' : '');
      const del = document.createElement('button');
      del.type = 'button';
      del.className = 'qa-session-del';
      del.title = '删除会话';
      del.textContent = '✕';
      del.addEventListener('click', async (e) => {
        e.stopPropagation();
        if (!SZ.confirm('确定删除会话「' + s.title + '」吗？')) return;
        try {
          await SZ.api.post('/api/chat/sessions/' + s.id + '/delete');
          SZ.toast('删除成功', 'success');
          if (state.current === Number(s.id)) {
            state.current = null;
            state.messages = [];
            renderMessages();
          }
          await loadSessions(true);
        } catch (err) {
          SZ.toast(err.message, 'danger');
        }
      });
      item.append(title, del);
      item.addEventListener('click', () => openSession(Number(s.id)));
      sessionsEl.appendChild(item);
    });
    if (!state.sessions.length) {
      sessionsEl.innerHTML = '<div class="text-center text-muted py-4 small">暂无历史会话</div>';
    }
    root.querySelector('.qa-more').classList.toggle('d-none', state.sessions.length >= state.total);
    // 标题跟随当前会话（提问后后端可能自动创建了新会话）
    const hit = state.sessions.find((s) => Number(s.id) === state.current);
    root.querySelector('.qa-title').textContent = hit ? hit.title : '新对话';
  }

  async function loadSessions(reset) {
    if (reset) state.pageNum = 1;
    try {
      const data = await SZ.api.get('/api/chat/sessions', { pageNum: state.pageNum, pageSize: 20 });
      state.sessions = reset ? data.list : state.sessions.concat(data.list);
      state.total = data.total;
      state.pageNum = data.pageNum;
      renderSessions();
      // 没有选中会话时默认打开最近的一个
      if (state.current === null && state.sessions.length) {
        await openSession(Number(state.sessions[0].id));
      }
    } catch (err) {
      SZ.toast(err.message, 'danger');
    }
  }

  // ---------------------------------------------------------------- 消息区

  /** 引用条目：物种与知识实体均为数据库中真实条目；未命中时给出图鉴检索与向专家提问入口 */
  /** 把原问题带到专家问答页：fromChat 为用户消息 id，由服务端校验归属 */
  function askExpert(messageId) {
    SZ.go('/pages/expert/index?fromChat=' + messageId);
  }

  function referenceHtml(ref) {
    if (!ref) return '';
    const name = esc(ref.name || '');
    if (ref.targetType === 'SPECIES') {
      return '<a class="btn btn-sm btn-outline-success" target="_blank" href="' + SZ.ctx + '/pages/species/detail?id=' + encodeURIComponent(ref.targetId) + '">物种：' + name + '</a>';
    }
    if (ref.targetType === 'ENTITY') {
      return '<button type="button" class="btn btn-sm btn-outline-secondary qa-entity" data-name="' + name + '" data-summary="' + esc(ref.summary || '') + '" data-note="' + esc(ref.note || '') + '">知识条目：' + name + '</button>';
    }
    if (ref.targetType === 'LINK_SPECIES') {
      return '<a class="btn btn-sm btn-success" target="_blank" href="' + SZ.ctx + '/pages/species/index">' + name + '</a>';
    }
    if (ref.targetType === 'LINK_EXPERT') {
      return '<button type="button" class="btn btn-sm btn-outline-primary qa-to-expert">' + name + '</button>';
    }
    return '';
  }

  function renderMessages() {
    msgsEl.innerHTML = '';
    if (!state.messages.length) {
      msgsEl.innerHTML = '<div class="qa-empty"><div class="fs-5 mb-2">你好，我是森知问答助手（模拟模式）</div>' +
        '<div class="small mb-3">可以问我：物种认识、影像采集、观察记录、平台操作</div>' +
        '<div>' + SUGGESTIONS.map((q) => '<button type="button" class="btn btn-sm btn-outline-secondary m-1 qa-suggest">' + esc(q) + '</button>').join('') + '</div></div>';
      msgsEl.querySelectorAll('.qa-suggest').forEach((b) => b.addEventListener('click', () => {
        input.value = b.textContent;
        send();
      }));
      return;
    }
    // 记录最近一条用户消息：助手消息上的“继续请教专家”把它带入提问表单
    let lastUser = null;
    state.messages.forEach((m) => {
      if (m.role === 'USER') lastUser = m;
      const row = document.createElement('div');
      row.className = 'qa-row ' + (m.role === 'USER' ? 'user' : 'assistant');
      const bubble = document.createElement('div');
      bubble.className = 'qa-bubble';
      bubble.textContent = m.content;
      row.appendChild(bubble);
      msgsEl.appendChild(row);
      if (m.role !== 'ASSISTANT') return;

      const meta = document.createElement('div');
      meta.className = 'qa-meta';
      const mode = m.answer_mode || '';
      meta.innerHTML = '<div>模拟模式 · 关键词匹配生成 · ' + esc(MODE_NAMES[mode] || mode) + ' · ' + esc(SZ.fmtTime(m.created_at)) +
        '</div><div class="qa-refs"></div>';
      const refs = meta.querySelector('.qa-refs');
      (m.references || []).forEach((ref) => refs.insertAdjacentHTML('beforeend', referenceHtml(ref)));
      // 未命中时引用中的“向专家提问”入口即为转专家按钮，不再重复显示
      if (lastUser && mode !== 'NO_MATCH') {
        const toExpert = document.createElement('button');
        toExpert.type = 'button';
        toExpert.className = 'btn btn-sm btn-outline-primary';
        toExpert.textContent = mode === 'NO_MATCH' ? '继续请教专家' : '仍不清楚？请教专家';
        toExpert.addEventListener('click', () => askExpert(lastUser.id));
        refs.appendChild(toExpert);
      }
      msgsEl.appendChild(meta);
    });
    msgsEl.querySelectorAll('.qa-to-expert').forEach((b) => b.addEventListener('click', () => askExpert(lastUser.id)));
    msgsEl.querySelectorAll('.qa-entity').forEach((b) => b.addEventListener('click', () => {
      const box = document.createElement('div');
      box.innerHTML = '<div class="modal fade" tabindex="-1"><div class="modal-dialog"><div class="modal-content">' +
        '<div class="modal-header"><h5 class="modal-title"></h5><button type="button" class="btn-close" data-bs-dismiss="modal"></button></div>' +
        '<div class="modal-body"><p class="text-muted small"></p><p class="mb-0"></p></div>' +
        '<div class="modal-footer"><a class="btn btn-outline-success" target="_blank" href="' + SZ.ctx + '/pages/species/index">到图鉴中查看相关物种</a></div></div></div></div>';
      document.body.appendChild(box);
      box.querySelector('.modal-title').textContent = '知识条目：' + b.getAttribute('data-name');
      box.querySelector('p').textContent = b.getAttribute('data-note') || '';
      box.querySelectorAll('p')[1].textContent = b.getAttribute('data-summary') || '平台知识条目';
      const inst = new window.bootstrap.Modal(box.firstChild);
      box.firstChild.addEventListener('hidden.bs.modal', () => box.remove());
      inst.show();
    }));
    scrollBottom();
  }

  async function openSession(id) {
    state.current = id;
    renderSessions();
    msgsEl.innerHTML = '<div class="qa-empty">加载中…</div>';
    try {
      state.messages = await SZ.api.get('/api/chat/sessions/' + id + '/messages');
      renderMessages();
    } catch (err) {
      state.current = null;
      msgsEl.innerHTML = '';
      SZ.toast(err.message, 'danger');
      renderSessions();
    }
  }

  async function newSession() {
    try {
      const s = await SZ.api.post('/api/chat/sessions', {});
      state.current = Number(s.id);
      state.messages = [];
      renderMessages();
      await loadSessions(true);
      input.focus();
    } catch (err) {
      SZ.toast(err.message, 'danger');
    }
  }

  // ---------------------------------------------------------------- 发送

  async function send() {
    const content = input.value.trim();
    if (!content || state.sending) return;
    state.sending = true;
    sendBtn.disabled = true;
    input.value = '';
    state.messages.push({ role: 'USER', content });
    renderMessages();
    try {
      const res = await SZ.api.post('/api/chat/ask', { sessionId: state.current, content });
      state.current = Number(res.session_id);
      state.messages.push({ id: res.message_id, role: 'ASSISTANT', content: res.answer, answer_mode: res.mode, references: res.references });
      renderMessages();
      await loadSessions(true);
    } catch (err) {
      // 发送失败时撤回刚显示的用户消息，并把内容放回输入框
      state.messages.pop();
      input.value = content;
      if (!state.messages.length) {
        state.current = null;
      }
      renderMessages();
      SZ.toast(err.message, 'danger');
    } finally {
      state.sending = false;
      sendBtn.disabled = false;
      input.focus();
    }
  }

  root.querySelector('.qa-new').addEventListener('click', newSession);
  root.querySelector('.qa-more').addEventListener('click', async () => {
    state.pageNum += 1;
    await loadSessions(false);
  });
  sendBtn.addEventListener('click', send);
  input.addEventListener('keydown', (e) => {
    if (e.key === 'Enter' && !e.shiftKey) {
      e.preventDefault();
      send();
    }
  });

  if (!SZ.me()) {
    // 页面对游客开放，但提问须登录
    root.innerHTML = '<div class="qa-empty"><div class="fs-4 mb-2">知道智能问答（模拟模式）</div>' +
      '<div class="text-muted mb-3">登录后即可向问答助手提问，回答由平台知识库关键词匹配生成。</div>' +
      '<a class="btn btn-success" href="' + SZ.ctx + '/login.jsp?redirect=' + encodeURIComponent('/pages/qa/index') + '">登录 / 注册</a></div>';
    return;
  }
  loadSessions(true);
})();
