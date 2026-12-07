<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<c:set var="ctx" value="${pageContext.request.contextPath}"/>
<!DOCTYPE html>
<html lang="zh-CN">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title>登录 · 森知野生动植物识别与知识服务平台</title>
    <link rel="stylesheet" href="${ctx}/static/vendor/bootstrap/bootstrap.min.css">
    <link rel="stylesheet" href="${ctx}/static/css/sz.css?v=<%= com.senzhi.common.web.AssetVersion.STAMP %>">
</head>
<body class="sz-login-body" data-ctx="${ctx}">
<div class="sz-login-wrap">
    <div class="sz-login-card">
        <h3>森知平台</h3>
        <div class="sub">野生动植物识别与知识服务平台 · 登录与角色入口</div>
        <ul class="nav nav-tabs mb-3" id="szTabs" role="tablist">
            <li class="nav-item"><button class="nav-link active" data-tab="login" type="button">登录</button></li>
            <li class="nav-item"><button class="nav-link" data-tab="register" type="button">注册</button></li>
        </ul>
        <div id="szAlert" class="alert alert-danger d-none"></div>

        <form id="loginForm" class="sz-tab-pane">
            <div class="mb-3">
                <label class="form-label" for="username">用户名</label>
                <input class="form-control" id="username" name="username" autocomplete="username" required>
            </div>
            <div class="mb-3">
                <label class="form-label" for="password">密码</label>
                <input class="form-control" id="password" name="password" type="password" autocomplete="current-password" required>
            </div>
            <div class="text-end mb-2">
                <a href="#" id="forgotLink" class="small text-decoration-none">忘记密码？</a>
            </div>
            <button class="btn btn-success w-100" type="submit" id="loginBtn">登录</button>
            <div class="form-text mt-2">登录后按角色进入个人空间或工作台；超级管理员进入全局概览。</div>
        </form>

        <form id="registerForm" class="sz-tab-pane d-none">
            <div class="row g-2">
                <div class="col-6"><label class="form-label" for="rUsername">用户名</label>
                    <input class="form-control" id="rUsername" required pattern="[A-Za-z0-9_]{4,20}" title="4-20 位字母、数字或下划线"></div>
                <div class="col-6"><label class="form-label" for="rRealName">姓名</label>
                    <input class="form-control" id="rRealName" required maxlength="32"></div>
                <div class="col-6"><label class="form-label" for="rPassword">密码</label>
                    <input class="form-control" id="rPassword" type="password" required minlength="6" maxlength="20"></div>
                <div class="col-6"><label class="form-label" for="rEmail">邮箱（选填）</label>
                    <input class="form-control" id="rEmail" type="email"></div>
                <div class="col-12"><label class="form-label" for="rQuestion">安全问题（用于重置密码）</label>
                    <input class="form-control" id="rQuestion" required maxlength="128" placeholder="例如：我的小学班主任姓什么？"></div>
                <div class="col-12"><label class="form-label" for="rAnswer">安全问题答案</label>
                    <input class="form-control" id="rAnswer" required></div>
            </div>
            <button class="btn btn-success w-100 mt-3" type="submit" id="registerBtn">注册</button>
            <div class="form-text mt-2">公开注册只获得普通用户权限；专家、作业人员等角色须由管理员审核或授权。</div>
        </form>

        <form id="resetForm" class="sz-tab-pane d-none">
            <div class="mb-3">
                <div class="fw-semibold" style="color:#14532d;">重置密码</div>
                <div class="form-text">通过注册时设置的安全问题验证身份，重置后请用新密码登录。</div>
            </div>
            <div class="mb-3">
                <label class="form-label" for="fUsername">用户名</label>
                <input class="form-control" id="fUsername" required autocomplete="username">
            </div>
            <div class="mb-3">
                <label class="form-label">安全问题</label>
                <div class="form-control bg-light" id="fQuestion">请先输入用户名</div>
            </div>
            <div class="mb-3">
                <label class="form-label" for="fAnswer">安全问题答案</label>
                <input class="form-control" id="fAnswer" required>
            </div>
            <div class="mb-3">
                <label class="form-label" for="fPassword">新密码</label>
                <input class="form-control" id="fPassword" type="password" required minlength="6" maxlength="20" placeholder="6-20 位">
            </div>
            <button class="btn btn-success w-100" type="submit" id="resetBtn" disabled>重置密码</button>
            <div class="text-center mt-2">
                <a href="#" id="backLogin" class="small text-decoration-none">返回登录</a>
            </div>
        </form>
    </div>
</div>

<script src="${ctx}/static/vendor/bootstrap/bootstrap.bundle.min.js"></script>
<script src="${ctx}/static/js/sz-core.js?v=<%= com.senzhi.common.web.AssetVersion.STAMP %>"></script>
<script>
(function () {
  const ctx = document.body.getAttribute('data-ctx');
  const redirect = new URLSearchParams(location.search).get('redirect') || '';
  const alertBox = document.getElementById('szAlert');

  function show(message, type) {
    alertBox.className = 'alert alert-' + (type || 'danger');
    alertBox.textContent = message;
  }

  function hide() {
    alertBox.className = 'alert alert-danger d-none';
  }

  async function call(url, body) {
    const res = await fetch(ctx + url, {
      method: 'POST',
      credentials: 'same-origin',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(body),
    });
    let data = null;
    try { data = await res.json(); } catch (err) { data = null; }
    if (!data || data.code !== 200) {
      throw new Error(data && data.message ? data.message : '操作失败');
    }
    return data;
  }

  function enter(user) {
    // 按角色进入工作台；带回跳地址时优先回跳
    location.href = ctx + (redirect && redirect.startsWith('/pages/') ? redirect : (user && user.home) || '/pages/home/index');
  }

  // 已登录用户直接进入系统
  fetch(ctx + '/api/auth/me', { credentials: 'same-origin' })
    .then((r) => r.json())
    .then((data) => {
      if (data && data.code === 200 && data.data) {
        document.getElementById('loginBtn').textContent = '已登录为 ' + data.data.displayName + '，点击进入系统';
        document.getElementById('loginForm').addEventListener('submit', (e) => { e.preventDefault(); enter(data.data); });
        document.getElementById('loginBtn').onclick = (e) => { e.preventDefault(); enter(data.data); };
      }
    })
    .catch(() => {});

  const tabsBar = document.getElementById('szTabs');

  function showPane(name) {
    ['login', 'register', 'reset'].forEach((t) => {
      document.getElementById(t + 'Form').classList.toggle('d-none', t !== name);
    });
    const isReset = name === 'reset';
    tabsBar.classList.toggle('d-none', isReset);
    if (!isReset) {
      document.querySelectorAll('#szTabs button').forEach((x) => {
        x.classList.toggle('active', x.dataset.tab === name);
      });
    }
    hide();
  }

  document.querySelectorAll('#szTabs button').forEach((b) => {
    b.addEventListener('click', () => showPane(b.dataset.tab));
  });

  document.getElementById('forgotLink').addEventListener('click', (e) => {
    e.preventDefault();
    showPane('reset');
    document.getElementById('fUsername').focus();
  });

  document.getElementById('backLogin').addEventListener('click', (e) => {
    e.preventDefault();
    showPane('login');
    document.getElementById('username').focus();
  });

  document.getElementById('loginForm').addEventListener('submit', async (e) => {
    e.preventDefault();
    hide();
    try {
      const data = await call('/api/auth/login', {
        username: document.getElementById('username').value.trim(),
        password: document.getElementById('password').value,
      });
      enter(data.data);
    } catch (err) {
      show(err.message);
    }
  });

  document.getElementById('registerForm').addEventListener('submit', async (e) => {
    e.preventDefault();
    hide();
    if (document.getElementById('rPassword').value.length < 6) {
      show('密码长度须为 6-20 位');
      return;
    }
    try {
      await call('/api/auth/register', {
        username: document.getElementById('rUsername').value.trim(),
        password: document.getElementById('rPassword').value,
        realName: document.getElementById('rRealName').value.trim(),
        email: document.getElementById('rEmail').value.trim(),
        securityQuestion: document.getElementById('rQuestion').value.trim(),
        securityAnswer: document.getElementById('rAnswer').value.trim(),
      });
      showPane('login');
      show('注册成功，请用新账号登录', 'success');
      const newName = document.getElementById('rUsername').value.trim();
      document.getElementById('registerForm').reset();
      document.getElementById('username').value = newName;
    } catch (err) {
      show(err.message);
    }
  });

  const qBox = document.getElementById('fQuestion');
  const resetBtn = document.getElementById('resetBtn');

  function setQuestionState(text, ok) {
    qBox.textContent = text;
    qBox.classList.toggle('text-danger', !ok);
    resetBtn.disabled = !ok;
  }

  async function lookupQuestion() {
    const username = document.getElementById('fUsername').value.trim();
    if (!username) {
      setQuestionState('请先输入用户名', false);
      return;
    }
    try {
      const res = await fetch(ctx + '/api/auth/question?username=' + encodeURIComponent(username), { credentials: 'same-origin' });
      const data = await res.json();
      const question = data.code === 200 && data.data ? (data.data.question || '') : '';
      if (question) {
        setQuestionState(question, true);
      } else {
        setQuestionState('该用户名不存在，请检查拼写，或先去注册', false);
      }
    } catch (err) {
      setQuestionState('安全问题查询失败，请稍后重试', false);
    }
  }

  document.getElementById('fUsername').addEventListener('blur', lookupQuestion);
  document.getElementById('fUsername').addEventListener('input', () => {
    if (!resetBtn.disabled) {
      setQuestionState('用户名已改动，请重新确认', false);
    }
  });

  document.getElementById('resetForm').addEventListener('submit', async (e) => {
    e.preventDefault();
    hide();
    const username = document.getElementById('fUsername').value.trim();
    const newPassword = document.getElementById('fPassword').value;
    if (newPassword.length < 6 || newPassword.length > 20) {
      show('密码长度须为 6-20 位');
      return;
    }
    try {
      await call('/api/auth/reset', {
        username: username,
        securityAnswer: document.getElementById('fAnswer').value.trim(),
        newPassword: newPassword,
      });
      showPane('login');
      show('密码重置成功，请使用新密码登录', 'success');
      document.getElementById('username').value = username;
      document.getElementById('password').value = '';
      document.getElementById('password').focus();
      document.getElementById('fUsername').value = '';
      document.getElementById('fAnswer').value = '';
      document.getElementById('fPassword').value = '';
      setQuestionState('请先输入用户名', false);
    } catch (err) {
      show(err.message);
    }
  });
if (location.hash === '#reset') {
    showPane('reset');
  }
})();
</script>
</body>
</html>
