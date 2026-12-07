/**
 * 成果验收：待验收任务列表（系统管理员 / 本单位管理者）→ 验收弹窗（核验记录、结论、意见）。
 */
(function () {
  'use strict';
  const SZ = window.SZ;
  const T = SZ.task;
  const esc = SZ.esc;
  const canAccept = SZ.isAdmin() || SZ.hasRole('ORG_MANAGER');

  if (!canAccept) {
    document.querySelector('#sz-page').innerHTML = '<div class="alert alert-warning">仅系统管理员或单位管理者可以进行成果验收。</div>';
    return;
  }

  const list = SZ.list('#sz-page', {
    api: '/api/tasks/acceptance/pending',
    title: '待验收任务',
    typeLabel: '任务',
    nameKey: 'goal',
    selectable: false,
    canDelete: false,
    keyword: { placeholder: '任务名称 / 编号' },
    columns: [
      {
        key: 'goal', title: '任务',
        render: (v, row) => '<a href="' + SZ.ctx + '/pages/task/detail?id=' + row.id + '">' + esc(v) + '</a>'
          + '<div class="small text-muted">' + esc(row.task_no) + '</div>',
      },
      { key: 'status', title: '状态', render: (v) => T.status(v) },
      {
        key: 'area_name', title: '作业区 / 分区',
        render: (v, row) => esc(v || '') + (row.zone_name ? ' / ' + esc(row.zone_name) : ''),
      },
      {
        key: 'leader_name', title: '负责人 / 执行人',
        render: (v, row) => esc(v || '—') + ' / ' + esc(row.executor_name || '—'),
      },
      {
        key: 'arrived_points', title: '核验进度',
        render: (v, row) => Number(v) + ' / ' + Number(row.planned_points) + ' 个点位，打卡 ' + Number(row.visit_count) + ' 次',
      },
      { key: 'updated_at', title: '最近更新', render: (v) => SZ.fmtTime(v) },
    ],
    rowActions: [
      { title: '查看', onClick: (row) => SZ.go('/pages/task/detail?id=' + row.id) },
      {
        title: '验收通过 / 退回', cls: 'btn-outline-success',
        onClick: (row) => T.run(async () => {
          const full = await SZ.api.get('/api/tasks/' + row.id);
          T.openAccept(full, () => list.reload());
        }),
      },
    ],
  });

})();
