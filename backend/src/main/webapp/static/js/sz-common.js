/**
 * 森知平台 页面公共行为：退出系统、未读通知提醒。
 */
(function (global) {
  'use strict';
  const SZ = global.SZ;

  // 左侧功能树：刷新后保持滚动位置，并保证当前页那一项可见
  const bar = document.querySelector('.sz-sidebar');
  if (bar) {
    const KEY = 'sz-sidebar-scroll';
    const save = () => {
      try { sessionStorage.setItem(KEY, String(bar.scrollTop)); } catch (e) { /* 隐私模式下忽略 */ }
    };

    // 详情页等没有精确命中时，退化为最长前缀匹配，仍能高亮所属栏目
    if (!bar.querySelector('a.active')) {
      const here = location.pathname;
      let best = null;
      let bestLen = -1;
      bar.querySelectorAll('a[href]').forEach((a) => {
        const path = new URL(a.href, location.origin).pathname;
        if (here.indexOf(path) === 0 && path.length > bestLen) {
          best = a;
          bestLen = path.length;
        }
      });
      if (best) best.classList.add('active');
    }

    const act = bar.querySelector('a.active');
    if (act) {
      const group = act.closest('details');
      if (group) {
        group.open = true;
        group.classList.add('has-active');
      }
    }

    // 先恢复上次的滚动位置，再兜底：只要当前项没完整落在可视区，就把它滚到中间
    let saved = null;
    try { saved = sessionStorage.getItem(KEY); } catch (e) { /* 取不到就当没有记录 */ }
    if (saved !== null) bar.scrollTop = Number(saved) || 0;
    if (act) {
      const box = bar.getBoundingClientRect();
      const it = act.getBoundingClientRect();
      if (it.top < box.top || it.bottom > box.bottom - 4) {
        bar.scrollTop += (it.top - box.top) - (box.height - it.height) / 2;
      }
    }

    // 跳转前先落盘：滚动事件有节流，点击链接时立即保存一次
    bar.addEventListener('scroll', () => {
      clearTimeout(bar._szSaveTimer);
      bar._szSaveTimer = setTimeout(save, 120);
    });
    bar.addEventListener('click', (e) => {
      if (e.target.closest('a')) save();
    });
  }

  // 退出系统：服务端销毁会话
  const logout = document.getElementById('sz-logout');
  if (logout) {
    logout.addEventListener('click', async () => {
      try {
        await SZ.api.post('/api/auth/logout');
      } catch (err) {
        /* 会话已失效也视为退出 */
      }
      SZ.go('/login.jsp');
    });
  }

  // 站内通知未读数：登录用户每 60 秒刷新一次
  const badge = document.getElementById('sz-unread');
  if (badge && SZ.me()) {
    const refresh = () => {
      SZ.api.get('/api/notifications/unread-count').then((data) => {
        const count = typeof data === 'number' ? data : (data && data.count) || 0;
        badge.style.display = count > 0 ? '' : 'none';
        badge.textContent = count > 99 ? '99+' : String(count);
        badge.title = count + ' 条未读通知';
      }).catch(() => {
        badge.style.display = 'none';
      });
    };
    refresh();
    setInterval(refresh, 60000);
    badge.style.cursor = 'pointer';
    badge.addEventListener('click', () => SZ.go('/pages/expert/notifications'));
  }
})(window);
