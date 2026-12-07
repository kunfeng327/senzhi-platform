<template>
  <view class="sz-page">
    <!-- 搜索与分类入口 -->
    <view class="sp-search">
      <input class="sp-search-input" v-model="kw" placeholder="名称 / 学名 / 物种编号" confirm-type="search" @confirm="search" />
      <view class="sp-search-btn" @click="search">查询</view>
      <view class="sp-search-btn sp-tree-btn" @click="treeOpen = !treeOpen">分类树</view>
    </view>
    <view class="sp-chips">
      <view class="sp-chip" :class="{ active: !category }" @click="setCategory('')">全部</view>
      <view class="sp-chip" :class="{ active: category === 'ANIMAL' }" @click="setCategory('ANIMAL')">动物</view>
      <view class="sp-chip" :class="{ active: category === 'PLANT' }" @click="setCategory('PLANT')">植物</view>
      <view v-if="taxonId" class="sp-chip active" @click="setTaxon(null)">分类 #{{ taxonId }} ✕</view>
    </view>

    <!-- 分类树：点击节点筛选该分类下的全部物种 -->
    <view v-if="treeOpen" class="sp-tree">
      <input class="sz-input sp-tree-kw" v-model="treeKw" placeholder="搜索分类名称" confirm-type="search" @confirm="loadTree" />
      <view class="sz-muted" style="padding:10rpx 0">界 → 门 → 纲 → 目 → 科 → 属 → 种；点击名称筛选，点击箭头折叠</view>
      <view v-if="!flatTree.length" class="sz-empty">未找到匹配的分类</view>
      <view v-for="n in flatTree" :key="n.id" class="sp-tree-row" :class="{ active: n.id === taxonId }"
            :style="{ paddingLeft: (16 + n.depth * 26) + 'rpx' }" @click="pickTaxon(n)">
        <text class="sp-caret" @click.stop="toggle(n)">{{ n.children && n.children.length ? (collapsed.indexOf(n.id) >= 0 ? '▸' : '▾') : '' }}</text>
        <text>{{ n.rankName }} {{ n.name }}</text>
        <text v-if="n.count" class="sp-count">{{ n.count }}</text>
      </view>
    </view>

    <!-- 物种卡片 -->
    <view class="sp-head">
      <text class="sz-muted">共 {{ total }} 个物种</text>
    </view>
    <view v-if="!rows.length && loaded" class="sz-empty">暂无数据</view>
    <view class="sp-grid">
      <view v-for="s in rows" :key="s.id" class="sp-card" @click="open(s.id)">
        <image class="sp-img" :src="s.image_url || '/static/species-placeholder.svg'" mode="aspectFill" />
        <view class="sp-name">{{ s.name }}</view>
        <view class="sp-sci">{{ s.scientific_name }}</view>
        <view class="sp-tags">
          <sz-badge :value="s.category" />
          <sz-badge v-if="s.protection_level" :text="s.protection_level" type="warn" />
        </view>
      </view>
    </view>
    <view v-if="rows.length" class="sp-pager">
      <view class="sp-pager-btn" :class="{ disabled: pageNum <= 1 }" @click="changePage(pageNum - 1)">上一页</view>
      <text>第 {{ pageNum }} / {{ pages }} 页</text>
      <view class="sp-pager-btn" :class="{ disabled: pageNum >= pages }" @click="changePage(pageNum + 1)">下一页</view>
    </view>
  </view>
</template>

<script>
/**
 * 物种图鉴（tabBar 页）：分类树 + 物种卡片，游客可浏览已发布的物种。
 */
import { get } from '../../utils/request.js'

const PAGE_SIZE = 10

export default {
  data() {
    return {
      kw: '',
      category: '',
      taxonId: null,
      treeOpen: false,
      treeKw: '',
      tree: [],
      collapsed: [],
      rows: [],
      total: 0,
      pageNum: 1,
      loaded: false,
    }
  },
  computed: {
    pages() {
      return Math.max(1, Math.ceil(this.total / PAGE_SIZE))
    },
    /** 把分类树按展开状态铺平成列表 */
    flatTree() {
      const out = []
      const walk = (nodes, depth) => (nodes || []).forEach((n) => {
        out.push(Object.assign({}, n, { depth }))
        if (this.collapsed.indexOf(n.id) < 0) walk(n.children, depth + 1)
      })
      walk(this.tree, 0)
      return out
    },
  },
  onShow() {
    this.load()
  },
  methods: {
    search() {
      this.pageNum = 1
      this.load()
    },
    setCategory(c) {
      this.category = c
      this.search()
    },
    setTaxon(id) {
      this.taxonId = id
      this.search()
    },
    changePage(p) {
      this.pageNum = Math.min(Math.max(1, p), this.pages)
      this.load()
    },
    pickTaxon(n) {
      if (n.speciesId) {
        uni.navigateTo({ url: '/pages/species/detail?id=' + n.speciesId })
        return
      }
      this.setTaxon(n.id)
    },
    toggle(n) {
      const i = this.collapsed.indexOf(n.id)
      if (i >= 0) this.collapsed.splice(i, 1)
      else this.collapsed.push(n.id)
    },
    async loadTree() {
      try {
        const data = await get('/api/species/taxa/tree', { kw: this.treeKw.trim() || undefined })
        this.tree = data.tree || []
        // 搜索命中的节点自动展开
        const expand = data.expandIds || []
        expand.forEach((id) => {
          const i = this.collapsed.indexOf(id)
          if (i >= 0) this.collapsed.splice(i, 1)
        })
      } catch (err) {
        uni.showToast({ title: err.message, icon: 'none' })
      }
    },
    async load() {
      try {
        const data = await get('/api/species/page', {
          kw: this.kw.trim() || undefined, category: this.category || undefined,
          taxonId: this.taxonId || undefined, pageNum: this.pageNum, pageSize: PAGE_SIZE,
        })
        this.rows = data.list || []
        this.total = data.total || 0
      } catch (err) {
        uni.showToast({ title: err.message, icon: 'none' })
      }
      this.loaded = true
    },
    open(id) {
      uni.navigateTo({ url: '/pages/species/detail?id=' + id })
    },
  },
  watch: {
    treeOpen(open) {
      if (open && !this.tree.length) this.loadTree()
    },
  },
}
</script>

<style scoped>
.sp-search { display: flex; align-items: center; margin-bottom: 14rpx; }
.sp-search-input { flex: 1; height: 72rpx; background: #fff; border-radius: 36rpx; padding: 0 26rpx; font-size: 26rpx; }
.sp-search-btn { margin-left: 12rpx; padding: 0 26rpx; height: 72rpx; line-height: 72rpx; background: #166534; color: #fff; border-radius: 36rpx; font-size: 26rpx; }
.sp-tree-btn { background: #fff; color: #166534; border: 1rpx solid #86efac; }
.sp-chips { display: flex; flex-wrap: wrap; margin-bottom: 12rpx; }
.sp-chip { padding: 8rpx 24rpx; margin: 0 12rpx 10rpx 0; background: #fff; border-radius: 999rpx; font-size: 24rpx; color: #4b5563; border: 1rpx solid #e3e8e3; }
.sp-chip.active { background: #dcfce7; color: #166534; border-color: #86efac; }
.sp-tree { background: #fff; border-radius: 16rpx; padding: 16rpx 20rpx; margin-bottom: 16rpx; max-height: 620rpx; overflow-y: auto; }
.sp-tree-kw { margin-bottom: 10rpx; }
.sp-tree-row { display: flex; align-items: center; min-height: 68rpx; border-radius: 10rpx; font-size: 26rpx; color: #1f2937; }
.sp-tree-row.active { background: #dcfce7; color: #14532d; font-weight: 600; }
.sp-caret { width: 40rpx; color: #9ca3af; }
.sp-count { margin-left: auto; font-size: 20rpx; color: #6b7280; background: #f3f4f6; border-radius: 8rpx; padding: 0 10rpx; }
.sp-head { padding: 6rpx 0 12rpx; }
.sp-grid { display: flex; flex-wrap: wrap; justify-content: space-between; }
.sp-card { width: calc(50% - 8rpx); background: #fff; border-radius: 16rpx; overflow: hidden; margin-bottom: 16rpx; padding-bottom: 12rpx; }
.sp-img { width: 100%; height: 220rpx; display: block; background: #f0fdf4; }
.sp-name { font-size: 29rpx; font-weight: 600; padding: 10rpx 14rpx 2rpx; }
.sp-sci { font-size: 21rpx; color: #6b7280; font-style: italic; padding: 0 14rpx 8rpx; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.sp-tags { display: flex; padding: 0 14rpx; }
.sp-pager { display: flex; align-items: center; justify-content: space-between; font-size: 24rpx; color: #4b5563; padding: 16rpx 0 30rpx; }
.sp-pager-btn { padding: 12rpx 26rpx; background: #fff; border-radius: 999rpx; }
.sp-pager-btn.disabled { color: #c4c4c4; }
</style>
