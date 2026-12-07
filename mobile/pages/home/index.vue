<template>
  <view class="sz-page">
    <!-- 顶部横幅：平台统计 -->
    <view class="home-hero">
      <view class="home-hero-title">森知 · 野生动植物识别与知识服务平台</view>
      <view class="home-hero-sub">识图知音 · 物种图鉴 · 专家复核 · 野外调查</view>
      <view class="home-stats">
        <view class="home-stat"><text class="v">{{ stats.species_count }}</text><text class="t">物种</text></view>
        <view class="home-stat"><text class="v">{{ stats.sample_count }}</text><text class="t">样本</text></view>
        <view class="home-stat"><text class="v">{{ stats.observation_count }}</text><text class="t">观察记录</text></view>
        <view class="home-stat"><text class="v">{{ stats.post_count }}</text><text class="t">社区分享</text></view>
      </view>
    </view>

    <!-- 功能入口：按登录状态与角色显示 -->
    <view class="home-entries">
      <view v-for="e in entries" :key="e.path" class="home-entry" @click="go(e.path)">
        <text class="home-entry-name">{{ e.title }}</text>
        <text class="home-entry-desc">{{ e.desc }}</text>
      </view>
    </view>

    <!-- 推荐物种 -->
    <view class="sz-section-title">推荐物种</view>
    <scroll-view v-if="species.length" scroll-x class="home-scroll">
      <view class="home-sp-row">
        <view v-for="s in species" :key="s.id" class="home-sp" @click="openSpecies(s.id)">
          <image class="home-sp-img" :src="imageOf(s)" mode="aspectFill" />
          <text class="home-sp-name">{{ s.name }}</text>
          <text class="home-sp-sci">{{ s.scientific_name }}</text>
        </view>
      </view>
    </scroll-view>
    <view v-else class="sz-empty">暂无数据</view>

    <!-- 平台公告 -->
    <view class="sz-section-title">平台公告</view>
    <view class="sz-card-box">
      <view v-if="!announcements.length" class="sz-muted">暂无数据</view>
      <view v-for="a in announcements" :key="a.id" class="home-li" @click="showAnnouncement(a)">
        <view class="home-li-title">{{ a.title }}</view>
        <view class="sz-muted">{{ fmtDate(a.published_at, false) }}</view>
      </view>
    </view>

    <!-- 最新公开观察记录：只显示行政区 -->
    <view class="sz-section-title">最新公开观察记录</view>
    <view class="sz-card-box">
      <view v-if="!observations.length" class="sz-muted">暂无数据</view>
      <view v-for="o in observations" :key="o.id" class="home-li">
        <view class="home-li-title">{{ o.species_name }} · 数量 {{ o.quantity }}</view>
        <view class="sz-muted">{{ fmtDate(o.observe_date, false) }} · {{ o.region || '位置未公开' }}<text v-if="o.behavior"> · {{ o.behavior }}</text></view>
      </view>
      <view class="sz-muted" style="margin-top:10rpx">公开记录只显示行政区，精确位置仅对有权限的用户开放。</view>
    </view>

    <!-- 社区最新分享 -->
    <view class="sz-section-title">社区最新分享</view>
    <view class="sz-card-box">
      <view v-if="!posts.length" class="sz-muted">暂无数据</view>
      <view v-for="p in posts" :key="p.id" class="home-li" @click="openPost(p.id)">
        <view class="home-li-title">{{ p.title }}</view>
        <view class="sz-muted">{{ categoryOf(p.category) }} · {{ p.real_name || '匿名用户' }} · {{ fmtDate(p.published_at) }}</view>
      </view>
    </view>

    <!-- 已公开的专家问答 -->
    <view class="sz-section-title">已公开的专家问答</view>
    <view class="sz-card-box">
      <view v-if="!questions.length" class="sz-muted">暂无数据</view>
      <view v-for="q in questions" :key="q.id" class="home-li" @click="go('/pages/expert/question?id=' + q.id)">
        <view class="home-li-title">{{ q.title }}</view>
        <view class="sz-muted">{{ q.direction || '综合' }} · {{ q.real_name || '匿名用户' }}</view>
      </view>
    </view>
    <view class="home-bottom">森知平台 · 数据来自平台用户共同记录</view>
  </view>
</template>

<script>
/**
 * 移动端首页（tabBar 页）：统计、功能入口、推荐物种、公告、公开观察记录、社区分享与公开问答。
 * 数据来自 /api/home/portal，游客可访问；需要登录的入口在未登录时先跳转登录页。
 */
import { get } from '../../utils/request.js'
import { isLogin, hasRole, isAdmin } from '../../utils/auth.js'
import { fmtDate } from '../../utils/format.js'

export default {
  data() {
    return {
      stats: {},
      species: [],
      announcements: [],
      observations: [],
      posts: [],
      questions: [],
    }
  },
  computed: {
    entries() {
      const login = isLogin()
      const manager = hasRole('ORG_MANAGER') || isAdmin()
      const worker = hasRole('WORKER') || manager
      const expert = hasRole('EXPERT') || isAdmin()
      return [
        { title: '物种图鉴', desc: '分类树与物种档案', path: '/pages/species/index', show: true },
        { title: '识图·知音', desc: '照片与声音识别', path: '/pages/identify/index', show: true },
        { title: '观察记录', desc: '我的野外记录', path: '/pages/identify/observations', show: true },
        { title: '知道问答', desc: '平台知识问答', path: '/pages/qa/index', show: true },
        { title: '专家问答', desc: '向专家提问', path: '/pages/expert/index', show: true },
        { title: '样本库', desc: '图像与声音样本', path: '/pages/species/samples', show: true },
        { title: '调查任务', desc: '任务与现场采集', path: '/pages/task/index', show: worker },
        { title: '作业区', desc: '本单位作业区', path: '/pages/area/areas', show: worker },
        { title: '专家工作台', desc: '问答与复核', path: '/pages/expert/questions', show: expert },
        { title: '个人资料', desc: '资料与密码', path: '/pages/home/profile', show: login },
      ].filter((e) => e.show)
    },
  },
  onShow() {
    this.load()
  },
  onPullDownRefresh() {
    this.load().finally(() => uni.stopPullDownRefresh())
  },
  methods: {
    fmtDate,
    imageOf(s) {
      return s.image_url || '/static/species-placeholder.svg'
    },
    categoryOf(c) {
      return { NOTE: '观察笔记', SCIENCE: '科普分享', ID_HELP: '求鉴定' }[c] || '分享'
    },
    async load() {
      try {
        const data = await get('/api/home/portal')
        this.stats = data.stats || {}
        this.species = data.species || []
        this.announcements = data.announcements || []
        this.observations = data.observations || []
        this.posts = data.posts || []
        this.questions = data.questions || []
      } catch (err) {
        uni.showToast({ title: err.message, icon: 'none' })
      }
    },
    /** 需要登录的页面：未登录时先登录再回跳 */
    go(path) {
      const needLogin = ['/pages/identify/', '/pages/task/', '/pages/area/', '/pages/home/profile',
        '/pages/expert/questions'].some((p) => path.indexOf(p) === 0)
      if (needLogin && !isLogin()) {
        uni.navigateTo({ url: '/pages/home/login?redirect=' + encodeURIComponent(path) })
        return
      }
      uni.navigateTo({ url: path, fail: () => uni.switchTab({ url: path }) })
    },
    openSpecies(id) {
      uni.navigateTo({ url: '/pages/species/detail?id=' + id })
    },
    openPost(id) {
      uni.navigateTo({ url: '/pages/community/detail?id=' + id })
    },
    showAnnouncement(a) {
      uni.showModal({ title: a.title, content: a.content, showCancel: false })
    },
  },
}
</script>

<style scoped>
.home-hero {
  border-radius: 22rpx;
  padding: 30rpx 28rpx;
  color: #fff;
  background: linear-gradient(135deg, #14532d, #166534 60%, #15803d);
}
.home-hero-title { font-size: 34rpx; font-weight: 700; }
.home-hero-sub { font-size: 24rpx; opacity: 0.9; margin-top: 8rpx; }
.home-stats { display: flex; margin-top: 22rpx; }
.home-stat { flex: 1; text-align: center; }
.home-stat .v { display: block; font-size: 34rpx; font-weight: 700; }
.home-stat .t { display: block; font-size: 22rpx; opacity: 0.9; }
.home-entries { display: flex; flex-wrap: wrap; margin-top: 16rpx; }
.home-entry {
  width: calc(25% - 14rpx);
  margin: 7rpx;
  min-height: 128rpx;
  background: #fff;
  border-radius: 16rpx;
  padding: 18rpx 10rpx;
  box-sizing: border-box;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
}
.home-entry-name { font-size: 27rpx; font-weight: 600; color: #1f2937; }
.home-entry-desc { font-size: 20rpx; color: #9ca3af; margin-top: 6rpx; text-align: center; }
.home-scroll { white-space: nowrap; }
.home-sp-row { display: inline-flex; }
.home-sp { width: 220rpx; margin-right: 16rpx; background: #fff; border-radius: 16rpx; overflow: hidden; padding-bottom: 12rpx; }
.home-sp-img { width: 220rpx; height: 150rpx; display: block; background: #f0fdf4; }
.home-sp-name { display: block; font-size: 27rpx; font-weight: 600; padding: 8rpx 12rpx 0; }
.home-sp-sci { display: block; font-size: 21rpx; color: #6b7280; font-style: italic; padding: 0 12rpx; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.home-li { padding: 14rpx 0; border-bottom: 1rpx dashed #e3e8e3; }
.home-li:last-child { border-bottom: 0; }
.home-li-title { font-size: 28rpx; color: #1f2937; margin-bottom: 4rpx; }
.home-bottom { text-align: center; color: #9ca3af; font-size: 22rpx; padding: 30rpx 0; }
</style>
