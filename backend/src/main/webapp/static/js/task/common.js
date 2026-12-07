/**
 * 调查任务模块共用：状态标签、下拉选项、弹窗、到达核验与验收表单、任务地图。
 * 由 pages/shell.jsp 在 task/*.js 之前加载。
 */
(function (global) {
  'use strict';
  const SZ = global.SZ;
  const esc = SZ.esc;

  // 状态与 field_task.status 一致
  const STATUS = {
    DRAFT: '草稿', WAIT_ACCEPT: '待接收', WAIT_START: '已下发', IN_PROGRESS: '进行中',
    WAIT_ACCEPTANCE: '待验收', NEED_FIX: '已退回', COMPLETED: '已通过', CANCELLED: '已取消',
  };
  const STATUS_COLOR = {
    DRAFT: 'secondary', WAIT_ACCEPT: 'warning', WAIT_START: 'warning', IN_PROGRESS: 'info',
    WAIT_ACCEPTANCE: 'primary', NEED_FIX: 'danger', COMPLETED: 'success', CANCELLED: 'secondary',
  };
  const PRIORITY = { LOW: '低', NORMAL: '中', HIGH: '高', URGENT: '紧急' };
  const PRIORITY_COLOR = { LOW: 'secondary', NORMAL: 'secondary', HIGH: 'warning', URGENT: 'danger' };
  const POINT_TYPE = { VISIT: '走查点', TAKEOFF: '起降点', LINE: '样线' };
  const EXEC_TYPE = { GROUND: '地面走查', DRONE: '无人机巡查' };
  const TASK_TYPE = { SURVEY: '专项调查', MONITOR: '长期监测', SPECIAL: '特殊任务' };
  const RESULT = { NORMAL: '到达', OUT_OF_RANGE: '超出范围', DUPLICATE: '重复打卡' };
  const CONCLUSION = { PASS: '通过', RETURN: '退回' };

  function status(v) {
    return SZ.badge(STATUS[v] || String(v || ''), STATUS_COLOR[v] || 'secondary');
  }

  function priority(v) {
    return v ? SZ.badge(PRIORITY[v] || String(v), PRIORITY_COLOR[v] || 'secondary') : '<span class="text-muted">—</span>';
  }

  function dict(map, v) {
    return map[v] || String(v || '');
  }

  /** 各接口的选项统一成 {value, label}：兼容 id/value、label/name/real_name */
  function norm(list) {
    return (list || []).map((o) => {
      let label = o.label !== undefined ? o.label : (o.name || o.real_name || o.title || o.id);
      if (o.username && o.real_name) label = o.real_name + '（' + o.username + '）';
      return { value: o.value !== undefined ? o.value : o.id, label: String(label) };
    });
  }

  /** 下拉选项：接口失败时给出提示并返回空列表，不影响页面其余部分 */
  async function options(url, label) {
    try {
      return norm(await SZ.api.get(url));
    } catch (err) {
      SZ.toast(label + '加载失败：' + err.message, 'danger');
      return [];
    }
  }

  const areas = () => options('/api/areas/options', '作业区列表');
  const projects = () => options('/api/projects/options', '项目列表');
  const users = () => options('/api/auth/options', '人员列表');

  /** 某作业区的分区；接口失败时提示并返回空列表 */
  async function zones(areaId) {
    if (!areaId) return [];
    try {
      const data = await SZ.api.get('/api/areas/' + areaId);
      const list = Array.isArray(data) ? data : (data && (data.zones || (data.area && data.area.zones))) || [];
      return norm(list);
    } catch (err) {
      SZ.toast('分区加载失败：' + err.message + '，可先不选择分区', 'warning');
      return [];
    }
  }

  function optionsHtml(list, selected, placeholder) {
    return '<option value="">' + esc(placeholder || '请选择') + '</option>'
      + list.map((o) => '<option value="' + esc(o.value) + '"' + (String(o.value) === String(selected) ? ' selected' : '') + '>'
        + esc(o.label) + '</option>').join('');
  }

  function coord(lng, lat) {
    if (lng === null || lng === undefined || lat === null || lat === undefined || lng === '') return '<span class="text-muted">未设置</span>';
    return Number(lng).toFixed(6) + ', ' + Number(lat).toFixed(6);
  }

  function text(v) {
    if (v === undefined || v === null || String(v).trim() === '') return '<span class="text-muted">—</span>';
    return esc(v).replace(/\n/g, '<br>');
  }

  /** 统一处理请求异常 */
  async function run(fn) {
    try {
      return await fn();
    } catch (err) {
      SZ.toast(err.message || '操作失败', 'danger');
      return undefined;
    }
  }

  /**
   * 弹窗：返回 { el, body, footer, show, hide }。
   * 关闭后自动销毁；传入 keep 时不销毁（表单出错需留在弹窗）。
   */
  function modal(title, bodyHtml, size, keep) {
    const wrap = SZ.el('div');
    wrap.innerHTML = '<div class="modal fade" tabindex="-1"><div class="modal-dialog ' + (size || 'modal-lg') + '">'
      + '<div class="modal-content"><div class="modal-header"><h5 class="modal-title"></h5>'
      + '<button type="button" class="btn-close" data-bs-dismiss="modal"></button></div>'
      + '<div class="modal-body"></div>'
      + '<div class="modal-footer"><button type="button" class="btn btn-secondary" data-bs-dismiss="modal">取消</button>'
      + '<button type="button" class="btn btn-success sz-ok">确定</button></div></div></div></div>';
    document.body.appendChild(wrap);
    wrap.querySelector('.modal-title').textContent = title;
    const body = wrap.querySelector('.modal-body');
    body.innerHTML = bodyHtml;
    const footer = wrap.querySelector('.modal-footer');
    const m = new global.bootstrap.Modal(wrap.firstChild, { backdrop: 'static' });
    wrap.firstChild.addEventListener('hidden.bs.modal', () => {
      if (!keep) wrap.remove();
    });
    return {
      el: wrap.firstChild,
      body,
      footer,
      ok: wrap.querySelector('.sz-ok'),
      show() { m.show(); },
      hide() { m.hide(); },
    };
  }

  /** 操作按钮：actions[name] 为 null 表示可执行，否则为不可执行的原因（禁用并在旁边提示） */
  function actionButton(actions, name, label, cls, onClick) {
    const holder = SZ.el('span', 'sz-act d-inline-block me-2 mb-1');
    const b = SZ.el('button', 'btn btn-sm ' + (cls || 'btn-outline-primary'), esc(label));
    b.type = 'button';
    const reason = actions ? actions[name] : null;
    if (reason) {
      b.disabled = true;
      b.title = String(reason);
      holder.appendChild(b);
      const tip = SZ.el('small', 'text-muted ms-1', esc(String(reason)));
      holder.appendChild(tip);
    } else {
      b.addEventListener('click', () => run(() => onClick()));
      holder.appendChild(b);
    }
    return holder;
  }

  /** 任务地图：计划范围（作业区 + 分区）、计划点位与实际打卡点 */
  function taskMap(el, snapshot, points, visits) {
    const snap = snapshot || {};
    let boundary = snap.areaBoundary || null;
    if (snap.zoneBoundary) boundary = snap.zoneBoundary;
    const map = SZ.map(el, { readonly: true, boundary, zoom: 13, fit: true });
    map.clearAux();
    const lines = [];
    (points || []).forEach((p) => {
      if (p.line_coords) {
        try {
          const pts = JSON.parse(p.line_coords);
          if (Array.isArray(pts) && pts.length > 1) lines.push(pts);
        } catch (err) { /* 样线坐标损坏时不绘制 */ }
      }
    });
    map.showLines(lines);
    map.showPoints((points || []).filter((p) => p.longitude !== null && p.longitude !== undefined).map((p) => ({
      longitude: p.longitude, latitude: p.latitude, name: p.name,
      status: Number(p.arrived_count || p.arrivedCount) > 0 ? 'done' : '',
    })), { fit: false });
    map.showPoints((visits || []).map((v) => ({
      longitude: v.longitude, latitude: v.latitude,
      label: (v.user_name || '') + ' · ' + (RESULT[v.result] || v.result) + ' · ' + (Number(v.distance_m) || 0) + ' 米',
      color: Number(v.arrived) === 1 ? '#16a34a' : '#dc2626',
    })), { fit: false });
    map.fitAll();
    return map;
  }

  // ------------------------------------------------------------ 到达核验（打卡）

  /**
   * 打卡表单：选择点位，地图取点或手输坐标，填写定位精度；可调用浏览器定位。
   * 409（精度不足、超出范围、重复打卡）由服务端返回原因，这里原样提示。
   */
  function openCheckin(task, onDone) {
    run(async () => {
      const d = await SZ.api.get('/api/tasks/' + task.id);
      const points = (d.points || []).filter((p) => p.longitude !== null && p.longitude !== undefined);
      if (!points.length) {
        SZ.toast('该任务还没有带坐标的计划点位，无法打卡', 'warning');
        return;
      }
      const dlg = modal('到达核验 · ' + (d.goal || ''), '<div class="alert alert-info py-2 small">定位精度须不超过 50 米；'
        + '与点位距离不超过到达半径才算到达；30 分钟内同一点位重复打卡按重复处理。</div>'
        + '<div class="row g-3"><div class="col-6"><label class="form-label">计划点位</label>'
        + '<select class="form-select sz-point">' + points.map((p) => '<option value="' + p.id + '">' + esc(p.name)
        + '（半径 ' + Number(p.arrive_radius) + ' 米）</option>').join('') + '</select></div>'
        + '<div class="col-3"><label class="form-label">定位精度（米）<span class="required">*</span></label>'
        + '<input class="form-control sz-acc" type="number" min="0" max="10000" step="0.1" placeholder="如 8.5"></div>'
        + '<div class="col-3"><label class="form-label">位置来源</label><select class="form-select sz-source">'
        + '<option value="GPS">GPS/系统定位</option><option value="MAP">地图选点</option><option value="MANUAL">手工输入</option>'
        + '</select></div>'
        + '<div class="col-4"><label class="form-label">经度</label><input class="form-control sz-lng" type="number" step="0.000001" min="-180" max="180"></div>'
        + '<div class="col-4"><label class="form-label">纬度</label><input class="form-control sz-lat" type="number" step="0.000001" min="-90" max="90"></div>'
        + '<div class="col-4"><label class="form-label">&nbsp;</label><button type="button" class="btn btn-outline-success w-100 sz-locate">使用浏览器定位</button></div></div>'
        + '<div class="form-text">在地图上点击取点，或手工输入经纬度；手工输入时位置来源请选“手工输入”。</div>'
        + '<div class="sz-map-holder" style="height:360px"></div>'
        + '<div class="alert alert-danger d-none mt-2"></div>', 'modal-xl', true);
      const q = (s) => dlg.el.querySelector(s);
      let map = null;
      let acc = null;
      dlg.show();
      dlg.el.addEventListener('shown.bs.modal', () => {
        map = SZ.map(q('.sz-map-holder'), {
          center: [Number(points[0].longitude), Number(points[0].latitude)], zoom: 15, draw: 'point',
          boundary: d.snapshot && d.snapshot.areaBoundary ? d.snapshot.areaBoundary : null,
          onChange: (boundary, point) => {
            if (!point) return;
            q('.sz-lng').value = Number(point[0]).toFixed(6);
            q('.sz-lat').value = Number(point[1]).toFixed(6);
            if (q('.sz-source').value === 'GPS') q('.sz-source').value = 'MAP';
          },
        });
        map.showPoints(points.map((p) => ({ longitude: p.longitude, latitude: p.latitude, name: p.name })), { fit: true });
        map.fitAll();
        map.redraw();
      }, { once: true });
      const sync = () => {
        if (!map) return;
        const lng = parseFloat(q('.sz-lng').value);
        const lat = parseFloat(q('.sz-lat').value);
        if (isFinite(lng) && isFinite(lat)) map.setPoint([lng, lat]);
      };
      q('.sz-lng').addEventListener('change', sync);
      q('.sz-lat').addEventListener('change', sync);
      q('.sz-locate').addEventListener('click', () => {
        if (!navigator.geolocation) {
          SZ.toast('当前浏览器不支持定位，请在开阔处用手机定位或手工输入坐标', 'warning');
          return;
        }
        SZ.toast('正在定位，请到开阔处稍候…', 'info');
        navigator.geolocation.getCurrentPosition((pos) => {
          acc = pos.coords.accuracy;
          q('.sz-lng').value = Number(pos.coords.longitude).toFixed(6);
          q('.sz-lat').value = Number(pos.coords.latitude).toFixed(6);
          q('.sz-acc').value = Math.round(acc * 10) / 10;
          q('.sz-source').value = 'GPS';
          sync();
        }, (err) => {
          SZ.toast('定位失败：' + (err.message || '未知错误') + '。可手工输入坐标并把位置来源选为“手工输入”', 'danger');
        }, { enableHighAccuracy: true, timeout: 15000, maximumAge: 0 });
      });
      dlg.ok.textContent = '核验到达';
      dlg.ok.addEventListener('click', () => run(async () => {
        const errBox = q('.alert-danger');
        const fail = (msg) => {
          errBox.textContent = msg;
          errBox.classList.remove('d-none');
        };
        const lng = parseFloat(q('.sz-lng').value);
        const lat = parseFloat(q('.sz-lat').value);
        const accuracy = parseFloat(q('.sz-acc').value);
        if (!isFinite(lng) || !isFinite(lat)) return fail('请在地图上取点或填写经纬度');
        if (!isFinite(accuracy) || accuracy <= 0) return fail('请填写定位精度（米）');
        errBox.classList.add('d-none');
        dlg.ok.disabled = true;
        try {
          const record = await SZ.api.post('/api/tasks/' + task.id + '/checkin', {
            pointId: Number(q('.sz-point').value),
            longitude: lng, latitude: lat, accuracyM: accuracy,
            locatedAt: fmtNow(),
            locationSource: q('.sz-source').value,
            manualReason: q('.sz-source').value === 'MANUAL' ? '桌面端手工输入坐标' : null,
          });
          dlg.hide();
          SZ.toast('到达核验通过：距点位 ' + Number(record.distance_m) + ' 米', 'success');
          if (onDone) onDone(record);
        } catch (err) {
          // 409：精度不足、超出范围（已记录）、30 分钟内重复打卡，原因由服务端给出
          fail(err.message);
        }
        dlg.ok.disabled = false;
      }));
    });
  }

  function fmtNow() {
    const d = new Date();
    const pad = (n) => (n < 10 ? '0' + n : String(n));
    return d.getFullYear() + '-' + pad(d.getMonth() + 1) + '-' + pad(d.getDate()) + ' '
      + pad(d.getHours()) + ':' + pad(d.getMinutes()) + ':' + pad(d.getSeconds());
  }

  // ------------------------------------------------------------ 验收、取消

  /** 验收表单：结论（通过/退回）与意见；退回必须填写意见 */
  function openAccept(task, onDone) {
    run(async () => {
      const visits = await SZ.api.get('/api/tasks/' + task.id + '/checkins');
      const arrived = visits.filter((v) => Number(v.arrived) === 1).length;
      const dlg = modal('成果验收 · ' + (task.goal || ''), '<dl class="row mb-2 small">'
        + '<dt class="col-sm-3">作业区</dt><dd class="col-sm-9">' + esc(task.area_name || '') + (task.zone_name ? ' / ' + esc(task.zone_name) : '') + '</dd>'
        + '<dt class="col-sm-3">负责人 / 执行人</dt><dd class="col-sm-9">' + esc(task.leader_name || '—') + ' / ' + esc(task.executor_name || '—') + '</dd>'
        + '<dt class="col-sm-3">核验进度</dt><dd class="col-sm-9">已到达 ' + Number(task.arrived_points || 0) + ' / ' + Number(task.planned_points || 0)
        + ' 个点位，打卡 ' + visits.length + ' 次（到达 ' + arrived + ' 次）</dd></dl>'
        + '<div class="table-responsive" style="max-height:260px;overflow:auto"><table class="table table-sm align-middle">'
        + '<thead><tr><th>点位</th><th>打卡人</th><th>时间</th><th>距离(米)</th><th>精度(米)</th><th>结果</th></tr></thead><tbody>'
        + (visits.length ? visits.map((v) => '<tr><td>' + esc(v.point_name) + '</td><td>' + esc(v.user_name) + '</td><td>' + esc(SZ.fmtTime(v.located_at || v.created_at))
          + '</td><td>' + Number(v.distance_m) + '</td><td>' + Number(v.accuracy_m) + '</td><td>'
          + SZ.badge(RESULT[v.result] || v.result, Number(v.arrived) === 1 ? 'success' : 'danger') + '</td></tr>').join('')
          : '<tr><td colspan="6" class="text-center text-muted">暂无打卡记录</td></tr>')
        + '</tbody></table></div>'
        + '<div class="row g-3 mt-1"><div class="col-4"><label class="form-label">验收结论</label>'
        + '<select class="form-select sz-conclusion"><option value="ACCEPT">通过</option><option value="REJECT">退回补正</option></select></div>'
        + '<div class="col-8"><label class="form-label">验收意见（退回时必填）</label>'
        + '<textarea class="form-control sz-opinion" rows="3" maxlength="1000"></textarea></div></div>'
        + '<div class="alert alert-danger d-none mt-2"></div>', 'modal-lg', true);
      const q = (s) => dlg.el.querySelector(s);
      dlg.ok.textContent = '提交验收';
      dlg.ok.addEventListener('click', () => run(async () => {
        const conclusion = q('.sz-conclusion').value;
        const opinion = q('.sz-opinion').value.trim();
        const errBox = q('.alert-danger');
        if (conclusion === 'REJECT' && !opinion) {
          errBox.textContent = '退回任务必须填写验收意见，说明需要补正的内容';
          errBox.classList.remove('d-none');
          return;
        }
        try {
          await SZ.api.post('/api/tasks/' + task.id + '/accept', { conclusion, opinion });
          dlg.hide();
          SZ.toast(conclusion === 'ACCEPT' ? '验收通过' : '已退回任务', 'success');
          if (onDone) onDone();
        } catch (err) {
          errBox.textContent = err.message;
          errBox.classList.remove('d-none');
        }
      }));
      dlg.show();
    });
  }

  /** 取消任务：必须填写原因 */
  function openCancel(task, onDone) {
    const dlg = modal('取消任务', '<p class="mb-2">确定取消任务「' + esc(task.goal) + '」吗？取消后不可恢复，已打卡记录保留。</p>'
      + '<label class="form-label">取消原因<span class="required">*</span></label>'
      + '<textarea class="form-control sz-reason" rows="3" maxlength="500"></textarea>'
      + '<div class="alert alert-danger d-none mt-2"></div>', '', true);
    const q = (s) => dlg.el.querySelector(s);
    dlg.ok.textContent = '确认取消';
    dlg.ok.addEventListener('click', () => run(async () => {
      const reason = q('.sz-reason').value.trim();
      const errBox = q('.alert-danger');
      if (!reason) {
        errBox.textContent = '请填写取消原因';
        errBox.classList.remove('d-none');
        return;
      }
      try {
        await SZ.api.post('/api/tasks/' + task.id + '/cancel', { reason });
        dlg.hide();
        SZ.toast('任务已取消', 'success');
        if (onDone) onDone();
      } catch (err) {
        errBox.textContent = err.message;
        errBox.classList.remove('d-none');
      }
    }));
    dlg.show();
  }

  /** 更换执行人：一个任务只能有一名执行人 */
  async function openExecutor(task, onDone) {
    const list = await users();
    const dlg = modal('设置执行人', '<p class="small text-muted">当前数据模型一个任务只有一名执行人。</p>'
      + '<select class="form-select sz-user">' + optionsHtml(list, task.executor_id, '（不指定）') + '</select>'
      + '<div class="alert alert-danger d-none mt-2"></div>', '', true);
    const q = (s) => dlg.el.querySelector(s);
    dlg.ok.addEventListener('click', () => run(async () => {
      const id = q('.sz-user').value;
      try {
        await SZ.api.post('/api/tasks/' + task.id + '/members', { userIds: id ? [Number(id)] : [] });
        dlg.hide();
        SZ.toast('执行人已更新', 'success');
        if (onDone) onDone();
      } catch (err) {
        const box = q('.alert-danger');
        box.textContent = err.message;
        box.classList.remove('d-none');
      }
    }));
    dlg.show();
  }

  // ------------------------------------------------------------ 计划点位

  /**
   * 新增/编辑计划点位：名称、类型、坐标（地图取点或手输）、到达半径、是否必到、备注；
   * 样线可填坐标串。坐标必须落在任务计划范围内，由服务端按计划快照校验。
   */
  function openPoint(task, point, onDone) {
    run(async () => {
      const d = await SZ.api.get('/api/tasks/' + task.id);
      const editing = !!point;
      const p = point || {};
      const lng = p.longitude === null || p.longitude === undefined ? '' : Number(p.longitude).toFixed(6);
      const lat = p.latitude === null || p.latitude === undefined ? '' : Number(p.latitude).toFixed(6);
      const must = p.must_arrive === undefined || p.must_arrive === null ? 1 : p.must_arrive;
      const dlg = modal(editing ? '编辑计划点位' : '添加计划点位', '<div class="row g-3">'
        + '<div class="col-4"><label class="form-label">点位名称<span class="required">*</span></label><input class="form-control sz-name" maxlength="32" value="' + esc(p.name || '') + '"></div>'
        + '<div class="col-4"><label class="form-label">点位类型</label><select class="form-select sz-type">'
        + optionsHtml(Object.keys(POINT_TYPE).map((k) => ({ value: k, label: POINT_TYPE[k] })), p.point_type || 'VISIT') + '</select></div>'
        + '<div class="col-4"><label class="form-label">到达半径（米，30–300）</label><input class="form-control sz-radius" type="number" min="30" max="300" step="1" value="' + (p.arrive_radius || 50) + '"></div>'
        + '<div class="col-3"><label class="form-label">经度</label><input class="form-control sz-lng" type="number" step="0.000001" min="-180" max="180" value="' + lng + '"></div>'
        + '<div class="col-3"><label class="form-label">纬度</label><input class="form-control sz-lat" type="number" step="0.000001" min="-90" max="90" value="' + lat + '"></div>'
        + '<div class="col-3"><label class="form-label">是否必到</label><select class="form-select sz-must"><option value="1">必到</option><option value="0">非必到</option></select></div>'
        + '<div class="col-3"><label class="form-label">最少照片数</label><input class="form-control sz-photos" type="number" min="0" max="20" value="' + (p.min_photos === undefined || p.min_photos === null ? 1 : p.min_photos) + '"></div>'
        + '<div class="col-9"><label class="form-label">备注</label><input class="form-control sz-note" maxlength="255" value="' + esc(p.note || '') + '"></div>'
        + '<div class="col-12"><label class="form-label">样线坐标串（仅样线类型，格式 [[lng,lat],…]）</label>'
        + '<textarea class="form-control sz-line" rows="2">' + esc(p.line_coords || '') + '</textarea></div></div>'
        + '<div class="form-text">在地图上点击取点或手工输入经纬度；坐标须落在任务计划范围内。</div>'
        + '<div class="sz-map-holder" style="height:340px"></div>'
        + '<div class="alert alert-danger d-none mt-2"></div>', 'modal-xl', true);
      const q = (s) => dlg.el.querySelector(s);
      q('.sz-must').value = String(must);
      let map = null;
      dlg.show();
      dlg.el.addEventListener('shown.bs.modal', () => {
        const snap = d.snapshot || {};
        const first = (d.points || []).find((x) => x.longitude !== null && x.longitude !== undefined);
        const center = lng !== '' ? [Number(lng), Number(lat)] : (first ? [Number(first.longitude), Number(first.latitude)] : null);
        map = SZ.map(q('.sz-map-holder'), {
          center, zoom: 15, draw: 'point',
          boundary: snap.areaBoundary || null,
          onChange: (boundary, pt) => {
            if (!pt) return;
            q('.sz-lng').value = Number(pt[0]).toFixed(6);
            q('.sz-lat').value = Number(pt[1]).toFixed(6);
          },
        });
        map.showPoints((d.points || []).filter((x) => x.longitude !== null && x.longitude !== undefined)
          .map((x) => ({ longitude: x.longitude, latitude: x.latitude, name: x.name })), { fit: true });
        map.fitAll();
        map.redraw();
      }, { once: true });
      const sync = () => {
        const a = parseFloat(q('.sz-lng').value);
        const b = parseFloat(q('.sz-lat').value);
        if (map && isFinite(a) && isFinite(b)) map.setPoint([a, b]);
      };
      q('.sz-lng').addEventListener('change', sync);
      q('.sz-lat').addEventListener('change', sync);
      dlg.ok.textContent = editing ? '保存' : '添加';
      dlg.ok.addEventListener('click', () => run(async () => {
        const errBox = q('.alert-danger');
        const fail = (msg) => {
          errBox.textContent = msg;
          errBox.classList.remove('d-none');
        };
        const name = q('.sz-name').value.trim();
        const type = q('.sz-type').value;
        const body = {
          name, pointType: type,
          longitude: q('.sz-lng').value === '' ? null : Number(q('.sz-lng').value),
          latitude: q('.sz-lat').value === '' ? null : Number(q('.sz-lat').value),
          radiusM: q('.sz-radius').value === '' ? null : Number(q('.sz-radius').value),
          mustArrive: Number(q('.sz-must').value),
          minPhotos: q('.sz-photos').value === '' ? null : Number(q('.sz-photos').value),
          minAudios: q('.sz-audios').value === '' ? null : Number(q('.sz-audios').value),
          note: q('.sz-note').value,
          lineCoords: q('.sz-line').value.trim() || null,
        };
        if (!name) return fail('请填写点位名称');
        if (type !== 'LINE' && (body.longitude === null || body.latitude === null)) return fail('请在地图上取点或填写经纬度');
        try {
          if (editing) {
            await SZ.api.post('/api/task-points/' + point.id + '/update', body);
          } else {
            await SZ.api.post('/api/tasks/' + task.id + '/points', body);
          }
          dlg.hide();
          SZ.toast(editing ? '点位已更新' : '点位已添加', 'success');
          if (onDone) onDone();
        } catch (err) {
          fail(err.message);
        }
      }));
    });
  }

  /** 打卡记录表格（详情、验收页共用） */
  function visitTable(visits) {
    if (!visits || !visits.length) return '<p class="text-muted mb-0">暂无打卡记录</p>';
    return '<div class="table-responsive"><table class="table table-sm align-middle sz-table">'
      + '<thead><tr><th>点位</th><th>打卡人</th><th>定位时间</th><th>坐标</th><th>距离(米)</th><th>精度(米)</th><th>位置来源</th><th>核验结果</th></tr></thead><tbody>'
      + visits.map((v) => '<tr><td>' + esc(v.point_name) + '</td><td>' + esc(v.user_name) + '</td><td>' + esc(SZ.fmtTime(v.located_at || v.created_at)) + '</td><td>' + coord(v.longitude, v.latitude) + '</td><td>'
        + Number(v.distance_m) + '</td><td>' + Number(v.accuracy_m) + '</td><td>' + dict(SOURCE, v.location_source) + '</td><td>'
        + SZ.badge(RESULT[v.result] || v.result, Number(v.arrived) === 1 ? 'success' : 'danger') + '</td></tr>').join('')
      + '</tbody></table></div>';
  }

  const SOURCE = { GPS: 'GPS/系统定位', MAP: '地图选点', MANUAL: '手工输入', SIMULATED: '测试模拟' };

  SZ.task = {
    STATUS, PRIORITY, POINT_TYPE, EXEC_TYPE, TASK_TYPE, RESULT, CONCLUSION, SOURCE,
    status, priority, dict, norm, options, areas, projects, users, zones, optionsHtml, coord, text, run,
    modal, actionButton, taskMap, openCheckin, openAccept, openCancel, openExecutor, openPoint, visitTable, fmtNow,
  };
})(window);
