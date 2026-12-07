<template>
  <view class="sz-list">
    <!-- 关键词与条件筛选 -->
    <view class="sz-search">
      <input v-if="config.keyword !== false" class="sz-search-input" v-model="kw" :placeholder="keywordPlaceholder"
             confirm-type="search" @confirm="search" />
      <view class="sz-search-btn" @click="search">查询</view>
      <view class="sz-search-btn sz-search-reset" @click="reset">重置</view>
    </view>
    <scroll-view v-if="config.filters && config.filters.length" scroll-x class="sz-filters">
      <picker v-for="f in config.filters" :key="f.key" mode="selector" :range="optionsOf(f)" range-key="label"
              @change="onFilter(f, $event)">
        <view class="sz-filter" :class="{ active: params[f.key] }">
          {{ f.label }}{{ params[f.key] ? '：' + labelOf(f, params[f.key]) : '' }} ▾
        </view>
      </picker>
    </scroll-view>

    <!-- 标题与工具栏 -->
    <view class="sz-toolbar">
      <text class="sz-total">共 {{ total }} 条</text>
      <view class="sz-toolbar-btns">
        <view v-for="a in config.toolbar || []" :key="a.title" class="sz-btn sz-btn-primary" size="mini"
              @click="$emit('toolbar', a.name)">{{ a.title }}</view>
        <view v-if="config.form" class="sz-btn sz-btn-primary" size="mini" @click="openForm(null)">新增</view>
        <view v-if="config.selectable !== false" class="sz-btn sz-btn-primary" @click="toggleAll">{{ allChecked ? '取消全选' : '全选本页' }}</view>
        <button class="sz-btn sz-btn-danger" size="mini" :disabled="!selected.length" @click="batchDelete">
          批量删除{{ selected.length ? '（' + selected.length + '）' : '' }}
        </button>
      </view>
    </view>

    <!-- 记录卡片：左侧复选框 -->
    <view v-if="rows.length === 0" class="sz-empty">{{ config.emptyText || '暂无数据' }}</view>
    <view v-for="row in rows" :key="row[idKey]" class="sz-card">
      <view class="sz-card-check" @click="toggle(row)">
        <view class="sz-checkbox" :class="{ on: selected.indexOf(row[idKey]) >= 0 }"></view>
      </view>
      <view class="sz-card-body" @click="$emit('detail', row)">
        <view class="sz-card-title">
          <text class="sz-card-name">{{ titleOf(row) }}</text>
          <text v-if="config.badgeKey" class="sz-card-badge"><sz-badge :value="row[config.badgeKey]" /></text>
        </view>
        <view v-for="c in showColumns" :key="c.key" class="sz-card-row">
          <text class="sz-card-label">{{ c.title }}：</text>
          <text class="sz-card-value">{{ cellText(c, row) }}</text>
        </view>
      </view>
      <view class="sz-card-ops">
        <view v-for="a in visibleActions(row)" :key="a.title" class="sz-btn sz-btn-ops" size="mini" @click="$emit('action', a.name, row)">{{ a.title }}</view>
        <view v-if="config.canDelete !== false" class="sz-btn sz-btn-ops-danger" size="mini"
              :class="{ disabled: canDelete(row) !== true }" @click="canDelete(row) === true && deleteOne(row)">删除</view>
      </view>
    </view>

    <!-- 分页：总条数、当前页、每页条数 -->
    <view v-if="rows.length" class="sz-pager">
      <view class="sz-pager-btn" :class="{ disabled: pageNum <= 1 }" @click="changePage(pageNum - 1)">上一页</view>
      <text class="sz-pager-info">第 {{ pageNum }} / {{ pages }} 页</text>
      <view class="sz-pager-btn" :class="{ disabled: pageNum >= pages }" @click="changePage(pageNum + 1)">下一页</view>
      <picker mode="selector" :range="sizeOptions" @change="onSizeChange">
        <view class="sz-pager-size">{{ pageSize }} 条/页</view>
      </picker>
    </view>

    <sz-form v-if="config.form" ref="form" :fields="config.form.fields" :title="formTitle" @submit="onFormSubmit" />
  </view>
</template>

<script>
/**
 * 移动端统一业务列表组件。
 * 与桌面端共用同一套接口约定：列表 GET {api}；新增 POST {api}；修改 POST {api}/{id}/update；
 * 删除 POST {api}/{id}/delete；批量删除 POST {api}/batch-delete {ids}。
 *
 * config: {
 *   api, fixedParams, idKey: 'id', titleKey: 'name', badgeKey: 'status',
 *   columns: [{ key, title, type: 'text|date|datetime|badge|number' }],
 *   filters: [{ key, label, type: 'select', options: [] }],
 *   canDelete: row => true | '不可删除原因', typeLabel: '记录', batchNote,
 *   form: { fields, beforeSubmit, afterSubmit }, toolbar: [{ name, title }],
 *   actions: [{ name, title, show: row => boolean }],
 * }
 * 事件：@detail(row)  @action(name, row)  @toolbar(name)  @loaded(rows)
 */
import { get, post } from '../../utils/request.js'
import { fmtDate, fmtNum, statusName, confirm, showBatchResult } from '../../utils/format.js'

export default {
  name: 'sz-list',
  props: {
    config: { type: Object, required: true },
    autoLoad: { type: Boolean, default: true },
  },
  emits: ['detail', 'action', 'toolbar', 'loaded'],
  data() {
    return {
      kw: '',
      params: {},
      rows: [],
      total: 0,
      pageNum: 1,
      pageSize: 10,
      selected: [],
      sizeOptions: [5, 10, 20, 50],
      editing: null,
    }
  },
  computed: {
    idKey() {
      return this.config.idKey || 'id'
    },
    pages() {
      return Math.max(1, Math.ceil(this.total / this.pageSize))
    },
    allChecked() {
      return this.rows.length > 0 && this.rows.every((r) => this.selected.indexOf(r[this.idKey]) >= 0)
    },
    showColumns() {
      return (this.config.columns || []).filter((c) => c.key !== (this.config.titleKey || 'name') && c.list !== false)
    },
    keywordPlaceholder() {
      const k = this.config.keyword
      return (k && k.placeholder) || '输入关键词查询'
    },
    formTitle() {
      if (!this.config.form) return ''
      return this.editing ? (this.config.form.editTitle || '编辑') : (this.config.form.addTitle || '新增')
    },
  },
  created() {
    this.pageSize = this.config.pageSize || 10
  },
  mounted() {
    if (this.autoLoad) this.reload()
  },
  methods: {
    optionsOf(f) {
      return [{ value: '', label: '全部' }].concat((f.options || []).map((o) => (
        Array.isArray(o) ? { value: o[0], label: o[1] } : o)))
    },
    labelOf(f, value) {
      const hit = this.optionsOf(f).find((o) => String(o.value) === String(value))
      return hit ? hit.label : value
    },
    onFilter(f, e) {
      const opt = this.optionsOf(f)[Number(e.detail.value)]
      this.params[f.key] = opt && opt.value !== '' ? opt.value : undefined
      this.search()
    },
    search() {
      this.pageNum = 1
      this.reload()
    },
    reset() {
      this.kw = ''
      this.params = {}
      this.pageNum = 1
      this.reload()
    },
    changePage(page) {
      this.pageNum = Math.max(1, Math.min(page, this.pages))
      this.reload()
    },
    onSizeChange(e) {
      this.pageSize = this.sizeOptions[Number(e.detail.value)]
      this.pageNum = 1
      this.reload()
    },
    /** 切换分页或筛选条件时清空选择，不暗中删除未展示的记录 */
    async reload() {
      const query = Object.assign({}, this.config.fixedParams || {}, this.params, {
        pageNum: this.pageNum,
        pageSize: this.pageSize,
      })
      if (this.kw.trim()) query.kw = this.kw.trim()
      try {
        const data = await get(this.config.api, query)
        const shown = (data.list || []).map((r) => r[this.idKey])
        const hidden = this.selected.filter((id) => shown.indexOf(id) < 0)
        if (hidden.length) {
          this.selected = []
          uni.showToast({ title: '切换了页面或筛选条件，之前的选择已清空', icon: 'none' })
        }
        this.rows = data.list || []
        this.total = data.total || 0
        this.pageNum = data.pageNum || this.pageNum
        this.$emit('loaded', this.rows)
      } catch (err) {
        this.rows = []
        this.total = 0
        uni.showToast({ title: err.message, icon: 'none' })
      }
    },
    titleOf(row) {
      const key = this.config.titleKey || 'name'
      const value = row[key] !== undefined && row[key] !== null && row[key] !== '' ? row[key]
        : row.title || row.username || row[this.idKey]
      return String(value)
    },
    cellText(c, row) {
      const value = row[c.key]
      if (c.type === 'date') return fmtDate(value, false)
      if (c.type === 'datetime') return fmtDate(value)
      if (c.type === 'number') return fmtNum(value, c.digits)
      if (c.type === 'badge') return statusName(value)
      if (c.render) return c.render(value, row)
      if (c.map && c.map[value] !== undefined) return c.map[value]
      return value === undefined || value === null || value === '' ? '—' : String(value)
    },
    toggle(row) {
      const id = row[this.idKey]
      const index = this.selected.indexOf(id)
      if (index >= 0) this.selected.splice(index, 1)
      else this.selected.push(id)
    },
    /** 全选 / 取消全选：只作用于当前页已显示的记录 */
    toggleAll() {
      const ids = this.rows.map((r) => r[this.idKey])
      const rest = this.selected.filter((id) => ids.indexOf(id) < 0)
      this.selected = this.allChecked ? rest : rest.concat(ids)
    },
    visibleActions(row) {
      return (this.config.actions || []).filter((a) => !a.show || a.show(row))
    },
    canDelete(row) {
      const cfg = this.config.canDelete
      if (cfg === false) return false
      if (!cfg) return true
      const r = cfg(row)
      if (r === undefined || r === null || r === true) return true
      return r === false ? '当前记录不可删除' : r
    },
    async deleteOne(row) {
      const label = this.config.typeLabel || '记录'
      const ok = await confirm('确定删除' + label + '「' + this.titleOf(row) + '」吗？' + (this.config.deleteNote || ''))
      if (!ok) return
      try {
        await post(this.config.api + '/' + row[this.idKey] + '/delete')
        uni.showToast({ title: '删除成功', icon: 'success' })
        this.selected = this.selected.filter((id) => id !== row[this.idKey])
        this.reload()
      } catch (err) {
        uni.showToast({ title: err.message, icon: 'none' })
      }
    },
    async batchDelete() {
      if (!this.selected.length) return
      const label = this.config.typeLabel || '记录'
      const ok = await confirm('即将删除' + label + ' ' + this.selected.length + ' 项。' + (this.config.batchNote
        || '删除前由服务端逐项校验角色、数据归属、状态及关联约束，失败项会给出原因。'))
      if (!ok) return
      try {
        const result = await post(this.config.api + '/batch-delete', { ids: this.selected })
        this.selected = []
        showBatchResult(result)
        this.reload()
      } catch (err) {
        uni.showToast({ title: err.message, icon: 'none' })
      }
    },
    /** 打开新增/编辑表单；overrides 为预填值 */
    openForm(row, overrides) {
      this.editing = row
      this.$nextTick(() => this.$refs.form.open(row, overrides))
    },
    async onFormSubmit(values, done) {
      const cfg = this.config.form
      const body = cfg.beforeSubmit ? (cfg.beforeSubmit(values, this.editing) || values) : values
      const id = this.editing ? this.editing[this.idKey] : null
      const url = id ? this.config.api + '/' + id + '/update' : this.config.api
      try {
        await post(url, body)
      } catch (err) {
        done(err.message)
        return
      }
      done(null)
      uni.showToast({ title: id ? '保存成功' : '新增成功', icon: 'success' })
      if (cfg.afterSubmit) cfg.afterSubmit(this.editing)
      this.reload()
    },
  },
}
</script>

<style scoped>
.sz-list { padding: 0 24rpx 40rpx; }
.sz-search { display: flex; align-items: center; padding: 20rpx 0 12rpx; }
.sz-search-input { flex: 1; height: 68rpx; background: #fff; border: 1rpx solid #e3e8e3; border-radius: 34rpx; padding: 0 26rpx; font-size: 26rpx; }
.sz-search-btn { margin-left: 14rpx; padding: 0 26rpx; height: 68rpx; line-height: 68rpx; background: #166534; color: #fff; border-radius: 34rpx; font-size: 26rpx; }
.sz-search-reset { background: #fff; color: #4b5563; border: 1rpx solid #e3e8e3; }
.sz-filters { white-space: nowrap; padding: 4rpx 0 12rpx; }
.sz-filter { display: inline-block; margin-right: 14rpx; padding: 8rpx 22rpx; background: #fff; border-radius: 999rpx; font-size: 24rpx; color: #4b5563; border: 1rpx solid #e3e8e3; }
.sz-filter.active { background: #dcfce7; color: #166534; border-color: #86efac; }
.sz-toolbar { display: flex; justify-content: space-between; align-items: center; padding: 8rpx 0 16rpx; }
.sz-total { color: #6b7280; font-size: 24rpx; }
.sz-toolbar-btns { display: flex; flex-wrap: wrap; justify-content: flex-end; }
.sz-btn { margin-left: 12rpx; margin-bottom: 8rpx; padding: 0 22rpx; height: 60rpx; line-height: 60rpx; border-radius: 30rpx; font-size: 24rpx; text-align: center; }
.sz-btn-primary { background: #166534; color: #fff; }
.sz-btn-danger { background: #fff; color: #dc2626; border: 1rpx solid #fecaca; }
.sz-btn-danger[disabled] { color: #c4c4c4; border-color: #eee; background: #fafafa; }
.sz-empty { text-align: center; color: #9ca3af; padding: 120rpx 0; font-size: 26rpx; }
.sz-card { display: flex; align-items: stretch; background: #fff; border-radius: 18rpx; margin-bottom: 18rpx; padding: 22rpx 20rpx; box-shadow: 0 2rpx 8rpx rgba(0, 0, 0, 0.04); }
.sz-card-check { display: flex; align-items: flex-start; padding: 6rpx 18rpx 0 0; }
.sz-checkbox { width: 36rpx; height: 36rpx; border: 2rpx solid #cbd5e1; border-radius: 8rpx; }
.sz-checkbox.on { background: #166534; border-color: #166534; }
.sz-card-body { flex: 1; min-width: 0; }
.sz-card-title { display: flex; justify-content: space-between; align-items: center; margin-bottom: 8rpx; }
.sz-card-name { font-size: 30rpx; font-weight: 600; color: #1f2937; }
.sz-card-badge { flex-shrink: 0; margin-left: 12rpx; }
.sz-card-row { display: flex; font-size: 24rpx; line-height: 40rpx; }
.sz-card-label { color: #6b7280; flex-shrink: 0; }
.sz-card-value { color: #1f2937; word-break: break-all; }
.sz-card-ops { display: flex; flex-direction: column; justify-content: center; margin-left: 12rpx; }
.sz-btn-ops { margin: 0 0 10rpx 0; padding: 0 18rpx; height: 52rpx; line-height: 52rpx; font-size: 22rpx; background: #eff6ff; color: #1d4ed8; border-radius: 26rpx; }
.sz-btn-ops-danger { margin: 0; padding: 0 18rpx; height: 52rpx; line-height: 52rpx; font-size: 22rpx; background: #fff; color: #dc2626; border: 1rpx solid #fecaca; border-radius: 26rpx; }
.sz-btn-ops-danger.disabled { color: #c4c4c4; border-color: #eee; }
.sz-pager { display: flex; align-items: center; justify-content: space-between; padding: 20rpx 0; font-size: 24rpx; color: #4b5563; }
.sz-pager-btn { padding: 10rpx 22rpx; background: #fff; border-radius: 999rpx; }
.sz-pager-btn.disabled { color: #c4c4c4; }
.sz-pager-size { padding: 10rpx 18rpx; background: #fff; border-radius: 999rpx; }
</style>
