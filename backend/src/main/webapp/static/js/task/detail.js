/**
 * 调查任务详情：基本信息、任务地图、核验进度、成员与工作量、计划点位、打卡记录、验收历史；
 * 按角色与状态显示发布、开始、打卡、提交验收、验收、导出、取消等操作，无权限的按钮禁用并提示原因。
 */
(function () {
  'use strict';
  const SZ = window.SZ;
  const T = SZ.task;
  const esc = SZ.esc;
  const page = document.querySelector('#sz-page');
  const id = SZ.qs('id');

  if (!id) {
    page.innerHTML = '<div class="alert alert-warning">缺少任务编号，请从任务列表进入。</div>';
    return;
  }

  load();

  async function load() {
    try {
      const [d, visits, stats] = await Promise.all([
        SZ.api.get('/api/tasks/' + id),
        SZ.api.get('/api/tasks/' + id + '/checkins'),
        SZ.api.get('/api/tasks/' + id + '/stats'),
      ]);
      render(d, visits, stats);
    } catch (err) {
      page.innerHTML = '<div class="alert alert-danger">任务加载失败：' + esc(err.message)
        + '</div><a class="btn btn-outline-secondary btn-sm" href="' + SZ.ctx + '/pages/task/index">返回任务列表</a>';
    }
  }

  function kv(label, valueHtml) {
    return '<dt class="col-sm-3 col-md-2">' + esc(label) + '</dt><dd class="col-sm-9 col-md-4">' + valueHtml + '</dd>';
  }

  function panel(title, bodyHtml, extra) {
    return '<div class="card mb-3"><div class="card-header d-flex justify-content-between align-items-center"><h6 class="mb-0">'
      + esc(title) + '</h6>' + (extra || '') + '</div><div class="card-body">' + bodyHtml + '</div></div>';
  }

  /**
   * 打卡列：已到达次数 / 应到次数。
   * 应到次数取"必到点至少 1 次"与"实际打卡次数"的较大值，
   * 避免没打过卡的必到点显示成 0/0 看不出还没完成任务。
   */
  function checkinCell(p) {
    const arrived = Number(p.arrived_count) || 0;
    const visits = Number(p.visit_count) || 0;
    const need = Math.max(Number(p.must_arrive) === 1 ? 1 : 0, visits);
    const danger = Number(p.must_arrive) === 1 && arrived === 0;
    return '<span' + (danger ? ' class="text-danger fw-bold"' : '') + ' title="已到达次数 / 应到次数">'
      + arrived + '/' + need + '</span>';
  }

  function render(d, visits, stats) {
    const actions = d.actions || {};
    const snap = d.snapshot || {};
    const extra = snap.extra || {};
    const planned = Number(d.planned_points) || 0;
    const arrived = Number(d.arrived_points) || 0;
    const percent = Number(d.progress_percent) || 0;

    page.innerHTML = '<div class="d-flex justify-content-between align-items-start flex-wrap mb-2">'
      + '<div><h4 class="mb-1">' + esc(d.goal) + '</h4><div class="text-muted small">' + esc(d.task_no) + ' · '
      + T.status(d.status) + ' ' + T.priority(d.priority) + '</div></div>'
      + '<div class="text-end"><a class="btn btn-sm btn-outline-secondary" href="' + SZ.ctx + '/pages/task/index">返回列表</a></div></div>'
      + '<div class="card mb-3"><div class="card-body"><div class="mb-2" id="tk-actions"></div>'
      + '<div class="small text-muted">操作按钮因角色或任务状态不可用时显示为灰色，旁边为原因。'
      + '导出为 UTF-8 CSV（带 BOM），Excel 可直接打开；当前工程未集成 POI，不提供 xlsx。</div></div></div>'

      + panel('基本信息', '<dl class="row mb-0">'
        + kv('作业区', esc(d.area_name || '—'))
        + kv('作业分区', d.zone_name ? esc(d.zone_name) : '<span class="text-muted">整个作业区</span>')
        + kv('所属项目', esc(d.project_name || '—'))
        + kv('任务类型', extra.type ? esc(T.dict(T.TASK_TYPE, extra.type)) : '<span class="text-muted">—</span>')
        + kv('执行方式', esc(T.dict(T.EXEC_TYPE, d.exec_type)))
        + kv('起止时间', esc(SZ.fmtDate(d.start_time) + ' ~ ' + SZ.fmtDate(d.end_time)))
        + kv('预计天数', extra.estimatedDays ? esc(extra.estimatedDays) + ' 天' : '<span class="text-muted">—</span>')
        + kv('计划版本', d.plan_version ? 'v' + esc(d.plan_version) : '<span class="text-muted">未生成</span>')
        + '<dt class="col-sm-3 col-md-2">作业要求</dt><dd class="col-sm-9 col-md-10">' + T.text(d.material_requirement) + '</dd>'
        + '<dt class="col-sm-3 col-md-2">任务说明</dt><dd class="col-sm-9 col-md-10">' + T.text(extra.description) + '</dd>'
        + (d.reject_reason ? '<dt class="col-sm-3 col-md-2 text-danger">退回原因</dt><dd class="col-sm-9 col-md-10 text-danger">' + T.text(d.reject_reason) + '</dd>' : '')
        + (d.cancel_reason ? '<dt class="col-sm-3 col-md-2">取消原因</dt><dd class="col-sm-9 col-md-10">' + T.text(d.cancel_reason) + '</dd>' : '')
        + '</dl>')

      + panel('任务地图', '<div id="tk-map" style="height:420px"></div>'
        + '<div class="small text-muted mt-1">绿色范围为计划版本锁定的边界（指定分区时为分区边界）；蓝色为计划点位，绿色点位已有到达记录；红/绿圆点为实际打卡位置。</div>')

      + panel('核验进度与成员', '<div class="row">'
        + '<div class="col-md-5"><div class="d-flex align-items-center mb-1"><strong class="me-2">到达核验</strong>'
        + '<span>' + arrived + ' / ' + planned + ' 个点位</span><span class="ms-auto badge text-bg-success">' + percent + '%</span></div>'
        + '<div class="progress" style="height:10px"><div class="progress-bar bg-success" style="width:' + percent + '%"></div></div>'
        + '<div class="small text-muted mt-2">累计打卡 ' + (visits.length) + ' 次。进度按“已到达点位 / 有坐标的计划点位”计算，四舍五入。</div></div>'
        + '<div class="col-md-7"><table class="table table-sm mb-0"><thead><tr><th>成员</th><th>角色</th><th>打卡数</th><th>到达成功</th><th>首次</th><th>末次</th></tr></thead><tbody>'
        + (stats.members || []).map((m) => '<tr><td>' + esc(m.real_name || '—') + '</td><td>' + esc(m.role) + '</td><td>' + Number(m.visit_count)
          + '</td><td>' + Number(m.arrived_count) + '</td><td>' + esc(SZ.fmtTime(m.first_time)) + '</td><td>' + esc(SZ.fmtTime(m.last_time)) + '</td></tr>').join('')
        + '</tbody></table></div></div>')

      + panel('计划点位', '<div class="table-responsive"><table class="table table-sm align-middle"><thead><tr><th>序号</th><th>名称</th><th>类型</th>'
        + '<th>坐标 / 样线</th><th>到达半径</th><th>必到</th><th>最低采集</th><th>打卡</th><th>备注</th><th>操作</th></tr></thead><tbody id="tk-points">'
        + (d.points || []).map((p) => '<tr><td>' + Number(p.seq) + '</td><td>' + esc(p.name) + '</td><td>' + esc(T.dict(T.POINT_TYPE, p.point_type)) + '</td><td>'
          + (p.line_coords ? '<span class="small">样线 ' + esc(p.line_coords) + '</span>' : T.coord(p.longitude, p.latitude)) + '</td><td>' + Number(p.arrive_radius) + ' 米</td><td>'
          + (Number(p.must_arrive) === 1 ? '是' : '否') + '</td><td>照片 ' + Number(p.min_photos) + ' / 音频 ' + Number(p.min_audios) + '</td><td>'
          + checkinCell(p) + '</td><td>' + T.text(p.note) + '</td><td class="text-nowrap" data-id="' + p.id + '"></td></tr>').join('')
        + '</tbody></table></div>', '<span id="tk-add-point"></span>')

      + panel('打卡记录', T.visitTable(visits) + '<div class="small text-muted">核验结果：距点位不超过到达半径且定位精度不超过 50 米为“到达”，否则记为“超出范围”。</div>')
      + panel('验收历史', (d.acceptances || []).length
        ? '<table class="table table-sm"><thead><tr><th>验收人</th><th>结论</th><th>意见</th><th>时间</th></tr></thead><tbody>'
          + d.acceptances.map((a) => '<tr><td>' + esc(a.reviewer_name || '—') + '</td><td>'
            + SZ.badge(T.dict(T.CONCLUSION, a.conclusion), a.conclusion === 'PASS' ? 'success' : 'warning') + '</td><td>' + T.text(a.opinion) + '</td><td>'
            + esc(SZ.fmtTime(a.created_at)) + '</td></tr>').join('') + '</tbody></table>'
        : '<p class="text-muted mb-0">暂无验收记录</p>')
      + panel('计划版本', (d.plan_versions || []).length
        ? '<table class="table table-sm"><thead><tr><th>版本</th><th>生成人</th><th>时间</th></tr></thead><tbody>'
          + d.plan_versions.map((v) => '<tr><td>v' + Number(v.version) + '</td><td>' + esc(v.publisher_name || '—') + '</td><td>'
            + esc(SZ.fmtTime(v.published_at)) + '</td></tr>').join('')
          + '</tbody></table><div class="small text-muted">当前生效 v' + Number(d.plan_version) + '：' + esc(snap.areaName || '') + (snap.zoneName ? ' / ' + esc(snap.zoneName) : '')
          + '，锁定时作业区边界版本 v' + esc(snap.areaBoundaryVersion === undefined ? '—' : snap.areaBoundaryVersion) + '</div>'
        : '<p class="text-muted mb-0">尚未生成计划快照</p>');

    bind(d, visits, stats);
  }

  function bind(d, visits, stats) {
    const actions = d.actions || {};
    const bar = document.getElementById('tk-actions');
    const post = (path, body, message, after) => T.run(async () => {
      await SZ.api.post('/api/tasks/' + id + path, body);
      SZ.toast(message, 'success');
      if (after) after();
      else load();
    });

    bar.appendChild(T.actionButton(actions, 'edit', '编辑', 'btn-outline-primary', () => SZ.go('/pages/task/index?edit=' + id)));
    bar.appendChild(T.actionButton(actions, 'setExecutor', '设置执行人', 'btn-outline-secondary', () => T.openExecutor(d, load)));
    bar.appendChild(T.actionButton(actions, 'publish', '下发任务', 'btn-outline-success', () => {
      if (SZ.confirm('确定下发该任务吗？下发后将通知负责人与执行人。')) post('/publish', {}, '任务已下发');
    }));
    bar.appendChild(T.actionButton(actions, 'start', '开始任务', 'btn-outline-success', () => post('/start', {}, '任务已开始')));
    bar.appendChild(T.actionButton(actions, 'checkin', '到达核验打卡', 'btn-success', () => T.openCheckin(d, load)));
    bar.appendChild(T.actionButton(actions, 'submit', '提交验收', 'btn-success', () => {
      if (SZ.confirm('确定提交验收吗？提交后由管理者验收。')) post('/submit', {}, '已提交验收');
    }));
    bar.appendChild(T.actionButton(actions, 'accept', '验收通过 / 退回', 'btn-outline-primary', () => T.openAccept(d, load)));
    bar.appendChild(T.actionButton(actions, 'export', '导出 CSV', 'btn-outline-secondary', () => {
      SZ.download('/api/tasks/' + id + '/export', { format: 'csv' });
    }));
    bar.appendChild(T.actionButton(actions, 'cancel', '取消任务', 'btn-outline-danger', () => T.openCancel(d, load)));
    bar.appendChild(T.actionButton(actions, 'delete', '删除任务', 'btn-outline-danger', () => {
      if (SZ.confirm('确定删除任务「' + d.goal + '」吗？打卡与验收记录将保留但不再显示。')) {
        post('/delete', {}, '删除成功', () => SZ.go('/pages/task/index'));
      }
    }));

    // 地图
    T.taskMap(document.getElementById('tk-map'), d.snapshot, d.points, visits);

    // 计划点位：添加、编辑、删除
    const addPoint = document.getElementById('tk-add-point');
    addPoint.appendChild(T.actionButton(actions, 'managePoints', '添加点位', 'btn-sm btn-success', () => T.openPoint(d, null, load)));
    document.querySelectorAll('#tk-points td[data-id]').forEach((td) => {
      const point = (d.points || []).find((p) => String(p.id) === td.getAttribute('data-id'));
      const edit = SZ.el('button', 'btn btn-sm btn-outline-primary me-1', '编辑');
      edit.type = 'button';
      const del = SZ.el('button', 'btn btn-sm btn-outline-danger', '删除');
      del.type = 'button';
      if (actions.managePoints) {
        edit.disabled = true;
        edit.title = String(actions.managePoints);
      } else {
        edit.addEventListener('click', () => T.openPoint(d, point, load));
      }
      // 已有打卡记录的点位不能删除
      const hasVisits = Number(point.visit_count) > 0;
      if (actions.managePoints) {
        del.disabled = true;
        del.title = String(actions.managePoints);
      } else if (hasVisits) {
        del.disabled = true;
        del.title = '该点位已有打卡记录，不能删除';
      } else {
        del.addEventListener('click', () => T.run(async () => {
          if (!SZ.confirm('确定删除点位「' + point.name + '」吗？')) return;
          await SZ.api.post('/api/task-points/' + point.id + '/delete');
          SZ.toast('点位已删除', 'success');
          load();
        }));
      }
      td.appendChild(edit);
      td.appendChild(del);
    });
  }
})();
