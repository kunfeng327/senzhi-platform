<template>
  <view class="sz-page">
    <view v-if="!canManage" class="sz-tip">新增与下发任务需单位管理者或系统管理员；作业人员请在“我的任务”中执行。</view>
    <sz-list v-if="ready" ref="list" :config="cfg" @detail="openDetail" @action="onAction" />
  </view>
</template>

<script>
/**
 * 调查任务列表（移动端）：查询、筛选、新增/编辑、发布、取消、删除。
 * 新增/编辑/删除仅系统管理员与单位管理者可用；离线或弱网时请求失败会给出明确提示。
 */
import { get, post } from '../../utils/request.js'
import { hasRole, isAdmin } from '../../utils/auth.js'
import { confirm, toast } from '../../utils/format.js'

const STATUS = { DRAFT: '草稿', WAIT_ACCEPT: '待接收', WAIT_START: '已下发', IN_PROGRESS: '进行中',
  WAIT_ACCEPTANCE: '待验收', NEED_FIX: '已退回', COMPLETED: '已通过', CANCELLED: '已取消' }

export default {
  data() {
    const canManage = isAdmin() || hasRole('ORG_MANAGER')
    const statusOptions = Object.keys(STATUS).map((k) => [k, STATUS[k]])
    return {
      canManage,
      ready: true,
      cfg: {
        api: '/api/tasks',
        titleKey: 'goal',
        badgeKey: 'status',
        typeLabel: '任务',
        columns: [
          { key: 'task_no', title: '编号' },
          { key: 'status', title: '状态', type: 'badge' },
          { key: 'area_name', title: '作业区' },
          { key: 'executor_name', title: '执行人', render: (v) => v || '未指定' },
          { key: 'arrived_points', title: '核验进度', render: (v, row) => v + ' / ' + row.planned_points + ' 个点位' },
        ],
        filters: [{ key: 'status', label: '状态', type: 'select', options: statusOptions }],
        canDelete: (row) => ['DRAFT', 'CANCELLED', 'COMPLETED'].indexOf(row.status) >= 0
          ? true : '仅草稿、已取消或已通过的任务可删除',
        actions: [
          { name: 'edit', title: '编辑', show: (row) => canManage && (row.status === 'DRAFT' || row.status === 'NEED_FIX') },
          { name: 'publish', title: '发布', show: (row) => canManage && row.status === 'DRAFT' },
          { name: 'cancel', title: '取消',
            show: (row) => canManage && ['DRAFT', 'WAIT_ACCEPT', 'WAIT_START', 'IN_PROGRESS', 'WAIT_ACCEPTANCE', 'NEED_FIX'].indexOf(row.status) >= 0 },
          { name: 'accept', title: '验收', show: (row) => canManage && row.status === 'WAIT_ACCEPTANCE' },
        ],
        form: canManage ? {
          addTitle: '新增调查任务',
          fields: [
            { key: 'title', label: '任务名称', required: true, maxlength: 255 },
            { key: 'type', label: '任务类型', type: 'select', default: 'SURVEY',
              options: [{ value: 'SURVEY', label: '专项调查' }, { value: 'MONITOR', label: '长期监测' }, { value: 'SPECIAL', label: '特殊任务' }] },
            { key: 'execType', label: '执行方式', type: 'select', default: 'GROUND',
              options: [{ value: 'GROUND', label: '地面走查' }, { value: 'DRONE', label: '无人机巡查' }] },
            { key: 'priority', label: '优先级', type: 'select', default: 'NORMAL',
              options: [{ value: 'LOW', label: '低' }, { value: 'NORMAL', label: '中' }, { value: 'HIGH', label: '高' }, { value: 'URGENT', label: '紧急' }] },
            { key: 'workAreaId', label: '作业区', type: 'select', required: true, url: '/api/areas/options' },
            { key: 'projectId', label: '所属项目', type: 'select', required: true, url: '/api/projects/options' },
            { key: 'leaderId', label: '负责人', type: 'select', required: true, url: '/api/auth/options', help: '须属于作业区所属单位' },
            { key: 'executorId', label: '执行人', type: 'select', url: '/api/auth/options', help: '一个任务一名执行人，下发前必须指定' },
            { key: 'startDate', label: '开始日期', type: 'date' },
            { key: 'endDate', label: '结束日期', type: 'date' },
            { key: 'estimatedDays', label: '预计天数', type: 'number', min: 1, max: 365, help: '可留空' },
            { key: 'requirements', label: '作业要求', type: 'textarea', maxlength: 500 },
            { key: 'description', label: '任务说明', type: 'textarea', maxlength: 2000 },
          ],
        } : null,
      },
    }
  },
  onShow() {
    // 每次回到页面刷新列表，反映最新的任务状态
    if (this.$refs.list) this.$refs.list.reload()
  },
  methods: {
    openDetail(row) {
      uni.navigateTo({ url: '/pages/task/detail?id=' + row.id })
    },
    async onAction(name, row) {
      const list = this.$refs.list
      if (name === 'edit') {
        try {
          const d = await get('/api/tasks/' + row.id)
          const extra = (d.snapshot && d.snapshot.extra) || {}
          list.openForm(row, {
            workAreaId: row.area_id, projectId: row.project_id, leaderId: row.leader_id, executorId: row.executor_id || '',
            startDate: (row.start_time || '').substring(0, 10), endDate: (row.end_time || '').substring(0, 10),
            requirements: row.material_requirement,
            type: extra.type || 'SURVEY', description: extra.description || '', estimatedDays: extra.estimatedDays || '',
          })
        } catch (err) {
          toast(err.message, 'error')
        }
        return
      }
      if (name === 'publish') {
        if (!(await confirm('确定下发任务「' + row.goal + '」吗？下发后将通知负责人与执行人。'))) return
        await this.send('/api/tasks/' + row.id + '/publish', {}, '任务已下发')
        return
      }
      if (name === 'cancel') {
        uni.showModal({
          title: '取消任务',
          content: '确定取消任务「' + row.goal + '」吗？',
          editable: true,
          placeholderText: '请填写取消原因',
          success: async (res) => {
            if (!res.confirm) return
            await this.send('/api/tasks/' + row.id + '/cancel', { reason: res.content || '' }, '任务已取消')
          },
        })
        return
      }
      if (name === 'accept') {
        uni.navigateTo({ url: '/pages/task/acceptance?id=' + row.id })
      }
    },
    /** 统一提交并刷新；失败时保留页面内容并提示原因 */
    async send(url, body, message) {
      try {
        await post(url, body)
        uni.showToast({ title: message, icon: 'success' })
        if (this.$refs.list) this.$refs.list.reload()
      } catch (err) {
        uni.showModal({ title: '操作失败', content: err.message, showCancel: false })
      }
    },
  },
}
</script>
