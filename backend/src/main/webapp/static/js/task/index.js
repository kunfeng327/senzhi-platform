/**
 * 调查任务列表：新增/编辑、发布、取消、删除；支持 ?areaId= / ?projectId= 预置筛选，?edit=ID 直接打开编辑。
 */
(function () {
  'use strict';
  const SZ = window.SZ;
  const T = SZ.task;
  const esc = SZ.esc;
  const canManage = SZ.isAdmin() || SZ.hasRole('ORG_MANAGER');

  // 作业区选项先进页面时加载一次，供筛选与表单共用
  T.areas().then((areaList) => {
    /** 按作业区加载分区到表单的分区下拉；加载失败时保留“不选分区” */
    const fillZones = (areaId, selected) => {
      const zone = document.getElementById('f_zoneId');
      if (!zone) return;
      if (!areaId) {
        zone.innerHTML = T.optionsHtml([], '', '不指定分区（整个作业区）');
        return;
      }
      zone.innerHTML = '<option value="">分区加载中…</option>';
      T.zones(areaId).then((list) => {
        zone.innerHTML = T.optionsHtml(list, selected || '', '不指定分区（整个作业区）');
      });
    };

    /** 异步下拉：选项来自接口，接口失败时下拉为空并提示 */
    function asyncSelect(key, label, loader, placeholder, extra) {
      return Object.assign({
        key, label, type: 'custom',
        render(holder, value) {
          const sel = SZ.el('select', 'form-select');
          sel.id = 'f_' + key;
          sel.innerHTML = '<option value="">加载中…</option>';
          holder.appendChild(sel);
          loader().then((list) => {
            sel.innerHTML = T.optionsHtml(list, value, placeholder);
          });
          return { get: () => sel.value };
        },
      }, extra || {});
    }

    const list = SZ.list('#sz-page', {
      api: '/api/tasks',
      title: '调查任务',
      typeLabel: '任务',
      nameKey: 'goal',
      fixedParams: { areaId: SZ.qs('areaId') || undefined, projectId: SZ.qs('projectId') || undefined },
      columns: [
        {
          key: 'goal', title: '任务',
          render: (v, row) => '<a href="' + SZ.ctx + '/pages/task/detail?id=' + row.id + '">' + esc(v) + '</a>'
            + '<div class="small text-muted">' + esc(row.task_no) + ' · ' + esc(row.project_name || '') + '</div>',
        },
        { key: 'status', title: '状态', render: (v) => T.status(v) },
        { key: 'priority', title: '优先级', render: (v) => T.priority(v) },
        { key: 'exec_type', title: '执行方式', render: (v) => T.dict(T.EXEC_TYPE, v) },
        {
          key: 'area_name', title: '作业区 / 分区',
          render: (v, row) => esc(v || '') + (row.zone_name ? '<div class="small text-muted">' + esc(row.zone_name) + '</div>' : ''),
        },
        {
          key: 'leader_name', title: '负责人 / 执行人',
          render: (v, row) => esc(v || '—') + ' / ' + (row.executor_name ? esc(row.executor_name) : '<span class="text-muted">未指定</span>'),
        },
        { key: 'start_time', title: '起止时间', render: (v, row) => SZ.fmtDate(v) + ' ~ ' + SZ.fmtDate(row.end_time) },
        {
          key: 'arrived_points', title: '核验进度',
          render: (v, row) => {
            const planned = Number(row.planned_points) || 0;
            const arrived = Number(v) || 0;
            const percent = planned ? Math.round(arrived * 100 / planned) : 0;
            return '<div class="d-flex align-items-center" style="min-width:150px"><div class="progress flex-grow-1" style="height:8px">'
              + '<div class="progress-bar bg-success" style="width:' + percent + '%"></div></div>'
              + '<span class="small ms-2 text-nowrap">' + arrived + '/' + planned + '</span></div>';
          },
        },
      ],
      filters: [
        { key: 'status', label: '状态', type: 'select', options: Object.keys(T.STATUS).map((k) => [k, T.STATUS[k]]) },
        { key: 'priority', label: '优先级', type: 'select', options: Object.keys(T.PRIORITY).map((k) => [k, T.PRIORITY[k]]) },
        { key: 'execType', label: '执行方式', type: 'select', options: Object.keys(T.EXEC_TYPE).map((k) => [k, T.EXEC_TYPE[k]]) },
        { key: 'areaId', label: '作业区', type: 'select', options: areaList },
      ],
      canDelete: (row) => ['DRAFT', 'CANCELLED', 'COMPLETED'].indexOf(row.status) >= 0
        ? true : '仅草稿、已取消或已通过的任务可删除',
      rowActions: [
        { title: '查看', onClick: (row) => SZ.go('/pages/task/detail?id=' + row.id) },
        {
          title: '编辑', show: (row) => canManage && (row.status === 'DRAFT' || row.status === 'NEED_FIX'),
          onClick: (row) => T.run(async () => {
            const d = await SZ.api.get('/api/tasks/' + row.id);
            const extra = (d.snapshot && d.snapshot.extra) || {};
            list.openForm(row, {
              workAreaId: row.area_id, zoneId: row.zone_id || '', projectId: row.project_id,
              leaderId: row.leader_id, executorId: row.executor_id || '',
              startDate: SZ.fmtDate(row.start_time), endDate: SZ.fmtDate(row.end_time),
              requirements: row.material_requirement,
              type: extra.type || 'SURVEY', description: extra.description || '', estimatedDays: extra.estimatedDays || '',
            });
          }),
        },
        {
          title: '发布', cls: 'btn-outline-success', show: (row) => canManage && row.status === 'DRAFT',
          onClick: async (row) => {
            if (!SZ.confirm('确定下发任务「' + row.goal + '」吗？下发后将通知负责人与执行人。')) return;
            try {
              await SZ.api.post('/api/tasks/' + row.id + '/publish');
              SZ.toast('任务已下发', 'success');
              list.reload();
            } catch (err) {
              SZ.toast(err.message, 'danger');
            }
          },
        },
        {
          title: '取消', cls: 'btn-outline-danger',
          show: (row) => canManage && ['DRAFT', 'WAIT_ACCEPT', 'WAIT_START', 'IN_PROGRESS', 'WAIT_ACCEPTANCE', 'NEED_FIX'].indexOf(row.status) >= 0,
          onClick: (row) => T.openCancel(row, () => list.reload()),
        },
        {
          title: '验收', cls: 'btn-outline-primary', show: (row) => canManage && row.status === 'WAIT_ACCEPTANCE',
          onClick: (row) => T.openAccept(row, () => list.reload()),
        },
      ],
      // 仅系统管理员与单位管理者可新增任务
      form: canManage ? {
        addTitle: '新增调查任务',
        editTitle: '编辑调查任务',
        size: 'lg',
        defaults: { type: 'SURVEY', execType: 'GROUND', priority: 'NORMAL' },
        fields: [
          { key: 'title', label: '任务名称', required: true, maxlength: 255, cols: 8 },
          { key: 'priority', label: '优先级', type: 'select', cols: 4, options: Object.keys(T.PRIORITY).map((k) => [k, T.PRIORITY[k]]) },
          { key: 'type', label: '任务类型', type: 'select', cols: 4, options: Object.keys(T.TASK_TYPE).map((k) => [k, T.TASK_TYPE[k]]) },
          { key: 'execType', label: '执行方式', type: 'select', cols: 4, options: Object.keys(T.EXEC_TYPE).map((k) => [k, T.EXEC_TYPE[k]]) },
          { key: 'estimatedDays', label: '预计天数', type: 'number', min: 1, max: 365, cols: 4, help: '1–365 的整数，可留空' },
          {
            key: 'workAreaId', label: '作业区', required: true, cols: 6, type: 'custom',
            help: '任务归属单位取自作业区所属单位；点位与打卡以作业区边界为准',
            render(holder, value) {
              const sel = SZ.el('select', 'form-select');
              sel.id = 'f_workAreaId';
              sel.innerHTML = T.optionsHtml(areaList, value, '请选择');
              holder.appendChild(sel);
              // 分区下拉在下一个字段渲染，延后到本轮渲染结束再按作业区加载
              setTimeout(() => fillZones(sel.value), 0);
              sel.addEventListener('change', () => fillZones(sel.value));
              return { get: () => sel.value };
            },
          },
          {
            key: 'zoneId', label: '作业分区', cols: 6, type: 'custom',
            help: '可选；指定后点位必须落在该分区内',
            render(holder, value) {
              const sel = SZ.el('select', 'form-select');
              sel.id = 'f_zoneId';
              holder.appendChild(sel);
              // 编辑时带上任务原有分区
              const areaSel = document.getElementById('f_workAreaId');
              if (areaSel && areaSel.value) fillZones(areaSel.value, value);
              else sel.innerHTML = T.optionsHtml([], '', '不指定分区（整个作业区）');
              return { get: () => sel.value };
            },
          },
          asyncSelect('projectId', '所属项目', T.projects, '请选择', { required: true, cols: 6 }),
          asyncSelect('leaderId', '负责人', T.users, '请选择', { required: true, cols: 6, help: '须属于作业区所属单位' }),
          asyncSelect('executorId', '执行人', T.users, '（暂不指定）', { cols: 6, help: '一个任务一名执行人，下发前必须指定' }),
          { key: 'startDate', label: '开始日期', type: 'date', cols: 3 },
          { key: 'endDate', label: '结束日期', type: 'date', cols: 3 },
          { key: 'requirements', label: '作业要求', type: 'textarea', maxlength: 500, cols: 12, rows: 2 },
          { key: 'description', label: '任务说明', type: 'textarea', maxlength: 2000, cols: 12, rows: 3 },
        ],
      } : undefined,
    });

    // 从详情页“编辑”进入：?edit=任务编号
    const editId = SZ.qs('edit');
    if (editId && canManage) {
      T.run(async () => {
        const row = await SZ.api.get('/api/tasks/' + editId);
        const extra = (row.snapshot && row.snapshot.extra) || {};
        list.openForm(row, {
          workAreaId: row.area_id, zoneId: row.zone_id || '', projectId: row.project_id,
          leaderId: row.leader_id, executorId: row.executor_id || '',
          startDate: SZ.fmtDate(row.start_time), endDate: SZ.fmtDate(row.end_time),
          requirements: row.material_requirement,
          type: extra.type || 'SURVEY', description: extra.description || '', estimatedDays: extra.estimatedDays || '',
        });
      });
    }
  });
})();
