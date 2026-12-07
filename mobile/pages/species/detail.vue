<template>
  <view class="sz-page">
    <view v-if="!detail" class="sz-empty">{{ error || '档案加载中…' }}</view>

    <view v-else>
      <!-- 头部：图片、名称、收藏 -->
      <view class="dt-head">
        <image class="dt-img" :src="detail.imageUrl || '/static/species-placeholder.svg'" mode="aspectFill" @click="preview" />
        <view class="dt-info">
          <view class="dt-name">{{ detail.name }}</view>
          <view class="dt-sci">{{ detail.scientificName }}</view>
          <view class="dt-tags">
            <sz-badge :value="detail.category" />
            <sz-badge v-if="detail.protectionLevel" :text="'保护等级：' + detail.protectionLevel" type="warn" />
          </view>
          <view class="dt-path">{{ pathText }}</view>
        </view>
      </view>

      <view class="dt-actions">
        <view v-if="me" class="sz-btn-outline" @click="toggleFavorite">{{ detail.favorited ? '★ 已收藏' : '☆ 收藏' }}</view>
        <view v-else class="sz-btn-outline" @click="toLogin">☆ 登录后收藏</view>
        <view v-if="detail.canEdit" class="sz-btn-outline" @click="openEdit">编辑档案</view>
        <view v-if="detail.canPropose" class="sz-btn-outline" @click="$refs.proposeForm.open(null, {})">提交修改建议</view>
      </view>

      <!-- 档案 -->
      <view class="sz-card-box">
        <view class="sz-kv"><text class="sz-kv-label">物种编号</text><text class="sz-kv-value">{{ detail.speciesNo }}</text></view>
        <view class="sz-kv"><text class="sz-kv-label">生境</text><text class="sz-kv-value">{{ detail.habitat || '—' }}</text></view>
        <view class="sz-kv"><text class="sz-kv-label">保护等级来源</text><text class="sz-kv-value">{{ detail.protectionSource || '—' }}</text></view>
        <view class="sz-kv"><text class="sz-kv-label">资料来源</text><text class="sz-kv-value">{{ detail.source || '—' }}</text></view>
        <view class="sz-kv"><text class="sz-kv-label">样本</text><text class="sz-kv-value">图像 {{ stats.image || 0 }} 份 · 音频 {{ stats.audio || 0 }} 份 · 待鉴定 {{ stats.pending || 0 }} 份</text></view>
      </view>

      <view class="sz-section-title">形态特征</view>
      <view class="sz-card-box dt-text">{{ detail.features || '暂无资料' }}</view>
      <view class="sz-section-title">简介</view>
      <view class="sz-card-box dt-text">{{ detail.description || '暂无资料' }}</view>

      <!-- 知识关系 -->
      <view class="sz-section-title">知识关系</view>
      <view class="sz-card-box">
        <view v-if="!detail.relations.length" class="sz-muted">暂无知识关系</view>
        <view v-for="r in detail.relations" :key="r.id" class="dt-rel">
          <text>{{ relationText(r) }}</text>
        </view>
      </view>

      <!-- 样本 -->
      <view class="sz-section-title">样本</view>
      <view class="sz-card-box">
        <view v-if="!samples.length" class="sz-muted">暂无样本</view>
        <view class="dt-samples">
          <view v-for="s in samples" :key="s.id" class="dt-sample">
            <image v-if="s.media_type === 'IMAGE'" class="dt-sample-img" :src="fileUrl(s.url)" mode="aspectFill" @click="previewSample(s)" />
            <view v-else class="dt-audio">
              <text class="sz-muted">声音样本</text>
              <!-- #ifdef H5 -->
              <audio :src="fileUrl(s.url)" controls style="width:100%" />
              <!-- #endif -->
              <!-- #ifndef H5 -->
              <view class="sz-btn-outline" @click="playAudio(s)">播放</view>
              <!-- #endif -->
            </view>
          </view>
        </view>
      </view>

      <!-- 公开观察记录 -->
      <view class="sz-section-title">公开观察记录（{{ detail.observationCount }} 条）</view>
      <view class="sz-card-box">
        <view v-if="!detail.observations.length" class="sz-muted">暂无公开的观察记录</view>
        <view v-for="o in detail.observations" :key="o.id" class="dt-rel">
          <text>{{ fmtDate(o.observe_date, false) }} · {{ o.area_region || '位置未公开' }} · 数量 {{ o.quantity }}<text v-if="o.behavior"> · {{ o.behavior }}</text></text>
        </view>
        <view class="sz-muted" style="margin-top:10rpx">公开记录只显示行政区。</view>
      </view>
      <view style="height:30rpx" />
    </view>

    <!-- 管理员编辑档案 -->
    <sz-form v-if="detail && detail.canEdit" ref="editForm" :fields="editFields" title="编辑物种档案" @submit="saveEdit" />

    <!-- 专家提交修改建议 -->
    <sz-form v-if="detail && detail.canPropose" ref="proposeForm" :fields="proposeFields" title="提交修改建议" @submit="savePropose" />
  </view>
</template>

<script>
/**
 * 物种详情：档案、知识关系、样本、公开观察记录。登录用户可收藏；
 * 管理员可编辑档案，专家可提交修改建议（审核通过后才生效）。
 */
import { get, post } from '../../utils/request.js'
import { getMe } from '../../utils/auth.js'
import { fmtDate } from '../../utils/format.js'
import { fileUrl } from '../../utils/config.js'

const RELATION_NAMES = { HABITAT: '栖息于', FOOD: '取食', PREDATES: '捕食', RELATED: '相关', BELONGS_TO: '属于', BEHAVIOR: '行为' }
const ENTITY_NAMES = { HABITAT: '生境', FOOD: '食物', BEHAVIOR: '行为', THREAT: '威胁因素', GUIDE: '观察指南' }
const FIELD_NAMES = { features: '形态特征', habitat: '生境', description: '简介', protection_level: '保护等级', source: '资料来源' }

export default {
  data() {
    return {
      me: getMe(),
      id: null,
      detail: null,
      samples: [],
      error: '',
      editFields: [
        { key: 'name', label: '中文名', required: true },
        { key: 'scientificName', label: '学名', required: true },
        { key: 'category', label: '类别', type: 'select', required: true, options: [{ value: 'ANIMAL', label: '动物' }, { value: 'PLANT', label: '植物' }] },
        { key: 'habitat', label: '生境' },
        { key: 'protectionLevel', label: '保护等级（不确定不要填写）' },
        { key: 'protectionSource', label: '保护等级来源（录入保护等级时必填）' },
        { key: 'source', label: '资料来源' },
        { key: 'status', label: '状态', type: 'select', options: [{ value: 'PUBLISHED', label: '已发布' }, { value: 'DRAFT', label: '草稿' }] },
        { key: 'features', label: '形态特征', type: 'textarea' },
        { key: 'description', label: '简介', type: 'textarea' },
      ],
      proposeFields: [
        { key: 'fieldName', label: '修改字段', type: 'select', required: true,
          options: Object.keys(FIELD_NAMES).map((k) => ({ value: k, label: FIELD_NAMES[k] })) },
        { key: 'newValue', label: '修改后内容', type: 'textarea', required: true },
        { key: 'reason', label: '修改理由与依据', type: 'textarea', required: true, help: '建议由管理员审核通过后生效' },
      ],
    }
  },
  computed: {
    stats() {
      return this.detail ? this.detail.sampleStats : {}
    },
    pathText() {
      return ((this.detail && this.detail.taxonPath) || []).map((t) => t.rankName + ' ' + t.name).join(' › ')
    },
  },
  onLoad(options) {
    this.id = options && options.id ? Number(options.id) : null
  },
  onShow() {
    this.me = getMe()
    this.load()
  },
  methods: {
    fmtDate,
    fileUrl,
    relationText(r) {
      const forward = r.subject_type === 'SPECIES'
      const name = forward ? r.object_name : r.subject_name
      const type = forward ? r.object_type : r.subject_type
      const typeName = type === 'SPECIES' ? '物种' : (ENTITY_NAMES[forward ? r.object_entity_type : r.subject_entity_type] || '知识条目')
      return (forward ? '' : '被 ') + (RELATION_NAMES[r.relation_type] || r.relation_type) + ' · ' + typeName + '：' + name
    },
    openEdit() {
      this.$refs.editForm.open(this.detail, { category: this.detail.category, status: this.detail.status })
    },
    async load() {
      if (!this.id) {
        this.error = '未指定物种'
        return
      }
      try {
        this.detail = await get('/api/species/' + this.id)
        uni.setNavigationBarTitle({ title: this.detail.name })
        const page = await get('/api/species/samples', { speciesId: this.id, pageSize: 30 })
        this.samples = page.list || []
      } catch (err) {
        this.error = err.message
      }
    },
    toLogin() {
      uni.navigateTo({ url: '/pages/home/login?redirect=' + encodeURIComponent('/pages/species/detail?id=' + this.id) })
    },
    async toggleFavorite() {
      try {
        await post('/api/species/' + this.id + (this.detail.favorited ? '/unfavorite' : '/favorite'))
        uni.showToast({ title: this.detail.favorited ? '已取消收藏' : '收藏成功', icon: 'success' })
        this.detail = await get('/api/species/' + this.id)
      } catch (err) {
        uni.showToast({ title: err.message, icon: 'none' })
      }
    },
    preview() {
      if (this.detail.imageUrl) uni.previewImage({ urls: [this.detail.imageUrl] })
    },
    previewSample(s) {
      uni.previewImage({ urls: [fileUrl(s.url)] })
    },
    playAudio(s) {
      this.innerAudio = this.innerAudio || uni.createInnerAudioContext()
      this.innerAudio.src = fileUrl(s.url)
      this.innerAudio.play()
    },
    async saveEdit(values, done) {
      try {
        if (values.protectionLevel && !values.protectionSource) throw new Error('录入保护等级必须填写明确来源')
        await post('/api/species/' + this.id + '/update', values)
        done(null)
        uni.showToast({ title: '保存成功', icon: 'success' })
        this.load()
      } catch (err) {
        done(err.message)
      }
    },
    async savePropose(values, done) {
      try {
        await post('/api/species/' + this.id + '/changes', values)
        done(null)
        uni.showToast({ title: '修改建议已提交', icon: 'success' })
      } catch (err) {
        done(err.message)
      }
    },
  },
}
</script>

<style scoped>
.dt-head { display: flex; background: #fff; border-radius: 18rpx; padding: 20rpx; margin-bottom: 16rpx; }
.dt-img { width: 240rpx; height: 240rpx; border-radius: 12rpx; background: #f0fdf4; flex-shrink: 0; margin-right: 20rpx; }
.dt-info { flex: 1; min-width: 0; }
.dt-name { font-size: 36rpx; font-weight: 700; color: #14532d; }
.dt-sci { font-size: 24rpx; color: #6b7280; font-style: italic; margin-bottom: 10rpx; }
.dt-tags { display: flex; flex-wrap: wrap; margin-bottom: 10rpx; }
.dt-path { font-size: 22rpx; color: #4b5563; }
.dt-actions { display: flex; flex-wrap: wrap; margin-bottom: 6rpx; }
.dt-actions .sz-btn-outline { margin: 0 12rpx 12rpx 0; }
.dt-text { font-size: 27rpx; line-height: 46rpx; white-space: pre-wrap; }
.dt-rel { padding: 10rpx 0; border-bottom: 1rpx dashed #e3e8e3; font-size: 26rpx; }
.dt-rel:last-child { border-bottom: 0; }
.dt-samples { display: flex; flex-wrap: wrap; }
.dt-sample { width: 200rpx; margin: 0 14rpx 14rpx 0; }
.dt-sample-img { width: 200rpx; height: 200rpx; border-radius: 12rpx; background: #f0fdf4; }
.dt-audio { padding-top: 20rpx; }
</style>
