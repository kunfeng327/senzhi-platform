<template>
  <view class="sz-page">
    <sz-list ref="list" :config="config" @action="onAction" @toolbar="onToolbar" />
  </view>
</template>

<script>
/**
 * 我的收藏：收藏的物种列表，可单个或批量取消收藏。
 * 取消收藏按物种 ID 调用 /api/species/{id}/unfavorite 与 /api/species/favorites/batch-delete。
 */
import { post } from '../../utils/request.js'
import { confirm, showBatchResult } from '../../utils/format.js'

export default {
  data() {
    return {
      config: {
        api: '/api/species/favorites',
        titleKey: 'name',
        typeLabel: '收藏',
        keywordPlaceholder: '名称 / 学名 / 物种编号',
        canDelete: false,
        toolbar: [{ name: 'unfavoriteBatch', title: '批量取消收藏' }],
        actions: [{ name: 'unfavorite', title: '取消收藏' }],
        columns: [
          { key: 'scientific_name', title: '学名' },
          { key: 'category', title: '类别', type: 'badge' },
          { key: 'protection_level', title: '保护等级' },
          { key: 'habitat', title: '生境' },
          { key: 'favorited_at', title: '收藏时间', type: 'datetime' },
        ],
      },
    }
  },
  onShow() {
    if (this.$refs.list) this.$refs.list.reload()
  },
  methods: {
    async onAction(name, row) {
      if (name !== 'unfavorite') return
      const ok = await confirm('确定取消收藏「' + row.name + '」吗？')
      if (!ok) return
      try {
        await post('/api/species/' + row.id + '/unfavorite')
        uni.showToast({ title: '已取消收藏', icon: 'success' })
        this.$refs.list.reload()
      } catch (err) {
        uni.showToast({ title: err.message, icon: 'none' })
      }
    },
    async onToolbar(name) {
      if (name !== 'unfavoriteBatch') return
      const list = this.$refs.list
      if (!list.selected.length) {
        uni.showToast({ title: '请先勾选要取消收藏的物种', icon: 'none' })
        return
      }
      const ok = await confirm('确定取消收藏选中的 ' + list.selected.length + ' 个物种吗？')
      if (!ok) return
      try {
        const result = await post('/api/species/favorites/batch-delete', { ids: list.selected })
        list.selected = []
        showBatchResult(result)
        list.reload()
      } catch (err) {
        uni.showToast({ title: err.message, icon: 'none' })
      }
    },
  },
}
</script>
