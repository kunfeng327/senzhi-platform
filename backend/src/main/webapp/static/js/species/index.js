/**
 * 物种图鉴首页：三栏布局。
 * 左栏：平台功能树（公共侧边栏）；中栏：分类树（界门纲目科属种，可逐级展开）；
 * 右栏：当前分类下的物种卡片，点击后在右栏显示物种档案。
 */
(function () {
  'use strict';
  const esc = SZ.esc;
  const V = SZ.species;
  const root = document.querySelector('#sz-page');

  const state = {
    taxonId: SZ.qs('taxonId') || '',
    category: SZ.qs('category') || '',
    kw: SZ.qs('kw') || '',
    pageNum: 1,
    pageSize: 12,
    current: SZ.qs('id') ? Number(SZ.qs('id')) : null,
    collapsed: new Set(),
    tree: [],
  };

  root.innerHTML =
    '<div class="sz-toolbar"><div class="sz-toolbar-left">'
    + '<h5 class="sz-title">物种图鉴</h5>'
    + '<input class="form-control form-control-sm sz-kw" type="search" placeholder="名称 / 学名 / 物种编号">'
    + '<select class="form-select form-select-sm sz-category"><option value="">全部类别</option>'
    + '<option value="ANIMAL">动物</option><option value="PLANT">植物</option></select>'
    + '<button type="button" class="btn btn-sm btn-success sz-search">查询</button>'
    + '<button type="button" class="btn btn-sm btn-outline-secondary sz-reset">重置</button>'
    + '</div></div>'
    + '<div class="sz-columns sz-species-columns"><div class="sz-taxa">'
    + '<input class="form-control form-control-sm mb-2" id="sz-tree-kw" placeholder="搜索分类名称，回车定位">'
    + '<div class="small text-muted mb-1">分类树（点击筛选，箭头折叠）</div><div id="sz-tree"></div></div>'
    + '<div id="sz-species-main"></div></div>';
  root.querySelector('.sz-kw').value = state.kw;
  root.querySelector('.sz-category').value = state.category;

  // ---------------------------------------------------------------- 分类树

  async function loadTree(kw) {
    const data = await SZ.api.get('/api/species/taxa/tree', { kw: kw || undefined });
    state.tree = data.tree || [];
    (data.expandIds || []).forEach((id) => state.collapsed.delete(id));
    const box = root.querySelector('#sz-tree');
    box.innerHTML = renderNodes(state.tree) || '<div class="text-muted">未找到匹配的分类</div>';
    box.querySelectorAll('.sz-taxon-row').forEach((row) => {
      row.addEventListener('click', (e) => {
        e.stopPropagation();
        const id = Number(row.getAttribute('data-id'));
        const speciesId = row.getAttribute('data-species');
        if (speciesId) {
          showSpecies(Number(speciesId));
          return;
        }
        if (e.target.classList.contains('caret')) {
          if (state.collapsed.has(id)) state.collapsed.delete(id);
          else state.collapsed.add(id);
          loadTree(kw);
          return;
        }
        state.taxonId = String(id);
        state.pageNum = 1;
        highlightTaxon(id);
        loadList();
      });
    });
    if (state.taxonId) highlightTaxon(Number(state.taxonId));
  }

  function renderNodes(nodes) {
    return (nodes || []).map((n) => {
      const leaf = !n.children || !n.children.length;
      const collapsed = state.collapsed.has(n.id);
      return '<div class="sz-taxon-row' + (String(n.id) === state.taxonId ? ' active' : '') + '" data-id="' + n.id + '"'
        + (n.speciesId ? ' data-species="' + n.speciesId + '"' : '') + ' title="' + esc(n.rankName || V.RANK_NAMES[n.rank] || '') + ' ' + esc(n.scientificName || '') + '">'
        + '<span class="caret">' + (leaf ? '' : (collapsed ? '▸' : '▾')) + '</span>'
        + '<span>' + esc(n.name) + '</span>'
        + (n.count ? '<span class="cnt">' + n.count + '</span>' : '')
        + '</div>'
        + (collapsed ? '' : '<div class="sz-taxon">' + renderNodes(n.children) + '</div>');
    }).join('');
  }

  function highlightTaxon(id) {
    root.querySelectorAll('.sz-taxon-row').forEach((r) => r.classList.toggle('active', Number(r.getAttribute('data-id')) === id));
  }

  root.querySelector('#sz-tree-kw').addEventListener('keydown', (e) => {
    if (e.key !== 'Enter') return;
    e.preventDefault();
    loadTree(e.target.value.trim()).catch((err) => SZ.toast(err.message, 'danger'));
  });

  // ---------------------------------------------------------------- 物种列表

  async function loadList() {
    const main = root.querySelector('#sz-species-main');
    if (state.current) {
      return renderSpecies(state.current, main);
    }
    const data = await SZ.api.get('/api/species/page', {
      kw: state.kw || undefined, category: state.category || undefined,
      taxonId: state.taxonId || undefined, pageNum: state.pageNum, pageSize: state.pageSize,
    });
    syncUrl();
    const rows = data.list || [];
    const pages = Math.max(1, Math.ceil(data.total / state.pageSize));
    main.innerHTML =
      '<div class="d-flex align-items-center mb-2"><span class="text-muted">共 <b>' + data.total + '</b> 个物种'
      + (state.taxonId ? '，<a href="javascript:void 0" class="sz-clear-taxon">清除分类筛选</a>' : '') + '</span></div>'
      + (rows.length ? '<div class="sz-species-grid sz-species-grid-3">' + rows.map(card).join('') + '</div>'
        : '<div class="text-center text-muted py-5">暂无数据</div>')
      + pager(data.total, state.pageNum, pages);
    main.querySelectorAll('[data-open]').forEach((c) => c.addEventListener('click', (e) => {
      if (e.target.closest('.sz-fav')) return;
      showSpecies(Number(c.getAttribute('data-open')));
    }));
    main.querySelectorAll('.sz-fav').forEach((b) => b.addEventListener('click', async () => {
      const id = Number(b.getAttribute('data-id'));
      const on = b.getAttribute('data-on') === '1';
      try {
        await SZ.api.post('/api/species/' + id + (on ? '/unfavorite' : '/favorite'));
        SZ.toast(on ? '已取消收藏' : '收藏成功', 'success');
        loadList();
      } catch (err) {
        SZ.toast(err.message, 'danger');
      }
    }));
    main.querySelectorAll('[data-page]').forEach((b) => b.addEventListener('click', () => {
      state.pageNum = Number(b.getAttribute('data-page'));
      loadList().catch((err) => SZ.toast(err.message, 'danger'));
    }));
    const clear = main.querySelector('.sz-clear-taxon');
    if (clear) clear.addEventListener('click', () => {
      state.taxonId = '';
      highlightTaxon(0);
      state.pageNum = 1;
      loadList().catch((err) => SZ.toast(err.message, 'danger'));
    });
  }

  function card(r) {
    const fav = SZ.me()
      ? '<button type="button" class="btn btn-sm sz-fav" data-id="' + r.id + '" data-on="' + (r.favorited ? 1 : 0) + '" title="' + (r.favorited ? '取消收藏' : '收藏') + '">' + (r.favorited ? '★' : '☆') + '</button>'
      : '';
    return '<div class="sz-species-card" data-open="' + r.id + '">'
      + V.img(r.image_url, r.name)
      + '<div class="name">' + esc(r.name) + '<span class="float-end">' + fav + '</span></div>'
      + '<div class="sci">' + esc(r.scientific_name) + '</div>'
      + '<div class="px-2 pb-2 d-flex gap-1">' + V.category(r.category)
      + (r.protection_level ? SZ.badge(r.protection_level, 'warning') : '') + '</div></div>';
  }

  function pager(total, page, pages) {
    return '<div class="sz-list-foot"><div>第 <b>' + page + '</b> / ' + pages + ' 页</div><div class="sz-foot-pager">'
      + '<button type="button" class="btn btn-sm btn-outline-secondary" data-page="' + (page - 1) + '"' + (page <= 1 ? ' disabled' : '') + '>上一页</button>'
      + '<button type="button" class="btn btn-sm btn-outline-secondary" data-page="' + (page + 1) + '"' + (page >= pages ? ' disabled' : '') + '>下一页</button>'
      + '</div></div>';
  }

  // ---------------------------------------------------------------- 物种档案

  async function showSpecies(id) {
    history.replaceState(null, '', SZ.ctx + location.pathname + '?id=' + id);
    state.current = id;
    const main = root.querySelector('#sz-species-main');
    await renderSpecies(id, main);
  }

  async function renderSpecies(id, main) {
    main.innerHTML = '<div class="text-muted py-5 text-center">档案加载中…</div>';
    let d;
    try {
      d = await SZ.api.get('/api/species/' + id);
    } catch (err) {
      state.current = null;
      main.innerHTML = '<div class="alert alert-warning">' + esc(err.message) + '</div>';
      SZ.toast(err.message, 'danger');
      return;
    }
    main.innerHTML = '<div class="sz-panel">'
      + '<div class="mb-2"><a href="javascript:void 0" class="sz-back">← 返回物种列表</a>'
      + '<a class="float-end" href="' + SZ.ctx + '/pages/species/detail?id=' + id + '">完整详情与知识图谱 →</a></div>'
      + V.panel(d) + '</div>';
    V.bindPanel(main, d, renderCurrent);
    main.querySelector('.sz-back').addEventListener('click', () => {
      state.current = null;
      syncUrl();
      loadList().catch((err) => SZ.toast(err.message, 'danger'));
    });
  }

  function renderCurrent(id) {
    renderSpecies(id, root.querySelector('#sz-species-main')).catch((err) => SZ.toast(err.message, 'danger'));
  }

  function syncUrl() {
    const q = [];
    if (state.current) q.push('id=' + state.current);
    if (state.kw) q.push('kw=' + encodeURIComponent(state.kw));
    if (state.category) q.push('category=' + state.category);
    if (state.taxonId) q.push('taxonId=' + state.taxonId);
    history.replaceState(null, '', SZ.ctx + location.pathname + (q.length ? '?' + q.join('&') : ''));
  }

  root.querySelector('.sz-search').addEventListener('click', () => {
    state.kw = root.querySelector('.sz-kw').value.trim();
    state.category = root.querySelector('.sz-category').value;
    state.pageNum = 1;
    state.current = null;
    loadList().catch((err) => SZ.toast(err.message, 'danger'));
  });
  root.querySelector('.sz-kw').addEventListener('keydown', (e) => {
    if (e.key === 'Enter') root.querySelector('.sz-search').click();
  });
  root.querySelector('.sz-category').addEventListener('change', () => root.querySelector('.sz-search').click());
  root.querySelector('.sz-reset').addEventListener('click', () => {
    root.querySelector('.sz-kw').value = '';
    root.querySelector('.sz-category').value = '';
    state.kw = '';
    state.category = '';
    state.taxonId = '';
    state.current = null;
    highlightTaxon(0);
    loadList().catch((err) => SZ.toast(err.message, 'danger'));
  });

  loadTree('').catch((err) => SZ.toast(err.message, 'danger'));
  loadList().catch((err) => SZ.toast(err.message, 'danger'));
})();
