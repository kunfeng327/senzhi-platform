/**
 * 我的任务：我负责或执行的任务；可开始任务、到达核验打卡（地图取点或手输坐标 + 定位精度）、提交验收。
 */
(function () {
  'use strict';
  const SZ = window.SZ;
  const T = SZ.task;
  const esc = SZ.esc;

  const list = SZ.list('#sz-page', {
    api: '/api/tasks',
    title: '我的任务',
    typeLabel: '任务',
    nameKey: 'goal',
    // scope=my：服务端只返回我作为负责人或执行人参与的任务
    fixedParams: { scope: 'my' },
    selectable: false,
    canDelete: false,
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
      { key: 'role', title: '我的角色', render: (v, row) => roleOf(row) },
      { key: 'start_time', title: '起止时间', render: (v, row) => SZ.fmtDate(v) + ' ~ ' + SZ.fmtDate(row.end_time) },
      {
        key: 'arrived_points', title: '核验进度',
        render: (v, row) => Number(v) + ' / ' + Number(row.planned_points) + ' 个点位，打卡 ' + Number(row.visit_count) + ' 次',
      },
    ],
    filters: [
      { key: 'status', label: '状态', type: 'select', options: Object.keys(T.STATUS).map((k) => [k, T.STATUS[k]]) },
    ],
    rowActions: [
      { title: '查看', onClick: (row) => SZ.go('/pages/task/detail?id=' + row.id) },
      {
        title: '开始任务',
        show: (row) => row.status === 'WAIT_START' || row.status === 'WAIT_ACCEPT',
        onClick: async (row) => {
          try {
            await SZ.api.post('/api/tasks/' + row.id + '/start');
            SZ.toast('任务已开始，可以打卡核验', 'success');
            list.reload();
          } catch (err) {
            SZ.toast(err.message, 'danger');
          }
        },
      },
      {
        title: '到达核验打卡', cls: 'btn-success',
        show: (row) => row.status === 'IN_PROGRESS',
        onClick: (row) => T.openCheckin(row, () => list.reload()),
      },
      {
        title: '提交验收',
        show: (row) => row.status === 'IN_PROGRESS' || row.status === 'NEED_FIX',
        onClick: async (row) => {
          if (!SZ.confirm('确定提交验收吗？须至少有一个点位通过到达核验。')) return;
          try {
            await SZ.api.post('/api/tasks/' + row.id + '/submit');
            SZ.toast('已提交验收', 'success');
            list.reload();
          } catch (err) {
            SZ.toast(err.message, 'danger');
          }
        },
      },
    ],
  });

  /** 当前用户在任务中的身份 */
  function roleOf(row) {
    const me = SZ.me();
    const uid = me && me.id;
    if (row.leader_id === uid) return '负责人';
    if (row.executor_id === uid) return '执行人';
    return '创建人';
  }
})();
