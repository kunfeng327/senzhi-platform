<template>
  <view class="sz-page">
    <view v-if="!canAccept" class="sz-tip">仅系统管理员或单位管理者可以进行成果验收。</view>
    <sz-list v-else-if="!task" ref="list" :config="cfg" @detail="openDetail" @action="onAction" />

    <!-- 验收表单：核验记录、结论、意见 -->
    <template v-if="task">
      <view class="sz-card-box">
        <view class="sz-title">{{ task.goal }}</view>
        <view class="sz-muted">{{ task.task_no }} · {{ task.area_name }}{{ task.zone_name ? ' / ' + task.zone_name : '' }}</view>
        <view class="sz-kv"><text class="sz-kv-label">负责人 / 执行人</text><text class="sz-kv-value">{{ task.leader_name || '—' }} / {{ task.executor_name || '—' }}</text></view>
        <view class="sz-kv"><text class="sz-kv-label">核验进度</text><text class="sz-kv-value">{{ task.arrived_points }} / {{ task.planned_points }} 个点位，打卡 {{ visits.length }} 次（到达 {{ arrivedCount }} 次）</text></view>
      </view>

      <view class="sz-card-box">
        <view class="sz-section-title">打卡记录</view>
        <view v-if="!visits.length" class="sz-muted">暂无打卡记录</view>
        <view v-for="v in visits" :key="v.id" class="sz-kv">
          <text class="sz-kv-label">{{ v.point_name }}</text>
          <text class="sz-kv-value">{{ v.user_name }} · {{ fmtDate(v.located_at || v.created_at) }} · 距离 {{ v.distance_m }} 米
            · 精度 {{ v.accuracy_m }} 米 · {{ v.arrived === 1 ? '到达' : '超出范围' }}</text>
        </view>
      </view>

      <view class="sz-card-box">
        <view class="sz-section-title">验收结论</view>
        <radio-group class="ac-radios" @change="conclusion = $event.detail.value">
          <label class="ac-radio"><radio value="ACCEPT" :checked="conclusion === 'ACCEPT'" color="#166534" />通过</label>
          <label class="ac-radio"><radio value="REJECT" :checked="conclusion === 'REJECT'" color="#166534" />退回补正</label>
        </radio-group>
        <textarea class="sz-textarea" v-model="opinion" :maxlength="1000" :placeholder="conclusion === 'REJECT' ? '退回原因（必填），说明需要补正的内容' : '验收意见（可选）'" />
        <view class="sz-btn-primary ac-submit" @click="submit">{{ submitting ? '提交中…' : '提交验收' }}</view>
        <view class="sz-btn-outline ac-submit" @click="back">返回列表</view>
      </view>
    </template>
  </view>
</template>

<script>
/**
 * 成果验收（移动端）：待验收任务列表 → 验收表单（核验记录、结论、意见）。
 * 带 ?id= 进入时直接打开该任务的验收表单。onShow 刷新。
 */
import { get, post } from '../../utils/request.js'
import { isAdmin, hasRole } from '../../utils/auth.js'
import { fmtDate, confirm, toast } from '../../utils/format.js'

export default {
  data() {
    return {
      canAccept: isAdmin() || hasRole('ORG_MANAGER'),
      task: null,
      visits: [],
      conclusion: 'ACCEPT',
      opinion: '',
      submitting: false,
      cfg: {
        api: '/api/tasks/acceptance/pending',
        titleKey: 'goal',
        badgeKey: 'status',
        typeLabel: '任务',
        canDelete: false,
        columns: [
          { key: 'task_no', title: '编号' },
          { key: 'area_name', title: '作业区' },
          { key: 'leader_name', title: '负责人' },
          { key: 'arrived_points', title: '核验进度', render: (v, row) => v + ' / ' + row.planned_points + ' 个点位，打卡 ' + row.visit_count + ' 次' },
        ],
        actions: [{ name: 'accept', title: '验收' }],
      },
    }
  },
  computed: {
    arrivedCount() {
      return this.visits.filter((v) => v.arrived === 1).length
    },
  },
  onLoad(options) {
    if (options.id) this.open(options.id)
  },
  onShow() {
    // 从详情页返回列表时刷新
    if (!this.task && this.$refs.list) this.$refs.list.reload()
  },
  methods: {
    fmtDate,
    openDetail(row) {
      uni.navigateTo({ url: '/pages/task/detail?id=' + row.id })
    },
    onAction(name, row) {
      this.open(row.id)
    },
    async open(id) {
      try {
        const [task, visits] = await Promise.all([
          get('/api/tasks/' + id),
          get('/api/tasks/' + id + '/checkins'),
        ])
        this.task = task
        this.visits = visits
        this.conclusion = 'ACCEPT'
        this.opinion = ''
      } catch (err) {
        uni.showModal({ title: '加载失败', content: err.message, showCancel: false })
      }
    },
    back() {
      this.task = null
      this.visits = []
      if (this.$refs.list) this.$refs.list.reload()
    },
    async submit() {
      if (this.submitting) return
      const opinion = this.opinion.trim()
      if (this.conclusion === 'REJECT' && !opinion) {
        toast('退回任务必须填写验收意见', 'error')
        return
      }
      if (!(await confirm(this.conclusion === 'ACCEPT' ? '确定验收通过吗？' : '确定退回该任务吗？'))) return
      this.submitting = true
      try {
        await post('/api/tasks/' + this.task.id + '/accept', { conclusion: this.conclusion, opinion })
        toast(this.conclusion === 'ACCEPT' ? '验收通过' : '已退回任务')
        this.back()
      } catch (err) {
        uni.showModal({ title: '验收失败', content: err.message, showCancel: false })
      }
      this.submitting = false
    },
  },
}
</script>

<style scoped>
.ac-radios { display: flex; margin-bottom: 16rpx; }
.ac-radio { display: flex; align-items: center; min-height: 68rpx; margin-right: 40rpx; font-size: 28rpx; }
.ac-submit { margin-top: 20rpx; }
</style>
