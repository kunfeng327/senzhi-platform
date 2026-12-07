/**
 * 作业区详情（桌面端）?id=。
 * - 基本信息、地图（作业区边界 + 分区 + 任务范围）。
 * - 编辑边界：拖动顶点调整后保存，生成新的边界版本；已发布任务的计划快照不受影响。
 * - 分区管理：新增 / 编辑 / 删除 / 批量删除；分区须在作业区内，与其他分区重叠时需确认。
 * - 边界版本历史：预览、按历史版本还原（保存为新版本）。
 * - 任务数与任务列表入口（任务接口由任务模块提供）。
 * - 未授权用户只看到行政区与模糊化中心（fuzzed），不显示边界与分区。
 */
(function () {
  'use strict';
  const page = document.getElementById('sz-page');
  const esc = SZ.esc;
  const me = SZ.me();
  const areaId = SZ.qs('id');
  const STATUS = [['ACTIVE', '启用'], ['DISABLED', '停用']];
  const TYPE_NAME = { RECT: '矩形', CIRCLE: '圆形', POLYGON: '多边形' };

  let detail = null;
  let mapView = null;
  let zoneLayers = null;
  let previewLayer = null;
  let editingBoundary = false;

  if (!areaId) {
    page.innerHTML = '<div class="alert alert-warning">缺少作业区编号，请从<a href="' + SZ.ctx + '/pages/area/areas">作业区列表</a>进入。</div>';
    return;
  }

  // ------------------------------------------------------------------
  // 小工具
  // ------------------------------------------------------------------

  function openModal(title, size) {
    const wrap = document.createElement('div');
    wrap.innerHTML = '<div class="modal fade" tabindex="-1"><div class="modal-dialog ' + (size || '') + '"><div class="modal-content">'
      + '<div class="modal-header"><h5 class="modal-title"></h5><button type="button" class="btn-close" data-bs-dismiss="modal"></button></div>'
      + '<div class="modal-body"></div><div class="modal-footer"></div></div></div></div>';
    document.body.appendChild(wrap);
    wrap.querySelector('.modal-title').textContent = title;
    const instance = new bootstrap.Modal(wrap.firstChild);
    wrap.firstChild.addEventListener('hidden.bs.modal', () => wrap.remove());
    instance.show();
    return {
      el: wrap.firstChild,
      body: wrap.querySelector('.modal-body'),
      footer: wrap.querySelector('.modal-footer'),
      close: () => instance.hide(),
    };
  }

  function button(label, cls, onClick) {
    const b = document.createElement('button');
    b.type = 'button';
    b.className = 'btn btn-sm ' + cls;
    b.textContent = label;
    b.addEventListener('click', onClick);
    return b;
  }

  function parse(boundary) {
    return typeof boundary === 'string' ? JSON.parse(boundary) : boundary;
  }

  function typeOf(boundary) {
    const b = parse(boundary);
    if (Array.isArray(b)) return b.length === 2 ? 'RECT' : 'POLYGON';
    return 'CIRCLE';
  }

  const round6 = (n) => Math.round(n * 1e6) / 1e6;

  /** 边界中心（仅用于定位视图与边界移动后同步中心点） */
  function centerOf(boundary) {
    const b = parse(boundary);
    if (!Array.isArray(b)) return b.center.slice();
    if (b.length === 2) return [(b[0][0] + b[1][0]) / 2, (b[0][1] + b[1][1]) / 2];
    let lng = 0;
    let lat = 0;
    b.forEach((p) => { lng += p[0]; lat += p[1]; });
    return [lng / b.length, lat / b.length];
  }

  function distance(a, b) {
    const R = 6371008.8;
    const toRad = (d) => d * Math.PI / 180;
    const h = Math.sin(toRad(b[1] - a[1]) / 2) ** 2
      + Math.cos(toRad(a[1])) * Math.cos(toRad(b[1])) * Math.sin(toRad(b[0] - a[0]) / 2) ** 2;
    return 2 * R * Math.asin(Math.min(1, Math.sqrt(h)));
  }

  /** 点是否在边界内：矩形按范围，圆形按距离，多边形用射线法 */
  function containsPoint(boundary, lng, lat) {
    const b = parse(boundary);
    if (!Array.isArray(b)) return distance(b.center, [lng, lat]) <= b.radius;
    if (b.length === 2) {
      return lng >= Math.min(b[0][0], b[1][0]) && lng <= Math.max(b[0][0], b[1][0])
        && lat >= Math.min(b[0][1], b[1][1]) && lat <= Math.max(b[0][1], b[1][1]);
    }
    let inside = false;
    for (let i = 0, j = b.length - 1; i < b.length; j = i++) {
      const pi = b[i];
      const pj = b[j];
      if ((pi[1] > lat) !== (pj[1] > lat)
        && lng < (pj[0] - pi[0]) * (lat - pi[1]) / (pj[1] - pi[1]) + pi[0]) inside = !inside;
    }
    return inside;
  }

  /** 用 Leaflet 把边界画成图形（不加入地图） */
  function shapeOf(boundary) {
    const b = parse(boundary);
    const ll = (p) => [p[1], p[0]];
    if (Array.isArray(b)) {
      if (b.length === 2) return L.rectangle([ll(b[0]), ll(b[1])]);
      return b.length >= 3 ? L.polygon(b.map(ll)) : null;
    }
    return b && b.center ? L.circle(ll(b.center), { radius: b.radius }) : null;
  }

  function coord(lng, lat) {
    return Number(lng).toFixed(6) + ', ' + Number(lat).toFixed(6);
  }

  // ------------------------------------------------------------------
  // 加载与渲染
  // ------------------------------------------------------------------

  async function load() {
    try {
      detail = await SZ.api.get('/api/areas/' + areaId);
    } catch (err) {
      page.innerHTML = '<div class="alert alert-danger">' + esc(err.message) + '　<a href="' + SZ.ctx + '/pages/area/areas">返回作业区列表</a></div>';
      return;
    }
    render();
  }

  function render() {
    const d = detail;
    // 重新渲染会替换地图容器：先销毁旧地图，避免残留事件
    if (mapView) {
      mapView.map.remove();
      mapView = null;
      editingBoundary = false;
    }
    const head = document.createElement('div');
    head.innerHTML =
      '<div class="d-flex flex-wrap justify-content-between align-items-center gap-2 mb-3">'
      + '<div><h4 class="mb-1">' + esc(d.name) + ' ' + SZ.status(d.status) + '</h4>'
      + '<div class="text-muted small">' + esc(d.area_no || '') + (d.fuzzed ? ' · 位置已模糊化' : '') + '</div></div>'
      + '<div class="d-flex flex-wrap gap-2 sz-area-ops"></div>'
      + '</div>'
      + (d.fuzzed ? '<div class="alert alert-info py-2 small">详细位置仅对作业区所属单位成员与系统管理员开放。当前显示行政区与模糊化中心（坐标保留 2 位小数）。</div>' : '')
      + '<dl class="row mb-3 sz-area-info"></dl>'
      + (d.fuzzed ? '' : '<h6 class="mb-2">空间范围 <span class="text-muted small">（绿色为作业区边界，蓝色为分区）</span></h6>'
        + '<div id="sz-area-map" class="sz-map" style="height:520px"></div>'
        + '<div class="d-flex flex-wrap gap-2 mt-2 mb-1 sz-boundary-ops"></div>'
        + '<hr><div class="d-flex justify-content-between align-items-center"><h6 class="mb-0">作业分区 <span class="text-muted small">（' + d.zone_count + ' 个启用）</span></h6><div class="d-flex gap-2 sz-zone-ops"></div></div>'
        + '<div class="table-responsive"><table class="table table-sm align-middle"><thead><tr><th class="sz-check-cell"></th><th>分区</th><th>边界类型</th><th>版本</th><th>负责人</th><th>状态</th><th>任务数</th><th class="text-end">操作</th></tr></thead><tbody class="sz-zones"></tbody></table></div>'
        + '<hr><h6 class="mb-2">边界版本历史 <span class="text-muted small">（当前 v' + esc(d.boundary_version) + '）</span></h6>'
        + '<div class="table-responsive"><table class="table table-sm align-middle"><thead><tr><th>版本</th><th>边界类型</th><th>修改人</th><th>说明</th><th>时间</th><th class="text-end">操作</th></tr></thead><tbody class="sz-versions"></tbody></table></div>'
        + '<hr><h6 class="mb-2">调查任务 <span class="text-muted small">（共 ' + esc(d.task_count) + ' 个）</span></h6>'
        + '<div class="mb-2"><a class="btn btn-sm btn-outline-success" href="' + SZ.ctx + '/pages/task/index?areaId=' + d.id + '">在“调查任务”中查看</a></div>'
        + '<div class="sz-tasks text-muted small">加载中…</div>');

    const kv = (label, value) => '<dt class="col-sm-2">' + esc(label) + '</dt><dd class="col-sm-4">' + value + '</dd>';
    head.querySelector('.sz-area-info').innerHTML = [
      kv('行政区', esc(d.region || '—')),
      kv('生境', esc(d.habitat || '—')),
      kv('重点动植物', esc(d.key_species || '—')),
      kv('中心点', coord(d.center_lng, d.center_lat)),
      d.fuzzed ? '' : kv('所属单位', esc(d.org_name || d.org_id)),
      d.fuzzed ? '' : kv('负责人', esc(d.manager_name || d.manager_id || '—')),
    ].join('');

    page.innerHTML = '';
    page.appendChild(head);
    const ops = head.querySelector('.sz-area-ops');
    ops.appendChild(button('返回列表', 'btn-outline-secondary', () => SZ.go('/pages/area/areas')));
    if (canManage) {
      ops.appendChild(button('编辑信息', 'btn-outline-primary', openInfoForm));
      ops.appendChild(button(d.status === 'ACTIVE' ? '停用' : '启用', d.status === 'ACTIVE' ? 'btn-outline-warning' : 'btn-outline-success', toggleStatus));
      ops.appendChild(button('删除作业区', 'btn-outline-danger', removeArea));
    }
    if (d.fuzzed) return;

    renderMap();
    renderBoundaryOps(head.querySelector('.sz-boundary-ops'));
    renderZones(head);
    renderVersions(head.querySelector('.sz-versions'));
    loadTasks(head.querySelector('.sz-tasks'));
  }

  // ------------------------------------------------------------------
  // 地图：作业区边界（可进入编辑）、分区、任务范围、版本预览
  // ------------------------------------------------------------------

  function ensureMap() {
    const holder = document.getElementById('sz-area-map');
    if (mapView && document.body.contains(mapView.map.getContainer())) return;
    mapView = SZ.map(holder, { zoom: 13, readonly: true });
    zoneLayers = L.layerGroup().addTo(mapView.aux);
    previewLayer = null;
    mapView.redraw();
  }

  function redrawMap() {
    ensureMap();
    // 编辑边界时保留可拖动的手柄，只重画分区
    if (!editingBoundary) {
      mapView.opts.readonly = true;
      mapView.setBoundary(detail.boundary);
    }
    zoneLayers.clearLayers();
    (detail.zones || []).forEach((z) => {
      let shape = null;
      try {
        shape = shapeOf(z.boundary);
      } catch (err) {
        shape = null;
      }
      if (!shape) return;
      const active = z.status === 'ACTIVE';
      shape.setStyle(active ? { color: '#2563eb', weight: 1.5, fillOpacity: 0.08 } : { color: '#9ca3af', weight: 1, fillOpacity: 0.03, dashArray: '3' });
      shape.bindTooltip('分区 ' + esc(z.name) + (active ? '' : '（已停用）'), { sticky: true });
      shape.on('dblclick', () => openZoneForm(null, z));
      zoneLayers.addLayer(shape);
    });
    if (previewLayer) zoneLayers.addLayer(previewLayer);
    mapView.fitAll();
    mapView.redraw();
  }

  function renderMap() {
    redrawMap();
  }

  function renderBoundaryOps(box) {
    if (!detail.can_manage) return;
    if (editingBoundary) {
      box.appendChild(button('保存边界（生成新版本）', 'btn-success', saveBoundary));
      box.appendChild(button('放弃修改', 'btn-outline-secondary', () => { editingBoundary = false; redrawMap(); rerenderOps(); }));
      const tip = document.createElement('span');
      tip.className = 'text-muted small align-self-center';
      tip.textContent = '拖动顶点 / 圆心 / 圆周手柄调整边界，保存后将成为第 ' + (detail.boundary_version + 1) + ' 版。';
      box.appendChild(tip);
      return;
    }
    const start = button('编辑边界', 'btn-outline-primary', () => {
      editingBoundary = true;
      mapView.opts.readonly = false;
      mapView.setBoundary(detail.boundary);
      redrawMap();
      rerenderOps();
      SZ.toast('已进入边界编辑：拖动顶点后点击“保存边界”', 'info');
    });
    box.appendChild(start);
    const tip = document.createElement('span');
    tip.className = 'text-muted small align-self-center';
    tip.textContent = '修改边界会生成新的版本号；已发布任务沿用各自的计划快照。';
    box.appendChild(tip);
  }

  /** 只重画按钮区，避免整页刷新导致地图重置 */
  function rerenderOps() {
    const box = page.querySelector('.sz-boundary-ops');
    box.innerHTML = '';
    renderBoundaryOps(box);
  }

  async function saveBoundary() {
    const boundary = mapView.getBoundary();
    if (!boundary) {
      SZ.toast('请先绘制边界', 'warning');
      return;
    }
    const ok = SZ.confirm('保存边界将生成新的边界版本（当前 v' + detail.boundary_version + ' → v' + (detail.boundary_version + 1) + '）。\n已发布任务的计划快照不受影响。确定保存吗？');
    if (!ok) return;
    const body = { boundary, boundaryType: typeOf(boundary), remark: '地图上拖动顶点调整边界' };
    // 中心点落在边界外时，同步为新的边界中心
    if (!containsPoint(boundary, detail.center_lng, detail.center_lat)) {
      const c = centerOf(boundary);
      body.centerLng = round6(c[0]);
      body.centerLat = round6(c[1]);
    }
    try {
      detail = await SZ.api.post('/api/areas/' + areaId + '/update', body);
      editingBoundary = false;
      SZ.toast('边界已保存，现为第 ' + detail.boundary_version + ' 版', 'success');
      render();
    } catch (err) {
      SZ.toast(err.message, 'danger');
    }
  }

  // ------------------------------------------------------------------
  // 基本信息、状态、删除
  // ------------------------------------------------------------------

  function openInfoForm() {
    const modal = openModal('编辑作业区信息');
    const d = detail;
    const row = (label, inner) => '<div class="col-12"><label class="form-label small mb-0">' + esc(label) + '</label>' + inner + '</div>';
    const input = (key, value, max) => '<input class="form-control form-control-sm" data-key="' + key + '" maxlength="' + max + '" value="' + esc(value || '') + '">';
    modal.body.innerHTML = '<div class="row g-2">'
      + row('作业区名称', input('name', d.name, 64))
      + row('行政区', input('region', d.region, 64))
      + row('生境', input('habitat', d.habitat, 64))
      + row('重点动植物', input('keySpecies', d.key_species, 255))
      + row('负责人', '<select class="form-select form-select-sm" data-key="managerId"><option value="">加载中…</option></select>')
      + row('状态', '<select class="form-select form-select-sm" data-key="status">' + STATUS.map((s) => '<option value="' + s[0] + '">' + s[1] + '</option>').join('') + '</select>')
      + row('说明', '<textarea class="form-control form-control-sm" data-key="description" rows="3" maxlength="500">' + esc(d.description || '') + '</textarea>')
      + '</div><div class="alert alert-danger d-none mt-2 mb-0"></div>';
    const q = (key) => modal.body.querySelector('[data-key="' + key + '"]');
    q('status').value = d.status;
    const managerSelect = q('managerId');
    SZ.api.get('/api/organizations/' + d.org_id + '/member-options').then((users) => {
      managerSelect.innerHTML = '<option value="">请选择负责人</option>';
      (users || []).forEach((u) => {
        const opt = document.createElement('option');
        opt.value = u.id;
        opt.textContent = u.name + '（' + u.username + '）' + (u.duty ? ' · ' + u.duty : '');
        managerSelect.appendChild(opt);
      });
      managerSelect.value = d.manager_id ? String(d.manager_id) : '';
    }).catch((err) => SZ.toast(err.message, 'danger'));

    modal.footer.appendChild(button('取消', 'btn-secondary', modal.close));
    modal.footer.appendChild(button('保存', 'btn-success', async () => {
      const body = {};
      ['name', 'region', 'habitat', 'keySpecies', 'description', 'status'].forEach((k) => { body[k] = q(k).value; });
      body.managerId = managerSelect.value || null;
      try {
        detail = await SZ.api.post('/api/areas/' + areaId + '/update', body);
        SZ.toast('保存成功', 'success');
        modal.close();
        render();
      } catch (err) {
        const alertBox = modal.body.querySelector('.alert');
        alertBox.textContent = err.message;
        alertBox.classList.remove('d-none');
      }
    }));
  }

  async function toggleStatus() {
    const next = detail.status === 'ACTIVE' ? 'DISABLED' : 'ACTIVE';
    const tip = next === 'DISABLED'
      ? '停用后不能在该作业区发布新任务；历史任务的空间证据保持不变。'
      : '启用后可在该作业区发布任务。';
    if (!SZ.confirm('确定将作业区「' + detail.name + '」设为' + (next === 'ACTIVE' ? '启用' : '停用') + '吗？\n' + tip)) return;
    try {
      await SZ.api.post('/api/areas/' + areaId + '/status', { status: next });
      SZ.toast('状态已更新', 'success');
      load();
    } catch (err) {
      SZ.toast(err.message, 'danger');
    }
  }

  async function removeArea() {
    if (!SZ.confirm('确定删除作业区「' + detail.name + '」吗？已有任务、观察记录或样本的作业区不能删除。')) return;
    try {
      await SZ.api.post('/api/areas/' + areaId + '/delete');
      SZ.toast('删除成功', 'success');
      SZ.go('/pages/area/areas');
    } catch (err) {
      SZ.toast(err.message, 'danger');
    }
  }

  // ------------------------------------------------------------------
  // 分区
  // ------------------------------------------------------------------

  const selectedZones = new Set();

  function renderZones(head) {
    const ops = head.querySelector('.sz-zone-ops');
    if (detail.can_manage) {
      ops.appendChild(button('新增分区', 'btn-success', () => openZoneForm(detail.id, null)));
      const batch = button('批量删除分区', 'btn-outline-danger', batchDeleteZones);
      batch.className = 'btn btn-sm btn-outline-danger sz-zone-batch';
      ops.appendChild(batch);
    }
    const tbody = head.querySelector('.sz-zones');
    tbody.innerHTML = '';
    const zones = detail.zones || [];
    if (!zones.length) {
      tbody.innerHTML = '<tr><td colspan="8" class="text-center text-muted py-4">暂无分区，' + (detail.can_manage ? '可点击“新增分区”划分作业区' : '') + '</td></tr>';
    }
    zones.forEach((z) => {
      const tr = document.createElement('tr');
      const reason = zoneDeleteReason(z);
      tr.innerHTML = '<td class="sz-check-cell">' + (reason === true ? '<input type="checkbox" class="form-check-input sz-zone-check" value="' + z.id + '"' + (selectedZones.has(z.id) ? ' checked' : '') + '>' : '') + '</td>'
        + '<td>' + esc(z.name) + '</td>'
        + '<td>' + esc(TYPE_NAME[z.boundary_type] || z.boundary_type) + '</td>'
        + '<td>v' + esc(z.boundary_version) + '</td>'
        + '<td>' + esc(z.manager_name || z.manager_id || '—') + '</td>'
        + '<td>' + SZ.status(z.status) + '</td>'
        + '<td>' + esc(z.task_count) + '</td>'
        + '<td class="text-end text-nowrap sz-ops"></td>';
      const cellOps = tr.querySelector('.sz-ops');
      if (detail.can_manage) {
        cellOps.appendChild(button('编辑', 'btn-outline-primary btn-sm', () => openZoneForm(null, z)));
        const del = button('删除', 'btn-outline-danger btn-sm', () => deleteZone(z));
        if (reason !== true) {
          del.disabled = true;
          del.title = reason;
        }
        cellOps.appendChild(del);
        cellOps.appendChild(button('历史', 'btn-outline-secondary btn-sm', () => openZoneVersions(z)));
      }
      const check = tr.querySelector('.sz-zone-check');
      if (check) check.addEventListener('change', () => {
        if (check.checked) selectedZones.add(z.id); else selectedZones.delete(z.id);
        syncBatch();
      });
      tbody.appendChild(tr);
    });
    syncBatch();
  }

  function syncBatch() {
    const batch = page.querySelector('.sz-zone-batch');
    if (!batch) return;
    batch.disabled = selectedZones.size === 0;
    batch.textContent = '批量删除分区' + (selectedZones.size ? '（' + selectedZones.size + '）' : '');
  }

  /** 有任务关联的分区不可删除（服务端会再次校验） */
  function zoneDeleteReason(z) {
    if (!detail.can_manage) return '无维护权限';
    return Number(z.task_count) > 0 ? '分区下已有调查任务，不能删除；可将其停用' : true;
  }

  /** 边界绘制控件：与公共表单的 boundary 字段一致，返回 { get, afterShow, map } */
  function boundaryEditor(holder, initial, parentBoundary) {
    const modes = ['RECT', 'CIRCLE', 'POLYGON'];
    let current = initial || null;
    let map = null;
    holder.innerHTML = '<div class="btn-group btn-group-sm sz-shapes">'
      + modes.map((m) => '<button type="button" class="btn btn-outline-success" data-shape="' + m + '">' + TYPE_NAME[m] + '</button>').join('')
      + '</div> <button type="button" class="btn btn-sm btn-outline-danger sz-clear">清除</button>'
      + '<div class="form-text">在地图上绘制分区边界；灰色虚线为作业区范围，分区必须完全在其内。保存后分区边界版本加 1。</div>'
      + '<div class="sz-map-holder"></div>';
    const clearBtn = holder.querySelector('.sz-clear');
    clearBtn.addEventListener('click', () => {
      current = null;
      map.clearShape();
      map.setMode(map.opts.draw);
      redrawParent();
    });
    holder.querySelectorAll('[data-shape]').forEach((b) => {
      b.addEventListener('click', () => {
        map.clearShape();
        redrawParent();
        map.setMode(b.getAttribute('data-shape').toLowerCase());
      });
    });
    const drawParent = () => {
      if (!parentBoundary) return;
      try {
        const parent = shapeOf(parentBoundary);
        parent.setStyle({ color: '#6b7280', weight: 1.5, dashArray: '6', fillOpacity: 0.03, interactive: false });
        parent.addTo(map.aux);
      } catch (err) { /* 父边界无法解析时只画分区 */ }
    };
    const redrawParent = () => {
      map.aux.clearLayers();
      drawParent();
    };
    return {
      get: () => current,
      destroy: () => { if (map) map.map.remove(); },
      afterShow: () => {
        map = SZ.map(holder.querySelector('.sz-map-holder'), { zoom: 14, draw: 'polygon', boundary: current, onChange: (boundary) => { current = boundary; } });
        map.redraw();
        drawParent();
        if (!current) map.setMode('rect');
      },
      map: () => map,
    };
  }

  function openZoneForm(areaIdForCreate, zone) {
    const isEdit = !!zone;
    const modal = openModal(isEdit ? '编辑分区 - ' + zone.name : '新增分区', 'modal-lg');
    modal.body.innerHTML = '<div class="row g-2">'
      + '<div class="col-7"><label class="form-label small mb-0">分区名称</label><input class="form-control form-control-sm sz-name" maxlength="64" value="' + esc(isEdit ? zone.name : '') + '"></div>'
      + '<div class="col-5"><label class="form-label small mb-0">分区负责人</label><select class="form-select form-select-sm sz-manager"><option value="">加载中…</option></select></div>'
      + (isEdit ? '<div class="col-12"><div class="form-check form-switch"><input class="form-check-input sz-status" type="checkbox"' + (zone.status === 'ACTIVE' ? ' checked' : '') + '><label class="form-check-label small">启用</label></div></div>' : '')
      + '<div class="col-12"><label class="form-label small mb-0">分区边界</label><div class="sz-boundary-holder"></div></div>'
      + '</div><div class="alert alert-danger d-none mt-2 mb-0"></div>';
    const managerSelect = modal.body.querySelector('.sz-manager');
    SZ.api.get('/api/organizations/' + detail.org_id + '/member-options').then((users) => {
      managerSelect.innerHTML = '<option value="">请选择负责人</option>';
      (users || []).forEach((u) => {
        const opt = document.createElement('option');
        opt.value = u.id;
        opt.textContent = u.name + '（' + u.username + '）' + (u.duty ? ' · ' + u.duty : '');
        managerSelect.appendChild(opt);
      });
      managerSelect.value = isEdit && zone.manager_id ? String(zone.manager_id) : '';
    }).catch((err) => SZ.toast(err.message, 'danger'));

    const editor = boundaryEditor(modal.body.querySelector('.sz-boundary-holder'), isEdit ? zone.boundary : null, detail.boundary);
    modal.footer.appendChild(button('取消', 'btn-secondary', modal.close));
    modal.footer.appendChild(button('保存', 'btn-success', async () => {
      const name = modal.body.querySelector('.sz-name').value.trim();
      const boundary = editor.get();
      const alertBox = modal.body.querySelector('.alert');
      if (!name || !boundary) {
        alertBox.textContent = !name ? '请填写分区名称' : '请绘制分区边界';
        alertBox.classList.remove('d-none');
        return;
      }
      const body = { name, boundary, boundaryType: typeOf(boundary), managerId: managerSelect.value || null };
      if (isEdit) body.status = modal.body.querySelector('.sz-status').checked ? 'ACTIVE' : 'DISABLED';
      const url = isEdit ? '/api/zones/' + zone.id + '/update' : '/api/areas/' + areaIdForCreate + '/zones';
      const submit = (extra) => SZ.api.post(url, Object.assign({}, body, extra || {}));
      try {
        if (isEdit && (boundary !== zone.boundary)) {
          const ok = SZ.confirm('分区边界已修改，保存后将生成新的边界版本（当前 v' + zone.boundary_version + ' → v' + (zone.boundary_version + 1) + '）。确定保存吗？');
          if (!ok) return;
        }
        await submit();
        SZ.toast(isEdit ? '保存成功' : '分区已新增', 'success');
        modal.close();
        load();
      } catch (err) {
        if (err.code === 409) {
          // 与现有分区重叠：管理者确认后带 confirmOverlap 重试
          const go = await SZ.confirm(err.message);
          if (!go) return;
          try {
            await submit({ confirmOverlap: true });
            SZ.toast(isEdit ? '保存成功' : '分区已新增', 'success');
            modal.close();
            load();
          } catch (err2) {
            alertBox.textContent = err2.message;
            alertBox.classList.remove('d-none');
          }
          return;
        }
        alertBox.textContent = err.message;
        alertBox.classList.remove('d-none');
      }
    }));
    // 地图须在弹窗可见后初始化，弹窗关闭后销毁
    modal.el.addEventListener('shown.bs.modal', () => editor.afterShow());
    modal.el.addEventListener('hidden.bs.modal', () => editor.destroy());
  }

  async function deleteZone(z) {
    if (!SZ.confirm('确定删除分区「' + z.name + '」吗？')) return;
    try {
      await SZ.api.post('/api/zones/' + z.id + '/delete');
      SZ.toast('删除成功', 'success');
      selectedZones.delete(z.id);
      load();
    } catch (err) {
      SZ.toast(err.message, 'danger');
    }
  }

  async function batchDeleteZones() {
    if (!selectedZones.size) return;
    const ids = [...selectedZones];
    if (!SZ.confirm('即将删除 ' + ids.length + ' 个分区，有任务关联的分区会被跳过并给出原因。')) return;
    try {
      const result = await SZ.api.post('/api/zones/batch-delete', { ids });
      selectedZones.clear();
      if (result.failures && result.failures.length) {
        SZ.toast('成功 ' + result.success + ' 个，失败 ' + result.fail + ' 个：' + result.failures.map((f) => f.reason).join('；'), 'warning', 8000);
      } else {
        SZ.toast('已删除 ' + result.success + ' 个分区', 'success');
      }
      load();
    } catch (err) {
      SZ.toast(err.message, 'danger');
    }
  }

  function openZoneVersions(zone) {
    SZ.api.get('/api/zones/' + zone.id + '/versions').then((versions) => {
      const modal = openModal('分区边界版本 - ' + zone.name);
      const rows = (versions || []).map((v) => '<tr><td>v' + esc(v.version) + '</td><td>' + esc(TYPE_NAME[typeOf(v.boundary)] || '') + '</td><td>' + esc(v.changed_by_name || v.changed_by || '—') + '</td><td>' + esc(v.remark || '—') + '</td><td>' + esc(SZ.fmtTime(v.created_at)) + '</td></tr>').join('');
      modal.body.innerHTML = '<div class="table-responsive"><table class="table table-sm"><thead><tr><th>版本</th><th>边界类型</th><th>修改人</th><th>说明</th><th>时间</th></tr></thead><tbody>'
        + (rows || '<tr><td colspan="5" class="text-center text-muted">暂无版本记录</td></tr>') + '</tbody></table></div>';
      modal.footer.appendChild(button('关闭', 'btn-secondary', modal.close));
    }).catch((err) => SZ.toast(err.message, 'danger'));
  }

  // ------------------------------------------------------------------
  // 边界版本历史
  // ------------------------------------------------------------------

  function renderVersions(tbody) {
    tbody.innerHTML = '';
    (detail.versions || []).forEach((v) => {
      const tr = document.createElement('tr');
      const current = v.version === detail.boundary_version;
      tr.innerHTML = '<td>v' + esc(v.version) + (current ? ' <span class="badge text-bg-success">当前</span>' : '') + '</td>'
        + '<td>' + esc(TYPE_NAME[typeOf(v.boundary)] || '') + '</td>'
        + '<td>' + esc(v.changed_by_name || v.changed_by || '—') + '</td>'
        + '<td>' + esc(v.remark || '—') + '</td>'
        + '<td>' + esc(SZ.fmtTime(v.created_at)) + '</td>'
        + '<td class="text-end text-nowrap sz-ops"></td>';
      const ops = tr.querySelector('.sz-ops');
      ops.appendChild(button('预览', 'btn-outline-secondary btn-sm', () => previewVersion(v)));
      if (!current && detail.can_manage) {
        ops.appendChild(button('还原此版本', 'btn-outline-primary btn-sm', () => restoreVersion(v)));
      }
      tbody.appendChild(tr);
    });
    if (!(detail.versions || []).length) {
      tbody.innerHTML = '<tr><td colspan="6" class="text-center text-muted">暂无版本记录</td></tr>';
    }
  }

  /** 预览：在地图上用橙色虚线叠加该版本边界 */
  function previewVersion(v) {
    let shape = null;
    try {
      shape = shapeOf(v.boundary);
    } catch (err) {
      shape = null;
    }
    if (!shape) {
      SZ.toast('该版本边界无法解析', 'warning');
      return;
    }
    shape.setStyle({ color: '#d97706', weight: 3, dashArray: '6', fillOpacity: 0.05 });
    shape.bindTooltip('第 ' + v.version + ' 版边界', { sticky: true });
    previewLayer = shape;
    redrawMap();
    page.querySelector('#sz-area-map').scrollIntoView({ behavior: 'smooth', block: 'center' });
  }

  async function restoreVersion(v) {
    if (!SZ.confirm('将按第 ' + v.version + ' 版边界还原作业区，保存为第 ' + (detail.boundary_version + 1) + ' 版。确定继续吗？')) return;
    try {
      detail = await SZ.api.post('/api/areas/' + areaId + '/versions/' + v.version + '/restore');
      editingBoundary = false;
      SZ.toast('已还原为第 ' + detail.boundary_version + ' 版', 'success');
      render();
    } catch (err) {
      SZ.toast(err.message, 'danger');
    }
  }

  // ------------------------------------------------------------------
  // 任务列表（任务模块提供）
  // ------------------------------------------------------------------

  async function loadTasks(box) {
    let data;
    try {
      data = await SZ.api.get('/api/tasks', { areaId: areaId, pageNum: 1, pageSize: 50 });
    } catch (err) {
      const tips = { 401: '请先登录后查看任务', 403: '你没有查看该作业区任务的权限', 404: '任务功能尚未开通（接口不存在）' };
      box.innerHTML = '<div class="alert alert-warning py-2 small">' + esc(tips[err.code] || ('任务加载失败：' + err.message)) + '</div>';
      return;
    }
    const tasks = (data && data.list) || [];
    if (!tasks.length) {
      box.innerHTML = '<span class="text-muted">该作业区下暂无调查任务</span>';
      return;
    }
    box.innerHTML = '<div class="table-responsive"><table class="table table-sm"><thead><tr><th>任务编号</th><th>执行方式</th><th>执行范围</th><th>状态</th><th>起止时间</th></tr></thead><tbody>'
      + tasks.map((t) => '<tr><td>' + esc(t.task_no || t.taskNo || t.id) + '</td><td>' + SZ.status(t.exec_type || t.execType) + '</td><td>' + SZ.status(t.exec_scope || t.execScope) + '</td><td>' + SZ.status(t.status) + '</td><td>' + esc(SZ.fmtTime(t.start_time || t.startTime) + ' ~ ' + SZ.fmtTime(t.end_time || t.endTime)) + '</td></tr>').join('')
      + '</tbody></table></div>';
    // 任务范围：自绘多边形的任务用紫色虚线叠加到地图
    const scopes = [];
    tasks.forEach((t) => {
      const raw = t.task_boundary || t.taskBoundary;
      if (!raw) return;
      try {
        const b = parse(raw);
        if (!Array.isArray(b) || b.length < 3) return;
        const line = L.polygon(b.map((p) => [p[1], p[0]]), { color: '#7c3aed', weight: 2, dashArray: '6', fillOpacity: 0.05 });
        line.bindTooltip('任务 ' + esc(t.task_no || '') + ' 范围', { sticky: true });
        scopes.push(line);
      } catch (err) { /* 忽略无法解析的任务范围 */ }
    });
    if (scopes.length && mapView) {
      redrawMap();
      scopes.forEach((l) => zoneLayers.addLayer(l));
      mapView.fitAll();
    }
  }

  load();
})();
