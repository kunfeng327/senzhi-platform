/**
 * 统计分析 · 数据概览（/pages/statistics/overview）。
 * 指标卡片、近 N 天趋势折线图、样本与观察状态饼图、物种观察排行柱状图、地理分布地图，
 * 以及用户贡献 / 专家工作量 / 任务工作量 / 作业区统计四个只读列表（右上角可导出 CSV）。
 * 仅系统管理员与单位管理者可查看；单位管理者看到的是本单位数据。
 */
(function (global) {
  'use strict';
  const SZ = global.SZ;
  const esc = SZ.esc;
  const page = document.querySelector('#sz-page');

  const API = '/api/statistics';
  const ECharts = global.echarts;
  const charts = [];

  const TREND_SERIES = [
    { key: 'observation', name: '观察记录' },
    { key: 'sample', name: '样本' },
    { key: 'post', name: '帖子' },
    { key: 'task', name: '任务' },
  ];
  // 与 sz.css 主题一致的配色（主色 --sz-primary: #166534）
  const PALETTE = ['#166534', '#2563eb', '#d97706', '#7c3aed', '#dc2626', '#0d9488', '#ca8a04', '#475569', '#db2777', '#65a30d'];
  const OBS_NAMES = { DRAFT: '草稿', SUBMITTED: '已提交', NEED_FIX: '需补正', APPROVED: '已通过' };
  const POST_NAMES = { DRAFT: '草稿', PENDING: '待审核', PUBLISHED: '已公开', REJECTED: '已退回', OFFLINE: '已下架' };
  const TASK_NAMES = {
    DRAFT: '草稿', WAIT_ACCEPT: '待接收', WAIT_START: '待开始', IN_PROGRESS: '进行中',
    WAIT_ACCEPTANCE: '待验收', NEED_FIX: '需补正', COMPLETED: '已完成', CANCELLED: '已取消',
  };
  const SPECIES_NAMES = { ANIMAL: '动物', PLANT: '植物', OTHER: '其他' };
  const MEDIA_NAMES = { IMAGE: '图片', AUDIO: '音频' };
  // 卡片可跳转到的页面（与左侧功能树登记的路径一致）
  const CARD_LINKS = {
    species: '/pages/species/index',
    sample: '/pages/species/samples',
    observation: '/pages/identify/observations',
    user: '/pages/auth/users',
    post: '/pages/community/index',
    task: '/pages/task/index',
    audit: '/pages/community/review',
  };
  const TASK_STATUS_OPTIONS = Object.keys(TASK_NAMES).map((k) => [k, TASK_NAMES[k]]);
  // 角色筛选使用角色 ID（见 sql/02_init_data.sql 的 role 表）
  const ROLE_OPTIONS = [[1, '超级管理员'], [2, '系统管理员'], [3, '单位管理者'], [4, '作业人员'], [5, '专家'], [6, '注册用户']];

  function canView() {
    return SZ.isAdmin() || SZ.hasRole('ORG_MANAGER');
  }

  function count(v) {
    return Number(v) || 0;
  }

  // ---------------------------------------------------------------- 通用小工具

  /** {编码: 数量} 转成一行说明文字，如“草稿 2 · 已提交 5” */
  function brief(counts, names) {
    return Object.keys(counts || {}).map((k) => (names[k] || k) + ' ' + count(counts[k])).join(' · ');
  }

  function pieData(counts, names) {
    return Object.keys(counts || {}).map((k) => ({ name: names[k] || k, value: count(counts[k]) }));
  }

  /** 创建一张图表卡片：标题、可选的标题右侧控件、300px 图表区、无数据提示 */
  function chartBox(title, extra) {
    const box = SZ.el('div', 'card mb-3');
    const head = SZ.el('div', 'card-body pb-0');
    const heading = SZ.el('div', 'd-flex justify-content-between align-items-center flex-wrap gap-2');
    heading.appendChild(SZ.el('h5', 'mb-0', esc(title)));
    if (extra) heading.appendChild(extra);
    head.appendChild(heading);
    const holder = SZ.el('div', 'sz-chart');
    holder.style.position = 'relative';
    const empty = SZ.el('div', 'text-center text-muted',
      ECharts ? '暂无数据' : '图表组件未加载，无法绘图');
    empty.style.cssText = 'position:absolute;left:0;right:0;top:45%;z-index:5;pointer-events:none;background:rgba(255,255,255,.85);padding:6px;';
    holder.appendChild(empty);
    head.appendChild(holder);
    box.appendChild(head);
    return { box, holder, empty, chart: ECharts ? ECharts.init(holder) : null };
  }

  function renderChart(target, option, hasData) {
    if (target.chart) {
      if (charts.indexOf(target.chart) < 0) charts.push(target.chart);
      target.chart.clear();
      if (hasData) target.chart.setOption(option);
    }
    target.empty.style.display = hasData ? 'none' : '';
  }

  function fail(err) {
    SZ.toast(err.message || '加载失败', 'danger');
  }

  function showEmpty(target) {
    renderChart(target, null, false);
  }

  // ---------------------------------------------------------------- 页面骨架

  function render() {
    page.innerHTML = '';
    if (!canView()) {
      page.appendChild(SZ.el('div', 'alert alert-warning mb-0', '仅系统管理员与单位管理者可查看统计数据。'));
      return;
    }
    page.appendChild(SZ.el('div', 'sz-card-title', '数据概览'));
    if (!SZ.isAdmin()) {
      page.appendChild(SZ.el('div', 'text-muted small mb-2', '当前账号为单位管理者，以下统计仅包含本单位数据。'));
    }

    // 指标卡片
    const cards = SZ.el('div', 'sz-stat-cards mb-3', '<div class="text-muted">统计加载中…</div>');
    page.appendChild(cards);

    // 趋势折线图：近 7 / 30 / 90 天
    const range = SZ.el('div', 'btn-group btn-group-sm');
    [7, 30, 90].forEach((n) => {
      const b = SZ.el('button', 'btn ' + (n === 30 ? 'btn-success' : 'btn-outline-success'), '近 ' + n + ' 天');
      b.type = 'button';
      b.addEventListener('click', () => {
        range.querySelectorAll('button').forEach((x) => {
          x.className = 'btn ' + (x === b ? 'btn-success' : 'btn-outline-success');
        });
        loadTrend(trend, n);
      });
      range.appendChild(b);
    });
    const trend = chartBox('新增趋势（按创建日期，按日统计）', range);
    page.appendChild(trend.box);

    // 饼图与柱状图
    const mediaPie = chartBox('样本媒体类型分布');
    const obsPie = chartBox('观察记录状态分布');
    const topBar = chartBox('物种观察排行 Top10');
    const grid = SZ.el('div', 'sz-charts');
    [mediaPie.box, obsPie.box, topBar.box].forEach((b) => grid.appendChild(b));
    page.appendChild(grid);

    // 地图：按作业区 / 行政区的中心点打点
    const geoSelect = SZ.el('select', 'form-select form-select-sm');
    geoSelect.style.width = 'auto';
    geoSelect.innerHTML = '<option value="area">按作业区</option><option value="region">按行政区</option>';
    const geo = chartBox('观察记录地理分布', geoSelect);
    geo.holder.classList.remove('sz-chart');
    geo.holder.style.height = '360px';
    const geoNote = SZ.el('div', 'card-body pt-0 small text-muted');
    geo.box.appendChild(geoNote);
    page.appendChild(geo.box);
    const geoState = { data: null, mode: 'area', map: null };
    geoSelect.addEventListener('change', () => {
      geoState.mode = geoSelect.value;
      if (geoState.data) drawGeo(geo, geoState);
    });

    // 四个只读列表
    const defs = [
      { key: 'users', title: '用户贡献', build: buildUsers },
      { key: 'experts', title: '专家工作量', build: buildExperts },
      { key: 'tasks', title: '任务工作量', build: buildTasks },
      { key: 'areas', title: '作业区统计', build: buildAreas },
    ];
    const tabs = SZ.el('div', 'sz-tabs');
    const panes = SZ.el('div');
    const panesById = {};
    defs.forEach((d, i) => {
      const tab = SZ.el('button', i === 0 ? 'active' : '', d.title);
      tab.type = 'button';
      tab.addEventListener('click', () => {
        defs.forEach((x) => {
          panesById[x.key].classList.toggle('d-none', x.key !== d.key);
          tabs.children[defs.indexOf(x)].classList.toggle('active', x.key === d.key);
        });
      });
      tabs.appendChild(tab);
      panesById[d.key] = SZ.el('div', i === 0 ? '' : 'd-none');
      panes.appendChild(panesById[d.key]);
      initList(panesById[d.key], d);
    });
    page.appendChild(tabs);
    page.appendChild(panes);

    loadCards(cards);
    loadTrend(trend, 30);
    SZ.api.get(API + '/overview').then((d) => {
      const media = d.sampleByMedia || {};
      const obs = d.observationByStatus || {};
      renderChart(mediaPie, pieOption(pieData(media, MEDIA_NAMES)), pieData(media, MEDIA_NAMES).some((x) => x.value > 0));
      renderChart(obsPie, pieOption(pieData(obs, OBS_NAMES)), pieData(obs, OBS_NAMES).some((x) => x.value > 0));
    }).catch(fail);
    SZ.api.get(API + '/species-top', { limit: 10 }).then((rows) => {
      renderChart(topBar, barOption(rows || []), (rows || []).length > 0);
    }).catch(() => showEmpty(topBar));
    SZ.api.get(API + '/geo-dist').then((data) => {
      geoState.data = data;
      geoState.map = initMap(geo);
      drawGeo(geo, geoState);
    }).catch(() => showEmpty(geo));

    global.addEventListener('resize', () => charts.forEach((c) => c.resize()));
  }

  // ---------------------------------------------------------------- 指标卡片

  function loadCards(holder) {
    SZ.api.get(API + '/overview').then((d) => {
      holder.innerHTML = '';
      const sub = (obj, names) => brief(obj, names);
      const add = (title, value, note, link) => {
        const card = SZ.el('div', 'sz-stat');
        const name = link
          ? '<a href="' + esc(SZ.ctx + link) + '">' + esc(title) + '</a>' : esc(title);
        card.innerHTML = '<div class="t">' + name + '</div><div class="v">' + count(value)
          + '</div><div class="small text-muted">' + esc(note || '') + '</div>';
        holder.appendChild(card);
      };
      const roleNote = (d.users.byRole || []).map((r) => r.role_name + ' ' + count(r.cnt)).join(' · ');
      add('物种', d.speciesTotal, sub(d.speciesByCategory, SPECIES_NAMES), CARD_LINKS.species);
      add('样本', d.sampleTotal, sub(d.sampleByMedia, MEDIA_NAMES), CARD_LINKS.sample);
      add('观察记录', d.observationTotal, sub(d.observationByStatus, OBS_NAMES), CARD_LINKS.observation);
      add('用户', d.users.total, roleNote, CARD_LINKS.user);
      add('帖子', d.postTotal, sub(d.postByStatus, POST_NAMES), CARD_LINKS.post);
      add('专家问题', d.questionTotal, '提问人提交的全部问题');
      add('调查任务', d.taskTotal, sub(d.taskByStatus, TASK_NAMES), CARD_LINKS.task);
      add('待专家复核', d.pendingReview.total,
        '观察记录 ' + count(d.pendingReview.observation) + ' · 识别任务 ' + count(d.pendingReview.identifyTask));
      add('待审核帖子', d.pendingAudit.total,
        '新投稿 ' + count(d.pendingAudit.newPost) + ' · 修改待重审 ' + count(d.pendingAudit.editedPost), CARD_LINKS.audit);
    }).catch((err) => {
      holder.innerHTML = '';
      holder.appendChild(SZ.el('div', 'alert alert-danger w-100', esc(err.message || '统计加载失败')));
    });
  }

  // ---------------------------------------------------------------- 图表

  function pieOption(data) {
    return {
      color: PALETTE,
      tooltip: { trigger: 'item', formatter: '{b}：{c}（{d}%）' },
      legend: { bottom: 0 },
      series: [{
        type: 'pie',
        radius: ['38%', '66%'],
        center: ['50%', '44%'],
        data,
        label: { formatter: '{b} {c}' },
      }],
    };
  }

  function barOption(rows) {
    // 纵轴自上而下为第 1 名到第 10 名
    const ordered = rows.slice().reverse();
    return {
      color: [PALETTE[0]],
      tooltip: { trigger: 'axis', axisPointer: { type: 'shadow' } },
      grid: { left: 8, right: 36, top: 16, bottom: 24, containLabel: true },
      xAxis: { type: 'value', minInterval: 1 },
      yAxis: { type: 'category', data: ordered.map((r) => r.name) },
      series: [{
        type: 'bar',
        barMaxWidth: 26,
        data: ordered.map((r) => count(r.cnt)),
        label: { show: true, position: 'right' },
      }],
    };
  }

  function loadTrend(target, days) {
    target.empty.style.display = 'none';
    SZ.api.get(API + '/trend', { days }).then((rows) => {
      const hasData = (rows || []).some((r) => TREND_SERIES.some((s) => count(r[s.key]) > 0));
      renderChart(target, {
        color: TREND_SERIES.map((s, i) => PALETTE[i]),
        tooltip: { trigger: 'axis' },
        legend: { top: 0 },
        grid: { left: 8, right: 20, top: 36, bottom: 24, containLabel: true },
        xAxis: { type: 'category', boundaryGap: false, data: (rows || []).map((r) => r.day.substring(5)) },
        yAxis: { type: 'value', minInterval: 1 },
        series: TREND_SERIES.map((s) => ({
          name: s.name,
          type: 'line',
          showSymbol: false,
          smooth: true,
          data: (rows || []).map((r) => count(r[s.key])),
        })),
      }, hasData);
    }).catch(() => showEmpty(target));
  }

  // ---------------------------------------------------------------- 地图

  function initMap(geo) {
    if (!global.L || !SZ.map) {
      geo.empty.textContent = '地图组件未加载';
      geo.empty.style.display = '';
      return null;
    }
    const map = SZ.map(geo.holder, { readonly: true, zoom: 5 });
    map.redraw();
    return map;
  }

  /** 按区域中心打点，圆的面积随观察记录数量变化；悬浮显示名称与数量 */
  function drawGeo(geo, state) {
    const map = state.map;
    if (!map) return;
    const byRegion = state.mode === 'region';
    const rows = (byRegion ? state.data.byRegion : state.data.byArea) || [];
    map.aux.clearLayers();
    const max = rows.reduce((m, r) => Math.max(m, count(r.cnt)), 0);
    if (!rows.length || max <= 0) {
      renderChart(geo, null, false);
      return;
    }
    rows.forEach((r) => {
      const cnt = count(r.cnt);
      const marker = global.L.circleMarker([Number(r.center_lat), Number(r.center_lng)], {
        radius: 6 + 24 * Math.sqrt(cnt / max),
        color: '#ffffff',
        weight: 2,
        fillColor: '#166534',
        fillOpacity: 0.75,
      });
      marker.bindTooltip(esc(byRegion ? '行政区：' : '作业区：') + esc(r.name)
        + '<br>观察记录 <b>' + cnt + '</b> 条');
      marker.addTo(map.aux);
    });
    geo.empty.style.display = 'none';
    const unassigned = count(state.data.unassigned);
    geoNoteText(geo, '共 ' + rows.length + ' 个' + (byRegion ? '行政区' : '作业区') + '有观察记录，圆的大小表示记录数量'
      + (unassigned ? '；另有 ' + unassigned + ' 条记录未关联作业区，未在图中显示' : '')
      + '。坐标为区域中心点，非记录实测位置。');
    map.fitAll();
  }

  function geoNoteText(geo, text) {
    const note = geo.box.querySelector('.card-body:last-child');
    if (note) note.textContent = text;
  }

  // ---------------------------------------------------------------- 列表

  /** 只读列表：不提供新增、删除，右上角为“导出 CSV” */
  function initList(holder, def) {
    const cfg = Object.assign({
      api: API + '/' + def.key,
      title: def.title,
      canDelete: false,
      selectable: false,
      pageSizeCookie: false,
      toolbar: [{ title: '导出 CSV', onClick: (list) => exportCsv(def.key, list) }],
    }, def.build());
    SZ.list(holder, cfg);
  }

  const num = (v) => (v === null || v === undefined ? '<span class="text-muted">—</span>' : esc(v));

  function buildUsers() {
    return {
      keyword: { placeholder: '用户名 / 姓名' },
      filters: [
        { key: 'roleId', label: '角色', type: 'select', options: ROLE_OPTIONS },
        { key: 'status', label: '状态', type: 'select', options: [['ACTIVE', '启用'], ['DISABLED', '禁用']] },
        {
          key: 'sort', label: '排序', type: 'select',
          options: [['', '默认排序'], ['observation_count', '观察数从多到少'], ['sample_count', '样本数从多到少'],
            ['post_count', '发帖数从多到少'], ['question_count', '提问数从多到少'], ['task_count', '任务数从多到少']],
        },
      ],
      columns: [
        { key: 'username', title: '用户', render: (v, row) => esc(row.real_name) + '<div class="small text-muted">' + esc(v) + '</div>' },
        { key: 'org_name', title: '单位', render: (v) => (v ? esc(v) : '<span class="text-muted">未加入单位</span>') },
        { key: 'role_names', title: '角色' },
        { key: 'observation_count', title: '观察数' },
        { key: 'sample_count', title: '样本数' },
        { key: 'post_count', title: '发帖数' },
        { key: 'question_count', title: '提问数' },
        { key: 'task_count', title: '任务数' },
        { key: 'created_at', title: '注册时间', render: (v) => esc(SZ.fmtDate(v)) },
      ],
    };
  }

  function buildExperts() {
    return {
      keyword: { placeholder: '用户名 / 姓名' },
      columns: [
        { key: 'username', title: '专家', render: (v, row) => esc(row.real_name) + '<div class="small text-muted">' + esc(v) + '</div>' },
        { key: 'org_name', title: '单位', render: (v) => (v ? esc(v) : '<span class="text-muted">未加入单位</span>') },
        { key: 'direction', title: '专业方向', render: num },
        { key: 'answered_count', title: '已答复问题数' },
        { key: 'review_count', title: '复核数' },
        { key: 'processing_count', title: '处理中问题' },
        { key: 'avg_hours', title: '平均处理时长', render: (v) => (v === null || v === undefined ? '<span class="text-muted">—</span>' : esc(v) + ' 小时') },
      ],
    };
  }

  function buildTasks() {
    return {
      keyword: { placeholder: '任务号 / 任务目标' },
      filters: [{ key: 'status', label: '状态', type: 'select', options: TASK_STATUS_OPTIONS }],
      columns: [
        { key: 'task_no', title: '任务', render: (v, row) => esc(v) + '<div class="small text-muted">' + esc(row.goal || '') + '</div>' },
        { key: 'org_name', title: '单位' },
        { key: 'area_name', title: '作业区' },
        { key: 'leader_name', title: '负责人', render: num },
        { key: 'executor_name', title: '执行人', render: num },
        { key: 'status', title: '状态', render: (v) => SZ.status(v) },
        { key: 'point_count', title: '点位数' },
        { key: 'visit_count', title: '打卡数' },
        { key: 'result_count', title: '成果数' },
        { key: 'pass_rate', title: '通过率', render: (v) => (v === null || v === undefined ? '<span class="text-muted">尚未验收</span>' : esc(v) + '%') },
      ],
    };
  }

  function buildAreas() {
    return {
      keyword: { placeholder: '作业区名称 / 编号' },
      columns: [
        { key: 'name', title: '作业区', render: (v, row) => esc(v) + '<div class="small text-muted">' + esc(row.area_no) + '</div>' },
        { key: 'org_name', title: '单位' },
        { key: 'region', title: '行政区', render: num },
        { key: 'area_km2', title: '面积估算', render: (v) => (v === null || v === undefined ? '<span class="text-muted">—</span>' : esc(Number(v).toFixed(2)) + ' km²') },
        { key: 'zone_count', title: '分区数' },
        { key: 'task_count', title: '任务数' },
        { key: 'observation_count', title: '观察数' },
        { key: 'sample_count', title: '样本数' },
      ],
    };
  }

  // ---------------------------------------------------------------- 导出

  /** 按当前关键词与筛选条件导出全部记录；失败时显示服务端返回的原因 */
  async function exportCsv(dataset, list) {
    const query = ['dataset=' + encodeURIComponent(dataset)];
    Object.keys(list.params).forEach((k) => {
      const v = list.params[k];
      if (k !== 'pageNum' && k !== 'pageSize' && v !== undefined && v !== null && v !== '') {
        query.push(encodeURIComponent(k) + '=' + encodeURIComponent(v));
      }
    });
    try {
      const res = await fetch(SZ.ctx + API + '/export?' + query.join('&'), { credentials: 'same-origin' });
      const type = res.headers.get('Content-Type') || '';
      // 无权限、数据集非法等错误以 JSON 返回
      if (type.indexOf('json') >= 0) {
        const data = await res.json();
        throw new SZ.ApiError(data.code, data.message || '导出失败');
      }
      if (!res.ok) throw new SZ.ApiError(res.status, '导出失败（HTTP ' + res.status + '）');
      const objectUrl = URL.createObjectURL(await res.blob());
      const link = document.createElement('a');
      link.href = objectUrl;
      link.download = 'statistics-' + dataset + '.csv';
      document.body.appendChild(link);
      link.click();
      link.remove();
      setTimeout(() => URL.revokeObjectURL(objectUrl), 5000);
      SZ.toast('导出成功', 'success');
    } catch (err) {
      SZ.toast(err.message || '导出失败', 'danger');
    }
  }

  render();
})(window);
