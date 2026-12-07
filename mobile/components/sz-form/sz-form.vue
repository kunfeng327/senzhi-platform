<template>
  <view v-if="visible" class="sz-form-mask" @touchmove.stop.prevent>
    <view class="sz-form-sheet">
      <view class="sz-form-head">
        <text class="sz-form-title">{{ title }}</text>
        <text class="sz-form-close" @click="close">关闭</text>
      </view>
      <scroll-view scroll-y class="sz-form-body">
        <view v-for="f in fields" :key="f.key" class="sz-field">
          <view v-if="f.type !== 'hidden'" class="sz-field-label">
            {{ f.label }}<text v-if="f.required" class="sz-required">*</text>
            <text v-if="f.help" class="sz-field-help">{{ f.help }}</text>
          </view>

          <input v-if="!f.type || f.type === 'text' || f.type === 'number'" class="sz-input" :type="f.type === 'number' ? 'digit' : 'text'"
                 :value="text(f.key)" :placeholder="f.placeholder || '请输入' + f.label" :disabled="f.readonly"
                 @input="set(f.key, f.type === 'number' ? ($event.detail.value === '' ? '' : Number($event.detail.value)) : $event.detail.value)" />

          <textarea v-else-if="f.type === 'textarea'" class="sz-input sz-textarea" :value="text(f.key)" :placeholder="f.placeholder || '请输入' + f.label"
                    :maxlength="f.maxlength || 2000" auto-height @input="set(f.key, $event.detail.value)" />

          <picker v-else-if="f.type === 'select'" mode="selector" :range="optionsOf(f)" range-key="label" @change="onSelect(f, $event)">
            <view class="sz-input sz-picker">{{ selectedLabel(f) || ('请选择' + f.label) }} ▾</view>
          </picker>

          <view v-else-if="f.type === 'date'" class="sz-row">
            <picker mode="date" :value="datePart(f.key)" @change="set(f.key, $event.detail.value)">
              <view class="sz-input sz-picker">{{ datePart(f.key) || '选择日期' }}</view>
            </picker>
            <text v-if="f.withTime" class="sz-field-help">时间见下一栏</text>
          </view>

          <view v-else-if="f.type === 'datetime'" class="sz-row">
            <picker mode="date" :value="datePart(f.key)" @change="setDate(f, $event.detail.value)">
              <view class="sz-input sz-picker sz-flex">{{ datePart(f.key) || '日期' }}</view>
            </picker>
            <picker mode="time" :value="timePart(f.key)" @change="setTime(f, $event.detail.value)">
              <view class="sz-input sz-picker sz-flex">{{ timePart(f.key) || '时间' }}</view>
            </picker>
          </view>

          <view v-else-if="f.type === 'switch'" class="sz-row">
            <switch :checked="!!Number(model[f.key])" color="#166534" @change="set(f.key, $event.detail.value ? 1 : 0)" />
            <text class="sz-field-help">{{ f.text || '' }}</text>
          </view>

          <view v-else-if="f.type === 'upload'" class="sz-upload">
            <image v-if="model[f.key] && f.media !== 'audio' && previews[f.key]" class="sz-preview" :src="previews[f.key]" mode="aspectFill" @click="previewImage(f.key)" />
            <text v-if="model[f.key] && f.media === 'audio'" class="sz-field-help">已选择音频，可重新选择替换</text>
            <view class="sz-btn-outline" @click="choose(f)">{{ model[f.key] ? '重新选择' : (f.media === 'audio' ? '选择音频' : '选择图片') }}</view>
            <text v-if="f.help" class="sz-field-help">{{ f.help }}</text>
          </view>

          <view v-else-if="f.type === 'point'" class="sz-point">
            <view class="sz-row">
              <input class="sz-input sz-flex" type="digit" placeholder="经度 longitude" :value="lngText(f)" @input="setPoint(f, 'lng', $event.detail.value)" />
              <input class="sz-input sz-flex" type="digit" placeholder="纬度 latitude" :value="latText(f)" @input="setPoint(f, 'lat', $event.detail.value)" />
            </view>
            <sz-map mode="point" :modes="[]" height="420rpx" :point="pointValue(f)" @change="onMapPoint(f, $event)" />
            <view class="sz-btn-outline" @click="locate(f)">使用当前 GPS 位置</view>
          </view>

          <view v-else-if="f.type === 'boundary'" class="sz-boundary">
            <sz-map :mode="mapModes[0]" :modes="mapModes" height="520rpx" :value="model[f.key]" :center="f.center" @change="set(f.key, $event.boundary)" @update:mode="onBoundaryMode" />
            <text class="sz-field-help">{{ f.help || '可切换矩形、圆形、多边形绘制边界，拖动顶点可调整' }}</text>
          </view>

          <view v-else-if="f.type === 'static'" class="sz-input sz-static">{{ text(f.key) || '—' }}</view>
        </view>
        <view v-if="error" class="sz-error">{{ error }}</view>
      </scroll-view>
      <view class="sz-form-foot">
        <view class="sz-form-cancel" @click="close">取消</view>
        <view class="sz-form-submit" @click="submit">{{ submitting ? '提交中…' : '确定' }}</view>
      </view>
    </view>
  </view>
</template>

<script>
/**
 * 移动端通用表单（底部弹层），字段由 schema 配置。
 * fields: [{ key, label, type, required, options | url, min, max, maxlength, media, visibility,
 *            keys: [经度字段, 纬度字段], center, help, readonly }]
 * type: text(默认) number textarea select date datetime switch upload point boundary static hidden
 * 提交时触发 submit(values, done)，done(null) 关闭弹层，done('错误信息') 留在表单并提示。
 */
import { get, chooseImage, chooseAudio } from '../../utils/request.js'
import { fileUrl } from '../../utils/config.js'

export default {
  name: 'sz-form',
  props: {
    fields: { type: Array, default: () => [] },
    title: { type: String, default: '编辑' },
  },
  emits: ['submit'],
  data() {
    return {
      visible: false,
      model: {},
      origin: null,
      error: '',
      submitting: false,
      mapModes: ['rect', 'circle', 'polygon'],
      previews: {},
      optionsCache: {},
    }
  },
  methods: {
    /** 打开表单：row 为编辑对象，overrides 为预填值 */
    open(row, overrides) {
      this.origin = row || null
      const model = {}
      this.fields.forEach((f) => {
        model[f.key] = row && row[f.key] !== undefined && row[f.key] !== null ? row[f.key] : (f.default !== undefined ? f.default : '')
      })
      Object.assign(model, overrides || {})
      this.model = model
      this.error = ''
      this.previews = {}
      this.fields.forEach((f) => {
        if (f.type === 'select' && f.url && !this.optionsCache[f.key]) {
          get(f.url).then((list) => {
            this.optionsCache[f.key] = (list || []).map((o) => ({ value: o.value !== undefined ? o.value : o.id, label: o.label !== undefined ? o.label : (o.name || o.title) }))
          }).catch(() => {
            this.optionsCache[f.key] = []
          })
        }
        if (f.type === 'upload' && model[f.key]) this.loadPreview(f)
      })
      this.visible = true
    },
    async loadPreview(f) {
      try {
        const att = await get('/api/files/' + this.model[f.key])
        this.previews[f.key] = fileUrl(att.url)
        if (!this.previews[f.key]) this.previews[f.key] = att.url
      } catch (e) {
        this.previews[f.key] = ''
      }
    },
    close() {
      this.visible = false
    },
    set(key, value) {
      this.model[key] = value
    },
    text(key) {
      const v = this.model[key]
      return v === undefined || v === null ? '' : String(v)
    },
    onSelect(f, e) {
      const opt = this.optionsOf(f)[Number(e.detail.value)]
      this.model[f.key] = opt ? opt.value : ''
    },
    optionsOf(f) {
      if (f.options) {
        return f.options.map((o) => (Array.isArray(o) ? { value: o[0], label: o[1] } : o))
      }
      if (f.map) return Object.keys(f.map).map((k) => ({ value: k, label: f.map[k] }))
      return this.optionsCache[f.key] || []
    },
    selectedLabel(f) {
      const hit = this.optionsOf(f).find((o) => String(o.value) === String(this.model[f.key]))
      return hit ? hit.label : (this.model[f.key] ? String(this.model[f.key]) : '')
    },
    datePart(key) {
      const t = String(this.model[key] || '').replace('T', ' ')
      return /^\d{4}-\d{2}-\d{2}/.test(t) ? t.substring(0, 10) : ''
    },
    timePart(key) {
      const t = String(this.model[key] || '')
      return /^\d{2}:\d{2}/.test(t.substring(11)) ? t.substring(11, 16) : ''
    },
    setDate(f, value) {
      this.model[f.key] = value + ' ' + (this.timePart(f.key) || '08:00') + ':00'
    },
    setTime(f, value) {
      const now = new Date()
      const today = now.getFullYear() + '-' + String(now.getMonth() + 1).padStart(2, '0') + '-' + String(now.getDate()).padStart(2, '0')
      this.model[f.key] = (this.datePart(f.key) || today) + ' ' + value + ':00'
    },
    choose(f) {
      const picker = f.media === 'audio' ? chooseAudio : chooseImage
      picker(f.visibility || 'PRIVATE').then((att) => {
        this.model[f.key] = att.id
        if (f.media !== 'audio') this.previews[f.key] = fileUrl(att.url)
        uni.showToast({ title: '上传成功', icon: 'success' })
      }).catch((err) => {
        if (err.message !== '已取消选择') uni.showToast({ title: err.message, icon: 'none' })
      })
    },
    previewImage(key) {
      if (this.previews[key]) uni.previewImage({ urls: [this.previews[key]] })
    },
    pointValue(f) {
      const a = Number(this.model[f.keys ? f.keys[0] : f.key + 'Lng'])
      const b = Number(this.model[f.keys ? f.keys[1] : f.key + 'Lat'])
      return isFinite(a) && isFinite(b) ? [a, b] : null
    },
    lngText(f) {
      const v = this.model[f.keys ? f.keys[0] : f.key + 'Lng']
      return v === '' || v === undefined || v === null ? '' : Number(v).toFixed(6)
    },
    latText(f) {
      const v = this.model[f.keys ? f.keys[1] : f.key + 'Lat']
      return v === '' || v === undefined || v === null ? '' : Number(v).toFixed(6)
    },
    setPoint(f, which, text) {
      const keys = f.keys || [f.key + 'Lng', f.key + 'Lat']
      this.model[keys[which === 'lng' ? 0 : 1]] = text === '' ? '' : Number(text)
    },
    onMapPoint(f, e) {
      if (!e.point) return
      const keys = f.keys || [f.key + 'Lng', f.key + 'Lat']
      this.model[keys[0]] = e.point[0]
      this.model[keys[1]] = e.point[1]
      if (f.onLocate) f.onLocate(this.model, e.point)
    },
    /** 调用设备定位：保存经度、纬度、坐标系、定位时间、精度和来源 */
    locate(f) {
      uni.getLocation({
        type: 'gcj02',
        isHighAccuracy: true,
        success: (res) => {
          const keys = f.keys || [f.key + 'Lng', f.key + 'Lat']
          this.model[keys[0]] = Number(res.longitude.toFixed(6))
          this.model[keys[1]] = Number(res.latitude.toFixed(6))
          this.model.coordSys = 'GCJ-02（系统定位）'
          this.model.accuracy = res.accuracy
          this.model.locatedAt = new Date().toISOString().replace('T', ' ').substring(0, 19)
          this.model.locationSource = 'GPS'
          if (f.onLocate) f.onLocate(this.model, [this.model[keys[0]], this.model[keys[1]], res])
        },
        fail: (err) => {
          const reason = (err && err.errMsg) || '定位失败'
          uni.showModal({
            title: '定位失败',
            content: '原因：' + reason + '。已保留当前填写内容，可手工输入或地图补位，并填写原因。',
            showCancel: false,
          })
        },
      })
    },
    onBoundaryMode(mode) {
      this.mapModes = [mode].concat(this.mapModes.filter((m) => m !== mode))
    },
    /** 前端参数校验，服务端仍会再次校验 */
    submit() {
      if (this.submitting) return
      this.error = ''
      for (const f of this.fields) {
        const v = this.model[f.key]
        if (f.required && (v === '' || v === undefined || v === null)) {
          this.error = '请填写' + f.label
          return
        }
        if (f.type === 'number' && v !== '' && v !== undefined && v !== null) {
          const n = Number(v)
          if (isNaN(n) || (f.min !== undefined && n < f.min) || (f.max !== undefined && n > f.max)) {
            this.error = f.label + '须在 ' + f.min + ' 至 ' + f.max + ' 之间'
            return
          }
        }
      }
      const values = Object.assign({}, this.model)
      this.submitting = true
      this.$emit('submit', values, (err) => {
        this.submitting = false
        if (err) this.error = err
        else this.visible = false
      })
    },
  },
}
</script>

<style scoped>
.sz-form-mask { position: fixed; left: 0; right: 0; top: 0; bottom: 0; background: rgba(0, 0, 0, 0.45); z-index: 999; display: flex; align-items: flex-end; }
.sz-form-sheet { width: 100%; max-height: 88vh; background: #fff; border-radius: 28rpx 28rpx 0 0; display: flex; flex-direction: column; }
.sz-form-head { display: flex; justify-content: space-between; align-items: center; padding: 28rpx 30rpx 12rpx; }
.sz-form-title { font-size: 32rpx; font-weight: 600; color: #14532d; }
.sz-form-close { font-size: 26rpx; color: #6b7280; }
.sz-form-body { padding: 0 30rpx; max-height: 62vh; box-sizing: border-box; }
.sz-field { padding: 14rpx 0 4rpx; }
.sz-field-label { font-size: 26rpx; color: #374151; margin-bottom: 10rpx; }
.sz-required { color: #dc2626; }
.sz-field-help { font-size: 22rpx; color: #9ca3af; margin-left: 12rpx; }
.sz-input { min-height: 72rpx; background: #f5f7f5; border-radius: 12rpx; padding: 16rpx 20rpx; font-size: 28rpx; color: #1f2937; box-sizing: border-box; }
.sz-textarea { width: 100%; }
.sz-picker { display: flex; align-items: center; }
.sz-static { background: #fff; color: #6b7280; }
.sz-row { display: flex; align-items: center; }
.sz-row > picker { flex: 1; }
.sz-row > .sz-input { flex: 1; margin-right: 14rpx; }
.sz-flex { flex: 1; margin-right: 14rpx; }
.sz-btn-outline { margin-top: 12rpx; display: inline-block; padding: 10rpx 26rpx; border: 1rpx solid #166534; color: #166534; border-radius: 999rpx; font-size: 26rpx; }
.sz-preview { width: 200rpx; height: 200rpx; border-radius: 12rpx; margin-bottom: 10rpx; }
.sz-point, .sz-boundary { margin-top: 6rpx; }
.sz-error { color: #dc2626; font-size: 24rpx; padding: 12rpx 0; }
.sz-form-foot { display: flex; border-top: 1rpx solid #eef0ee; }
.sz-form-cancel, .sz-form-submit { flex: 1; text-align: center; padding: 26rpx 0; font-size: 30rpx; }
.sz-form-cancel { color: #6b7280; }
.sz-form-submit { color: #166534; font-weight: 600; }
</style>
