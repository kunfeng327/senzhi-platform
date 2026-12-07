/**
 * 我的分享：SZ.list 表格，状态筛选，新增/编辑表单（标题、分类、正文、图片上传、存草稿/提交审核），重新提交。
 * 已发布的分享修改后不直接替换公开版本，而是进入待审核（服务端处理）。
 */
(function () {
  'use strict';
  const CAT = [['NOTE', '观察笔记'], ['SCIENCE', '科普分享'], ['ID_HELP', '求鉴定']];
  const MAX_IMAGES = 9;

  /**
   * 多图片上传字段（type:'custom'）：帖子图片须为公开文件（visibility:'PUBLIC'），
   * 编辑时先加载已有关联图片，点击缩略图移除。
   */
  function imagesField(holder, value, row) {
    holder.innerHTML = '<input type="file" class="form-control" accept=".jpg,.jpeg,.png,image/*" multiple>'
      + '<div class="form-text">最多 ' + MAX_IMAGES + ' 张，JPG/PNG，单张不超过 10MB；点击缩略图可移除</div>'
      + '<div class="d-flex flex-wrap gap-2 mt-2 cz-imgs"></div>';
    const input = holder.querySelector('input');
    const box = holder.querySelector('.cz-imgs');
    let ids = [];
    const add = (att) => {
      ids.push(att.id);
      const img = document.createElement('img');
      img.className = 'cz-thumb';
      img.src = att.url;
      img.title = '点击移除';
      img.addEventListener('click', () => {
        ids = ids.filter((x) => x !== att.id);
        img.remove();
      });
      box.appendChild(img);
    };
    if (row && row.id) {
      SZ.api.get('/api/community/posts/' + row.id).then((p) => (p.images || []).forEach(add)).catch(() => {});
    }
    input.addEventListener('change', async () => {
      for (const file of input.files) {
        if (ids.length >= MAX_IMAGES) { SZ.toast('图片不能超过 ' + MAX_IMAGES + ' 张', 'warning'); break; }
        try {
          add(await SZ.upload(file, 'PUBLIC'));
        } catch (err) { SZ.toast(err.message, 'danger'); }
      }
      input.value = '';
    });
    return { get: () => ids, validate: () => (ids.length > MAX_IMAGES ? '图片不能超过 ' + MAX_IMAGES + ' 张' : null) };
  }

  const SUBMITTABLE = ['DRAFT', 'REJECTED', 'OFFLINE'];

  const list = SZ.list('#sz-page', {
    api: '/api/community/posts',
    fixedParams: { mine: 1 },
    title: '我的分享',
    typeLabel: '分享',
    nameKey: 'title',
    filters: [
      { key: 'category', label: '分类', type: 'select', options: CAT },
      { key: 'status', label: '状态', type: 'select', options: [['DRAFT', '草稿'], ['PENDING', '待审核'], ['PUBLISHED', '已发布'], ['REJECTED', '退回修改'], ['OFFLINE', '已下架'], ['ALL', '全部']] },
    ],
    columns: [
      { key: 'cover_url', title: '首图', render: (v) => (v ? '<img class="cz-thumb" src="' + SZ.esc(v) + '" alt="">' : '—') },
      { key: 'title', title: '标题', render: (v, row) => '<a href="' + SZ.ctx + '/pages/community/detail?id=' + row.id + '">' + SZ.esc(v) + '</a>'
          + (Number(row.has_pending) === 1 ? ' <span class="badge text-bg-warning">修改待审核</span>' : '') },
      { key: 'category', title: '分类', render: (v) => SZ.esc((CAT.find((c) => c[0] === v) || [null, v])[1]) },
      { key: 'status', title: '状态', render: (v) => SZ.status(v) },
      { key: 'review_opinion', title: '审核意见', render: (v) => SZ.esc(v || '—') },
      { key: 'like_count', title: '点赞' },
      { key: 'comment_count', title: '评论' },
      { key: 'created_at', title: '创建时间', render: (v) => SZ.fmtTime(v) },
    ],
    // 作者可删草稿、退回、下架；已发布须先下架；管理员可删全部
    canDelete: (row) => {
      if (SZ.isAdmin()) return true;
      if (SUBMITTABLE.indexOf(row.status) >= 0) return true;
      return row.status === 'PUBLISHED' ? '已发布的分享需先由管理员下架后才能删除' : '审核中的分享不能删除，请等待审核结果';
    },
    rowActions: [
      { title: '查看', onClick: (row) => window.open(SZ.ctx + '/pages/community/detail?id=' + row.id) },
      { title: '编辑', show: (row) => row.status !== 'PENDING', onClick: (row, l) => l.openForm(row) },
      { title: '提交审核', cls: 'btn-outline-success btn-sm sz-op', show: (row) => SUBMITTABLE.indexOf(row.status) >= 0,
        onClick: async (row) => {
          if (!SZ.confirm('确定把分享「' + row.title + '」提交审核吗？')) return;
          try { await SZ.api.post('/api/community/posts/' + row.id + '/submit'); SZ.toast('已提交审核', 'success'); list.reload(); }
          catch (err) { SZ.toast(err.message, 'danger'); }
        } },
      { title: '审核意见', show: (row) => !!row.review_opinion, onClick: (row) => list.openDetail(row,
        '<p>当前状态：' + SZ.status(row.status) + '</p><p>审核意见：' + SZ.esc(row.review_opinion) + '</p>'
        + (row.status === 'REJECTED' ? '<p class="text-muted">请按意见补充资料后保存，再点击“提交审核”重新提交。</p>' : '')) },
    ],
    form: {
      size: 'lg',
      fields: [
        { key: 'title', label: '标题', required: true, maxlength: 128, cols: 8 },
        { key: 'category', label: '分类', type: 'select', required: true, options: CAT, cols: 4 },
        { key: 'content', label: '正文', type: 'textarea', required: true, rows: 8, maxlength: 20000, cols: 12 },
        { key: 'attachmentIds', label: '图片', type: 'custom', cols: 12 },
        { key: 'observationId', label: '关联观察记录编号', type: 'number', cols: 6, help: '可选，填写公开观察记录的编号' },
        { key: 'asDraft', label: '', type: 'switch', cols: 6, text: '存为草稿（暂不提交审核）', help: '仅在新增时生效；已发布的分享修改后需重新审核' },
      ],
      beforeSubmit: (values) => {
        const body = {
          title: values.title, category: values.category, content: values.content,
          attachmentIds: values.attachmentIds, asDraft: values.asDraft,
        };
        if (values.observationId !== '' && values.observationId !== null) body.observationId = values.observationId;
        return body;
      },
      afterSubmit: (result, editing) => {
        if (editing && editing.status === 'PUBLISHED') {
          SZ.toast('修改已保存，待管理员审核通过后才会替换已公开的内容', 'info', 6000);
        }
      },
    },
  });

  const style = document.createElement('style');
  style.textContent = '.cz-thumb{width:72px;height:54px;object-fit:cover;border-radius:4px;cursor:pointer}';
  document.head.appendChild(style);
})();
