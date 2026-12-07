/**
 * 我的提问（桌面端）：本人向专家提出的问题，支持补充材料、确认解决、公开/取消公开、编辑与删除。
 * 可做的操作由服务端按状态与归属校验，这里只按状态显示入口。
 */
(function () {
  'use strict';
  const SZ = window.SZ;
  const esc = SZ.esc;
  const EXP = window.SZ_EXPERT;
  const root = document.getElementById('sz-page');

  const STATUSES = [
    ['WAIT_ASSIGN', '待分配'], ['WAIT_ACCEPT', '待接收'], ['PROCESSING', '处理中'],
    ['WAIT_SUPPLEMENT', '待补充'], ['ANSWERED', '已答复'], ['CLOSED', '已关闭'],
  ];

  async function loadDirections() {
    try {
      return await SZ.api.get('/api/expert/directions');
    } catch (err) {
      return [];
    }
  }

  const list = SZ.list(root, {
    api: '/api/expert/questions',
    title: '我的提问',
    typeLabel: '问题',
    nameKey: 'title',
    keyword: { placeholder: '搜索问题标题' },
    filters: [{ key: 'status', label: '状态', type: 'select', options: STATUSES }],
    canDelete: (row) => (row.status === 'WAIT_ASSIGN' || row.status === 'CLOSED') ? true : '仅待分配或已关闭的问题可删除',
    batchNote: '仅待分配或已关闭的问题会被删除，其余会给出原因。',
    columns: [
      { key: 'title', title: '问题', render: (v, row) => '<a href="' + SZ.ctx + '/pages/expert/question?id=' + row.id + '">' + esc(v) + '</a>' },
      { key: 'question_no', title: '编号' },
      { key: 'direction', title: '方向', render: (v) => esc(v || '—') },
      { key: 'species_name', title: '关联物种', render: (v) => esc(v || '—') },
      { key: 'status', title: '状态', render: (v) => SZ.status(v) },
      { key: 'expert_name', title: '受理专家', render: (v) => esc(v || '未分派') },
      { key: 'is_public', title: '公开', render: (v) => SZ.badge(Number(v) === 1 ? '公开' : '不公开', Number(v) === 1 ? 'success' : 'secondary') },
      { key: 'created_at', title: '提问时间', render: (v) => SZ.fmtTime(v) },
    ],
    rowActions: [
      { title: '查看', onClick: (row) => EXP.goQuestion(row.id) },
      {
        title: '补充材料',
        show: (row) => row.status === 'WAIT_SUPPLEMENT',
        onClick: async (row) => {
          const values = await EXP.form('补充材料', [
            { key: 'content', label: '补充说明', type: 'textarea', required: true, maxlength: 2000, rows: 4 },
            { key: 'attachmentIds', label: '补充图片或录音', type: 'upload' },
          ], { okText: '提交补充' });
          if (!values) return;
          try {
            await SZ.api.post('/api/expert/questions/' + row.id + '/supplement', values);
            SZ.toast('补充材料已提交，专家会收到通知', 'success');
            list.reload();
          } catch (err) {
            SZ.toast(err.message, 'danger');
          }
        },
      },
      {
        title: '确认解决',
        show: (row) => row.status === 'ANSWERED',
        onClick: async (row) => {
          if (!SZ.confirm('确认该问题已解决？确认后问题将关闭，仍可选择公开。')) return;
          try {
            await SZ.api.post('/api/expert/questions/' + row.id + '/confirm');
            SZ.toast('问题已确认解决', 'success');
            list.reload();
          } catch (err) {
            SZ.toast(err.message, 'danger');
          }
        },
      },
      {
        title: '公开/取消公开',
        show: (row) => row.status === 'ANSWERED' || row.status === 'CLOSED',
        onClick: async (row) => {
          const makePublic = Number(row.is_public) !== 1;
          if (makePublic && !SZ.confirm('公开后，问题、答复与附件将对所有用户（含游客）可见。确定公开吗？')) return;
          if (!makePublic && !SZ.confirm('取消公开后，其他用户将看不到这个问题。')) return;
          try {
            await SZ.api.post('/api/expert/questions/' + row.id + '/toggle-public', { isPublic: makePublic ? 1 : 0 });
            SZ.toast(makePublic ? '已公开' : '已取消公开', 'success');
            list.reload();
          } catch (err) {
            SZ.toast(err.message, 'danger');
          }
        },
      },
      {
        title: '编辑',
        show: (row) => row.status === 'WAIT_ASSIGN',
        onClick: async (row) => {
          let detail;
          try {
            detail = await SZ.api.get('/api/expert/questions/' + row.id);
          } catch (err) {
            SZ.toast(err.message, 'danger');
            return;
          }
          const values = await EXP.form('编辑问题', [
            { key: 'title', label: '问题标题', required: true, maxlength: 128, value: detail.title },
            { key: 'direction', label: '专业方向', maxlength: 64, value: detail.direction || '', datalist: await loadDirections() },
            { key: 'background', label: '问题背景', type: 'textarea', rows: 5, maxlength: 5000, value: detail.background || '' },
            { key: 'speciesId', label: '关联物种（可选）', type: 'species', help: detail.speciesName ? '当前关联：' + detail.speciesName + '；不重新选择将取消关联' : '可按名称检索后选择' },
            { key: 'observationId', label: '关联观察记录编号（可选）', value: detail.observationId || '' },
          ], { size: 'modal-lg' });
          if (!values) return;
          try {
            await SZ.api.post('/api/expert/questions/' + row.id + '/update', values);
            SZ.toast('保存成功', 'success');
            list.reload();
          } catch (err) {
            SZ.toast(err.message, 'danger');
          }
        },
      },
    ],
    toolbar: [{ title: '我要提问', onClick: async () => {
      const id = await EXP.openAskForm({});
      if (id) SZ.go('/pages/expert/question?id=' + id);
    } }],
  });

})();
