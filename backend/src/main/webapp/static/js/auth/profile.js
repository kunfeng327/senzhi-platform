/**
 * 个人资料：查看账号信息与角色，修改本人基本信息、登录密码、密保问题。
 */
(function () {
  'use strict';
  const esc = SZ.esc;
  const me = SZ.me();
  const root = document.querySelector('#sz-page');

  const ROLE_NAMES = { SUPER_ADMIN: '超级管理员', ADMIN: '系统管理员', ORG_MANAGER: '单位管理者',
    EXPERT: '专家', WORKER: '作业人员', USER: '注册用户' };
  const homeOf = (m) => m.home || '/pages/home/mine';

  root.innerHTML =
    '<div class="row g-3">'
    + '<div class="col-lg-4"><div class="sz-panel">'
    + '<h6 class="sz-card-title">账号信息</h6>'
    + '<dl class="row sz-dl">'
    + '<dt class="col-4">用户名</dt><dd class="col-8">' + esc(me.username) + '</dd>'
    + '<dt class="col-4">姓名</dt><dd class="col-8" id="sz-real-name">' + esc(me.realName || '—') + '</dd>'
    + '<dt class="col-4">角色</dt><dd class="col-8">' + (me.roles || []).map((r) => SZ.badge(ROLE_NAMES[r] || r, 'success')).join(' ') + '</dd>'
    + '<dt class="col-4">默认工作台</dt><dd class="col-8"><a href="' + SZ.ctx + homeOf(me) + '">' + esc(homeOf(me)) + '</a></dd>'
    + '</dl>'
    + '<div class="alert alert-light border small mb-0">角色由系统管理员授权，专家账号须经专家申请审核通过，不能通过修改前端参数获得。</div>'
    + '</div></div>'
    + '<div class="col-lg-8">'
    + '<div class="sz-panel mb-3"><h6 class="sz-card-title">基本信息</h6><form name="profile" class="row g-3">'
    + '<div class="col-md-4"><label class="form-label required">姓名</label><input class="form-control" name="realName" required maxlength="32" value="' + esc(me.realName || '') + '"></div>'
    + '<div class="col-md-4"><label class="form-label">邮箱</label><input class="form-control" name="email" maxlength="64"></div>'
    + '<div class="col-md-4"><label class="form-label">电话</label><input class="form-control" name="phone" maxlength="20"></div>'
    + '<div class="col-12"><button class="btn btn-success" type="submit">保存基本信息</button></div></form></div>'
    + '<div class="sz-panel mb-3"><h6 class="sz-card-title">修改登录密码</h6><form name="password" class="row g-3">'
    + '<div class="col-md-4"><label class="form-label required">原密码</label><input class="form-control" type="password" name="oldPassword" required autocomplete="current-password"></div>'
    + '<div class="col-md-4"><label class="form-label required">新密码（6-32 位）</label><input class="form-control" type="password" name="newPassword" required minlength="6" maxlength="32" autocomplete="new-password"></div>'
    + '<div class="col-md-4"><label class="form-label required">确认新密码</label><input class="form-control" type="password" name="confirm" required autocomplete="new-password"></div>'
    + '<div class="col-12"><button class="btn btn-success" type="submit">修改密码</button></div></form></div>'
    + '<div class="sz-panel"><h6 class="sz-card-title">密保问题（用于忘记密码时重置）</h6><form name="security" class="row g-3">'
    + '<div class="col-md-6"><label class="form-label required">安全问题</label><input class="form-control" name="securityQuestion" required maxlength="128"></div>'
    + '<div class="col-md-6"><label class="form-label required">答案</label><input class="form-control" name="securityAnswer" required maxlength="64"></div>'
    + '<div class="col-12"><button class="btn btn-success" type="submit">更新密保问题</button>'
    + '<span class="text-muted small ms-2">答案只保存不可逆摘要，修改后请牢记。</span></div></form></div>'
    + '</div></div>';

  const form = (name) => root.querySelector('form[name=' + name + ']');
  const val = (f, n) => f.querySelector('[name=' + n + ']').value.trim();

  async function submit(f, url, payload, done) {
    try {
      await SZ.api.post(url, payload);
      SZ.toast(done, 'success');
      return true;
    } catch (err) {
      SZ.toast(err.message, 'danger');
      return false;
    }
  }

  // 邮箱、电话、密保问题由本人资料接口回显
  SZ.api.get('/api/auth/detail').then((d) => {
    form('profile').querySelector('[name=email]').value = d.email || '';
    form('profile').querySelector('[name=phone]').value = d.phone || '';
    form('security').querySelector('[name=securityQuestion]').value = d.securityQuestion || '';
  }).catch((err) => SZ.toast(err.message, 'danger'));

  form('profile').addEventListener('submit', async (e) => {
    e.preventDefault();
    const f = form('profile');
    if (await submit(f, '/api/auth/profile', { realName: val(f, 'realName'), email: val(f, 'email'), phone: val(f, 'phone') }, '基本信息已保存')) {
      root.querySelector('#sz-real-name').textContent = val(f, 'realName');
    }
  });

  form('password').addEventListener('submit', async (e) => {
    e.preventDefault();
    const f = form('password');
    if (val(f, 'newPassword') !== val(f, 'confirm')) {
      SZ.toast('两次输入的新密码不一致', 'danger');
      return;
    }
    if (await submit(f, '/api/auth/password', { oldPassword: val(f, 'oldPassword'), newPassword: val(f, 'newPassword') }, '密码修改成功，请牢记新密码')) {
      f.reset();
    }
  });

  form('security').addEventListener('submit', async (e) => {
    e.preventDefault();
    const f = form('security');
    if (await submit(f, '/api/auth/security', { securityQuestion: val(f, 'securityQuestion'), securityAnswer: val(f, 'securityAnswer') }, '密保问题已更新')) {
      f.reset();
    }
  });
})();
