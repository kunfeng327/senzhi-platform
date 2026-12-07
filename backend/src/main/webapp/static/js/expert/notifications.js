/**
 * 站内通知（桌面端）：列出发给本人的通知，未读加粗；点击后在弹窗里看详情，
 * 详情里给出「前往查看」，按业务类型跳到对应页面。
 */
(function () {
  'use strict';
  const SZ = window.SZ;
  const esc = SZ.esc;

  /**
   * 业务类型 → 名称 + 目标页面。
   * 同一个类型可能由不同模块发出，尽量落到"一定能打开"的页面：
   * 有明确单条详情的（任务、分享、专家问题）带 id，其余落到对应列表页。
   */
  const TYPES = {
    EXPERT_ASSIGN: { label: '专家问题', path: (id) => '/pages/expert/question?id=' + id },
    SUPPLEMENT: { label: '专家问题', path: (id) => '/pages/expert/question?id=' + id },
    REPLY: { label: '专家答复', path: (id) => '/pages/expert/question?id=' + id },
    ACCEPT: { label: '专家受理', path: (id) => '/pages/expert/question?id=' + id },
    EXPERT_CLOSED: { label: '专家问题', path: (id) => '/pages/expert/question?id=' + id },
    EXPERT_REVIEW: { label: '专家申请', path: () => '/pages/expert/apply' },
    IDENTIFY_REVIEW: { label: '识图复核', path: () => '/pages/identify/index' },
    OBSERVATION_REVIEW: { label: '观察复核', path: () => '/pages/identify/observations' },
    REVIEW: { label: '复核结论', path: () => '/pages/identify/observations' },
    TASK: { label: '调查任务', path: (id) => '/pages/task/detail?id=' + id },
    COMMUNITY_REVIEW: { label: '分享审核', path: (id) => '/pages/community/detail?id=' + id },
    COMMUNITY_COMMENT: { label: '分享评论', path: (id) => '/pages/community/detail?id=' + id },
    COMMUNITY_REPORT: { label: '举报处理', path: () => '/pages/community/mine' },
  };
  const typeOf = (code) => TYPES[code] || { label: '系统通知', path: null };

  let modal = null;

  /** 详情弹窗：类型、时间、内容全文、关联编号，能跳转的给出「前往查看」 */
  function showDetail(row) {
    if (!modal) {
      const holder = document.createElement('div');
      holder.innerHTML = '<div class="modal fade" tabindex="-1">'
        + '<div class="modal-dialog modal-dialog-centered"><div class="modal-content">'
        + '<div class="modal-header"><h5 class="modal-title">通知详情</h5>'
        + '<button type="button" class="btn-close" data-bs-dismiss="modal"></button></div>'
        + '<div class="modal-body"></div>'
        + '<div class="modal-footer"><span class="text-muted small me-auto sz-notice-hint"></span>'
        + '<a class="btn btn-sm btn-success sz-notice-go d-none">前往查看</a>'
        + '<button type="button" class="btn btn-sm btn-outline-secondary" data-bs-dismiss="modal">关闭</button>'
        + '</div></div></div></div>';
      // 先取出节点再挂到 body：appendChild 会把子节点搬走，之后再取 firstChild 就是 null
      const box = holder.firstChild;
      document.body.appendChild(box);
      modal = new bootstrap.Modal(box);
    }
    const t = typeOf(row.biz_type);
    const el = modal._element;
    el.querySelector('.modal-body').innerHTML =
      '<div class="mb-2"><span class="badge bg-success-subtle text-success-emphasis">' + esc(t.label) + '</span>'
      + '<span class="text-muted small ms-2">' + esc(SZ.fmtTime(row.created_at)) + '</span></div>'
      + '<div class="fs-6" style="white-space:pre-wrap">' + esc(row.content || '') + '</div>'
      + '<div class="text-muted small mt-3">关联编号：' + (row.biz_id == null ? '—' : esc(String(row.biz_id))) + '</div>';
    const go = el.querySelector('.sz-notice-go');
    const hint = el.querySelector('.sz-notice-hint');
    if (t.path) {
      hint.textContent = '';
      go.classList.remove('d-none');
      go.setAttribute('href', 'javascript:;');
      go.onclick = () => {
        modal.hide();
        SZ.go(t.path(row.biz_id));
      };
    } else {
      go.classList.add('d-none');
      hint.textContent = '该通知暂无可跳转的页面，内容见上方';
    }
    modal.show();
  }

  const list = SZ.list('#sz-page', {
    api: '/api/notifications',
    title: '站内通知',
    typeLabel: '通知',
    nameKey: 'content',
    selectable: true,
    batchNote: '只删除发给本人的通知。',
    onLoaded: (rows) => {
      document.querySelectorAll('#sz-page tbody tr').forEach((tr, i) => {
        const row = rows[i];
        if (!row) return;
        tr.classList.toggle('table-warning', Number(row.is_read) !== 1);
        tr.style.cursor = 'pointer';
        tr.addEventListener('click', (e) => {
          if (e.target.closest('input, button, a')) return;
          open(row);
        });
      });
    },
    columns: [
      { key: 'content', title: '内容', render: (v, row) => '<span class="' + (Number(row.is_read) !== 1 ? 'fw-bold' : '') + '">' + esc(v) + '</span>' },
      { key: 'biz_type', title: '类型', render: (v) => SZ.badge(typeOf(v).label, TYPES[v] ? 'primary' : 'secondary') },
      { key: 'is_read', title: '状态', render: (v) => (Number(v) === 1 ? SZ.badge('已读', 'secondary') : SZ.badge('未读', 'warning')) },
      { key: 'created_at', title: '时间', render: (v) => SZ.fmtTime(v) },
    ],
    toolbar: [{ title: '全部已读', onClick: async (l) => {
      try {
        await SZ.api.post('/api/notifications/read-all');
        SZ.toast('已全部标为已读', 'success');
        l.reload();
      } catch (err) {
        SZ.toast(err.message, 'danger');
      }
    } }],
  });

  /** 点击一条通知：标为已读，然后弹出详情 */
  async function open(row) {
    try {
      if (Number(row.is_read) !== 1) {
        await SZ.api.post('/api/notifications/' + row.id + '/read');
        row.is_read = 1;
        list.reload();
      }
    } catch (err) {
      SZ.toast(err.message, 'danger');
      return;
    }
    showDetail(row);
  }
})();