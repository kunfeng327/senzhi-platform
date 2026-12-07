/**
 * 我的收藏：收藏的物种列表，可单个或批量取消收藏。
 * 取消收藏的接口按物种 ID 操作：POST /api/species/{id}/unfavorite、POST /api/species/favorites/batch-delete。
 */
(function () {
  'use strict';
  const root = document.querySelector('#sz-page');

  const list = SZ.list(root, {
    api: '/api/species/favorites',
    title: '我的收藏',
    typeLabel: '收藏',
    nameKey: 'name',
    pageSize: 12,
    canDelete: false,
    keyword: { placeholder: '名称 / 学名 / 物种编号' },
    columns: [
      { key: 'name', title: '物种', width: '220px', render: (v, row) =>
        '<a href="' + SZ.ctx + '/pages/species/detail?id=' + row.id + '">' + SZ.esc(v) + '</a>'
        + '<div class="small text-muted fst-italic">' + SZ.esc(row.scientific_name) + '</div>' },
      { key: 'category', title: '类别', render: (v) => SZ.status(v) },
      { key: 'protection_level', title: '保护等级' },
      { key: 'habitat', title: '生境' },
      { key: 'species_no', title: '物种编号' },
      { key: 'favorited_at', title: '收藏时间', render: (v) => SZ.fmtTime(v) },
    ],
    toolbar: [{
      title: '批量取消收藏', cls: 'btn-outline-danger',
      onClick: (l) => batchRemove(l),
    }],
    rowActions: [{ title: '取消收藏', cls: 'btn-outline-danger', onClick: async (row, l) => {
      if (!SZ.confirm('确定取消收藏「' + row.name + '」吗？')) return;
      try {
        await SZ.api.post('/api/species/' + row.id + '/unfavorite');
        SZ.toast('已取消收藏', 'success');
        l.reload();
      } catch (err) {
        SZ.toast(err.message, 'danger');
      }
    } }],
  });

  async function batchRemove(l) {
    if (!l.selected.size) {
      SZ.toast('请先勾选要取消收藏的物种', 'info');
      return;
    }
    const ids = [...l.selected];
    if (!SZ.confirm('确定取消收藏选中的 ' + ids.length + ' 个物种吗？')) return;
    try {
      const result = await SZ.api.post('/api/species/favorites/batch-delete', { ids });
      l.selected.clear();
      if (result.failures && result.failures.length) {
        SZ.modal({ title: '批量取消收藏结果', hideSubmit: true, body:
          '<p>成功 <b class="text-success">' + result.success + '</b> 项，失败 <b class="text-danger">' + result.fail + '</b> 项：</p>'
          + '<ul class="mb-0">' + result.failures.map((f) => '<li>编号 ' + SZ.esc(f.id) + '：' + SZ.esc(f.reason) + '</li>').join('') + '</ul>' });
      } else {
        SZ.toast('已取消收藏 ' + result.success + ' 项', 'success');
      }
      l.reload();
    } catch (err) {
      SZ.toast(err.message, 'danger');
    }
  }
})();
