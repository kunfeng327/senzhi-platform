/**
 * 个人空间：按角色展示常用入口，汇总本人的业务数量（观察记录、样本、收藏、分享、提问、任务）。
 * 各数量来自对应模块的列表接口总数，接口不可用时显示“—”而不影响页面其他部分。
 */
(function () {
  'use strict';
  const esc = SZ.esc;
  const me = SZ.me();
  const root = document.querySelector('#sz-page');
  const has = (c) => SZ.hasRole(c);

  const entries = [
    { show: true, title: '识图识别', desc: '上传照片或录音，获取候选物种', path: '/pages/identify/index', api: '/api/identify/tasks', key: '识别任务' },
    { show: true, title: '观察记录', desc: '我的野外观察记录与专家复核进度', path: '/pages/identify/observations', api: '/api/observations', key: '观察记录' },
    { show: true, title: '我的收藏', desc: '收藏的物种档案', path: '/pages/species/favorites', api: '/api/species/favorites', key: '收藏物种' },
    { show: true, title: '我的样本', desc: '本人上传的图像与声音样本', path: '/pages/species/samples', api: '/api/species/samples/mine', key: '样本' },
    { show: true, title: '我的分享', desc: '社区帖子与审核状态', path: '/pages/community/mine', api: '/api/community/posts', params: { mine: 1 }, key: '社区分享' },
    { show: true, title: '我的提问', desc: '向专家提出的问题', path: '/pages/expert/mine', api: '/api/expert/questions', key: '专家提问' },
    { show: true, title: '站内通知', desc: '复核结论、答复、审核结果通知', path: '/pages/expert/notifications', api: '/api/notifications', key: '通知' },
    { show: has('WORKER') || has('ORG_MANAGER') || SZ.isAdmin(), title: '我的任务', desc: '参与的调查任务与现场采集', path: '/pages/task/my', api: '/api/tasks', params: { scope: 'my' }, key: '调查任务' },
    { show: has('EXPERT') || SZ.isAdmin(), title: '专家工作台', desc: '待接收问题与待复核记录', path: '/pages/expert/questions' },
    { show: has('ORG_MANAGER') || SZ.isAdmin(), title: '作业区', desc: '本单位作业区与分区', path: '/pages/area/areas' },
    { show: has('ORG_MANAGER') || SZ.isAdmin(), title: '成果验收', desc: '待验收的调查任务', path: '/pages/task/acceptance' },
    { show: SZ.isAdmin(), title: '数据概览', desc: '平台统计图表与导出', path: '/pages/statistics/overview' },
  ];

  const ROLE_NAMES = { SUPER_ADMIN: '超级管理员', ADMIN: '系统管理员', ORG_MANAGER: '单位管理者',
    EXPERT: '专家', WORKER: '作业人员', USER: '注册用户' };
  root.innerHTML =
    '<div class="sz-panel mb-3"><div class="d-flex flex-wrap align-items-center gap-3">'
    + '<div class="rounded-circle bg-success text-white d-flex align-items-center justify-content-center" style="width:56px;height:56px;font-size:22px;font-weight:700">'
    + esc((me.realName || me.username || '?').substring(0, 1)) + '</div>'
    + '<div><h5 class="mb-1">' + esc(me.realName || me.username) + ' <span class="text-muted fs-6">@' + esc(me.username) + '</span></h5>'
    + '<div>' + (me.roles || []).map((r) => SZ.badge(ROLE_NAMES[r] || r, 'success')).join(' ') + '</div></div>'
    + '<div class="ms-auto d-flex gap-2"><a class="btn btn-sm btn-outline-success" href="' + SZ.ctx + '/pages/auth/profile">个人资料</a>'
    + '<button type="button" class="btn btn-sm btn-outline-danger" id="sz-mine-logout">退出系统</button></div></div></div>'
    + '<div class="row g-3" id="sz-mine-cards"></div>';

  const cards = root.querySelector('#sz-mine-cards');
  entries.filter((e) => e.show).forEach((e) => {
    const col = document.createElement('div');
    col.className = 'col-sm-6 col-lg-4 col-xl-3';
    col.innerHTML = '<a class="sz-panel d-block text-decoration-none h-100" href="' + SZ.ctx + e.path + '">'
      + '<div class="d-flex justify-content-between align-items-start"><div><div class="fw-bold">' + esc(e.title) + '</div>'
      + '<div class="small text-muted">' + esc(e.desc) + '</div></div>'
      + '<div class="fs-4 fw-bold text-success" data-count="' + esc(e.key) + '">…</div></div>'
      + '<div class="small text-muted mt-2">' + (e.api ? esc(e.key) + ' 数量' : '进入') + ' →</div></a>';
    cards.appendChild(col);
    if (e.api) {
      SZ.api.get(e.api, Object.assign({ pageNum: 1, pageSize: 1 }, e.params || {})).then((data) => {
        col.querySelector('[data-count]').textContent = data.total;
      }).catch(() => {
        col.querySelector('[data-count]').textContent = '—';
      });
    } else {
      col.querySelector('[data-count]').textContent = '';
    }
  });

  root.querySelector('#sz-mine-logout').addEventListener('click', async () => {
    if (!SZ.confirm('确定退出系统吗？')) return;
    try {
      await SZ.api.post('/api/auth/logout');
    } catch (err) {
      /* 会话已失效也视为退出 */
    }
    SZ.go('/login.jsp');
  });
})();
