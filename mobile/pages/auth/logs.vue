<template>
  <view class="sz-page">
    <view v-if="!admin" class="sz-tip">操作日志仅系统管理员可用。</view>
    <sz-list v-else :config="config" @action="onAction" />
  </view>
</template>

<script>
/**
 * 操作日志：管理员查询系统操作记录。日志只读，删除表示归档。
 */
import { isAdmin } from '../../utils/auth.js'

export default {
  data() {
    return {
      admin: isAdmin(),
      config: {
        api: '/api/admin/logs',
        titleKey: 'action',
        typeLabel: '日志',
        keyword: false,
        badgeKey: 'result',
        deleteNote: '日志删除为归档操作，归档后不再显示。',
        filters: [
          { key: 'result', label: '结果', type: 'select', options: [{ value: 'SUCCESS', label: '成功' }, { value: 'FAIL', label: '失败' }] },
          { key: 'bizType', label: '业务类型', type: 'select', options: [
            { value: 'USER', label: '账号' }, { value: 'SPECIES', label: '物种' }, { value: 'SAMPLE', label: '样本' },
            { value: 'FAVORITE', label: '收藏' }, { value: 'TASK', label: '任务' }, { value: 'POST', label: '帖子' },
            { value: 'FILE', label: '文件' }, { value: 'OBSERVATION', label: '观察记录' },
          ] },
        ],
        columns: [
          { key: 'created_at', title: '时间', type: 'datetime' },
          { key: 'operator_name', title: '操作人' },
          { key: 'biz_type', title: '业务类型' },
          { key: 'target_id', title: '对象编号', render: (v) => v || '—' },
          { key: 'ip', title: 'IP', render: (v) => v || '—' },
        ],
        actions: [{ name: 'detail', title: '详情' }],
      },
    }
  },
  methods: {
    onAction(name, row) {
      if (name !== 'detail') return
      const lines = [
        '时间：' + row.created_at, '操作人：' + row.operator_name, '操作：' + row.action,
        '业务类型：' + row.biz_type, '对象编号：' + (row.target_id || '—'),
        '结果：' + (row.result === 'SUCCESS' ? '成功' : '失败'),
        '成功 ' + (row.affected_count || 0) + ' 项，失败 ' + (row.fail_count || 0) + ' 项',
        'IP：' + (row.ip || '—'), '详情：' + (row.detail || '—'),
      ]
      uni.showModal({ title: '操作日志详情', content: lines.join('\n'), showCancel: false })
    },
  },
}
</script>
