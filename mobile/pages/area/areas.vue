<template>
  <view class="sz-page">
    <!-- 名录 / 地图切换 -->
    <view class="sz-view-bar">
      <view class="sz-view-btn" :class="{ active: view === 'list' }" @click="switchView('list')">名录视图</view>
      <view class="sz-view-btn" :class="{ active: view === 'map' }" @click="switchView('map')">地图视图</view>
    </view>

    <!-- 地图视图：全部可见作业区的边界轮廓与中心点，点击中心点进入详情 -->
    <view v-if="view === 'map'" class="sz-card-box">
      <view class="sz-muted">显示当前账号可见的全部作业区；紫色线为边界，点击圆点查看详情。</view>
      <sz-map v-if="mapAreas.length" mode="view" :points="mapPoints" :lines="mapLines" height="720rpx" @select="onMapSelect" />
      <view v-else class="sz-empty">{{ mapTip }}</view>
      <view v-for="a in mapAreas" :key="a.id" class="sz-map-item" @click="goDetail(a.id)">
        <view class="sz-map-name">{{ a.name }} <sz-badge :value="a.status" /></view>
        <view class="sz-muted">{{ a.org_name || '' }} · 任务 {{ a.task_count }} 个 · {{ typeText(a.boundary_type) }}</view>
      </view>
    </view>

    <!-- 名录视图 -->
    <sz-list v-else ref="list" :config="config" @detail="goDetailRow" @action="onAction" />
  </view>
</template>

<script>
/**
 * 作业区列表（移动端）：名录 / 地图切换；新增、编辑作业区（中心点用 point 字段，边界用 boundary 字段）。
 */
import { get } from '../../utils/request.js'
import { refreshMe, isAdmin, hasRole } from '../../utils/auth.js'
import { statusName } from '../../utils/format.js'

const STATUS = [['ACTIVE', '启用'], ['DISABLED', '停用']]
const TYPES = [['RECT', '矩形'], ['CIRCLE', '圆形'], ['POLYGON', '多边形']]

/** 由边界 JSON 判断类型：长度 2 的数组为矩形，对象为圆形，其余为多边形 */
function boundaryType(boundary) {
  const b = typeof boundary === 'string' ? JSON.parse(boundary) : boundary
  if (Array.isArray(b)) return b.length === 2 ? 'RECT' : 'POLYGON'
  return 'CIRCLE'
}

/** 边界外环坐标串：矩形补成闭合四角，圆形用 24 段折线近似 */
function ringOf(boundary) {
  let b
  try {
    b = typeof boundary === 'string' ? JSON.parse(boundary) : boundary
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

export default {
  data() {
    return {
      me: null,
      view: 'list',
      orgOptions: [],
      mapAreas: [],
      mapTip: '加载中…',
    }
  },
  computed: {
    admin() {
      return isAdmin()
    },
    canManage() {
      return this.admin || hasRole('ORG_MANAGER')
    },
    managerUrl() {
      return this.admin ? '/api/organizations/users'
        : '/api/organizations/' + ((this.me && this.me.orgId) || 0) + '/member-options'
    },
    mapPoints() {
      return this.mapAreas.map((a) => ({
        longitude: Number(a.center_lng), latitude: Number(a.center_lat),
        label: a.name, color: a.status === 'ACTIVE' ? '#166534' : '#9ca3af', id: a.id,
      }))
    },
    mapLines() {
      const lines = []
      this.mapAreas.forEach((a) => {
        const ring = ringOf(a.boundary)
        if (ring) lines.push(ring)
      })
      return lines
    },
    config() {
      const fields = [{ key: 'name', label: '作业区名称', required: true, maxlength: 64 }]
      if (this.admin) fields.push({ key: 'orgId', label: '所属单位', type: 'select', required: true, url: '/api/organizations/options' })
      fields.push(
        { key: 'region', label: '行政区', maxlength: 64, placeholder: '如：北京市 海淀区' },
        { key: 'habitat', label: '生境', maxlength: 64 },
        { key: 'keySpecies', label: '重点动植物', maxlength: 255 },
        { key: 'managerId', label: '负责人', type: 'select', url: this.managerUrl },
        { key: 'status', label: '状态', type: 'select', options: STATUS, default: 'ACTIVE' },
        { key: 'description', label: '说明', type: 'textarea', maxlength: 500 },
        // point 字段直接写入 centerLng / centerLat，经度在前、纬度在后
        { key: 'center', label: '中心点', type: 'point', keys: ['centerLng', 'centerLat'], help: '留空则取边界中心' },
        // boundary 字段返回边界 JSON 字符串，类型在提交前判断
        { key: 'boundary', label: '边界', type: 'boundary', required: true, help: '须绘制有效边界后才能发布任务' },
      )
      return {
        api: '/api/areas',
        titleKey: 'name',
        badgeKey: 'status',
        typeLabel: '作业区',
        emptyText: this.me && this.me.orgId ? '暂无作业区' : '当前账号不属于任何单位，暂无可见的作业区',
        columns: [
          { key: 'org_name', title: '单位' },
          { key: 'habitat', title: '生境' },
          { key: 'boundary_type', title: '边界类型', map: { RECT: '矩形', CIRCLE: '圆形', POLYGON: '多边形' } },
          { key: 'task_count', title: '任务数', type: 'number' },
          { key: 'zone_count', title: '分区数', type: 'number' },
          { key: 'manager_name', title: '负责人' },
        ],
        filters: [
          { key: 'orgId', label: '单位', options: this.orgOptions },
          { key: 'status', label: '状态', options: STATUS },
          { key: 'boundaryType', label: '边界类型', options: TYPES },
        ],
        actions: [
          // 单位管理者只能编辑本单位的作业区
          { name: 'edit', title: '编辑', show: (row) => this.admin || (this.canManage && this.me && this.me.orgId === row.org_id) },
        ],
        canDelete: () => (this.canManage ? true : '仅系统管理员或本单位管理者可删除作业区'),
        form: this.canManage ? {
          addTitle: '新增作业区',
          editTitle: '编辑作业区',
          fields,
          beforeSubmit: (values) => {
            const body = {
              name: values.name,
              habitat: values.habitat,
              keySpecies: values.keySpecies,
              region: values.region,
              description: values.description,
              status: values.status || 'ACTIVE',
              managerId: values.managerId || null,
              centerLng: values.centerLng === '' ? null : values.centerLng,
              centerLat: values.centerLat === '' ? null : values.centerLat,
            }
            if (values.boundary) {
              body.boundary = values.boundary
              body.boundaryType = boundaryType(values.boundary)
            }
            if (this.admin) body.orgId = values.orgId
            return body
          },
        } : false,
      }
    },
  },
  onShow() {
    refreshMe().then((user) => {
      this.me = user
      if (this.admin && !this.orgOptions.length) this.loadOrgOptions()
      // 回到页面时刷新当前视图
      this.$nextTick(() => {
        if (this.view === 'map') this.loadMap()
        else if (this.$refs.list) this.$refs.list.reload()
      })
    })
  },
  methods: {
    statusName,
    /** 单位筛选的选项：{value, label} 或 [value, label]，这里直接给出 id / 名称 */
    async loadOrgOptions() {
      try {
        this.orgOptions = ((await get('/api/organizations/options')) || []).map((o) => [o.id, o.name])
      } catch (err) {
        this.orgOptions = []
      }
    },
    typeText(t) {
      return { RECT: '矩形', CIRCLE: '圆形', POLYGON: '多边形' }[t] || t
    },
    switchView(view) {
      this.view = view
      if (view === 'map') this.loadMap()
      else this.$nextTick(() => this.$refs.list && this.$refs.list.reload())
    },
    async loadMap() {
      try {
        this.mapAreas = (await get('/api/areas/map')) || []
        this.mapTip = this.mapAreas.length ? '' : '当前账号暂无可见的作业区'
      } catch (err) {
        this.mapAreas = []
        this.mapTip = '加载失败：' + err.message
      }
    },
    onMapSelect(point) {
      if (point && point.id) this.goDetail(point.id)
    },
    goDetailRow(row) {
      this.goDetail(row.id)
    },
    goDetail(id) {
      uni.navigateTo({ url: '/pages/area/area?id=' + id })
    },
    onAction(name, row) {
      // 编辑时中心点由 center_lng / center_lat 回填到 point 字段
      this.$refs.list.openForm(Object.assign({}, row, { centerLng: row.center_lng, centerLat: row.center_lat }))
    },
  },
}
</script>

<style scoped>
.sz-view-bar { display: flex; padding: 4rpx 24rpx 16rpx; }
.sz-view-btn { flex: 1; height: 68rpx; line-height: 66rpx; text-align: center; font-size: 28rpx; color: #166534; background: #fff; border: 1rpx solid #166534; }
.sz-view-btn:first-child { border-radius: 999rpx 0 0 999rpx; }
.sz-view-btn:last-child { border-radius: 0 999rpx 999rpx 0; }
.sz-view-btn.active { background: #166534; color: #fff; }
.sz-map-item { padding: 16rpx 0; border-bottom: 1rpx solid #eef0ee; min-height: 68rpx; }
.sz-map-name { font-size: 28rpx; font-weight: 600; }
</style>
