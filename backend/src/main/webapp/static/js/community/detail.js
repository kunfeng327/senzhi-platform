/**
 * 帖子详情页：正文、图片、评论列表与发表评论、点赞、举报。
 * 未公开的帖子只有作者本人与管理员可见（服务端校验），作者可在此看到审核意见。
 */
(function () {
  'use strict';
  const CAT = { NOTE: '观察笔记', SCIENCE: '科普分享', ID_HELP: '求鉴定' };
  const esc = SZ.esc;
  const root = document.querySelector('#sz-page');
  const id = SZ.qs('id');
  let post = null;

  function needLogin() {
    SZ.toast('请先登录后再操作', 'warning');
    SZ.go('/login.jsp?redirect=' + encodeURIComponent('/pages/community/detail?id=' + id));
  }

  function likeButton(liked, count) {
    return '<button type="button" class="btn btn-sm ' + (liked ? 'btn-success' : 'btn-outline-success') + '" id="cz-like">'
      + '<i class="bi bi-hand-thumbs-up' + (liked ? '-fill' : '') + '"></i> ' + (liked ? '已赞' : '点赞')
      + ' <span id="cz-like-count">' + Number(count || 0) + '</span></button>';
  }

  async function load() {
    if (!id) {
      root.innerHTML = '<div class="text-muted">缺少帖子编号，<a href="' + SZ.ctx + '/pages/community/index">返回社区</a></div>';
      return;
    }
    let p;
    try {
      p = await SZ.api.get('/api/community/posts/' + id);
    } catch (err) {
      root.innerHTML = '<div class="alert alert-danger">' + esc(err.message)
        + ' <a href="' + SZ.ctx + '/pages/community/index">返回社区</a></div>';
      return;
    }
    post = p;
    const me = SZ.me();
    const images = (p.images || []).map((im) =>
      '<a href="' + esc(im.url) + '" target="_blank"><img src="' + esc(im.url) + '" class="cz-img" alt="图片"></a>').join('');
    const owner = me && me.id === p.authorId;
    root.innerHTML =
      '<a href="' + SZ.ctx + '/pages/community/index" class="small">← 返回社区</a>'
      + '<h4 class="mt-2">' + esc(p.title) + '</h4>'
      + '<div class="small text-muted">' + SZ.status(p.status) + ' ' + esc(CAT[p.category] || p.category)
      + ' · ' + esc(p.author_name || '') + ' · ' + esc(SZ.fmtTime(p.published_at || p.createdAt)) + '</div>'
      + (p.hasPending ? '<div class="alert alert-warning py-2 mt-2">您提交的修改正在等待管理员审核，当前显示的仍是已公开的版本。</div>' : '')
      + (p.reviewOpinion ? '<div class="alert alert-secondary py-2 mt-2">审核意见：' + esc(p.reviewOpinion) + '</div>' : '')
      + '<hr><div class="cz-content">' + esc(p.content) + '</div>'
      + (images ? '<div class="d-flex flex-wrap gap-2 my-2">' + images + '</div>' : '')
      + '<div class="d-flex align-items-center gap-2 mt-2" id="cz-ops">' + likeButton(p.liked, p.likeCount)
      + '<button type="button" class="btn btn-sm btn-outline-danger" id="cz-report">举报</button>'
      + (owner ? '<a class="btn btn-sm btn-outline-primary" href="' + SZ.ctx + '/pages/community/mine">管理我的分享</a>' : '') + '</div>'
      + '<hr><h6>评论（' + (p.comments || []).length + '）</h6><div id="cz-cmt-list" class="mb-2"></div>'
      + (me ? '<div class="input-group"><textarea id="cz-cmt-text" class="form-control" rows="2" maxlength="500" placeholder="写下你的评论"></textarea>'
        + '<button type="button" class="btn btn-success" id="cz-cmt-send">发表</button></div>'
        : '<div class="text-muted small">游客提示：<a href="' + SZ.ctx + '/login.jsp?redirect=' + encodeURIComponent('/pages/community/detail?id=' + id) + '">登录</a> 后才能评论和点赞</div>');
    root.querySelector('#cz-like').addEventListener('click', like);
    root.querySelector('#cz-report').addEventListener('click', report);
    if (me) root.querySelector('#cz-cmt-send').addEventListener('click', sendComment);
    renderComments();
  }

  function renderComments() {
    const list = root.querySelector('#cz-cmt-list');
    const me = SZ.me();
    const rows = post.comments || [];
    list.innerHTML = rows.length ? rows.map((c) =>
      '<div class="border rounded p-2 mb-1"><b>' + esc(c.user_name || c.username) + '</b> '
      + '<small class="text-muted">' + esc(SZ.fmtTime(c.created_at)) + '</small>'
      + (me && (me.id === c.user_id || SZ.isAdmin()) ? ' <a href="javascript:;" class="small cz-cmt-del" data-id="' + c.id + '">删除</a>' : '')
      + '<div class="cz-content">' + esc(c.content) + '</div></div>').join('')
      : '<div class="text-muted small">还没有评论，来说两句吧</div>';
    list.querySelectorAll('.cz-cmt-del').forEach((a) => a.addEventListener('click', async () => {
      if (!SZ.confirm('确定删除这条评论吗？')) return;
      try {
        await SZ.api.post('/api/community/comments/' + a.getAttribute('data-id') + '/delete');
        SZ.toast('删除成功', 'success');
        load();
      } catch (err) { SZ.toast(err.message, 'danger'); }
    }));
  }

  /** 切换点赞状态，服务端保证同一用户只保留一条有效点赞 */
  async function like() {
    if (!SZ.me()) { needLogin(); return; }
    try {
      const r = await SZ.api.post('/api/community/posts/' + id + '/like');
      root.querySelector('#cz-like').outerHTML = likeButton(r.liked, r.likeCount);
      root.querySelector('#cz-like').addEventListener('click', like);
    } catch (err) { SZ.toast(err.message, 'danger'); }
  }

  async function sendComment() {
    const ta = root.querySelector('#cz-cmt-text');
    const content = ta.value.trim();
    if (!content) { SZ.toast('请填写评论内容', 'warning'); return; }
    try {
      await SZ.api.post('/api/community/posts/' + id + '/comments', { content });
      SZ.toast('评论成功', 'success');
      load();
    } catch (err) { SZ.toast(err.message, 'danger'); }
  }

  function report() {
    if (!SZ.me()) { needLogin(); return; }
    const reason = window.prompt('请填写举报原因（必填）');
    if (reason === null) return;
    if (!reason.trim()) { SZ.toast('举报原因不能为空', 'warning'); return; }
    SZ.api.post('/api/community/reports', { targetType: 'POST', targetId: Number(id), reason: reason.trim() })
      .then(() => SZ.toast('举报已提交，等待处理', 'success'))
      .catch((err) => SZ.toast(err.message, 'danger'));
  }

  const style = document.createElement('style');
  style.textContent = '.cz-img{width:160px;height:110px;object-fit:cover;border-radius:6px}.cz-content{white-space:pre-wrap;word-break:break-word}';
  document.head.appendChild(style);

  load();
})();
