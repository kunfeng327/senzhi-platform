/**
 * 图鉴模块共用：物种详情面板、知识关系图、管理员编辑与专家修改建议弹窗。
 * 由 pages/shell.jsp 在 species/*.js 之前加载。
 */
(function (global) {
  'use strict';
  const SZ = global.SZ;
  const esc = SZ.esc;

  const RANK_NAMES = { KINGDOM: '界', PHYLUM: '门', CLASS: '纲', ORDER: '目', FAMILY: '科', GENUS: '属', SPECIES: '种' };
  const RELATION_NAMES = { HABITAT: '栖息于', FOOD: '取食', PREDATES: '捕食', RELATED: '相关', BELONGS_TO: '属于', BEHAVIOR: '行为' };
  const ENTITY_NAMES = { HABITAT: '生境', FOOD: '食物', BEHAVIOR: '行为', THREAT: '威胁因素', GUIDE: '观察指南' };
  const CATEGORY = { ANIMAL: '动物', PLANT: '植物' };

  function category(v) {
    return SZ.badge(CATEGORY[v] || String(v || ''), v === 'PLANT' ? 'success' : 'info');
  }

  /** 图片地址，没有图片时显示占位 */
  function img(url, alt) {
    const placeholder = SZ.ctx + '/static/img/species-placeholder.svg';
    return '<img src="' + esc(url || placeholder) + '" alt="' + esc(alt || '') + '" onerror="this.onerror=null;this.src=\'' + placeholder + '\'">';
  }

  function text(v) {
    if (v === undefined || v === null || String(v).trim() === '') return '<span class="text-muted">暂无资料</span>';
    return '<div class="sz-text">' + esc(v).replace(/\n/g, '<br>') + '</div>';
  }

  function field(name) {
    return ({ name: '中文名', scientific_name: '学名', habitat: '生境', features: '形态特征',
      description: '简介', protection_level: '保护等级', protection_source: '保护等级来源', source: '资料来源' })[name] || name;
  }

  /** 分类路径面包屑 */
  function breadcrumb(path) {
    return '<div class="sz-breadcrumb">' + (path || []).map((t, i) => (i === path.length - 1
      ? '<b>' + esc(t.rankName) + ' ' + esc(t.name) + '</b>'
      : '<a href="' + SZ.ctx + '/pages/species/index?taxonId=' + t.id + '">' + esc(t.rankName) + ' ' + esc(t.name) + '</a> › ')).join('') + '</div>';
  }

  /**
   * 物种详情（档案 + 知识关系 + 公开观察记录）。
   * opts: { onSpecies(id) 点击其他物种, graph:true 显示关系图 }
   */
  function panel(d, opts) {
    const o = opts || {};
    const stats = d.sampleStats || {};
    const relations = d.relations || [];
    const favBtn = SZ.me()
      ? '<button type="button" class="btn btn-sm ' + (d.favorited ? 'btn-danger' : 'btn-outline-danger') + ' sz-fav">'
        + (d.favorited ? '★ 已收藏' : '☆ 收藏') + '</button>'
      : '<a class="btn btn-sm btn-outline-danger" href="' + SZ.ctx + '/login.jsp?redirect=' + encodeURIComponent('/pages/species/detail?id=' + d.id) + '">☆ 登录后收藏</a>';
    const html =
      '<div class="d-flex flex-wrap align-items-center gap-2 mb-2">'
      + '<h4 class="mb-0">' + esc(d.name) + '</h4>'
      + '<i class="text-muted">' + esc(d.scientificName) + '</i>' + category(d.category)
      + (d.protectionLevel ? SZ.badge('保护等级：' + d.protectionLevel, 'warning') : '')
      + '<span class="ms-auto d-flex gap-2">' + favBtn
      + (d.canEdit ? '<button type="button" class="btn btn-sm btn-outline-success sz-edit">编辑档案</button>' : '')
      + (d.canPropose ? '<button type="button" class="btn btn-sm btn-outline-primary sz-propose">提交修改建议</button>' : '')
      + '</span></div>'
      + breadcrumb(d.taxonPath)
      + '<div class="sz-hero"><div>' + img(d.imageUrl, d.name) + '</div><div>'
      + '<dl class="row sz-dl mb-2">'
      + '<dt class="col-sm-3">物种编号</dt><dd class="col-sm-9">' + esc(d.speciesNo) + '</dd>'
      + '<dt class="col-sm-3">生境</dt><dd class="col-sm-9">' + esc(d.habitat || '—') + '</dd>'
      + '<dt class="col-sm-3">保护等级</dt><dd class="col-sm-9">' + esc(d.protectionLevel || '—') + (d.protectionSource ? '<div class="small text-muted">来源：' + esc(d.protectionSource) + '</div>' : '') + '</dd>'
      + '<dt class="col-sm-3">资料来源</dt><dd class="col-sm-9">' + esc(d.source || '—') + '</dd>'
      + '<dt class="col-sm-3">样本</dt><dd class="col-sm-9">图像 ' + (stats.image || 0) + ' 份 · 音频 ' + (stats.audio || 0) + ' 份 · 待鉴定 ' + (stats.pending || 0) + ' 份</dd>'
      + '</dl>'
      + '<a href="' + SZ.ctx + '/pages/species/samples?speciesId=' + d.id + '" class="small">查看样本库 →</a>'
      + '</div></div>'
      + '<h6 class="sz-card-title mt-3">形态特征</h6>' + text(d.features)
      + '<h6 class="sz-card-title mt-3">简介</h6>' + text(d.description)
      + '<h6 class="sz-card-title mt-3">知识关系</h6>' + relationList(relations, o.onSpecies)
      + (o.graph ? '<div id="sz-graph" class="sz-chart"></div>' : '')
      + '<h6 class="sz-card-title mt-3">公开观察记录（' + (d.observationCount || 0) + ' 条）</h6>' + observationList(d.observations)
      + '<div class="small text-muted mt-2">公开记录只显示行政区，精确位置受权限控制。</div>';
    return html;
  }

  function relationList(relations, onSpecies) {
    if (!relations.length) return '<div class="text-muted">暂无知识关系</div>';
    return '<ul class="sz-list-plain">' + relations.map((r) => {
      const forward = r.subject_type === 'SPECIES';
      const otherType = forward ? r.object_type : r.subject_type;
      const otherId = forward ? r.object_id : r.subject_id;
      const name = forward ? r.object_name : r.subject_name;
      const entityType = forward ? r.object_entity_type : r.subject_entity_type;
      const typeName = otherType === 'SPECIES' ? '物种' : (ENTITY_NAMES[entityType] || '知识条目');
      const label = (forward ? '' : '被 ') + (RELATION_NAMES[r.relation_type] || r.relation_type);
      let target;
      if (onSpecies) {
        target = otherType === 'SPECIES'
          ? '<a href="' + SZ.ctx + '/pages/species/index?id=' + otherId + '" data-species="' + otherId + '">' + esc(name) + '</a>'
          : '<a href="javascript:void 0" data-entity="' + otherId + '" data-etype="' + esc(entityType) + '">' + esc(name) + '</a>';
      } else {
        target = otherType === 'SPECIES'
          ? '<a href="' + SZ.ctx + '/pages/species/detail?id=' + otherId + '">' + esc(name) + '</a>'
          : esc(name);
      }
      return '<li>' + esc(label) + ' · ' + esc(typeName) + '：' + target
        + (r.source ? '<div class="meta">来源：' + esc(r.source) + '</div>' : '') + '</li>';
    }).join('') + '</ul>';
  }

  function observationList(rows) {
    if (!rows || !rows.length) return '<div class="text-muted">暂无公开的观察记录</div>';
    return '<ul class="sz-list-plain">' + rows.map((r) =>
      '<li>' + esc(SZ.fmtDate(r.observe_date)) + ' · ' + esc(r.area_region || '位置未公开')
      + ' · 数量 ' + esc(r.quantity) + (r.behavior ? ' · ' + esc(r.behavior) : '')
      + '<div class="meta">' + esc(r.observer_name || '匿名') + (r.description ? '：' + esc(String(r.description).substring(0, 80)) : '') + '</div></li>').join('') + '</ul>';
  }

  /** 绑定面板上的交互：收藏、编辑、修改建议、关系中的物种与知识条目 */
  function bindPanel(container, d, reload) {
    const fav = container.querySelector('.sz-fav');
    if (fav) {
      fav.addEventListener('click', async () => {
        try {
          await SZ.api.post('/api/species/' + d.id + (d.favorited ? '/unfavorite' : '/favorite'));
          SZ.toast(d.favorited ? '已取消收藏' : '收藏成功', 'success');
          if (reload) reload(d.id);
        } catch (err) {
          SZ.toast(err.message, 'danger');
        }
      });
    }
    const edit = container.querySelector('.sz-edit');
    if (edit) edit.addEventListener('click', () => editModal(d, reload));
    const propose = container.querySelector('.sz-propose');
    if (propose) propose.addEventListener('click', () => proposeModal(d));
    container.querySelectorAll('[data-species]').forEach((a) => {
      a.addEventListener('click', (e) => {
        e.preventDefault();
        if (reload) reload(Number(a.getAttribute('data-species')));
      });
    });
    container.querySelectorAll('[data-entity]').forEach((a) => {
      a.addEventListener('click', () => entityModal(a.textContent, a.getAttribute('data-etype')));
    });
  }

  /** 知识条目：说明类型，并列出档案中关联到它的物种（按名称检索知识关系） */
  function entityModal(name, entityType) {
    SZ.api.get('/api/species/relations', { kw: name, pageSize: 50 }).then((page) => {
      const names = [...new Set((page.list || [])
        .filter((r) => r.subject_type === 'SPECIES' && r.object_type === 'ENTITY' && r.object_name === name)
        .map((r) => r.subject_name))];
      SZ.modal({
        title: name,
        hideSubmit: true, size: 'md',
        body: '<div class="mb-2">' + SZ.badge(ENTITY_NAMES[entityType] || '知识条目', 'warning') + '</div>'
          + '<div class="text-muted small mb-2">关联物种：</div>'
          + (names.length ? '<ul class="sz-list-plain">' + names.map((n) => '<li>' + esc(n) + '</li>').join('') + '</ul>'
            : '<div class="text-muted">暂无关联物种</div>'),
      });
    }).catch((err) => SZ.toast(err.message, 'danger'));
  }

  /** 管理员编辑档案：保护等级必须同时填写来源 */
  function editModal(d, reload) {
    const body = document.createElement('form');
    body.innerHTML =
      '<input type="hidden" name="imageAttachmentId" value="">'
      + '<div class="row g-3">'
      + col(6, 'name', '中文名', d.name, true) + col(6, 'scientificName', '学名', d.scientificName, true)
      + '<div class="col-6"><label class="form-label">类别</label><select class="form-select" name="category">'
      + ['ANIMAL', 'PLANT'].map((c) => '<option value="' + c + '"' + (d.category === c ? ' selected' : '') + '>' + CATEGORY[c] + '</option>').join('') + '</select></div>'
      + '<div class="col-6"><label class="form-label">状态</label><select class="form-select" name="status">'
      + ['PUBLISHED', 'DRAFT'].map((s) => '<option value="' + s + '"' + (d.status === s ? ' selected' : '') + '>' + (s === 'PUBLISHED' ? '已发布' : '草稿') + '</option>').join('') + '</select></div>'
      + col(12, 'habitat', '生境', d.habitat) + col(6, 'protectionLevel', '保护等级（不确定不要填写）', d.protectionLevel)
      + col(6, 'protectionSource', '保护等级来源', d.protectionSource)
      + col(12, 'source', '资料来源', d.source)
      + '<div class="col-12"><label class="form-label">形态特征</label><textarea class="form-control" name="features" rows="4">' + esc(d.features) + '</textarea></div>'
      + '<div class="col-12"><label class="form-label">简介</label><textarea class="form-control" name="description" rows="3">' + esc(d.description) + '</textarea></div>'
      + '<div class="col-12"><label class="form-label">物种图片（JPG/PNG，不超过 10MB）</label><input class="form-control" type="file" accept=".jpg,.jpeg,.png" name="image">'
      + '<div class="small text-muted mt-1">' + (d.imageUrl ? '已上传图片，重新选择将替换' : '尚未上传图片') + '</div></div>'
      + '</div>';
    const m = SZ.modal({
      title: '编辑物种档案：' + d.name,
      body,
      onSubmit: async () => {
        const payload = {};
        const f = body.querySelector('[name=image]').files[0];
        if (f) {
          const att = await SZ.upload(f, 'PUBLIC');
          payload.imageAttachmentId = att.id;
        }
        body.querySelectorAll('[name]').forEach((i) => {
          if (i.name !== 'image' && (i.name !== 'imageAttachmentId' || i.value)) payload[i.name] = i.value;
        });
        if (payload.protectionLevel && !payload.protectionSource) throw new Error('录入保护等级必须填写明确来源');
        await SZ.api.post('/api/species/' + d.id + '/update', payload);
        SZ.toast('保存成功', 'success');
        if (reload) reload(d.id);
      },
    });
  }

  function col(size, name, label, value, required) {
    return '<div class="col-' + size + '"><label class="form-label' + (required ? ' required' : '') + '">' + esc(label) + '</label>'
      + '<input class="form-control" name="' + name + '" value="' + esc(value) + '"' + (required ? ' required' : '') + '></div>';
  }

  /** 专家提交资料修改建议，审核通过后才写入档案 */
  function proposeModal(d) {
    const fields = ['features', 'habitat', 'description', 'protection_level', 'source'];
    const body = document.createElement('form');
    body.innerHTML =
      '<div class="mb-3"><label class="form-label required">修改字段</label><select class="form-select" name="fieldName">'
      + fields.map((f) => '<option value="' + f + '">' + esc(field(f)) + '</option>').join('') + '</select></div>'
      + '<div class="mb-3"><label class="form-label required">修改后内容</label><textarea class="form-control" name="newValue" rows="4" required></textarea></div>'
      + '<div class="mb-3"><label class="form-label required">修改理由与依据</label><textarea class="form-control" name="reason" rows="2" required></textarea>'
      + '<div class="form-text">建议不会直接改动档案，由管理员审核通过后生效。</div></div>';
    const select = body.querySelector('[name=fieldName]');
    const textarea = body.querySelector('[name=newValue]');
    const fill = () => {
      textarea.value = d[select.value] || '';
    };
    select.addEventListener('change', fill);
    fill();
    SZ.modal({
      title: '提交修改建议：' + d.name,
      body,
      submitText: '提交建议',
      onSubmit: async () => {
        if (!textarea.value.trim()) throw new Error('请填写修改后内容');
        await SZ.api.post('/api/species/' + d.id + '/changes', {
          fieldName: select.value, newValue: textarea.value, reason: body.querySelector('[name=reason]').value,
        });
        SZ.toast('修改建议已提交，等待审核', 'success');
      },
    });
  }

  /** 知识关系图（ECharts 力导向图），点击物种节点跳转 */
  function graph(el, data, onSpecies) {
    const colors = { SPECIES: '#166534', TAXON: '#0f766e', ENTITY: '#d97706', SAMPLE: '#2563eb', OBSERVATION: '#9333ea' };
    const chart = global.echarts.init(el);
    const isCenter = (n) => n.id === 'species-' + data.center;
    chart.setOption({
      tooltip: { formatter: (p) => p.dataType === 'edge' ? esc(p.data.label) : '<b>' + esc(p.data.name) + '</b><br>' + esc(p.data.sub || '') },
      series: [{
        type: 'graph', layout: 'force', roam: true, draggable: true,
        label: { show: true, position: 'right', fontSize: 12 },
        edgeSymbol: ['none', 'arrow'], edgeSymbolSize: 7,
        lineStyle: { color: '#9ca3af', curveness: 0.08 },
        emphasis: { focus: 'adjacency' },
        data: data.nodes.map((n) => ({
          id: n.id, name: n.name, sub: n.sub, link: n.link, type: n.type,
          symbolSize: isCenter(n) ? 56 : (n.type === 'SPECIES' ? 40 : 26),
          itemStyle: { color: colors[n.type] || '#6b7280' },
        })),
        links: data.edges.map((e) => ({ source: e.source, target: e.target, label: { show: true, formatter: e.label, fontSize: 11, color: '#6b7280' } })),
        force: { repulsion: 260, edgeLength: [60, 120] },
      }],
    });
    chart.on('click', (p) => {
      if (p.dataType !== 'node' || !p.data.link) return;
      if (p.data.type === 'SPECIES' && onSpecies) {
        onSpecies(Number(p.data.link.split('id=')[1]));
      } else {
        SZ.go(p.data.link);
      }
    });
    global.addEventListener('resize', () => chart.resize());
    return chart;
  }

  /** 管理员分页列出某物种的样本（图片/音频） */
  function sampleGallery(el, speciesId) {
    return SZ.api.get('/api/species/samples', { speciesId, pageSize: 60 }).then((page) => {
      const list = page.list || [];
      if (!list.length) {
        el.innerHTML = '<div class="text-muted">暂无样本</div>';
        return;
      }
      el.innerHTML = '<div class="d-flex flex-wrap gap-3">' + list.map((s) =>
        '<div class="text-center" style="width:150px">' + (s.media_type === 'IMAGE'
          ? '<a href="' + esc(s.url) + '" target="_blank">' + img(s.url, s.sample_no) + '</a>'
          : '<audio controls preload="none" src="' + esc(s.url) + '" style="width:150px"></audio>')
          + '<div class="small text-truncate" title="' + esc(s.original_name || '') + '">' + esc(s.media_type === 'AUDIO' ? '声音样本' : (s.description || '图像样本')) + '</div></div>').join('') + '</div>';
    }).catch((err) => {
      el.innerHTML = '<div class="text-danger">' + esc(err.message) + '</div>';
    });
  }

  global.SZ.species = { RANK_NAMES, RELATION_NAMES, ENTITY_NAMES, CATEGORY, category, img, panel, bindPanel, graph, sampleGallery, breadcrumb };
})(window);
