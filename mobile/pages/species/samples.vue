<template>
  <view class="sz-page">
    <sz-list :config="config" />
  </view>
</template>

<script>
/**
 * 样本库：图像与声音样本。默认浏览公开样本；带 mine=1 时只看本人上传的样本。
 * 登录用户可上传样本，仅上传者和管理员可删除。
 */
import { getMe, isAdmin } from '../../utils/auth.js'

export default {
  data() {
    const me = getMe()
    return {
      config: {
        api: '/api/species/samples',
        fixedParams: { speciesId: '', mediaType: '' },
        titleKey: 'sample_no',
        typeLabel: '样本',
        keywordPlaceholder: '物种名称 / 样本编号',
        filters: [
          { key: 'mediaType', label: '类型', type: 'select', options: [{ value: 'IMAGE', label: '图像' }, { value: 'AUDIO', label: '音频' }] },
          { key: 'speciesId', label: '物种', type: 'select', url: '/api/species/options' },
        ],
        columns: [
          { key: 'species_name', title: '物种', render: (v) => v || '待鉴定' },
          { key: 'media_type', title: '类型', type: 'badge' },
          { key: 'source', title: '来源', type: 'badge' },
          { key: 'creator_name', title: '上传人' },
          { key: 'collected_at', title: '采集时间', type: 'datetime' },
        ],
        canDelete: (row) => {
          if (!me) return '游客无删除权限，请先登录'
          return isAdmin() || row.creator_id === me.id ? true : '仅上传者或管理员可删除'
        },
        form: me ? {
          fields: [
            { key: 'attachmentId', label: '媒体文件', type: 'upload', required: true, help: '图片不超过 10MB；音频不超过 30MB' },
            { key: 'speciesId', label: '物种', type: 'select', url: '/api/species/options', help: '不能确定可不选，样本进入待鉴定' },
            { key: 'description', label: '说明', type: 'textarea', maxlength: 500 },
          ],
          beforeSubmit: (v) => ({ attachmentId: v.attachmentId, speciesId: v.speciesId || null, description: v.description || null }),
        } : undefined,
      },
    }
  },
  onLoad(options) {
    if (options && options.mine === '1') {
      this.mine = true
      this.config.api = '/api/species/samples/mine'
      uni.setNavigationBarTitle({ title: '我的样本' })
    }
    if (options && options.speciesId) this.config.fixedParams.speciesId = options.speciesId
    if (options && options.mediaType) this.config.fixedParams.mediaType = options.mediaType
  },
}
</script>
