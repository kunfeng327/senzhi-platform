<template>
  <view class="sz-page">
    <view v-if="error" class="sz-tip">{{ error }}</view>

    <template v-if="task">
      <view class="sz-card-box">
        <view class="sz-title">{{ task.goal }}</view>
        <view class="sz-row sz-muted"><text class="tk-no">{{ task.task_no }}</text><sz-badge :value="task.status" /></view>
        <view class="sz-section-title">基本信息</view>
        <view class="sz-kv"><text class="sz-kv-label">作业区</text><text class="sz-kv-value">{{ task.area_name }}{{ task.zone_name ? ' / ' + task.zone_name : '' }}</text></view>
        <view class="sz-kv"><text class="sz-kv-label">所属项目</text><text class="sz-kv-value">{{ task.project_name || '—' }}</text></view>
        <view class="sz-kv"><text class="sz-kv-label">负责人</text><text class="sz-kv-value">{{ task.leader_name || '—' }}</text></view>
        <view class="sz-kv"><text class="sz-kv-label">执行人</text><text class="sz-kv-value">{{ task.executor_name || '未指定' }}</text></view>
        <view class="sz-kv"><text class="sz-kv-label">起止时间</text><text class="sz-kv-value">{{ fmtDate(task.start_time, false) }} ~ {{ fmtDate(task.end_time, false) }}</text></view>
        <view class="sz-kv"><text class="sz-kv-label">作业要求</text><text class="sz-kv-value">{{ task.material_requirement || '—' }}</text></view>
        <view class="sz-kv"><text class="sz-kv-label">核验进度</text><text class="sz-kv-value">{{ task.arrived_points }} / {{ task.planned_points }} 个点位（{{ task.progress_percent }}%）</text></view>
        <view v-if="task.reject_reason" class="sz-tip">退回原因：{{ task.reject_reason }}</view>
        <view v-if="task.cancel_reason" class="sz-muted">取消原因：{{ task.cancel_reason }}</view>
      </view>

      <view class="sz-card-box">
        <view class="sz-section-title">操作</view>
        <view class="tk-ops">
          <view v-for="b in buttons" :key="b.name" class="sz-btn-outline" :class="{ disabled: !!b.reason }"
                @click="runButton(b)">{{ b.title }}</view>
        </view>
        <view v-for="b in blocked" :key="'tip-' + b.name" class="sz-muted">「{{ b.title }}」不可用：{{ b.reason }}</view>
      </view>

      <!-- 到达核验：设备 GPS 定位或手工输入坐标 -->
      <view v-if="canCheckin" class="sz-card-box">
        <view class="sz-section-title">到达核验打卡</view>
        <view class="sz-kv"><text class="sz-kv-label">计划点位</text>
          <picker class="tk-flex" mode="selector" :range="points" range-key="name" :value="form.pointIndex"
                  @change="form.pointIndex = Number($event.detail.value)">
            <view class="sz-input sz-picker">{{ currentPoint ? currentPoint.name + '（到达半径 ' + currentPoint.arrive_radius + ' 米）' : '请选择点位' }} ▾</view>
          </picker>
        </view>
        <view class="sz-row">
          <input class="sz-input tk-flex" type="digit" v-model="form.lng" placeholder="经度 longitude" />
          <input class="sz-input tk-flex" type="digit" v-model="form.lat" placeholder="纬度 latitude" />
        </view>
        <view class="sz-row">
          <input class="sz-input tk-flex" type="digit" v-model="form.accuracy" placeholder="定位精度（米）" />
          <picker class="tk-flex" mode="selector" :range="sources" range-key="label" :value="sourceIndex"
                  @change="form.source = sources[Number($event.detail.value)].value">
            <view class="sz-input sz-picker">{{ sourceLabel }} ▾</view>
          </picker>
        </view>
        <view class="sz-btn-outline" @click="locate">使用设备 GPS 定位</view>
        <view class="sz-btn-primary tk-submit" @click="submitCheckin">{{ form.submitting ? '核验中…' : '核验到达' }}</view>
        <view class="sz-muted">定位精度须不超过 50 米；与点位距离不超过到达半径才算到达；30 分钟内同一点位重复打卡按重复处理。手工输入坐标时请把位置来源选为“手工输入”。</view>
        <view v-if="form.result" class="sz-tip">{{ form.result }}</view>
      </view>

      <view class="sz-card-box">
        <view class="sz-section-title">计划点位</view>
        <view v-if="!points.length" class="sz-muted">暂无计划点位</view>
        <view v-for="p in task.points" :key="p.id" class="sz-kv">
          <text class="sz-kv-label">{{ p.seq }}. {{ p.name }}</text>
          <text class="sz-kv-value">{{ typeOf(p.point_type) }} · {{ p.longitude === null || p.longitude === undefined ? '样线' : fmtLngLat(p.longitude, p.latitude) }}
            · 到达 {{ p.arrived_count }}/{{ needVisits(p) }}</text>
        </view>
      </view>

      <view class="sz-card-box">
        <view class="sz-section-title">打卡记录（{{ visits.length }}）</view>
        <view v-if="!visits.length" class="sz-muted">暂无打卡记录</view>
        <view v-for="v in visits" :key="v.id" class="sz-kv">
          <text class="sz-kv-label">{{ v.point_name }}</text>
          <text class="sz-kv-value">{{ v.user_name }} · {{ fmtDate(v.located_at || v.created_at) }} · 距离 {{ v.distance_m }} 米
            · {{ v.arrived === 1 ? '到达' : '超出范围' }}</text>
        </view>
      </view>

      <view class="sz-card-box">
        <view class="sz-section-title">验收历史</view>
        <view v-if="!task.acceptances || !task.acceptances.length" class="sz-muted">暂无验收记录</view>
        <view v-for="a in task.acceptances" :key="a.id" class="sz-kv">
          <text class="sz-kv-label">{{ a.conclusion === 'PASS' ? '通过' : '退回' }}</text>
          <text class="sz-kv-value">{{ a.reviewer_name }} · {{ fmtDate(a.created_at) }}{{ a.opinion ? ' · ' + a.opinion : '' }}</text>
        </view>
      </view>
    </template>
  </view>
</template>

<script>
/**
 * 调查任务详情（移动端）：开始、提交验收、GPS 定位打卡、管理者发布/验收/取消。
 * onShow 刷新；离线或弱网时请求失败给出明确提示。
 */
import { get, post } from '../../utils/request.js'
import { fmtDate, fmtLngLat, confirm, toast } from '../../utils/format.js'

const POINT_TYPE = { VISIT: '走查点', TAKEOFF: '起降点', LINE: '样线' }

function now() {
  const d = new Date()
  const pad = (n) => (n < 10 ? '0' + n : String(n))
  return d.getFullYear() + '-' + pad(d.getMonth() + 1) + '-' + pad(d.getDate()) + ' '
    + pad(d.getHours()) + ':' + pad(d.getMinutes()) + ':' + pad(d.getSeconds())
}

export default {
  data() {
    return {
      id: null,
      task: null,
      visits: [],
      error: '',
      actions: {},
      form: { pointIndex: 0, lng: '', lat: '', accuracy: '', source: 'GPS', locatedAt: '', submitting: false, result: '' },
      sources: [{ value: 'GPS', label: 'GPS/系统定位' }, { value: 'MAP', label: '地图选点' }, { value: 'MANUAL', label: '手工输入' }],
    }
  },
  computed: {
    /** 有坐标的计划点位才能打卡 */
    points() {
      return ((this.task && this.task.points) || []).filter((p) => p.longitude !== null && p.longitude !== undefined)
    },
    currentPoint() {
      return this.points[this.form.pointIndex] || null
    },
    sourceIndex() {
      return Math.max(0, this.sources.findIndex((s) => s.value === this.form.source))
    },
    sourceLabel() {
      const hit = this.sources.find((s) => s.value === this.form.source)
      return hit ? hit.label : 'GPS/系统定位'
    },
    canCheckin() {
      return this.actions.checkin === null && this.points.length > 0
    },
    /** 操作按钮：reason 为空表示可执行，否则为不可执行的原因 */
    buttons() {
      const a = this.actions
      const t = this.task || {}
      const out = [
        { name: 'start', title: '开始任务', reason: a.start === undefined ? '加载中' : a.start, run: () => this.send('/start', {}, '任务已开始') },
        { name: 'submit', title: '提交验收', reason: a.submit, run: () => this.send('/submit', {}, '已提交验收', '确定提交验收吗？') },
        { name: 'publish', title: '下发任务', reason: a.publish, run: () => this.send('/publish', {}, '任务已下发', '确定下发该任务吗？') },
        { name: 'accept', title: '验收通过 / 退回', reason: a.accept, run: () => uni.navigateTo({ url: '/pages/task/acceptance?id=' + this.id }) },
        { name: 'cancel', title: '取消任务', reason: a.cancel, run: () => this.cancel() },
      ]
      return out
    },
    blocked() {
      return this.buttons.filter((b) => !!b.reason)
    },
  },
  onLoad(options) {
    this.id = options.id
    this.autoCheckin = options.checkin === '1'
  },
  onShow() {
    this.load()
  },
  methods: {
    fmtDate,
    fmtLngLat,
    typeOf(v) {
      return POINT_TYPE[v] || v
    },
    /** 应到次数：必到点至少 1 次，实际打卡更多时以打卡次数为准 */
    needVisits(p) {
      return Math.max(Number(p.must_arrive) === 1 ? 1 : 0, Number(p.visit_count) || 0)
    },
    async load() {
      if (!this.id) {
        this.error = '缺少任务编号'
        return
      }
      try {
        const [task, visits] = await Promise.all([
          get('/api/tasks/' + this.id),
          get('/api/tasks/' + this.id + '/checkins'),
        ])
        this.task = task
        this.actions = task.actions || {}
        this.visits = visits
        this.error = ''
        if (!this.currentPoint) this.form.pointIndex = 0
      } catch (err) {
        this.error = '任务加载失败：' + err.message
      }
    },
    runButton(b) {
      if (b.reason) {
        uni.showModal({ title: b.title + '不可用', content: String(b.reason), showCancel: false })
        return
      }
      b.run()
    },
    async send(path, body, message, question) {
      if (question && !(await confirm(question))) return
      try {
        await post('/api/tasks/' + this.id + path, body)
        toast(message)
        this.load()
      } catch (err) {
        uni.showModal({ title: '操作失败', content: err.message, showCancel: false })
      }
    },
    cancel() {
      uni.showModal({
        title: '取消任务',
        content: '确定取消任务「' + (this.task && this.task.goal) + '」吗？',
        editable: true,
        placeholderText: '请填写取消原因',
        success: (res) => {
          if (res.confirm) this.send('/cancel', { reason: res.content || '' }, '任务已取消')
        },
      })
    },
    /** 设备定位：保存经纬度、精度与定位时间；失败时说明原因并保留已填内容 */
    locate() {
      uni.showLoading({ title: '正在定位…' })
      uni.getLocation({
        type: 'wgs84',
        isHighAccuracy: true,
        success: (res) => {
          uni.hideLoading()
          this.form.lng = String(Number(res.longitude.toFixed(6)))
          this.form.lat = String(Number(res.latitude.toFixed(6)))
          this.form.accuracy = String(Math.round(res.accuracy * 10) / 10)
          this.form.source = 'GPS'
          this.form.locatedAt = now()
        },
        fail: (err) => {
          uni.hideLoading()
          uni.showModal({
            title: '定位失败',
            content: '原因：' + ((err && err.errMsg) || '未知错误') + '。请到开阔处重试，或手工输入坐标并把位置来源选为“手工输入”。',
            showCancel: false,
          })
        },
      })
    },
    async submitCheckin() {
      if (this.form.submitting) return
      const lng = Number(this.form.lng)
      const lat = Number(this.form.lat)
      const accuracy = Number(this.form.accuracy)
      if (!this.currentPoint) {
        toast('该任务还没有带坐标的计划点位，无法打卡', 'error')
        return
      }
      if (this.form.lng === '' || this.form.lat === '' || isNaN(lng) || isNaN(lat)) {
        toast('请先 GPS 定位或填写经纬度', 'error')
        return
      }
      if (this.form.accuracy === '' || isNaN(accuracy) || accuracy <= 0) {
        toast('请填写定位精度（米）', 'error')
        return
      }
      this.form.submitting = true
      this.form.result = ''
      try {
        const record = await post('/api/tasks/' + this.id + '/checkin', {
          pointId: this.currentPoint.id,
          longitude: lng,
          latitude: lat,
          accuracyM: accuracy,
          locatedAt: this.form.locatedAt || now(),
          locationSource: this.form.source,
          manualReason: this.form.source === 'MANUAL' ? '移动端手工输入坐标' : null,
        })
        this.form.result = '到达核验通过：距点位「' + this.currentPoint.name + '」' + record.distance_m + ' 米'
        toast('到达核验通过')
        this.load()
      } catch (err) {
        // 409：精度不足、超出范围（已记录）、30 分钟内重复打卡，原因由服务端给出
        this.form.result = err.message
        uni.showModal({ title: '未通过到达核验', content: err.message, showCancel: false })
        this.load()
      }
      this.form.submitting = false
    },
  },
}
</script>

<style scoped>
.tk-no { margin-right: 12rpx; }
.tk-flex { flex: 1; margin-right: 14rpx; }
.tk-ops { display: flex; flex-wrap: wrap; }
.tk-ops > view { margin: 0 12rpx 12rpx 0; }
.tk-submit { margin-top: 20rpx; }
.disabled { opacity: 0.5; }
</style>
