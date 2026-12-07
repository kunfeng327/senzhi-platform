<template>
  <view class="sz-page">
    <sz-list ref="list" :config="config" @toolbar="onToolbar" />
  </view>
</template>

<script>
/**
 * 文件管理：本人上传的文件，管理员可管理全部。已关联业务数据的文件不能删除。
 */
import { getMe, isAdmin } from '../../utils/auth.js'
import { chooseImage, chooseAudio } from '../../utils/request.js'
import { fileUrl } from '../../utils/config.js'

export default {
  data() {
    const me = getMe()
    return {
      me,
      config: {
        api: '/api/files',
        titleKey: 'original_name',
        typeLabel: '文件',
        keywordPlaceholder: '文件名',
        filters: [
          { key: 'mediaType', label: '类型', type: 'select', options: [{ value: 'IMAGE', label: '图片' }, { value: 'AUDIO', label: '音频' }] },
          { key: 'visibility', label: '可见性', type: 'select', options: [{ value: 'PUBLIC', label: '公开' }, { value: 'PRIVATE', label: '私有' }] },
        ],
        toolbar: [{ name: 'image', title: '上传图片' }, { name: 'audio', title: '上传音频' }],
        columns: [
          { key: 'media_type', title: '类型', type: 'badge' },
          { key: 'visibility', title: '可见性', type: 'badge' },
          { key: 'size', title: '大小', render: (v) => (Number(v) / 1024).toFixed(1) + ' KB' },
          { key: 'uploader_name', title: '上传人', render: (v) => v || '—' },
          { key: 'relation_count', title: '关联业务数' },
          { key: 'created_at', title: '上传时间', type: 'datetime' },
        ],
        canDelete: (row) => {
          if (row.relation_count > 0) return '文件已关联业务数据，不能删除'
          return isAdmin() || row.uploader_id === me.id ? true : '只能删除本人上传的文件'
        },
      },
    }
  },
  onShow() {
    if (this.$refs.list) this.$refs.list.reload()
  },
  methods: {
    async onToolbar(name) {
      try {
        const att = name === 'audio' ? await chooseAudio('PRIVATE') : await chooseImage('PRIVATE')
        uni.showToast({ title: '上传成功', icon: 'success' })
        if (att && att.mediaType === 'IMAGE' && att.url) {
          uni.previewImage({ urls: [fileUrl(att.url)] })
        }
        this.$refs.list.reload()
      } catch (err) {
        if (err.message !== '已取消选择') uni.showToast({ title: err.message, icon: 'none' })
      }
    },
  },
}
</script>
