/**
 * 森知平台 页面公共行为：退出系统、未读通知提醒。
 */
(function (global) {
  'use strict';
  const SZ = global.SZ;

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
