/**
 * 站内通知（桌面端）：列出发给本人的通知，未读加粗；点击标为已读并按业务类型跳转。
 */
(function () {
  'use strict';
  const SZ = window.SZ;
  const esc = SZ.esc;

  /** 业务类型 → 跳转页面；未登记的类型点击时给出提示 */
  const LINKS = {
    EXPERT_ASSIGN: { name: '专家问答', path: (id) => '/pages/expert/question?id=' + id },
    SUPPLEMENT: { name: '专家问答', path: (id) => '/pages/expert/question?id=' + id },
    REPLY: { name: '专家问答', path: (id) => '/pages/expert/question?id=' + id },
    ACCEPT: { name: '专家问答', path: (id) => '/pages/expert/question?id=' + id },
    EXPERT_CLOSED: { name: '专家问答', path: (id) => '/pages/expert/question?id=' + id },
    EXPERT_REVIEW: { name: '专家申请', path: () => '/pages/expert/apply' },
  };

  SZ.list('#sz-page', {
    api: '/api/notifications',
    title: '站内通知',
    typeLabel: '通知',
    nameKey: 'content',
    selectable: true,
    batchNote: '只删除发给本人的通知。',
    onLoaded: (rows) => {
      // 未读加粗，并去掉标题列上的链接样式
      document.querySelectorAll('#sz-page tbody tr').forEach((tr, i) => {
        const row = rows[i];
        if (!row) return;
        tr.classList.toggle('table-warning', Number(row.is_read) !== 1);
        tr.style.cursor = 'pointer';
        tr.addEventListener('click', (e) => {
          if (e.target.closest('input, button')) return;
          open(row);
        });
      });
    },
    columns: [
      { key: 'content', title: '内容', render: (v, row) => '<span class="' + (Number(row.is_read) !== 1 ? 'fw-bold' : '') + '">' + esc(v) + '</span>' },
      { key: 'biz_type', title: '类型', render: (v) => SZ.badge(LINKS[v] ? LINKS[v].name : '其他业务', LINKS[v] ? 'primary' : 'secondary') },
      { key: 'is_read', title: '状态', render: (v) => (Number(v) === 1 ? SZ.badge('已读', 'secondary') : SZ.badge('未读', 'warning')) },
      { key: 'created_at', title: '时间', render: (v) => SZ.fmtTime(v) },
    ],
    toolbar: [{ title: '全部已读', onClick: async (list) => {
      try {
        await SZ.api.post('/api/notifications/read-all');
        SZ.toast('已全部标为已读', 'success');
        list.reload();
      } catch (err) {
        SZ.toast(err.message, 'danger');
      }
    } }],
  });

  /** 点击通知：标为已读后跳转到相关业务页面 */
  async function open(row) {
    const link = LINKS[row.biz_type];
    try {
      if (Number(row.is_read) !== 1) {
        await SZ.api.post('/api/notifications/' + row.id + '/read');
      }
    } catch (err) {
      SZ.toast(err.message, 'danger');
      return;
    }
    if (!link) {
      SZ.toast('该通知来自其他业务模块，请在对应功能中查看', 'info');
      return;
    }
    SZ.go(link.path(row.biz_id));
  }
})();
