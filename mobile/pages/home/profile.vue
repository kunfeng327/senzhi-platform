<template>
  <view class="sz-page">
    <view class="sz-card-box">
      <view class="sz-section-title" style="margin-top:0">账号信息</view>
      <view class="sz-kv"><text class="sz-kv-label">用户名</text><text class="sz-kv-value">{{ me.username }}</text></view>
      <view class="sz-kv"><text class="sz-kv-label">角色</text><text class="sz-kv-value">{{ roleNames(me) }}</text></view>
      <view class="sz-tip">角色由系统管理员授权，专家账号须经专家申请审核通过。</view>
    </view>

    <view class="sz-card-box">
      <view class="sz-section-title" style="margin-top:0">基本信息</view>
      <input class="sz-input pf-field" v-model="profile.realName" placeholder="姓名" maxlength="32" />
      <input class="sz-input pf-field" v-model="profile.email" placeholder="邮箱" maxlength="64" />
      <input class="sz-input pf-field" v-model="profile.phone" placeholder="电话" maxlength="20" />
      <view class="sz-btn-primary" @click="saveProfile">保存基本信息</view>
    </view>

    <view class="sz-card-box">
      <view class="sz-section-title" style="margin-top:0">修改登录密码</view>
      <input class="sz-input pf-field" v-model="pwd.oldPassword" type="password" placeholder="原密码" maxlength="32" />
      <input class="sz-input pf-field" v-model="pwd.newPassword" type="password" placeholder="新密码（6-32 位）" maxlength="32" />
      <input class="sz-input pf-field" v-model="pwd.confirm" type="password" placeholder="确认新密码" maxlength="32" />
      <view class="sz-btn-primary" @click="changePassword">修改密码</view>
    </view>

    <view class="sz-card-box">
      <view class="sz-section-title" style="margin-top:0">密保问题（用于忘记密码时重置）</view>
      <input class="sz-input pf-field" v-model="security.securityQuestion" placeholder="安全问题" maxlength="128" />
      <input class="sz-input pf-field" v-model="security.securityAnswer" placeholder="答案" maxlength="64" />
      <view class="sz-btn-primary" @click="saveSecurity">更新密保问题</view>
    </view>
  </view>
</template>

<script>
/**
 * 个人信息：修改本人基本信息、登录密码与密保问题（服务端校验原密码，答案只保存摘要）。
 */
import { get, post } from '../../utils/request.js'
import { getMe, setMe, roleNames } from '../../utils/auth.js'

export default {
  data() {
    return {
      me: getMe(),
      profile: { realName: '', email: '', phone: '' },
      pwd: { oldPassword: '', newPassword: '', confirm: '' },
      security: { securityQuestion: '', securityAnswer: '' },
    }
  },
  onLoad() {
    if (!this.me) {
      uni.reLaunch({ url: '/pages/home/login?redirect=' + encodeURIComponent('/pages/home/profile') })
      return
    }
    this.profile.realName = this.me.realName || ''
    get('/api/auth/detail').then((d) => {
      this.profile.email = d.email || ''
      this.profile.phone = d.phone || ''
      this.security.securityQuestion = d.securityQuestion || ''
    }).catch((err) => uni.showToast({ title: err.message, icon: 'none' }))
  },
  methods: {
    roleNames,
    async submit(url, body, ok) {
      try {
        await post(url, body)
        uni.showToast({ title: ok, icon: 'success' })
        return true
      } catch (err) {
        uni.showToast({ title: err.message, icon: 'none' })
        return false
      }
    },
    async saveProfile() {
      if (!this.profile.realName.trim()) {
        uni.showToast({ title: '请填写姓名', icon: 'none' })
        return
      }
      const ok = await this.submit('/api/auth/profile', this.profile, '基本信息已保存')
      if (ok) setMe(Object.assign({}, this.me, { realName: this.profile.realName.trim() }))
    },
    async changePassword() {
      if (this.pwd.newPassword !== this.pwd.confirm) {
        uni.showToast({ title: '两次输入的新密码不一致', icon: 'none' })
        return
      }
      const ok = await this.submit('/api/auth/password', {
        oldPassword: this.pwd.oldPassword, newPassword: this.pwd.newPassword,
      }, '密码修改成功')
      if (ok) this.pwd = { oldPassword: '', newPassword: '', confirm: '' }
    },
    async saveSecurity() {
      if (!this.security.securityQuestion.trim() || !this.security.securityAnswer.trim()) {
        uni.showToast({ title: '请填写安全问题和答案', icon: 'none' })
        return
      }
      const ok = await this.submit('/api/auth/security', this.security, '密保问题已更新')
      if (ok) this.security.securityAnswer = ''
    },
  },
}
</script>

<style scoped>
.pf-field { margin-bottom: 16rpx; }
</style>
