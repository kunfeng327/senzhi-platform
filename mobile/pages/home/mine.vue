<template>
  <view class="sz-page">
    <!-- 用户信息 -->
    <view class="mine-head" @click="go('/pages/home/profile')">
      <view class="mine-avatar">{{ avatarText }}</view>
      <view class="mine-info">
        <view class="mine-name">{{ me ? (me.realName || me.username) : '未登录' }}</view>
        <view class="sz-muted" v-if="me">{{ roleNames(me) }}</view>
        <view class="sz-muted" v-else>点击登录后使用识图、观察记录等功能</view>
      </view>
      <view class="mine-arrow">›</view>
    </view>

    <!-- 功能列表 -->
    <view class="sz-card-box mine-list">
      <view v-for="g in groups" :key="g.title" class="mine-group">
        <view class="sz-section-title">{{ g.title }}</view>
        <view v-for="e in g.items" :key="e.path" class="mine-item" @click="go(e.path)">
          <text class="mine-item-title">{{ e.title }}</text>
          <text class="mine-item-desc">{{ e.desc }}</text>
          <text class="mine-arrow">›</text>
        </view>
      </view>
    </view>

    <view v-if="me" class="sz-btn-primary mine-logout" @click="logout">退出系统</view>
    <view class="sz-muted mine-foot">森知 · 野生动植物识别与知识服务平台</view>
  </view>
</template>

<script>
/**
 * 我的（tabBar 页）：账号信息与按角色显示的功能入口。
 */
import { getMe, setMe, hasRole, isAdmin, logout as doLogout, roleNames } from '../../utils/auth.js'

export default {
  data() {
    return { me: null }
  },
  computed: {
    avatarText() {
      return this.me ? (this.me.realName || this.me.username || '?').substring(0, 1) : '?'
    },
    groups() {
      const me = this.me
      if (!me) return []
      const worker = hasRole('WORKER') || hasRole('ORG_MANAGER') || isAdmin()
      const expert = hasRole('EXPERT') || isAdmin()
      const manager = hasRole('ORG_MANAGER') || isAdmin()
      return [
        { title: '我的记录', items: [
          { title: '识图·知音', desc: '识别任务与候选结果', path: '/pages/identify/index' },
          { title: '观察记录', desc: '野外记录与专家复核', path: '/pages/identify/observations' },
          { title: '我的样本', desc: '本人上传的样本', path: '/pages/species/samples' },
          { title: '我的收藏', desc: '收藏的物种', path: '/pages/species/favorites' },
        ] },
        { title: '交流与问答', items: [
          { title: '我的分享', desc: '社区帖子与审核状态', path: '/pages/community/mine' },
          { title: '我的提问', desc: '向专家提出的问题', path: '/pages/expert/mine' },
          { title: '站内通知', desc: '复核、答复与审核通知', path: '/pages/expert/notifications' },
          { title: '专家申请', desc: '申请成为平台专家', path: '/pages/expert/apply' },
        ] },
        { title: '野外作业', items: worker ? [
          { title: '我的任务', desc: '参与的调查任务', path: '/pages/task/my' },
          { title: '调查任务', desc: '任务列表', path: '/pages/task/index' },
          { title: '作业区', desc: '本单位作业区与分区', path: '/pages/area/areas' },
        ] : [] },
        { title: '专家与管理', items: [].concat(
          expert ? [{ title: '专家工作台', desc: '待接收问题与待复核', path: '/pages/expert/questions' }] : [],
          manager ? [
            { title: '账号与权限', desc: '成员账号与角色', path: '/pages/auth/users' },
            { title: '成果验收', desc: '待验收的调查任务', path: '/pages/task/acceptance' },
          ] : [],
          isAdmin() ? [
            { title: '知识维护', desc: '物种、分类与知识关系', path: '/pages/species/admin' },
            { title: '内容审核', desc: '帖子、举报与评论', path: '/pages/community/review' },
            { title: '数据概览', desc: '平台统计', path: '/pages/statistics/overview' },
            { title: '操作日志', desc: '系统操作记录', path: '/pages/auth/logs' },
          ] : [],
          [{ title: '文件管理', desc: '本人上传的文件', path: '/pages/auth/files' }],
        ) },
      ].filter((g) => g.items.length)
    },
  },
  onShow() {
    this.me = getMe()
  },
  methods: {
    roleNames,
    go(path) {
      if (path === '/pages/home/profile' && !this.me) {
        uni.navigateTo({ url: '/pages/home/login' })
        return
      }
      uni.navigateTo({ url: path })
    },
    async logout() {
      const ok = await new Promise((resolve) => uni.showModal({
        title: '请确认', content: '确定退出系统吗？', success: (res) => resolve(!!res.confirm),
      }))
      if (!ok) return
      await doLogout()
      setMe(null)
      this.me = null
      uni.showToast({ title: '已退出', icon: 'success' })
    },
  },
}
</script>

<style scoped>
.mine-head {
  display: flex;
  align-items: center;
  background: linear-gradient(135deg, #14532d, #166534);
  color: #fff;
  border-radius: 22rpx;
  padding: 34rpx 28rpx;
}
.mine-avatar {
  width: 104rpx;
  height: 104rpx;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.2);
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 44rpx;
  font-weight: 700;
  margin-right: 22rpx;
}
.mine-info { flex: 1; }
.mine-name { font-size: 34rpx; font-weight: 700; }
.mine-head .sz-muted { color: rgba(255, 255, 255, 0.82); }
.mine-arrow { font-size: 40rpx; color: #c4c4c4; }
.mine-head .mine-arrow { color: rgba(255, 255, 255, 0.7); }
.mine-list { padding: 6rpx 24rpx; }
.mine-group:first-child .sz-section-title { margin-top: 16rpx; }
.mine-item {
  display: flex;
  align-items: center;
  min-height: 88rpx;
  border-bottom: 1rpx solid #f0f2f0;
}
.mine-item:last-child { border-bottom: 0; }
.mine-item-title { font-size: 28rpx; color: #1f2937; width: 200rpx; }
.mine-item-desc { flex: 1; font-size: 24rpx; color: #9ca3af; }
.mine-logout { margin: 26rpx 0 10rpx; text-align: center; background: #fff; color: #dc2626; border: 1rpx solid #fecaca; }
.mine-foot { text-align: center; padding: 30rpx 0; }
</style>
