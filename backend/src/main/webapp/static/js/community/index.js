/**
 * 社区交流（公开页面，游客可看）：公告条、分类筛选、关键词查询、帖子卡片列表、详情弹窗（评论、点赞、举报）。
 * 列表为卡片形态，不使用 SZ.list；分页、空数据提示、关键词查询在此实现。
 */
(function () {
  'use strict';
  const CAT = { NOTE: '观察笔记', SCIENCE: '科普分享', ID_HELP: '求鉴定' };
  const esc = SZ.esc;
  const root = document.querySelector('#sz-page');
  const state = { pageNum: 1, pageSize: 9, kw: SZ.qs('kw') || '', category: SZ.qs('category') || '' };
  let detailModal = null;
  let active = null;

  /** 游客操作受限：提示并前往登录页 */
  function needLogin() {
    SZ.toast('请先登录后再操作', 'warning');
    SZ.go('/login.jsp?redirect=' + encodeURIComponent('/pages/community/index'));
  }

  function build() {
    root.innerHTML =
      '<div id="cz-ann" class="mb-3"></div>'
      + '<div class="d-flex flex-wrap gap-2 align-items-center mb-3">'
      + '<div class="btn-group btn-group-sm" id="cz-cats"></div>'
      + '<input id="cz-kw" class="form-control form-control-sm" style="max-width:240px" type="search" placeholder="搜索标题或正文">'
      + '<button id="cz-search" class="btn btn-sm btn-success" type="button">查询</button>'
      + '<a id="cz-mine" class="btn btn-sm btn-outline-success ms-auto" href="' + SZ.ctx + '/pages/community/mine">我的分享</a>'
      + '</div>'
      + '<div id="cz-grid" class="row g-3"></div>'
      + '<div id="cz-pager" class="d-flex align-items-center justify-content-between mt-3"></div>'
      + '<div id="cz-detail"></div>';
    const cats = ['', 'NOTE', 'SCIENCE', 'ID_HELP'];
    root.querySelector('#cz-cats').innerHTML = cats.map((c) =>
      '<button type="button" class="btn btn-outline-success' + (c === state.category ? ' active' : '')
      + '" data-cat="' + esc(c) + '">' + esc(c ? CAT[c] : '全部') + '</button>').join('');
    root.querySelectorAll('#cz-cats button').forEach((b) => b.addEventListener('click', () => {
      state.category = b.getAttribute('data-cat');
      state.pageNum = 1;
      root.querySelectorAll('#cz-cats button').forEach((x) => x.classList.toggle('active', x === b));
      load();
    }));
    root.querySelector('#cz-kw').value = state.kw;
    root.querySelector('#cz-search').addEventListener('click', search);
    root.querySelector('#cz-kw').addEventListener('keydown', (e) => { if (e.key === 'Enter') search(); });
    if (!SZ.me()) root.querySelector('#cz-mine').classList.add('d-none');
  }

  function search() {
    state.kw = root.querySelector('#cz-kw').value.trim();
    state.pageNum = 1;
    load();
  }

  /** 公告条：最新 5 条，点击查看全文 */
  async function loadAnnouncements() {
    const box = root.querySelector('#cz-ann');
    try {
      const data = await SZ.api.get('/api/community/announcements', { pageNum: 1, pageSize: 5 });
      if (!data.list.length) { box.innerHTML = ''; return; }
      box.innerHTML = '<div class="alert alert-warning py-2 mb-0"><strong class="me-2">公告</strong>'
        + data.list.map((a, i) => '<a href="javascript:;" class="me-3 cz-ann-item" data-i="' + i + '"><b>' + esc(a.title)
          + '</b> <small class="text-muted">' + esc(SZ.fmtDate(a.published_at)) + '</small></a>').join('') + '</div>';
      box.querySelectorAll('.cz-ann-item').forEach((n) => n.addEventListener('click', () => {
        const a = data.list[Number(n.getAttribute('data-i'))];
        SZ.toast(a.title + '：' + a.content, 'info', 8000);
      }));
    } catch (err) {
      box.innerHTML = '';
    }
  }

  /** 帖子卡片列表：标题、作者、时间、点赞/评论数、首图 */
  async function load() {
    const grid = root.querySelector('#cz-grid');
    grid.innerHTML = '<div class="text-center text-muted py-5 w-100">加载中…</div>';
    let data;
    try {
      data = await SZ.api.get('/api/community/posts', {
        pageNum: state.pageNum, pageSize: state.pageSize, kw: state.kw, category: state.category,
      });
    } catch (err) {
      grid.innerHTML = '<div class="text-center text-danger py-5 w-100">' + esc(err.message) + '</div>';
      return;
    }
    const rows = data.list || [];
    state.pageNum = data.pageNum || 1;
    grid.innerHTML = '';
    if (!rows.length) {
      grid.innerHTML = '<div class="text-center text-muted py-5 w-100">暂无数据，换个关键词或分类试试</div>';
    }
    rows.forEach((r) => {
      const col = document.createElement('div');
      col.className = 'col-12 col-md-6 col-xl-4';
      col.innerHTML = '<div class="card h-100 shadow-sm cz-card">'
        + (r.cover_url ? '<div class="cz-cover"><img src="' + esc(r.cover_url) + '" alt="帖子图片" loading="lazy"></div>' : '')
        + '<div class="card-body"><span class="badge bg-success-subtle text-success-emphasis">' + esc(CAT[r.category] || r.category) + '</span>'
        + '<h6 class="card-title mt-1">' + esc(r.title) + '</h6>'
        + '<div class="small text-muted">' + esc(r.author_name || '') + ' · ' + esc(SZ.fmtTime(r.published_at || r.created_at)) + '</div></div>'
        + '<div class="card-footer bg-transparent d-flex small text-muted">'
        + '<span><i class="bi bi-hand-thumbs-up"></i> ' + Number(r.like_count || 0) + '</span>'
        + '<span class="ms-auto"><i class="bi bi-chat"></i> ' + Number(r.comment_count || 0) + '</span></div></div>';
      col.querySelector('.card').addEventListener('click', () => openDetail(r.id));
      grid.appendChild(col);
    });
    const pages = Math.max(1, Math.ceil(data.total / state.pageSize));
    root.querySelector('#cz-pager').innerHTML =
      '<span class="text-muted">共 ' + data.total + ' 条，第 ' + state.pageNum + ' / ' + pages + ' 页</span>'
      + '<span><button type="button" class="btn btn-sm btn-outline-secondary" id="cz-prev"' + (state.pageNum <= 1 ? ' disabled' : '') + '>上一页</button> '
      + '<button type="button" class="btn btn-sm btn-outline-secondary" id="cz-next"' + (state.pageNum >= pages ? ' disabled' : '') + '>下一页</button></span>';
    root.querySelector('#cz-prev').addEventListener('click', () => { state.pageNum--; load(); });
    root.querySelector('#cz-next').addEventListener('click', () => { state.pageNum++; load(); });
  }

  // ---------------------------------------------------------------- 详情弹窗

  function openDetail(id) {
    active = { id, post: null };
    if (!detailModal) {
      const holder = root.querySelector('#cz-detail');
      holder.innerHTML = '<div class="modal fade" tabindex="-1"><div class="modal-dialog modal-lg"><div class="modal-content">'
        + '<div class="modal-header"><h5 class="modal-title">分享详情</h5><button type="button" class="btn-close" data-bs-dismiss="modal"></button></div>'
        + '<div class="modal-body"></div></div></div></div>';
      detailModal = new bootstrap.Modal(holder.firstChild);
    }
    detailModal._element.querySelector('.modal-body').innerHTML = '<div class="text-center text-muted py-5">加载中…</div>';
    detailModal.show();
    renderDetail();
  }

  /** 详情：正文、图片、点赞、举报、评论列表与发表评论 */
  async function renderDetail() {
    const body = detailModal._element.querySelector('.modal-body');
    let p;
    try {
      p = await SZ.api.get('/api/community/posts/' + active.id);
    } catch (err) {
      body.innerHTML = '<div class="text-danger">' + esc(err.message) + '</div>';
      return;
    }
    active.post = p;
    const me = SZ.me();
    const images = (p.images || []).map((im) => '<img src="' + esc(im.url) + '" class="cz-img" alt="图片">').join('');
    body.innerHTML =
      '<div class="d-flex align-items-start"><div class="flex-grow-1"><h5>' + esc(p.title) + '</h5>'
      + '<div class="small text-muted">' + esc(CAT[p.category] || p.category) + ' · ' + esc(p.author_name || '')
      + ' · ' + esc(SZ.fmtTime(p.published_at || p.createdAt)) + '</div></div>'
      + '<div class="ms-auto">' + SZ.status(p.status) + '</div></div>'
      + '<hr><div class="cz-content">' + esc(p.content) + '</div>'
      + (images ? '<div class="d-flex flex-wrap gap-2 my-2">' + images + '</div>' : '')
      + '<div class="d-flex align-items-center gap-2 mt-2">'
      + likeButton(p.liked, p.likeCount)
      + '<button type="button" class="btn btn-sm btn-outline-danger" id="cz-report">举报</button>'
      + '<a class="btn btn-sm btn-outline-secondary" href="' + SZ.ctx + '/pages/community/detail?id=' + p.id + '">独立页面</a></div>'
      + '<hr><h6>评论（<span id="cz-cmt-total">' + (p.comments || []).length + '</span>）</h6>'
      + '<div id="cz-cmt-list" class="mb-2"></div>'
      + (me ? '<div class="input-group"><textarea id="cz-cmt-text" class="form-control" rows="2" maxlength="500" placeholder="写下你的评论"></textarea>'
        + '<button type="button" class="btn btn-success" id="cz-cmt-send">发表</button></div>'
        : '<div class="text-muted small">游客提示：<a href="' + SZ.ctx + '/login.jsp?redirect=' + encodeURIComponent('/pages/community/index') + '">登录</a> 后才能评论和点赞</div>');
    body.querySelector('#cz-like').addEventListener('click', like);
    body.querySelector('#cz-report').addEventListener('click', report);
    if (me) body.querySelector('#cz-cmt-send').addEventListener('click', sendComment);
    renderComments();
  }

  function likeButton(liked, count) {
    return '<button type="button" class="btn btn-sm ' + (liked ? 'btn-success' : 'btn-outline-success') + '" id="cz-like">'
      + '<i class="bi bi-hand-thumbs-up' + (liked ? '-fill' : '') + '"></i> ' + (liked ? '已赞' : '点赞')
      + ' <span id="cz-like-count">' + Number(count || 0) + '</span></button>';
  }

  function renderComments() {
    const body = detailModal._element.querySelector('.modal-body');
    const list = body.querySelector('#cz-cmt-list');
    const me = SZ.me();
    const rows = active.post.comments || [];
    list.innerHTML = rows.length ? rows.map((c) =>
      '<div class="border rounded p-2 mb-1"><b>' + esc(c.user_name || c.username) + '</b> '
      + '<small class="text-muted">' + esc(SZ.fmtTime(c.created_at)) + '</small>'
      + (me && me.id === c.user_id ? ' <a href="javascript:;" class="small cz-cmt-del" data-id="' + c.id + '">删除</a>' : '')
      + '<div class="cz-content">' + esc(c.content) + '</div></div>').join('')
      : '<div class="text-muted small">还没有评论，来说两句吧</div>';
    list.querySelectorAll('.cz-cmt-del').forEach((a) => a.addEventListener('click', async () => {
      if (!SZ.confirm('确定删除这条评论吗？')) return;
      try {
        await SZ.api.post('/api/community/comments/' + a.getAttribute('data-id') + '/delete');
        SZ.toast('删除成功', 'success');
        renderDetail();
      } catch (err) { SZ.toast(err.message, 'danger'); }
    }));
  }

  /** 切换点赞状态，服务端保证同一用户只保留一条有效点赞 */
  async function like() {
    if (!SZ.me()) { needLogin(); return; }
    try {
      const r = await SZ.api.post('/api/community/posts/' + active.id + '/like');
      const holder = detailModal._element.querySelector('#cz-like').parentElement;
      holder.querySelector('#cz-like').outerHTML = likeButton(r.liked, r.likeCount);
      holder.querySelector('#cz-like').addEventListener('click', like);
    } catch (err) { SZ.toast(err.message, 'danger'); }
  }

  async function sendComment() {
    const ta = detailModal._element.querySelector('#cz-cmt-text');
    const content = ta.value.trim();
    if (!content) { SZ.toast('请填写评论内容', 'warning'); return; }
    try {
      await SZ.api.post('/api/community/posts/' + active.id + '/comments', { content });
      SZ.toast('评论成功', 'success');
      renderDetail();
    } catch (err) { SZ.toast(err.message, 'danger'); }
  }

  function report() {
    if (!SZ.me()) { needLogin(); return; }
    const reason = window.prompt('请填写举报原因（必填）');
    if (reason === null) return;
    if (!reason.trim()) { SZ.toast('举报原因不能为空', 'warning'); return; }
    SZ.api.post('/api/community/reports', { targetType: 'POST', targetId: active.id, reason: reason.trim() })
      .then(() => SZ.toast('举报已提交，等待处理', 'success'))
      .catch((err) => SZ.toast(err.message, 'danger'));
  }

  const style = document.createElement('style');
  style.textContent = '.cz-card{cursor:pointer}.cz-cover{height:150px;overflow:hidden}.cz-cover img{width:100%;height:100%;object-fit:cover}'
    + '.cz-img{width:160px;height:110px;object-fit:cover;border-radius:6px}.cz-content{white-space:pre-wrap;word-break:break-word}';
  document.head.appendChild(style);

  build();
  loadAnnouncements();
  load();
})();
