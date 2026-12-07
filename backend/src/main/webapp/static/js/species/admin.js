/**
 * 知识维护（管理员）：物种档案、分类树、知识条目、知识关系、资料修改建议审核。
 * 列表均使用统一列表组件；分类树为层级表格，支持折叠、编辑、新增下级与批量删除。
 */
(function () {
  'use strict';
  const esc = SZ.esc;
  const root = document.querySelector('#sz-page');
  if (!SZ.isAdmin()) {
    root.innerHTML = '<div class="alert alert-warning">知识维护仅系统管理员可用。</div>';
    return;
  }

  const TABS = [['species', '物种档案'], ['taxa', '分类树'], ['entities', '知识条目'],
    ['relations', '知识关系'], ['changes', '修改建议审核']];
  const builders = { species, taxa, entities, relations, changes };
  const opened = new Set();

  root.innerHTML = '<h5 class="sz-title mb-2">知识维护</h5>'
    + '<div class="sz-tabs">' + TABS.map(([k, t]) => '<button type="button" data-tab="' + k + '">' + esc(t) + '</button>').join('') + '</div>'
    + TABS.map(([k]) => '<div class="sz-tab-pane" data-pane="' + k + '" style="display:none"></div>').join('');

  root.querySelectorAll('[data-tab]').forEach((b) => b.addEventListener('click', () => open(b.getAttribute('data-tab'))));
  open('species');

  /** 标签页首次打开时才创建列表 */
  function open(key) {
    root.querySelectorAll('[data-tab]').forEach((b) => b.classList.toggle('active', b.getAttribute('data-tab') === key));
    root.querySelectorAll('[data-pane]').forEach((p) => {
      p.style.display = p.getAttribute('data-pane') === key ? '' : 'none';
    });
    if (!opened.has(key)) {
      opened.add(key);
      builders[key](root.querySelector('[data-pane="' + key + '"]'));
    }
  }

  /** 批量操作结果：失败项逐条列出原因 */
  function showBatch(result) {
    const failures = result.failures || [];
    SZ.modal({
      title: '批量删除结果', hideSubmit: true,
      body: '<p>成功 <b class="text-success">' + result.success + '</b> 项，失败 <b class="text-danger">' + result.fail + '</b> 项：</p>'
        + (failures.length ? '<ul class="mb-0">' + failures.map((f) => '<li>编号 ' + esc(f.id) + '：' + esc(f.reason) + '</li>').join('') + '</ul>'
          : '<div class="text-muted">全部删除成功</div>'),
    });
  }

  // ---------------------------------------------------------------- 分类节点索引与级联下拉

  const RANKS = ['KINGDOM', 'PHYLUM', 'CLASS', 'ORDER', 'FAMILY', 'GENUS', 'SPECIES'];
  let taxonIndex = null;

  /** 读取整棵分类树，建立 id → { node, parentId } 索引 */
  async function loadTaxonIndex() {
    if (taxonIndex) return taxonIndex;
    const data = await SZ.api.get('/api/species/taxa/tree');
    const index = new Map();
    const walk = (nodes, parentId) => (nodes || []).forEach((n) => {
      index.set(Number(n.id), { node: n, parentId });
      walk(n.children, Number(n.id));
    });
    walk(data.tree, null);
    taxonIndex = index;
    return index;
  }

  const rankName = (n) => n.rankName || SZ.species.RANK_NAMES[n.rank] || '';
  const childrenOf = (id) => [...taxonIndex.values()].filter((x) => x.parentId === id).map((x) => x.node);

  /** 表单字段（type: custom）：由界到属/种逐级选择，取值为最终选中的节点 id */
  function taxonPicker(holder, value) {
    let chosen = value ? Number(value) : null;
    return {
      get: () => chosen,
      afterShow: async () => {
        await loadTaxonIndex();
        const chain = [];
        for (let cur = chosen; cur !== null && taxonIndex.has(cur); cur = taxonIndex.get(cur).parentId) {
          chain.unshift(cur);
        }
        holder.innerHTML = '';
        const build = (nodes, level) => {
          if (!nodes.length) return;
          const sel = document.createElement('select');
          sel.className = 'form-select form-select-sm mb-1';
          sel.innerHTML = '<option value="">请选择' + rankName(nodes[0]) + '</option>'
            + nodes.map((n) => '<option value="' + n.id + '">' + esc(rankName(n)) + ' ' + esc(n.name) + '</option>').join('');
          if (chain[level] !== undefined) sel.value = String(chain[level]);
          holder.appendChild(sel);
          sel.addEventListener('change', () => {
            let node = sel.nextSibling;
            while (node) {
              const next = node.nextSibling;
              node.remove();
              node = next;
            }
            chosen = sel.value ? Number(sel.value) : null;
            if (chosen) build(childrenOf(chosen), level + 1);
          });
          if (chain[level] !== undefined) build(childrenOf(chain[level]), level + 1);
        };
        build(childrenOf(null), 0);
      },
    };
  }

  /** 关系主体/客体的下拉选项：物种与知识条目，值形如 SPECIES:1 / ENTITY:2 */
  async function endpointOptions() {
    const [species, page] = await Promise.all([
      SZ.api.get('/api/species/options'), SZ.api.get('/api/species/entities', { pageSize: 100 })]);
    return species.map((s) => ['SPECIES:' + s.id, '物种 · ' + s.name])
      .concat((page.list || []).map((e) => ['ENTITY:' + e.id, '知识条目 · ' + e.name]));
  }

  // ---------------------------------------------------------------- 物种档案

  function species(pane) {
    SZ.list(pane, {
      api: '/api/species',
      title: '物种档案',
      typeLabel: '物种',
      nameKey: 'name',
      keyword: { placeholder: '名称 / 学名 / 物种编号' },
      filters: [{ key: 'category', label: '类别', type: 'select', options: [['ANIMAL', '动物'], ['PLANT', '植物']] },
        { key: 'status', label: '状态', type: 'select', options: [['ALL', '全部'], ['PUBLISHED', '已发布'], ['DRAFT', '草稿']] }],
      fixedParams: { status: 'ALL' },
      columns: [
        { key: 'image_url', title: '图片', width: '110px', render: (v, row) =>
          '<img src="' + esc(v || SZ.ctx + '/static/img/species-placeholder.svg') + '" class="sz-thumb" alt="' + esc(row.name) + '">' },
        { key: 'name', title: '中文名', render: (v, row) => '<a href="' + SZ.ctx + '/pages/species/detail?id=' + row.id + '">' + esc(v) + '</a>' },
        { key: 'scientific_name', title: '学名' },
        { key: 'category', title: '类别', render: (v) => SZ.status(v) },
        { key: 'taxon_name', title: '分类节点' },
        { key: 'protection_level', title: '保护等级' },
        { key: 'status', title: '状态', render: (v) => SZ.status(v) },
      ],
      canDelete: () => true,
      deleteNote: '仍被样本、观察记录、问答引用的物种不能删除，可改为草稿停用。',
      form: {
        addTitle: '新增物种', editTitle: '编辑物种', size: 'lg',
        fields: [
          { key: 'name', label: '中文名', required: true },
          { key: 'scientificName', label: '学名', required: true },
          { key: 'category', label: '类别', type: 'select', required: true, options: [['ANIMAL', '动物'], ['PLANT', '植物']] },
          { key: 'taxonId', label: '所属分类节点', type: 'custom', required: true, render: taxonPicker, help: '由界到属/种逐级选择。' },
          { key: 'habitat', label: '生境', maxlength: 255, cols: 12 },
          { key: 'protectionLevel', label: '保护等级', help: '不确定不要填写' },
          { key: 'protectionSource', label: '保护等级来源', help: '录入保护等级时必填' },
          { key: 'source', label: '资料来源', maxlength: 255, cols: 12 },
          { key: 'status', label: '状态', type: 'select', options: [['PUBLISHED', '已发布'], ['DRAFT', '草稿']] },
          { key: 'features', label: '形态特征', type: 'textarea', rows: 4, maxlength: 5000, cols: 12 },
          { key: 'description', label: '简介', type: 'textarea', maxlength: 5000, cols: 12 },
          { key: 'imageAttachmentId', label: '物种图片', type: 'upload', visibility: 'PUBLIC', cols: 12 },
        ],
        beforeSubmit: (v) => {
          const body = {
            name: v.name, scientificName: v.scientificName, category: v.category, taxonId: v.taxonId,
            habitat: v.habitat, protectionLevel: v.protectionLevel, protectionSource: v.protectionSource,
            source: v.source, status: v.status, features: v.features, description: v.description,
          };
          if (v.imageAttachmentId) body.imageAttachmentId = v.imageAttachmentId;
          return body;
        },
      },
    });
  }

  // ---------------------------------------------------------------- 分类树

  let reloadTaxa = () => {};

  function taxa(pane) {
    let tree = [];
    const collapsed = new Set();
    const selected = new Set();
    pane.innerHTML =
      '<div class="sz-toolbar"><div class="sz-toolbar-left"><h5 class="sz-title">分类树</h5>'
      + '<span class="text-muted">界 → 门 → 纲 → 目 → 科 → 属 → 种，子节点等级须比父节点低一级</span></div>'
      + '<div class="sz-toolbar-right"><button type="button" class="btn btn-sm btn-success sz-add-root">新增界</button>'
      + '<button type="button" class="btn btn-sm btn-outline-danger sz-batch" disabled title="请先勾选要删除的节点">批量删除</button></div></div>'
      + '<div class="table-responsive"><table class="table table-hover sz-table align-middle"><thead><tr>'
      + '<th class="sz-check"><input type="checkbox" class="form-check-input sz-check-all" title="全选本页 / 取消全选"></th>'
      + '<th>名称</th><th>学名</th><th>等级</th><th>关联物种</th><th>下级节点</th><th class="sz-ops">操作</th><th class="sz-ops">删除</th>'
      + '</tr></thead><tbody></tbody></table></div>'
      + '<div class="sz-list-foot"><div class="sz-foot-info"></div></div>';
    const tbody = pane.querySelector('tbody');
    const batchBtn = pane.querySelector('.sz-batch');
    const checkAll = pane.querySelector('.sz-check-all');
    const info = pane.querySelector('.sz-foot-info');

    async function load() {
      const data = await SZ.api.get('/api/species/taxa/tree');
      tree = data.tree || [];
      render();
    }
    reloadTaxa = () => load().catch((err) => SZ.toast(err.message, 'danger'));

    /** 有下级节点或关联物种的分类不能删除 */
    function reason(n) {
      if (n.children && n.children.length) return '存在下级分类节点，请先处理下级节点';
      if (n.speciesId) return '该节点关联物种，不能直接删除';
      return true;
    }

    function render() {
      const rows = [];
      const collect = (nodes, depth, parentId) => (nodes || []).forEach((n) => {
        rows.push({ n, depth, parentId });
        if (!collapsed.has(n.id)) collect(n.children, depth + 1, n.id);
      });
      collect(tree, 0, null);
      tbody.innerHTML = rows.length ? '' : '<tr><td colspan="8" class="text-center text-muted py-4">暂无数据</td></tr>';
      rows.forEach(({ n, depth, parentId }) => {
        const tr = document.createElement('tr');
        const kids = n.children || [];
        const why = reason(n);
        const disabled = why === true ? '' : ' disabled title="' + esc(why) + '"';
        tr.innerHTML =
          '<td class="sz-check"><input type="checkbox" class="form-check-input sz-row-check" data-id="' + n.id + '"' + disabled + '></td>'
          + '<td style="padding-left:' + (12 + depth * 20) + 'px">'
          + (kids.length ? '<span class="sz-caret" style="cursor:pointer;display:inline-block;width:16px;color:#9ca3af">' + (collapsed.has(n.id) ? '▸' : '▾') + '</span>'
            : '<span style="display:inline-block;width:16px"></span>')
          + '<b>' + esc(n.name) + '</b></td>'
          + '<td><i>' + esc(n.scientificName || '—') + '</i></td>'
          + '<td>' + esc(rankName(n)) + '</td>'
          + '<td>' + (n.speciesId ? '是' : '—') + '</td>'
          + '<td>' + kids.length + '</td>'
          + '<td class="sz-ops text-nowrap"><button type="button" class="btn btn-sm btn-outline-primary sz-op sz-edit">编辑</button>'
          + (n.rank !== 'SPECIES' ? '<button type="button" class="btn btn-sm btn-outline-success sz-op sz-add-child">新增下级</button>' : '')
          + '</td>'
          + '<td class="sz-ops"><button type="button" class="btn btn-sm btn-outline-danger sz-del"' + disabled + '>删除</button></td>';
        const caret = tr.querySelector('.sz-caret');
        if (caret) {
          caret.addEventListener('click', () => {
            if (collapsed.has(n.id)) collapsed.delete(n.id);
            else collapsed.add(n.id);
            render();
          });
        }
        tr.querySelector('.sz-edit').addEventListener('click', () => taxonForm(n, parentId));
        const add = tr.querySelector('.sz-add-child');
        if (add) add.addEventListener('click', () => taxonForm(null, n.id));
        tr.querySelector('.sz-row-check').addEventListener('change', (e) => {
          if (e.target.checked) selected.add(n.id);
          else selected.delete(n.id);
          sync();
        });
        tr.querySelector('.sz-del').addEventListener('click', () =>
          remove([n.id], '确定删除分类节点「' + n.name + '」吗？'));
        tbody.appendChild(tr);
      });
      sync();
    }

    /** 折叠后未显示的节点不参与批量删除 */
    function sync() {
      const boxes = [...tbody.querySelectorAll('.sz-row-check')];
      const shown = boxes.map((b) => Number(b.dataset.id));
      [...selected].forEach((id) => { if (!shown.includes(id)) selected.delete(id); });
      boxes.forEach((b) => { b.checked = selected.has(Number(b.dataset.id)); });
      checkAll.checked = boxes.length > 0 && boxes.every((b) => b.checked);
      batchBtn.disabled = selected.size === 0;
      batchBtn.textContent = '批量删除' + (selected.size ? '（' + selected.size + '）' : '');
      info.innerHTML = '共 <b>' + boxes.length + '</b> 个节点，已选 <b>' + selected.size + '</b> 项';
    }

    checkAll.addEventListener('change', () => {
      tbody.querySelectorAll('.sz-row-check').forEach((b) => {
        if (checkAll.checked) selected.add(Number(b.dataset.id));
        else selected.delete(Number(b.dataset.id));
      });
      sync();
    });

    async function remove(ids, message) {
      if (!SZ.confirm(message)) return;
      try {
        if (ids.length === 1) {
          await SZ.api.post('/api/species/taxa/' + ids[0] + '/delete');
          SZ.toast('删除成功', 'success');
        } else {
          showBatch(await SZ.api.post('/api/species/taxa/batch-delete', { ids }));
        }
        selected.clear();
        taxonIndex = null;
        await load();
      } catch (err) {
        SZ.toast(err.message, 'danger');
      }
    }

    batchBtn.addEventListener('click', () =>
      remove([...selected], '确定删除选中的 ' + selected.size + ' 个分类节点吗？'));
    pane.querySelector('.sz-add-root').addEventListener('click', () => taxonForm(null, null));
    reloadTaxa();
  }

  /** 新增 / 编辑分类节点；新增下级时等级自动取父节点的下一级 */
  function taxonForm(node, parentId) {
    const isNew = !node;
    const body = document.createElement('form');
    body.innerHTML =
      '<div class="mb-3"><label class="form-label">上级节点</label><input class="form-control bg-light" name="parentName" readonly></div>'
      + '<div class="row g-3">'
      + '<div class="col-6"><label class="form-label required">分类等级</label><select class="form-select" name="rank">'
      + RANKS.map((r) => '<option value="' + r + '">' + SZ.species.RANK_NAMES[r] + '</option>').join('') + '</select></div>'
      + '<div class="col-6"><label class="form-label">排序号</label><input class="form-control" type="number" name="sort" value="0"></div>'
      + '<div class="col-12"><label class="form-label required">分类名称</label><input class="form-control" name="name" required maxlength="64"></div>'
      + '<div class="col-12"><label class="form-label">学名</label><input class="form-control" name="scientificName" maxlength="128"></div>'
      + '<div class="col-12"><label class="form-label">关联物种（仅种级节点）</label><select class="form-select" name="speciesId"><option value="">不关联</option></select>'
      + '<div class="form-text">种级节点必须关联真实物种，其余等级不能关联。</div></div>'
      + '<div class="col-12"><label class="form-label">分类来源</label><input class="form-control" name="source" maxlength="128"></div>'
      + '</div>';
    const f = (name) => body.querySelector('[name=' + name + ']');
    if (node) {
      f('rank').value = node.rank;
      f('name').value = node.name;
      f('scientificName').value = node.scientificName || '';
      f('source').value = node.source || '';
    }
    loadTaxonIndex().then((idx) => {
      if (parentId === null) {
        f('parentName').value = '无（顶级：界）';
      } else {
        const parent = idx.get(parentId).node;
        f('parentName').value = rankName(parent) + ' ' + parent.name;
        if (isNew) f('rank').value = RANKS[Math.min(RANKS.indexOf(parent.rank) + 1, RANKS.length - 1)];
      }
    }).catch((err) => SZ.toast(err.message, 'danger'));
    SZ.api.get('/api/species/options').then((list) => {
      list.forEach((s) => {
        const opt = document.createElement('option');
        opt.value = s.id;
        opt.textContent = s.name;
        f('speciesId').appendChild(opt);
      });
      if (node && node.speciesId) f('speciesId').value = String(node.speciesId);
    }).catch((err) => SZ.toast(err.message, 'danger'));
    SZ.modal({
      title: isNew ? '新增分类节点' : '编辑分类节点：' + node.name,
      body,
      onSubmit: async () => {
        const name = f('name').value.trim();
        const rank = f('rank').value;
        const speciesId = f('speciesId').value;
        if (!name) throw new Error('请填写分类名称');
        if (rank === 'SPECIES' && !speciesId) throw new Error('种级节点必须关联真实物种');
        const payload = {
          parentId, rank, name,
          scientificName: f('scientificName').value, source: f('source').value,
          speciesId: rank === 'SPECIES' ? Number(speciesId) : null,
        };
        if (isNew) payload.sort = Number(f('sort').value) || 0;
        await SZ.api.post(isNew ? '/api/species/taxa' : '/api/species/taxa/' + node.id + '/update', payload);
        SZ.toast('保存成功', 'success');
        taxonIndex = null;
        reloadTaxa();
      },
    });
  }

  // ---------------------------------------------------------------- 知识条目

  function entities(pane) {
    SZ.list(pane, {
      api: '/api/species/entities',
      title: '知识条目',
      typeLabel: '知识条目',
      keyword: { placeholder: '名称' },
      filters: [{ key: 'entityType', label: '类型', type: 'select', options: entityOptions() }],
      columns: [
        { key: 'name', title: '名称' },
        { key: 'entity_type', title: '类型', render: (v) => SZ.badge(SZ.species.ENTITY_NAMES[v] || v, 'warning') },
        { key: 'summary', title: '简介' },
        { key: 'source', title: '来源' },
      ],
      form: {
        fields: [
          { key: 'entityType', label: '类型', type: 'select', required: true, options: entityOptions() },
          { key: 'name', label: '名称', required: true, maxlength: 64 },
          { key: 'source', label: '来源', maxlength: 255 },
          { key: 'summary', label: '简介', type: 'textarea', maxlength: 500, cols: 12 },
        ],
      },
    });
  }

  function entityOptions() {
    return Object.keys(SZ.species.ENTITY_NAMES).map((k) => [k, SZ.species.ENTITY_NAMES[k]]);
  }

  // ---------------------------------------------------------------- 知识关系

  function relations(pane) {
    const endpoints = [['', '加载中…']];
    endpointOptions().then((list) => { endpoints.splice(0, endpoints.length, ...list); }).catch((err) => SZ.toast(err.message, 'danger'));
    SZ.list(pane, {
      api: '/api/species/relations',
      title: '知识关系',
      typeLabel: '知识关系',
      keyword: false,
      filters: [{ key: 'relationType', label: '关系', type: 'select', options: relationOptions() }],
      columns: [
        { key: 'subject_name', title: '主体', render: (v, row) => esc((row.subject_type === 'SPECIES' ? '物种 · ' : '条目 · ') + v) },
        { key: 'relation_type', title: '关系', render: (v) => SZ.badge(SZ.species.RELATION_NAMES[v] || v, 'success') },
        { key: 'object_name', title: '客体', render: (v, row) => esc((row.object_type === 'SPECIES' ? '物种 · ' : '条目 · ') + v) },
        { key: 'source', title: '来源' },
        { key: 'status', title: '状态', render: (v) => SZ.status(v) },
      ],
      canDelete: () => true,
      form: {
        size: 'lg',
        fields: [
          { key: 'subject', label: '主体', type: 'select', required: true, cols: 6, options: endpoints },
          { key: 'relationType', label: '关系', type: 'select', required: true, cols: 6, options: relationOptions() },
          { key: 'object', label: '客体', type: 'select', required: true, cols: 6, options: endpoints },
          { key: 'source', label: '来源', maxlength: 255, cols: 6 },
        ],
        // 编辑时把主体/客体还原成 TYPE:id 形式供下拉回显
        toForm: (row) => ({ subject: row.subject_type + ':' + row.subject_id, object: row.object_type + ':' + row.object_id }),
        beforeSubmit: (v) => {
          const [subjectType, subjectId] = v.subject.split(':');
          const [objectType, objectId] = v.object.split(':');
          return { subjectType, subjectId: Number(subjectId), relationType: v.relationType, objectType, objectId: Number(objectId), source: v.source };
        },
      },
    });
  }

  function relationOptions() {
    return Object.keys(SZ.species.RELATION_NAMES).map((k) => [k, SZ.species.RELATION_NAMES[k]]);
  }

  // ---------------------------------------------------------------- 修改建议审核

  function changes(pane) {
    const FIELD_NAMES = { features: '形态特征', habitat: '生境', description: '简介', protection_level: '保护等级', source: '资料来源' };
    SZ.list(pane, {
      api: '/api/species/changes',
      title: '资料修改建议',
      typeLabel: '修改建议',
      keyword: false,
      selectable: false,
      filters: [{ key: 'status', label: '状态', type: 'select', options: [['PENDING', '待审核'], ['APPROVED', '已通过'], ['REJECTED', '已退回']] }],
      fixedParams: { status: 'PENDING' },
      columns: [
        { key: 'species_name', title: '物种', render: (v, row) => '<a href="' + SZ.ctx + '/pages/species/detail?id=' + row.species_id + '">' + esc(v) + '</a>' },
        { key: 'field_name', title: '修改字段', render: (v) => esc(FIELD_NAMES[v] || v) },
        { key: 'old_value', title: '原内容', render: (v) => '<span title="' + esc(v) + '">' + esc(String(v || '').substring(0, 40)) + '</span>' },
        { key: 'new_value', title: '修改后', render: (v) => '<span title="' + esc(v) + '">' + esc(String(v || '').substring(0, 40)) + '</span>' },
        { key: 'proposer_name', title: '提交人' },
        { key: 'reason', title: '理由' },
        { key: 'status', title: '状态', render: (v) => SZ.status(v) },
      ],
      canDelete: false,
      rowActions: [{ title: '审核', show: (row) => row.status === 'PENDING', onClick: (row, list) => review(row, list) }],
    });
  }

  function review(row, list) {
    const body = document.createElement('form');
    body.innerHTML =
      '<dl class="row mb-3"><dt class="col-sm-3">物种</dt><dd class="col-sm-9">' + esc(row.species_name) + '</dd>'
      + '<dt class="col-sm-3">修改字段</dt><dd class="col-sm-9">' + esc(row.field_name) + '</dd>'
      + '<dt class="col-sm-3">原内容</dt><dd class="col-sm-9 sz-text">' + esc(row.old_value) + '</dd>'
      + '<dt class="col-sm-3">修改后</dt><dd class="col-sm-9 sz-text">' + esc(row.new_value) + '</dd>'
      + '<dt class="col-sm-3">理由</dt><dd class="col-sm-9">' + esc(row.reason) + '</dd></dl>'
      + '<div class="mb-3"><label class="form-label required">审核结论</label><select class="form-select" name="conclusion">'
      + '<option value="APPROVED">通过并写入档案</option><option value="REJECTED">退回</option></select></div>'
      + '<div class="mb-2"><label class="form-label">审核意见</label><textarea class="form-control" name="opinion" rows="2" maxlength="500"></textarea>'
      + '<div class="form-text">退回时必须填写意见，便于专家修改后重新提交。</div></div>';
    SZ.modal({
      title: '审核修改建议', body, submitText: '提交审核',
      onSubmit: async (el) => {
        const conclusion = el.querySelector('[name=conclusion]').value;
        const opinion = el.querySelector('[name=opinion]').value.trim();
        if (conclusion === 'REJECTED' && !opinion) throw new Error('退回必须填写审核意见');
        await SZ.api.post('/api/species/changes/' + row.id + '/review', { conclusion, opinion });
        SZ.toast('审核完成', 'success');
        list.reload();
      },
    });
  }
})();
