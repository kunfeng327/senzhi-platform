/**
 * 物种详情页：完整档案、知识关系图（ECharts）、样本、公开观察记录。
 * 登录用户可收藏；管理员可编辑档案；专家可提交修改建议。
 */
(function () {
  'use strict';
  const esc = SZ.esc;
  const V = SZ.species;
  const root = document.querySelector('#sz-page');
  const id = Number(SZ.qs('id'));

  async function render(speciesId) {
    root.innerHTML = '<div class="text-muted py-5 text-center">档案加载中…</div>';
    let d;
    try {
      d = await SZ.api.get('/api/species/' + speciesId);
    } catch (err) {
      root.innerHTML = '<div class="alert alert-warning">' + esc(err.message) + ' <a href="' + SZ.ctx + '/pages/species/index">返回图鉴</a></div>';
      return;
    }
    document.title = d.name + ' · 森知物种图鉴';
    history.replaceState(null, '', SZ.ctx + location.pathname + '?id=' + d.id);
    root.innerHTML = V.panel(d, { graph: true })
      + '<h6 class="sz-card-title mt-3">样本（图像与声音）</h6><div id="sz-samples" class="sz-panel mb-3"></div>';
    V.bindPanel(root, d, render);
    if (d.relations && d.relations.length) V.graph(root.querySelector('#sz-graph'), await SZ.api.get('/api/species/' + d.id + '/graph'), render);
    else root.querySelector('#sz-graph').innerHTML = '<div class="text-muted">暂无知识关系，无法生成关系图</div>';
    V.sampleGallery(root.querySelector('#sz-samples'), d.id);
  }

  if (!id) {
    root.innerHTML = '<div class="alert alert-warning">未指定物种，请从<a href="' + SZ.ctx + '/pages/species/index">物种图鉴</a>进入。</div>';
  } else {
    render(id).catch((err) => SZ.toast(err.message, 'danger'));
  }
})();
