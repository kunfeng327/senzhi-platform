<template>
  <view class="sz-page">
    <view class="login-hero">
      <view class="login-title">森知平台</view>
      <view class="login-sub">野生动植物识别与知识服务</view>
    </view>

    <view class="login-tabs">
      <view v-for="t in tabs" :key="t.key" class="login-tab" :class="{ active: tab === t.key }" @click="tab = t.key">{{ t.title }}</view>
    </view>

    <!-- 登录 -->
    <view v-if="tab === 'login'" class="sz-card-box">
      <input class="sz-input login-field" v-model="form.username" placeholder="用户名" maxlength="20" />
      <input class="sz-input login-field" v-model="form.password" type="password" placeholder="密码" maxlength="32" confirm-type="done" @confirm="login" />
      <view class="sz-btn-primary login-btn" :class="{ disabled: busy }" @click="login">{{ busy ? '登录中…' : '登录' }}</view>
      <view class="login-link" @click="tab = 'reset'">忘记密码？通过密保问题重置</view>
      <view class="sz-muted login-tip">游客可直接浏览物种图鉴、社区与公开问答；识图、观察记录等功能需要登录。</view>
    </view>

    <!-- 注册 -->
    <view v-else-if="tab === 'register'" class="sz-card-box">
      <input class="sz-input login-field" v-model="reg.username" placeholder="用户名（4-20 位字母、数字或下划线）" maxlength="20" />
      <input class="sz-input login-field" v-model="reg.realName" placeholder="姓名" maxlength="32" />
      <input class="sz-input login-field" v-model="reg.email" placeholder="邮箱（选填）" maxlength="64" />
      <input class="sz-input login-field" v-model="reg.password" type="password" placeholder="密码（6-20 位）" maxlength="32" />
      <input class="sz-input login-field" v-model="reg.confirm" type="password" placeholder="确认密码" maxlength="32" />
      <input class="sz-input login-field" v-model="reg.securityAnswer" placeholder="密保答案：「最喜欢的季节是哪个？」" maxlength="64" />
      <view class="sz-btn-primary login-btn" :class="{ disabled: busy }" @click="register">{{ busy ? '注册中…' : '注册' }}</view>
      <view class="sz-muted login-tip">注册后为注册用户，可使用识图、观察记录、社区与问答功能；专家、作业人员等角色由管理员审核授权。</view>
    </view>

    <!-- 找回密码：回答密保问题 -->
    <view v-else class="sz-card-box">
      <input class="sz-input login-field" v-model="reset.username" placeholder="用户名" maxlength="20" @blur="loadQuestion" />
      <view v-if="question" class="login-question">密保问题：{{ question }}</view>
      <input class="sz-input login-field" v-model="reset.securityAnswer" placeholder="密保问题答案" maxlength="64" />
      <input class="sz-input login-field" v-model="reset.newPassword" type="password" placeholder="新密码（6-32 位）" maxlength="32" />
      <view class="sz-btn-primary login-btn" :class="{ disabled: busy }" @click="resetPassword">{{ busy ? '提交中…' : '重置密码' }}</view>
    </view>
  </view>
</template>

<script>
/**
 * 登录 / 注册 / 找回密码。密码校验与会话由服务端完成（BCrypt、HttpSession），
 * 登录成功后回到 redirect 指定的页面，否则进入首页。
 */
import { get, post } from '../../utils/request.js'
import { setMe } from '../../utils/auth.js'

/** 注册时的密保问题（课程演示统一使用） */
const QUESTION = '最喜欢的季节是哪个？'

export default {
  data() {
    return {
      tab: 'login',
      tabs: [{ key: 'login', title: '登录' }, { key: 'register', title: '注册' }, { key: 'reset', title: '找回密码' }],
      form: { username: '', password: '' },
      reg: { username: '', realName: '', email: '', password: '', confirm: '', securityAnswer: '' },
      reset: { username: '', securityAnswer: '', newPassword: '' },
      question: '',
      busy: false,
      redirect: '',
    }
  },
  onLoad(options) {
    this.redirect = options && options.redirect ? decodeURIComponent(options.redirect) : ''
  },
  methods: {
    async loadQuestion() {
      this.question = ''
      if (!this.reset.username.trim()) return
      try {
        const data = await get('/api/auth/question', { username: this.reset.username.trim() })
        this.question = data.question
      } catch (err) {
        uni.showToast({ title: err.message, icon: 'none' })
      }
    },
    /** 登录成功后的跳转：优先回到来源页 */
    afterLogin() {
      const target = this.redirect || '/pages/home/index'
      uni.switchTab({ url: '/pages/home/index', complete: () => {
        if (target.indexOf('/pages/home/index') !== 0) uni.navigateTo({ url: target })
      } })
    },
    async login() {
      if (!this.form.username.trim() || !this.form.password) {
        uni.showToast({ title: '请输入用户名和密码', icon: 'none' })
        return
      }
      this.busy = true
      try {
        const user = await post('/api/auth/login', { username: this.form.username.trim(), password: this.form.password })
        setMe(user)
        uni.showToast({ title: '登录成功', icon: 'success' })
        this.afterLogin()
      } catch (err) {
        uni.showToast({ title: err.message, icon: 'none' })
      }
      this.busy = false
    },
    async register() {
      const r = this.reg
      if (!/^[A-Za-z0-9_]{4,20}$/.test(r.username)) {
        uni.showToast({ title: '用户名须为 4-20 位字母、数字或下划线', icon: 'none' })
        return
      }
      if (!r.realName.trim()) {
        uni.showToast({ title: '请填写姓名', icon: 'none' })
        return
      }
      if (r.password.length < 6) {
        uni.showToast({ title: '密码不能少于 6 位', icon: 'none' })
        return
      }
      if (r.password !== r.confirm) {
        uni.showToast({ title: '两次输入的密码不一致', icon: 'none' })
        return
      }
      this.busy = true
      try {
        await post('/api/auth/register', {
          username: r.username, realName: r.realName.trim(), email: r.email.trim(),
          password: r.password, securityQuestion: QUESTION, securityAnswer: r.securityAnswer.trim(),
        })
        uni.showToast({ title: '注册成功，请登录', icon: 'success' })
        this.form.username = r.username
        this.form.password = ''
        this.tab = 'login'
      } catch (err) {
        uni.showToast({ title: err.message, icon: 'none' })
      }
      this.busy = false
    },
    async resetPassword() {
      if (!this.reset.username.trim() || !this.reset.securityAnswer || this.reset.newPassword.length < 6) {
        uni.showToast({ title: '请填写用户名、密保答案和新密码（不少于 6 位）', icon: 'none' })
        return
      }
      this.busy = true
      try {
        await post('/api/auth/reset', {
          username: this.reset.username.trim(), securityAnswer: this.reset.securityAnswer.trim(),
          newPassword: this.reset.newPassword,
        })
        uni.showToast({ title: '重置成功，请登录', icon: 'success' })
        this.form.username = this.reset.username.trim()
        this.tab = 'login'
      } catch (err) {
        uni.showToast({ title: err.message, icon: 'none' })
      }
      this.busy = false
    },
  },
}
</script>

<style scoped>
.login-hero { text-align: center; padding: 40rpx 0 30rpx; }
.login-title { font-size: 44rpx; font-weight: 700; color: #14532d; letter-spacing: 4rpx; }
.login-sub { font-size: 24rpx; color: #6b7280; margin-top: 8rpx; }
.login-tabs { display: flex; border-bottom: 1rpx solid #e3e8e3; }
.login-tab { flex: 1; text-align: center; padding: 20rpx 0; color: #4b5563; font-size: 28rpx; border-bottom: 4rpx solid transparent; }
.login-tab.active { color: #166534; font-weight: 600; border-bottom-color: #166534; }
.login-field { margin-bottom: 18rpx; }
.login-btn { margin-top: 8rpx; }
.login-link { text-align: center; color: #166534; font-size: 24rpx; padding: 22rpx 0 0; }
.login-tip { margin-top: 18rpx; line-height: 38rpx; }
.login-question { font-size: 25rpx; color: #374151; padding: 0 0 14rpx; }
</style>
