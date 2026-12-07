/**
 * 作业区列表（桌面端）：名录 / 地图切换。
 * - 名录视图：SZ.list，点击名称进详情，点击任务数跳到任务列表（任务模块提供）。
 * - 地图视图：把当前用户可见的全部作业区边界画在一张地图上，点击区域进详情。
 * - 新增 / 编辑表单：名称、单位、生境、重点动植物、行政区、负责人、说明、中心点（point）、边界（boundary）。
 *   提交前把中心点拆成 centerLng / centerLat，并按边界 JSON 判断 boundaryType。
 */
(function () {
  'use strict';
  const page = document.getElementById('sz-page');
  const esc = SZ.esc;
  const me = SZ.me();
  const isAdmin = SZ.isAdmin();
  const canManage = isAdmin || SZ.hasRole('ORG_MANAGER');
  const NO_RIGHTS = '仅系统管理员或本单位管理者可维护作业区';
  const STATUS = [['ACTIVE', '启用'], ['DISABLED', '停用']];
  const TYPES = [['RECT', '矩形'], ['CIRCLE', '圆形'], ['POLYGON', '多边形']];

  page.innerHTML =
    '<div class="d-flex flex-wrap justify-content-between align-items-center gap-2 mb-3">'
    + '<div class="btn-group btn-group-sm" role="group">'
    + '<button type="button" class="btn btn-outline-success active" data-view="list">名录视图</button>'
    + '<button type="button" class="btn btn-outline-success" data-view="map">地图视图</button>'
    + '</div>'
    + '<span class="text-muted small">地图显示当前账号可见的全部作业区边界；点击区域查看详情。</span>'
    + '</div>'
    + '<div class="sz-area-list"></div>'
    + '<div class="sz-area-mapwrap d-none"><div id="sz-area-map" class="sz-map" style="height:620px"></div></div>';

  /** 由边界 JSON 判断类型：长度 2 的数组为矩形，对象为圆形，其余为多边形 */
  function boundaryType(boundary) {
    const b = typeof boundary === 'string' ? JSON.parse(boundary) : boundary;
    if (Array.isArray(b)) return b.length === 2 ? 'RECT' : 'POLYGON';
    return 'CIRCLE';
  }

  // ------------------------------------------------------------------
  // 名录视图
  // ------------------------------------------------------------------

  async function loadOrgOptions() {
    try {
      return (await SZ.api.get('/api/organizations/options')) || [];
    } catch (err) {
      return [];
    }
  }

  /** 负责人下拉：随“所属单位”联动，只列该单位的有效成员 */
  function managerField() {
    return {
      key: 'managerId', label: '负责人', type: 'custom', help: '须为作业区所属单位的有效成员',
      render: (holder, value, values) => {
        const select = document.createElement('select');
        select.className = 'form-select';
        select.innerHTML = '<option value="">请先选择所属单位</option>';
        holder.appendChild(select);
        const load = async (orgId, keep) => {
          if (!orgId) {
            select.innerHTML = '<option value="">请先选择所属单位</option>';
            return;
          }
          try {
            const users = await SZ.api.get('/api/organizations/' + orgId + '/member-options');
            select.innerHTML = '<option value="">请选择负责人</option>';
            (users || []).forEach((u) => {
              const opt = document.createElement('option');
              opt.value = u.id;
              opt.textContent = u.name + '（' + u.username + '）' + (u.duty ? ' · ' + u.duty : '');
              select.appendChild(opt);
            });
            if (keep !== undefined && keep !== null && keep !== '') select.value = String(keep);
          } catch (err) {
            select.innerHTML = '<option value="">成员加载失败</option>';
            SZ.toast(err.message, 'danger');
          }
        };
        return {
          get: () => select.value || null,
          afterShow: () => {
            const orgSelect = holder.closest('form').querySelector('#f_orgId');
            load((orgSelect && orgSelect.value) || values.orgId || (me && me.orgId), value);
            if (orgSelect) {
              orgSelect.addEventListener('change', () => {
                select.value = '';
                load(orgSelect.value);
              });
            }
          },
        };
      },
    };
  }

  function buildFields() {
    const fields = [{ key: 'name', label: '作业区名称', required: true, maxlength: 64 }];
    if (isAdmin) {
      fields.push({ key: 'orgId', label: '所属单位', type: 'select', required: true, url: '/api/organizations/options' });
    }
    fields.push(
      { key: 'region', label: '行政区', maxlength: 64, placeholder: '如：北京市 海淀区' },
      { key: 'habitat', label: '生境', maxlength: 64, placeholder: '如：城市林地' },
      { key: 'keySpecies', label: '重点动植物', maxlength: 255, placeholder: '如：油松、国槐、灰喜鹊' },
      managerField(),
      { key: 'status', label: '状态', type: 'select', options: STATUS },
      { key: 'description', label: '说明', type: 'textarea', cols: 12, maxlength: 500 },
      { key: 'center', label: '中心点', type: 'point', cols: 12, help: '经度在前、纬度在后；留空则取边界中心。坐标 WGS84，显示 6 位小数。' },
      { key: 'boundary', label: '边界', type: 'boundary', shapes: ['RECT', 'CIRCLE', 'POLYGON'], required: true, cols: 12,
        help: '发布任务前必须存在有效边界：矩形取两个角点，圆形取圆心与半径，多边形依次点击顶点后双击结束。' });
    return fields;
  }

  function canEdit(row) {
    return isAdmin || (canManage && me.orgId === row.org_id);
  }

  async function init() {
    const orgOptions = await loadOrgOptions();
    const list = SZ.list(page.querySelector('.sz-area-list'), {
      api: '/api/areas',
      title: '作业区',
      typeLabel: '作业区',
      nameKey: 'name',
      pageSizeCookie: false,
      form: canManage ? {
        size: 'xl',
        defaults: { status: 'ACTIVE' },
        fields: buildFields(),
        beforeSubmit: (values, editing) => {
          const body = {
            name: values.name,
            habitat: values.habitat,
            keySpecies: values.keySpecies,
            region: values.region,
            description: values.description,
            status: values.status || 'ACTIVE',
            managerId: values.managerId || null,
          };
          // 中心点：'point' 字段返回 [lng, lat]，拆成服务端需要的两个字段
          if (Array.isArray(values.center) && values.center.length === 2 && isFinite(values.center[0]) && isFinite(values.center[1])) {
            body.centerLng = values.center[0];
            body.centerLat = values.center[1];
          }
          // 边界：'boundary' 字段返回边界 JSON 字符串，类型由 JSON 结构判断，服务端会再次校验
          if (values.boundary) {
            body.boundary = values.boundary;
            body.boundaryType = boundaryType(values.boundary);
          }
          if (isAdmin) body.orgId = values.orgId;
          return body;
        },
      } : false,
      columns: [
        { key: 'name', title: '作业区名称', render: (v, row) => '<a href="' + SZ.ctx + '/pages/area/area?id=' + row.id + '">' + esc(v) + '</a>' },
        { key: 'area_no', title: '编号' },
        { key: 'org_name', title: '单位' },
        { key: 'habitat', title: '生境', render: (v) => esc(v || '—') },
        { key: 'boundary_type', title: '边界类型', render: (v) => SZ.status(v) },
        { key: 'boundary_version', title: '边界版本', render: (v) => 'v' + esc(v) },
        { key: 'status', title: '状态', render: (v) => SZ.status(v) },
        { key: 'task_count', title: '任务数', render: (v, row) => '<a href="' + SZ.ctx + '/pages/task/index?areaId=' + row.id + '" title="查看该作业区下的调查任务">' + esc(v) + '</a>' },
        { key: 'zone_count', title: '分区数' },
        { key: 'manager_name', title: '负责人', render: (v) => esc(v || '—') },
      ],
      filters: [
        { key: 'orgId', label: '单位', type: 'select', options: orgOptions },
        { key: 'status', label: '状态', type: 'select', options: STATUS },
        { key: 'boundaryType', label: '边界类型', type: 'select', options: TYPES },
      ],
      canDelete: (row) => {
        if (!me) return '游客无删除权限，请先登录';
        if (isAdmin) return true;
        return canEdit(row) ? true : NO_RIGHTS;
      },
      rowActions: [
        { title: '详情', onClick: (row) => SZ.go('/pages/area/area?id=' + row.id) },
        { title: '编辑', show: canEdit, onClick: (row, l) => l.openForm(Object.assign({}, row, {
          // 编辑时回填：中心点字段需要 [lng, lat]，边界字段需要 JSON 字符串
          center: [Number(row.center_lng), Number(row.center_lat)],
        })) },
      ],
      onLoaded: () => {
        if (canManage) return;
        page.querySelectorAll('.sz-toolbar-right button').forEach((b) => {
          b.disabled = true;
          b.title = NO_RIGHTS;
        });
      },
    });
    if (!canManage) {
      list.batchDelete = () => SZ.toast(NO_RIGHTS, 'warning');
    }
  }

  // ------------------------------------------------------------------
  // 地图视图：SZ.map 一次只显示一个边界，多个作业区直接用 Leaflet 叠加
  // ------------------------------------------------------------------

  let mapView = null;
  let mapLayers = null;

  function shapeOf(boundary) {
    const L = window.L;
    const b = typeof boundary === 'string' ? JSON.parse(boundary) : boundary;
    const ll = (p) => [p[1], p[0]];
    if (Array.isArray(b)) {
      if (b.length === 2) return L.rectangle([ll(b[0]), ll(b[1])]);
      return b.length >= 3 ? L.polygon(b.map(ll)) : null;
    }
    if (b && b.center && b.radius > 0) return L.circle(ll(b.center), { radius: b.radius });
    return null;
  }

  async function showMap() {
    page.querySelector('.sz-area-list').classList.add('d-none');
    page.querySelector('.sz-area-mapwrap').classList.remove('d-none');
    if (!mapView) {
      mapView = SZ.map('#sz-area-map', { zoom: 8, readonly: true });
      mapLayers = L.layerGroup().addTo(mapView.map);
      mapView.redraw();
    }
    let areas;
    try {
      areas = await SZ.api.get('/api/areas/map');
    } catch (err) {
      SZ.toast(err.message, 'danger');
      return;
    }
    mapLayers.clearLayers();
    const group = L.featureGroup();
    (areas || []).forEach((a) => {
      let shape = null;
      try {
        shape = shapeOf(a.boundary);
      } catch (err) {
        shape = null;
      }
      if (!shape) return;
      const style = a.status === 'ACTIVE' ? { color: '#166534', weight: 2, fillOpacity: 0.18 } : { color: '#9ca3af', weight: 2, fillOpacity: 0.1, dashArray: '4' };
      shape.setStyle(style);
      shape.bindTooltip('<b>' + esc(a.name) + '</b><br>' + esc(a.org_name || '') + ' · 任务 ' + esc(a.task_count) + ' 个<br>点击查看详情', { sticky: true });
      shape.on('click', () => SZ.go('/pages/area/area?id=' + a.id));
      shape.on('mouseover', () => shape.setStyle({ weight: 4 }));
      shape.on('mouseout', () => shape.setStyle({ weight: 2 }));
      mapLayers.addLayer(shape);
      group.addLayer(shape);
    });
    if (group.getLayers().length) {
      mapView.map.fitBounds(group.getBounds().pad(0.2));
    } else {
      SZ.toast(areas && areas.length ? '作业区边界数据无法解析' : '当前账号暂无可见的作业区', 'info');
    }
    mapView.redraw();
  }

  function showList() {
    page.querySelector('.sz-area-mapwrap').classList.add('d-none');
    page.querySelector('.sz-area-list').classList.remove('d-none');
  }

  page.querySelectorAll('[data-view]').forEach((b) => {
    b.addEventListener('click', () => {
      page.querySelectorAll('[data-view]').forEach((x) => x.classList.toggle('active', x === b));
      if (b.getAttribute('data-view') === 'map') showMap();
      else showList();
    });
  });

  init();
})();
