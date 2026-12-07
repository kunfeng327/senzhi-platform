/**
 * 操作日志：管理员查询系统全部操作记录（由 @OpLog 切面写入）。
 * 日志只读，删除表示归档；归档后不再出现在列表中，但记录仍保留在数据库。
 */
(function () {
  'use strict';
  const esc = SZ.esc;
  const root = document.querySelector('#sz-page');
  if (!SZ.isAdmin()) {
    root.innerHTML = '<div class="alert alert-warning">操作日志仅系统管理员可用。</div>';
    return;
  }

  const TYPES = [['USER', '账号'], ['SPECIES', '物种'], ['SAMPLE', '样本'], ['FAVORITE', '收藏'], ['TASK', '任务'],
    ['POST', '帖子'], ['EXPERT', '专家'], ['FILE', '文件'], ['AREA', '作业区'], ['OBSERVATION', '观察记录'], ['IDENTIFY', '识别']];

  SZ.list(root, {
    api: '/api/admin/logs',
    title: '操作日志',
    typeLabel: '日志',
    keyword: false,
    deleteNote: '日志删除为归档操作，归档后不再显示。',
    filters: [
      { key: 'action', label: '操作名称', type: 'text', placeholder: '操作名称' },
      { key: 'bizType', label: '业务类型', type: 'select', options: TYPES },
      { key: 'result', label: '结果', type: 'select', options: [['SUCCESS', '成功'], ['FAIL', '失败']] },
      { key: 'from', label: '开始日期', type: 'date' },
      { key: 'to', label: '结束日期', type: 'date' },
    ],
    columns: [
      { key: 'created_at', title: '时间', width: '160px', render: (v) => SZ.fmtTime(v) },
      { key: 'operator_name', title: '操作人' },
      { key: 'action', title: '操作' },
      { key: 'biz_type', title: '业务类型' },
      { key: 'target_id', title: '对象编号' },
      { key: 'affected_count', title: '成功数' },
      { key: 'fail_count', title: '失败数' },
      { key: 'result', title: '结果', render: (v) => SZ.badge(v === 'SUCCESS' ? '成功' : '失败', v === 'SUCCESS' ? 'success' : 'danger') },
      { key: 'ip', title: 'IP 地址' },
      { key: 'detail', title: '详情', render: (v) => '<span title="' + esc(v) + '">' + esc(String(v || '').substring(0, 40)) + '</span>' },
    ],
    rowActions: [{ title: '详情', onClick: (row) => detail(row) }],
  });

  function detail(row) {
    const rows = [['时间', SZ.fmtTime(row.created_at)], ['操作人', row.operator_name], ['执行身份', row.exec_identity],
      ['操作', row.action], ['业务类型', row.biz_type], ['对象编号', row.target_id], ['结果', row.result],
      ['成功数', row.affected_count], ['失败数', row.fail_count], ['IP 地址', row.ip]];
    SZ.modal({
      title: '操作日志详情', hideSubmit: true, size: 'lg',
      body: '<dl class="row mb-3">' + rows.map(([k, v]) =>
        '<dt class="col-sm-3">' + esc(k) + '</dt><dd class="col-sm-9">' + esc(v === null || v === undefined ? '—' : v) + '</dd>').join('') + '</dl>'
        + '<div class="fw-bold mb-1">详情</div><pre class="bg-light p-2 rounded small" style="white-space:pre-wrap;word-break:break-all">'
        + esc(row.detail || '—') + '</pre>',
    });
  }
})();
