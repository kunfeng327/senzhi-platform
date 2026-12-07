<template>
  <view class="sz-map-wrap" :style="{ height: height }">
    <canvas type="2d" id="szmap" class="sz-map-canvas" @touchstart="onTouchStart" @touchmove="onTouchMove"
            @touchend="onTouchEnd" @touchcancel="onTouchEnd"></canvas>
    <view class="sz-map-readout">{{ readout }}</view>
    <view v-if="editable" class="sz-map-tools">
      <view v-for="m in modes" :key="m" class="sz-map-tool" :class="{ active: mode === m }" @click="setMode(m)">{{ labelOf(m) }}</view>
      <view v-if="mode === 'polygon' && draft.length" class="sz-map-tool" @click="finishPolygon">完成</view>
      <view v-if="mode === 'polygon' && draft.length" class="sz-map-tool" @click="draft = []; draw()">撤销</view>
      <view v-if="hasShape" class="sz-map-tool" @click="clearShape">清除</view>
    </view>
    <view v-if="mode === 'point'" class="sz-map-hint">点击地图设置位置，拖动标记可微调</view>
    <view v-else-if="mode === 'rect'" class="sz-map-hint">依次点击两个角点绘制矩形</view>
    <view v-else-if="mode === 'circle'" class="sz-map-hint">先点击圆心，再点击确定半径</view>
    <view v-else-if="mode === 'polygon'" class="sz-map-hint">依次点击顶点，点击“完成”结束（至少 3 个顶点）</view>
  </view>
</template>

<script>
/**
 * 移动端地图组件（Canvas 绘制，WGS84 十进制度，经度在前）。
 * 不依赖地图服务商：绘制经纬网、作业区边界、计划点位、样线与当前位置。
 * 边界 JSON：矩形 [[lng,lat],[lng,lat]]，圆形 {"center":[lng,lat],"radius":米}，多边形 [[lng,lat]...]。
 *
 * props.mode：view（只读）/ point / rect / circle / polygon
 * 事件：change({ boundary, point })，select(overlayPoint)
 */
const D2R = Math.PI / 180

function round6(n) {
  return Math.round(n * 1e6) / 1e6
}

function toPoints(value) {
  if (!value) return []
  if (Array.isArray(value) && value.length && Array.isArray(value[0])) return value
  if (Array.isArray(value) && value.length >= 2) return [value]
  return []
}

export default {
  name: 'sz-map',
  props: {
    mode: { type: String, default: 'view' },
    value: { type: String, default: '' },
    point: { type: Array, default: null },
    points: { type: Array, default: () => [] },
    lines: { type: Array, default: () => [] },
    center: { type: Array, default: null },
    span: { type: Number, default: 0.02 },
    height: { type: String, default: '520rpx' },
    modes: { type: Array, default: () => ['rect', 'circle', 'polygon'] },
    current: { type: Array, default: null },
  },
  emits: ['change', 'select'],
  data() {
    return {
      ctx: null,
      w: 0,
      h: 0,
      dpr: 1,
      cx: 116.35,
      cy: 39.95,
      spanDeg: 0.02,
      readout: '',
      draft: [],
      boundary: '',
      marker: null,
      drag: null,
      hitPoints: [],
    }
  },
  computed: {
    editable() {
      return this.mode !== 'view'
    },
    hasShape() {
      return !!this.boundary
    },
  },
  watch: {
    value(v) {
      this.boundary = v || ''
      this.fit()
      this.draw()
    },
    point: {
      handler(v) {
        this.marker = v || null
        this.draw()
      },
      deep: true,
    },
    points: { handler() { this.fit(); this.draw() }, deep: true },
    lines: { handler() { this.fit(); this.draw() }, deep: true },
    current: { handler() { this.draw() }, deep: true },
    center: { handler() { this.fit() }, deep: true },
    mode() {
      this.draft = []
      this.draw()
    },
  },
  mounted() {
    const query = uni.createSelectorQuery().in(this)
    query.select('#szmap').fields({ node: true, size: true }).exec((res) => {
      if (!res || !res[0] || !res[0].node) return
      const canvas = res[0].node
      this.dpr = uni.getSystemInfoSync().pixelRatio || 1
      this.w = res[0].width
      this.h = res[0].height
      canvas.width = this.w * this.dpr
      canvas.height = this.h * this.dpr
      this.ctx = canvas.getContext('2d')
      this.boundary = this.value || ''
      this.marker = this.point || null
      this.fit()
      this.draw()
    })
  },
  methods: {
    labelOf(m) {
      return { rect: '矩形', circle: '圆形', polygon: '多边形', point: '取点', view: '查看' }[m] || m
    },
    setMode(m) {
      if (m === this.mode) return
      this.clearShape()
      this.$emit('update:mode', m)
    },
    x(lng) {
      return this.w / 2 + (lng - this.cx) / this.spanDeg * this.w
    },
    y(lat) {
      const k = Math.cos(this.cy * D2R)
      return this.h / 2 - (lat - this.cy) / this.spanDeg * this.w * k
    },
    lng(px) {
      return this.cx + (px - this.w / 2) / this.w * this.spanDeg
    },
    lat(py) {
      const k = Math.cos(this.cy * D2R)
      return this.cy - (py - this.h / 2) / this.w / k * this.spanDeg
    },
    /** 定位到全部图形：边界、点位、样线、当前标记 */
    fit() {
      if (this.center && this.center.length === 2) {
        this.cx = this.center[0]
        this.cy = this.center[1]
        this.spanDeg = this.span
        return
      }
      const all = []
      const b = this.parse()
      if (b) {
        if (b.type === 'circle') {
          const c = b.points[0]
          const dLat = b.radius / 111320
          all.push([c[0] - dLat, c[1] - dLat], [c[0] + dLat, c[1] + dLat])
        } else {
          all.push(...b.points)
        }
      }
      ;(this.points || []).forEach((p) => {
        if (p && p.longitude !== undefined && p.longitude !== null) all.push([Number(p.longitude), Number(p.latitude)])
      })
      ;(this.lines || []).forEach((line) => all.push(...toPoints(line)))
      if (this.marker) all.push(this.marker)
      if (this.current) all.push(this.current)
      if (!all.length) {
        this.spanDeg = this.span
        return
      }
      const lngs = all.map((p) => Number(p[0]))
      const lats = all.map((p) => Number(p[1]))
      const minLng = Math.min(...lngs)
      const maxLng = Math.max(...lngs)
      const minLat = Math.min(...lats)
      const maxLat = Math.max(...lats)
      this.cx = (minLng + maxLng) / 2
      this.cy = (minLat + maxLat) / 2
      const k = Math.cos(this.cy * D2R)
      const needW = (maxLng - minLng) / 0.6
      const needH = (maxLat - minLat) / 0.6 / k
      this.spanDeg = Math.max(needW, needH, 0.004)
    },
    parse() {
      if (!this.boundary) return null
      try {
        const b = JSON.parse(this.boundary)
        if (Array.isArray(b)) {
          return { type: b.length === 2 ? 'rect' : 'polygon', points: b }
        }
        if (b && b.center) return { type: 'circle', points: [b.center], radius: Number(b.radius) }
      } catch (e) {
        return null
      }
      return null
    },
    /** 手工输入或定位后同步视图 */
    panTo(lng, lat) {
      this.cx = lng
      this.cy = lat
      this.draw()
    },
    distance(a, b) {
      const dLat = (b[1] - a[1]) * D2R
      const dLng = (b[0] - a[0]) * D2R
      const h = Math.sin(dLat / 2) ** 2 + Math.cos(a[1] * D2R) * Math.cos(b[1] * D2R) * Math.sin(dLng / 2) ** 2
      return 2 * 6371008.8 * Math.asin(Math.min(1, Math.sqrt(h)))
    },
    emitChange() {
      this.$emit('change', { boundary: this.boundary || null, point: this.marker ? this.marker.slice() : null })
    },
    path(points, close) {
      const ctx = this.ctx
      ctx.beginPath()
      points.forEach((p, i) => {
        if (i === 0) ctx.moveTo(this.x(p[0]), this.y(p[1]))
        else ctx.lineTo(this.x(p[0]), this.y(p[1]))
      })
      if (close) ctx.closePath()
    },
    handle(lng, lat, onDrag) {
      this.hitPoints.push({ x: this.x(lng), y: this.y(lat), onDrag })
      const ctx = this.ctx
      ctx.beginPath()
      ctx.arc(this.x(lng), this.y(lat), 9, 0, Math.PI * 2)
      ctx.fillStyle = '#166534'
      ctx.fill()
      ctx.strokeStyle = '#ffffff'
      ctx.lineWidth = 2
      ctx.stroke()
    },
    draw() {
      const ctx = this.ctx
      if (!ctx) return
      ctx.setTransform(this.dpr, 0, 0, this.dpr, 0, 0)
      ctx.clearRect(0, 0, this.w, this.h)
      ctx.fillStyle = '#eef5ee'
      ctx.fillRect(0, 0, this.w, this.h)
      // 经纬网
      const step = this.spanDeg / 8
      ctx.strokeStyle = '#d5e0d5'
      ctx.lineWidth = 1
      ctx.fillStyle = '#8a9a8a'
      ctx.font = '10px sans-serif'
      const startX = Math.floor(this.lng(0) / step) * step
      for (let lng = startX; this.x(lng) < this.w; lng += step) {
        ctx.beginPath(); ctx.moveTo(this.x(lng), 0); ctx.lineTo(this.x(lng), this.h); ctx.stroke()
        ctx.fillText(round6(lng).toFixed(3) + '°E', this.x(lng) + 2, this.h - 4)
      }
      const startY = Math.floor(this.lat(this.h) / step) * step
      for (let lat = startY; this.y(lat) > 0; lat += step) {
        ctx.beginPath(); ctx.moveTo(0, this.y(lat)); ctx.lineTo(this.w, this.y(lat)); ctx.stroke()
        ctx.fillText(round6(lat).toFixed(3) + '°N', 2, this.y(lat) - 2)
      }
      this.hitPoints = []

      // 边界
      const drawShape = (points, isCircle, radius, editable) => {
        ctx.fillStyle = 'rgba(22, 101, 52, 0.16)'
        ctx.strokeStyle = '#166534'
        ctx.lineWidth = 2
        if (isCircle) {
          const r = radius / 111320 / Math.cos(this.cy * D2R) / this.spanDeg * this.w
          ctx.beginPath()
          ctx.arc(this.x(points[0][0]), this.y(points[0][1]), r, 0, Math.PI * 2)
          ctx.fill(); ctx.stroke()
          if (editable) {
            this.handle(points[0][0], points[0][1], (lng, lat) => {
              this.boundary = JSON.stringify({ center: [round6(lng), round6(lat)], radius })
              this.emitChange()
            })
          }
        } else {
          this.path(points, true)
          ctx.fill(); ctx.stroke()
          if (editable) {
            points.forEach((p, i) => this.handle(p[0], p[1], (lng, lat) => {
              const list = points.map((q) => q.slice())
              if (points.length === 2) {
                const other = list[1 - i]
                list[0] = [Math.min(lng, other[0]), Math.min(lat, other[1])]
                list[1] = [Math.max(lng, other[0]), Math.max(lat, other[1])]
              } else {
                list[i] = [round6(lng), round6(lat)]
              }
              this.boundary = JSON.stringify(list)
              this.emitChange()
            }))
          }
        }
      }

      const b = this.parse()
      if (b) drawShape(b.points, b.type === 'circle', b.radius, this.editable && !this.draft.length)
      if (this.draft.length) {
        ctx.strokeStyle = '#d97706'
        ctx.setLineDash([6, 4])
        ctx.lineWidth = 2
        if (this.mode === 'polygon') this.path(this.draft, true)
        else if (this.draft.length === 2) this.path(this.draft, true)
        else ctx.arc(this.x(this.draft[0][0]), this.y(this.draft[0][1]), 5, 0, Math.PI * 2)
        ctx.stroke()
        ctx.setLineDash([])
      }

      // 样线与点位
      ;(this.lines || []).forEach((line) => {
        const pts = toPoints(line)
        if (!pts.length) return
        ctx.strokeStyle = '#7c3aed'
        ctx.lineWidth = 3
        this.path(pts, false)
        ctx.stroke()
      })
      ;(this.points || []).forEach((p, index) => {
        if (p.longitude === undefined || p.longitude === null || p.latitude === undefined || p.latitude === null) return
        const color = p.color || (p.status === 'done' ? '#16a34a' : p.status === 'exception' ? '#dc2626' : '#2563eb')
        const px = this.x(Number(p.longitude))
        const py = this.y(Number(p.latitude))
        ctx.beginPath()
        ctx.arc(px, py, 8, 0, Math.PI * 2)
        ctx.fillStyle = color
        ctx.fill()
        ctx.strokeStyle = '#fff'
        ctx.lineWidth = 2
        ctx.stroke()
        this.hitPoints.push({ x: px, y: py, select: index })
        if (p.label || p.name) {
          ctx.fillStyle = '#1f2937'
          ctx.font = '11px sans-serif'
          ctx.fillText(p.label || p.name, px + 10, py + 4)
        }
      })

      // 当前位置与选中点
      const marker = this.marker
      if (marker) {
        const px = this.x(marker[0])
        const py = this.y(marker[1])
        ctx.beginPath()
        ctx.arc(px, py, 10, 0, Math.PI * 2)
        ctx.fillStyle = '#dc2626'
        ctx.fill()
        ctx.strokeStyle = '#fff'
        ctx.lineWidth = 2
        ctx.stroke()
        if (this.editable) {
          this.hitPoints.push({ x: px, y: py, onDrag: (lng, lat) => {
            this.marker = [round6(lng), round6(lat)]
            this.emitChange()
          } })
        }
      }
      if (this.current) {
        ctx.beginPath()
        ctx.arc(this.x(this.current[0]), this.y(this.current[1]), 7, 0, Math.PI * 2)
        ctx.fillStyle = '#2563eb'
        ctx.fill()
        ctx.strokeStyle = '#fff'
        ctx.lineWidth = 2
        ctx.stroke()
      }
    },
    hit(x, y) {
      let best = null
      let dist = 22
      this.hitPoints.forEach((h) => {
        const d = Math.hypot(h.x - x, h.y - y)
        if (d < dist) {
          dist = d
          best = h
        }
      })
      return best
    },
    onTouchStart(e) {
      const t = e.touches && e.touches[0]
      if (!t) return
      const hit = this.hit(t.x, t.y)
      this.drag = hit || null
      this.touchMoved = false
    },
    onTouchMove(e) {
      const t = e.touches && e.touches[0]
      if (!t || !this.drag || !this.drag.onDrag) return
      this.touchMoved = true
      this.drag.onDrag(this.lng(t.x), this.lat(t.y))
      this.readout = '经度 ' + round6(this.lng(t.x)).toFixed(6) + '，纬度 ' + round6(this.lat(t.y)).toFixed(6)
      this.draw()
    },
    onTouchEnd(e) {
      const t = (e.changedTouches && e.changedTouches[0]) || (e.touches && e.touches[0])
      const drag = this.drag
      this.drag = null
      if (!t) return
      const lng = round6(this.lng(t.x))
      const lat = round6(this.lat(t.y))
      this.readout = '经度 ' + lng.toFixed(6) + '，纬度 ' + lat.toFixed(6)
      if (this.touchMoved) {
        this.touchMoved = false
        return
      }
      if (drag && drag.select !== undefined) {
        this.$emit('select', this.points[drag.select])
        return
      }
      if (!this.editable || (drag && drag.onDrag)) return
      if (this.mode === 'point') {
        this.marker = [lng, lat]
        this.emitChange()
      } else if (this.mode === 'rect' || this.mode === 'circle') {
        this.draft.push([lng, lat])
        if (this.draft.length === 2) {
          const a = this.draft[0]
          if (this.mode === 'rect') {
            this.boundary = JSON.stringify([[Math.min(a[0], lng), Math.min(a[1], lat)], [Math.max(a[0], lng), Math.max(a[1], lat)]])
          } else {
            this.boundary = JSON.stringify({ center: a, radius: Math.round(this.distance(a, [lng, lat]) * 10) / 10 })
          }
          this.draft = []
          this.emitChange()
        }
      } else if (this.mode === 'polygon') {
        this.draft.push([lng, lat])
      }
      this.draw()
    },
    finishPolygon() {
      if (this.draft.length < 3) {
        uni.showToast({ title: '多边形至少需要 3 个顶点', icon: 'none' })
        return
      }
      this.boundary = JSON.stringify(this.draft)
      this.draft = []
      this.emitChange()
      this.draw()
    },
    clearShape() {
      this.boundary = ''
      this.draft = []
      this.emitChange()
      this.draw()
    },
  },
}
</script>

<style scoped>
.sz-map-wrap { position: relative; width: 100%; border-radius: 16rpx; overflow: hidden; border: 1rpx solid #e3e8e3; }
.sz-map-canvas { width: 100%; height: 100%; }
.sz-map-readout { position: absolute; left: 12rpx; bottom: 12rpx; background: rgba(17, 24, 39, 0.78); color: #fff; font-size: 20rpx; padding: 4rpx 12rpx; border-radius: 8rpx; pointer-events: none; font-family: monospace; }
.sz-map-tools { position: absolute; left: 12rpx; top: 12rpx; display: flex; flex-wrap: wrap; gap: 10rpx; max-width: 80%; }
.sz-map-tool { padding: 6rpx 20rpx; background: rgba(255, 255, 255, 0.95); border-radius: 999rpx; font-size: 22rpx; color: #374151; box-shadow: 0 2rpx 6rpx rgba(0, 0, 0, 0.15); }
.sz-map-tool.active { background: #166534; color: #fff; }
.sz-map-hint { position: absolute; right: 12rpx; top: 12rpx; max-width: 46%; background: #fef3c7; color: #92400e; font-size: 20rpx; padding: 6rpx 14rpx; border-radius: 8rpx; }
</style>
