<template>
  <view v-if="detail" class="sz-page">
    <!-- 基本信息 -->
    <view class="sz-card-box">
      <view class="sz-title">{{ detail.name }} <sz-badge :value="detail.status" /></view>
      <view class="sz-muted">{{ detail.area_no || '' }}{{ detail.fuzzed ? ' · 位置已模糊化' : '' }}</view>
      <view v-if="detail.fuzzed" class="sz-tip">详细位置仅对作业区所属单位成员与系统管理员开放。当前显示行政区与模糊化中心（坐标保留 2 位小数）。</view>
      <view class="sz-kv"><text class="sz-kv-label">行政区</text><text class="sz-kv-value">{{ detail.region || '—' }}</text></view>
      <view class="sz-kv"><text class="sz-kv-label">生境</text><text class="sz-kv-value">{{ detail.habitat || '—' }}</text></view>
      <view class="sz-kv"><text class="sz-kv-label">重点动植物</text><text class="sz-kv-value">{{ detail.key_species || '—' }}</text></view>
      <view class="sz-kv"><text class="sz-kv-label">中心点</text><text class="sz-kv-value">{{ fmtLngLat(detail.center_lng, detail.center_lat) }}</text></view>
      <view v-if="!detail.fuzzed" class="sz-kv"><text class="sz-kv-label">所属单位</text><text class="sz-kv-value">{{ detail.org_name || detail.org_id }}</text></view>
      <view v-if="!detail.fuzzed" class="sz-kv"><text class="sz-kv-label">负责人</text><text class="sz-kv-value">{{ detail.manager_name || '—' }}</text></view>
      <view v-if="!detail.fuzzed" class="sz-kv"><text class="sz-kv-label">说明</text><text class="sz-kv-value">{{ detail.description || '—' }}</text></view>
      <view v-if="!detail.fuzzed" class="sz-kv"><text class="sz-kv-label">边界</text><text class="sz-kv-value">{{ typeText(detail.boundary_type) }} · 第 {{ detail.boundary_version }} 版</text></view>
    </view>

    <template v-if="!detail.fuzzed">
      <!-- 地图：作业区边界（可编辑）+ 分区轮廓 + 预览的历史版本 -->
      <view class="sz-card-box">
        <view class="sz-section-title">空间范围</view>
        <view class="sz-muted">{{ editingBoundary ? '拖动顶点 / 圆心 / 圆周手柄调整边界' : '绿色为作业区边界，紫色线为分区轮廓' }}</view>
        <view v-if="preview" class="sz-tip">正在预览第 {{ previewVersion }} 版边界。<text class="sz-link" @click="clearPreview">返回当前边界</text></view>
        <sz-map :mode="editingBoundary ? editMode : 'view'" :value="mapValue" :lines="zoneLines" :modes="editModes" height="640rpx" @change="onBoundaryChange" />
        <view v-if="detail.can_manage" class="sz-ops">
          <template v-if="!editingBoundary">
            <view class="sz-btn-primary" @click="startEdit">编辑边界</view>
            <view class="sz-btn-outline" @click="openInfoForm">编辑信息</view>
          </template>
          <template v-else>
            <view class="sz-btn-primary" @click="saveBoundary">保存边界（生成新版本）</view>
            <view class="sz-btn-outline" @click="cancelEdit">放弃修改</view>
          </template>
        </view>
      </view>

      <!-- 作业分区 -->
      <view class="sz-card-box">
        <view class="sz-section-title">作业分区（{{ detail.zone_count }} 个启用）</view>
        <view v-if="detail.can_manage" class="sz-btn-primary sz-add" @click="openZoneForm(null)">新增分区</view>
        <view v-if="!detail.zones.length" class="sz-muted">暂无分区</view>
        <view v-for="z in detail.zones" :key="z.id" class="sz-zone">
          <view class="sz-zone-main">
            <view class="sz-zone-name">{{ z.name }} <sz-badge :value="z.status" /></view>
            <view class="sz-muted">{{ typeText(z.boundary_type) }} · 第 {{ z.boundary_version }} 版 · 负责人 {{ z.manager_name || '—' }} · 任务 {{ z.task_count }} 个</view>
          </view>
          <view v-if="detail.can_manage" class="sz-zone-ops">
            <view class="sz-btn-outline" @click="openZoneForm(z)">编辑</view>
            <view class="sz-btn-outline" @click="openZoneVersions(z)">历史</view>
            <view class="sz-btn-outline sz-danger" @click="deleteZone(z)">{{ Number(z.task_count) > 0 ? '有任务不可删' : '删除' }}</view>
          </view>
        </view>
      </view>

      <!-- 边界版本历史 -->
      <view class="sz-card-box">
        <view class="sz-section-title">边界版本历史（当前第 {{ detail.boundary_version }} 版）</view>
        <view v-if="!detail.versions.length" class="sz-muted">暂无版本记录</view>
        <view v-for="v in detail.versions" :key="v.id" class="sz-version">
          <view class="sz-version-main">
            <view>第 {{ v.version }} 版 <text v-if="v.version === detail.boundary_version" class="sz-current">当前</text></view>
            <view class="sz-muted">{{ v.changed_by_name || '—' }} · {{ fmtDate(v.created_at) }}</view>
            <view class="sz-muted">{{ v.remark || '' }}</view>
          </view>
          <view class="sz-zone-ops sz-version-ops">
            <view class="sz-btn-outline" @click="previewBoundary(v)">预览</view>
            <view v-if="detail.can_manage && v.version !== detail.boundary_version" class="sz-btn-outline" @click="restoreVersion(v)">还原</view>
          </view>
        </view>
      </view>

      <!-- 调查任务 -->
      <view class="sz-card-box">
        <view class="sz-section-title">调查任务（共 {{ detail.task_count }} 个）</view>
        <view v-if="taskError" class="sz-tip">{{ taskError }}</view>
        <view v-else-if="!tasks.length" class="sz-muted">该作业区下暂无调查任务</view>
        <view v-for="t in tasks" :key="t.id" class="sz-task">
          <text class="sz-task-no">{{ t.task_no }}</text>
          <sz-badge :value="t.status" />
          <text class="sz-muted">{{ statusName(t.exec_type) }}</text>
        </view>
        <view class="sz-btn-outline sz-add" @click="goTasks">在“调查任务”中查看</view>
      </view>

      <!-- 维护操作 -->
      <view v-if="detail.can_manage" class="sz-card-box sz-ops">
        <view class="sz-btn-outline" @click="toggleStatus">{{ detail.status === 'ACTIVE' ? '停用作业区' : '启用作业区' }}</view>
        <view class="sz-btn-outline sz-danger" @click="deleteArea">删除作业区</view>
      </view>
    </template>

    <sz-form ref="infoForm" :fields="infoFields" title="编辑作业区信息" @submit="submitInfo" />
    <sz-form ref="zoneForm" :fields="zoneFields" :title="zoneEditing ? '编辑分区' : '新增分区'" @submit="submitZone" />
  </view>
</template>

<script>
/**
 * 作业区详情（移动端）?id=。
 * - sz-map 显示作业区边界与分区轮廓；编辑边界并保存会生成新的边界版本。
 * - 分区管理：新增、编辑、删除（有任务的分区不可删），与其他分区重叠时需确认。
 * - 边界版本历史：预览、按历史版本还原（保存为新版本）。
 * - 未授权用户只看到行政区与模糊化中心（fuzzed），不显示边界。
 */
import { get, post } from '../../utils/request.js'
import { fmtDate, fmtLngLat, statusName, confirm, toast } from '../../utils/format.js'

function parse(boundary) {
  return typeof boundary === 'string' ? JSON.parse(boundary) : boundary
}

/** 由边界 JSON 判断类型：长度 2 的数组为矩形，对象为圆形，其余为多边形 */
function boundaryType(boundary) {
  const b = parse(boundary)
  if (Array.isArray(b)) return b.length === 2 ? 'RECT' : 'POLYGON'
  return 'CIRCLE'
}

/** 边界外环坐标串，供 sz-map 的 lines 叠加显示分区轮廓 */
function ringOf(boundary) {
  let b
  try {
    b = parse(boundary)
  } catch (e) {
    return null
  }
  if (Array.isArray(b)) {
    if (b.length === 2) {
      const sw = [Math.min(b[0][0], b[1][0]), Math.min(b[0][1], b[1][1])]
      const ne = [Math.max(b[0][0], b[1][0]), Math.max(b[0][1], b[1][1])]
      return [sw, [ne[0], sw[1]], ne, [sw[0], ne[1]], sw]
    }
    return b.length >= 3 ? b.concat([b[0]]) : null
  }
  if (!b || !b.center || !(b.radius > 0)) return null
  const R = 6371008.8
  const dLat = (b.radius / R) * (180 / Math.PI)
  const dLng = dLat / Math.max(0.2, Math.cos((b.center[1] * Math.PI) / 180))
  const pts = []
  for (let i = 0; i <= 24; i++) {
    const a = (i * Math.PI) / 12
    pts.push([b.center[0] + dLng * Math.cos(a), b.center[1] + dLat * Math.sin(a)])
  }
  return pts
}

/** 点是否在边界内：用于判断边界移动后中心点是否需要同步 */
function containsPoint(boundary, lng, lat) {
  const b = parse(boundary)
  if (!Array.isArray(b)) {
    const dLat = ((b.center[1] - lat) * Math.PI) / 180
    const dLng = ((b.center[0] - lng) * Math.PI) / 180
    const h = Math.sin(dLat / 2) ** 2 + Math.cos((lat * Math.PI) / 180) * Math.cos((b.center[1] * Math.PI) / 180) * Math.sin(dLng / 2) ** 2
    return 2 * 6371008.8 * Math.asin(Math.min(1, Math.sqrt(h))) <= b.radius
  }
  if (b.length === 2) {
    return lng >= Math.min(b[0][0], b[1][0]) && lng <= Math.max(b[0][0], b[1][0])
      && lat >= Math.min(b[0][1], b[1][1]) && lat <= Math.max(b[0][1], b[1][1])
  }
  let inside = false
  for (let i = 0, j = b.length - 1; i < b.length; j = i++) {
    const pi = b[i]
    const pj = b[j]
    if ((pi[1] > lat) !== (pj[1] > lat) && lng < ((pj[0] - pi[0]) * (lat - pi[1])) / (pj[1] - pi[1]) + pi[0]) inside = !inside
  }
  return inside
}

function centerOf(boundary) {
  const b = parse(boundary)
  if (!Array.isArray(b)) return b.center
  if (b.length === 2) return [(b[0][0] + b[1][0]) / 2, (b[0][1] + b[1][1]) / 2]
  let lng = 0
  let lat = 0
  b.forEach((p) => { lng += p[0]; lat += p[1] })
  return [lng / b.length, lat / b.length]
}

const round6 = (n) => Math.round(n * 1e6) / 1e6
const MODES = { RECT: 'rect', CIRCLE: 'circle', POLYGON: 'polygon' }

export default {
  data() {
    return {
      id: null,
      detail: null,
      mapValue: '',
      draft: null,
      editingBoundary: false,
      editMode: 'polygon',
      editModes: ['rect', 'circle', 'polygon'],
      preview: '',
      previewVersion: 0,
      managers: [],
      tasks: [],
      taskError: '',
      zoneEditing: null,
    }
  },
  computed: {
    zoneLines() {
      const lines = []
      ;((this.detail && this.detail.zones) || []).forEach((z) => {
        const ring = ringOf(z.boundary)
        if (ring) lines.push(ring)
      })
      return lines
    },
    infoFields() {
      return [
        { key: 'name', label: '作业区名称', required: true, maxlength: 64 },
        { key: 'region', label: '行政区', maxlength: 64 },
        { key: 'habitat', label: '生境', maxlength: 64 },
        { key: 'keySpecies', label: '重点动植物', maxlength: 255 },
        { key: 'managerId', label: '负责人', type: 'select', options: this.managers },
        { key: 'status', label: '状态', type: 'select', options: [['ACTIVE', '启用'], ['DISABLED', '停用']] },
        { key: 'description', label: '说明', type: 'textarea', maxlength: 500 },
      ]
    },
    zoneFields() {
      const fields = [
        { key: 'name', label: '分区名称', required: true, maxlength: 64 },
        { key: 'managerId', label: '分区负责人', type: 'select', options: this.managers },
        { key: 'boundary', label: '分区边界', type: 'boundary', required: true, help: '分区必须完全位于作业区内' },
      ]
      if (this.zoneEditing) fields.push({ key: 'status', label: '状态', type: 'select', options: [['ACTIVE', '启用'], ['DISABLED', '停用']] })
      return fields
    },
  },
  onLoad(options) {
    this.id = options && options.id ? options.id : null
  },
  onShow() {
    // 回到页面时刷新：边界版本、分区、任务数可能已变化
    if (this.id) this.load()
    else uni.showToast({ title: '缺少作业区编号', icon: 'none' })
  },
  methods: {
    fmtDate,
    fmtLngLat,
    statusName,
    typeText(t) {
      return { RECT: '矩形', CIRCLE: '圆形', POLYGON: '多边形' }[t] || t
    },
    async load() {
      try {
        this.detail = await get('/api/areas/' + this.id)
      } catch (err) {
        uni.showModal({ title: '加载失败', content: err.message, showCancel: false })
        return
      }
      this.editingBoundary = false
      this.preview = ''
      this.setMapValue(this.detail.boundary)
      if (this.detail.fuzzed) return
      this.loadManagers()
      this.loadTasks()
    },
    /** 先清空再赋值，保证放弃修改后地图恢复为已保存的边界 */
    setMapValue(boundary) {
      this.mapValue = ''
      this.$nextTick(() => { this.mapValue = boundary || '' })
    },
    async loadManagers() {
      try {
        const users = await get('/api/organizations/' + this.detail.org_id + '/member-options')
        this.managers = (users || []).map((u) => ({ value: u.id, label: u.name + '（' + u.username + '）' }))
      } catch (err) {
        this.managers = []
      }
    },
    // ---------------- 边界编辑 ----------------
    onBoundaryChange(e) {
      if (this.editingBoundary) this.draft = e.boundary
    },
    startEdit() {
      let type = 'POLYGON'
      try {
        type = boundaryType(this.detail.boundary)
      } catch (e) { /* 默认多边形 */ }
      this.editMode = MODES[type]
      this.preview = ''
      this.draft = this.detail.boundary
      this.editingBoundary = true
      toast('拖动顶点调整边界，完成后点击“保存边界”')
    },
    cancelEdit() {
      this.editingBoundary = false
      this.draft = null
      this.setMapValue(this.detail.boundary)
    },
    async saveBoundary() {
      if (!this.draft) {
        toast('请先绘制边界')
        return
      }
      const ok = await confirm('保存边界将生成新的边界版本（当前第 ' + this.detail.boundary_version + ' 版 → 第 ' + (this.detail.boundary_version + 1) + ' 版）。\n已发布任务的计划快照不受影响。')
      if (!ok) return
      const body = { boundary: this.draft, boundaryType: boundaryType(this.draft), remark: '地图上拖动顶点调整边界' }
      // 中心点落在边界外时，同步为新的边界中心
      if (!containsPoint(this.draft, Number(this.detail.center_lng), Number(this.detail.center_lat))) {
        const c = centerOf(this.draft)
        body.centerLng = round6(c[0])
        body.centerLat = round6(c[1])
      }
      try {
        this.detail = await post('/api/areas/' + this.id + '/update', body)
        this.editingBoundary = false
        this.draft = null
        this.setMapValue(this.detail.boundary)
        toast('边界已保存，现为第 ' + this.detail.boundary_version + ' 版')
      } catch (err) {
        uni.showModal({ title: '保存失败', content: err.message, showCancel: false })
      }
    },
    // ---------------- 基本信息、状态、删除 ----------------
    openInfoForm() {
      const d = this.detail
      this.$refs.infoForm.open(Object.assign({}, d, { managerId: d.manager_id }))
    },
    async submitInfo(values, done) {
      try {
        this.detail = await post('/api/areas/' + this.id + '/update', {
          name: values.name, region: values.region, habitat: values.habitat, keySpecies: values.keySpecies,
          description: values.description, status: values.status, managerId: values.managerId || null,
        })
        done(null)
      } catch (err) {
        done(err.message)
      }
    },
    async toggleStatus() {
      const next = this.detail.status === 'ACTIVE' ? 'DISABLED' : 'ACTIVE'
      const tip = next === 'DISABLED' ? '停用后历史任务的空间证据保持不变。' : '启用后可在该作业区发布任务。'
      const ok = await confirm('确定将作业区设为' + (next === 'ACTIVE' ? '启用' : '停用') + '吗？' + tip)
      if (!ok) return
      try {
        await post('/api/areas/' + this.id + '/status', { status: next })
        toast('状态已更新')
        this.load()
      } catch (err) {
        uni.showModal({ title: '操作失败', content: err.message, showCancel: false })
      }
    },
    async deleteArea() {
      const ok = await confirm('确定删除作业区「' + this.detail.name + '」吗？已有任务、观察记录或样本的作业区不能删除。')
      if (!ok) return
      try {
        await post('/api/areas/' + this.id + '/delete')
        toast('删除成功')
        uni.navigateBack()
      } catch (err) {
        uni.showModal({ title: '无法删除', content: err.message, showCancel: false })
      }
    },
    // ---------------- 分区 ----------------
    openZoneForm(zone) {
      this.zoneEditing = zone
      this.$nextTick(() => {
        const row = zone ? Object.assign({}, zone, { managerId: zone.manager_id }) : null
        this.$refs.zoneForm.open(row)
      })
    },
    /** 保存分区；与其他分区重叠时服务端返回提示，管理者确认后带 confirmOverlap 重试 */
    async submitZone(values, done) {
      const zone = this.zoneEditing
      const body = {
        name: values.name,
        boundary: values.boundary,
        boundaryType: boundaryType(values.boundary),
        managerId: values.managerId || null,
      }
      if (zone) body.status = values.status
      const url = zone ? '/api/zones/' + zone.id + '/update' : '/api/areas/' + this.id + '/zones'
      const send = (extra) => post(url, Object.assign({}, body, extra || {}))
      try {
        await send()
      } catch (err) {
        if (err.message && err.message.indexOf('重叠') >= 0) {
          const ok = await confirm(err.message)
          if (!ok) {
            done('')
            return
          }
          try {
            await send({ confirmOverlap: true })
          } catch (err2) {
            done(err2.message)
            return
          }
        } else {
          done(err.message)
          return
        }
      }
      done(null)
      toast(zone ? '保存成功' : '分区已新增')
      this.load()
    },
    async deleteZone(z) {
      const ok = await confirm('确定删除分区「' + z.name + '」吗？')
      if (!ok) return
      try {
        await post('/api/zones/' + z.id + '/delete')
        toast('删除成功')
        this.load()
      } catch (err) {
        uni.showModal({ title: '无法删除', content: err.message, showCancel: false })
      }
    },
    async openZoneVersions(z) {
      let versions
      try {
        versions = (await get('/api/zones/' + z.id + '/versions')) || []
      } catch (err) {
        toast(err.message)
        return
      }
      const content = versions.length
        ? versions.map((v) => '第 ' + v.version + ' 版 · ' + this.typeText(boundaryType(v.boundary)) + ' · ' + (v.changed_by_name || '—') + ' · ' + (v.remark || '')).join('\n')
        : '暂无版本记录'
      uni.showModal({ title: '分区边界版本 - ' + z.name, content, showCancel: false })
    },
    // ---------------- 边界版本历史 ----------------
    previewBoundary(v) {
      this.preview = v.boundary
      this.previewVersion = v.version
      this.editingBoundary = false
      this.setMapValue(v.boundary)
    },
    clearPreview() {
      this.preview = ''
      this.setMapValue(this.detail.boundary)
    },
    async restoreVersion(v) {
      const ok = await confirm('将按第 ' + v.version + ' 版边界还原作业区，保存为第 ' + (this.detail.boundary_version + 1) + ' 版。确定继续吗？')
      if (!ok) return
      try {
        this.detail = await post('/api/areas/' + this.id + '/versions/' + v.version + '/restore')
        this.preview = ''
        this.setMapValue(this.detail.boundary)
        toast('已还原为第 ' + this.detail.boundary_version + ' 版')
      } catch (err) {
        uni.showModal({ title: '还原失败', content: err.message, showCancel: false })
      }
    },
    // ---------------- 任务（任务模块提供） ----------------
    async loadTasks() {
      try {
        const data = await get('/api/tasks', { areaId: this.id, pageNum: 1, pageSize: 50 })
        this.tasks = (data && data.list) || []
        this.taskError = ''
      } catch (err) {
        this.tasks = []
        this.taskError = '任务加载失败：' + err.message
      }
    },
    goTasks() {
      uni.navigateTo({ url: '/pages/task/index?areaId=' + this.id })
    },
  },
}
</script>

<style scoped>
.sz-link { color: #166534; text-decoration: underline; }
.sz-ops { display: flex; flex-wrap: wrap; gap: 14rpx; margin-top: 16rpx; }
.sz-ops .sz-btn-primary, .sz-ops .sz-btn-outline { margin-right: 14rpx; }
.sz-add { margin-bottom: 14rpx; }
.sz-zone, .sz-version { display: flex; align-items: center; padding: 14rpx 0; border-bottom: 1rpx solid #eef0ee; }
.sz-zone-main, .sz-version-main { flex: 1; min-width: 0; font-size: 27rpx; word-break: break-all; }
.sz-zone-name { font-weight: 600; font-size: 29rpx; }
.sz-zone-ops { display: flex; flex-direction: column; align-items: stretch; margin-left: 12rpx; flex-shrink: 0; }
.sz-zone-ops .sz-btn-outline { margin-top: 10rpx; padding: 0 22rpx; }
.sz-danger { color: #dc2626; border-color: #fecaca; }
.sz-version-ops { flex-direction: row; }
.sz-version-ops .sz-btn-outline { margin-top: 0; margin-left: 10rpx; }
.sz-current { color: #166534; font-size: 24rpx; margin-left: 8rpx; }
.sz-task { display: flex; flex-wrap: wrap; align-items: center; gap: 12rpx; padding: 12rpx 0; border-bottom: 1rpx solid #eef0ee; font-size: 26rpx; min-height: 68rpx; }
.sz-task-no { font-weight: 600; }
</style>
