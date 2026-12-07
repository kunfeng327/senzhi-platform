<template>
  <view class="sz-page">
    <view class="sz-tip">这里显示我作为负责人或执行人参与的任务。开始任务后可在详情页定位打卡；定位精度须不超过 50 米。</view>
    <sz-list ref="list" :config="cfg" @detail="openDetail" @action="onAction" />
  </view>
</template>

<script>
/**
 * 我的任务（移动端）：开始任务、到达核验打卡、提交验收。
 */
import { post } from '../../utils/request.js'
import { confirm, toast } from '../../utils/format.js'

const STATUS = { DRAFT: '草稿', WAIT_ACCEPT: '待接收', WAIT_START: '已下发', IN_PROGRESS: '进行中',
  WAIT_ACCEPTANCE: '待验收', NEED_FIX: '已退回', COMPLETED: '已通过', CANCELLED: '已取消' }

export default {
  data() {
    return {
      cfg: {
        api: '/api/tasks',
        titleKey: 'goal',
        badgeKey: 'status',
        typeLabel: '任务',
        // scope=my：服务端只返回我参与的任务
        fixedParams: { scope: 'my' },
        columns: [
          { key: 'task_no', title: '编号' },
          { key: 'status', title: '状态', type: 'badge' },
          { key: 'area_name', title: '作业区' },
          { key: 'end_time', title: '结束', type: 'date' },
          { key: 'arrived_points', title: '核验进度', render: (v, row) => v + ' / ' + row.planned_points + ' 个点位' },
        ],
        filters: [{ key: 'status', label: '状态', type: 'select', options: Object.keys(STATUS).map((k) => [k, STATUS[k]]) }],
        canDelete: false,
        actions: [
          { name: 'start', title: '开始', show: (row) => row.status === 'WAIT_START' || row.status === 'WAIT_ACCEPT' },
          { name: 'checkin', title: '打卡', show: (row) => row.status === 'IN_PROGRESS' },
          { name: 'submit', title: '提交验收', show: (row) => row.status === 'IN_PROGRESS' || row.status === 'NEED_FIX' },
        ],
      },
    }
  },
  onShow() {
    if (this.$refs.list) this.$refs.list.reload()
  },
  methods: {
    openDetail(row) {
      uni.navigateTo({ url: '/pages/task/detail?id=' + row.id })
    },
    async onAction(name, row) {
      if (name === 'checkin') {
        uni.navigateTo({ url: '/pages/task/detail?id=' + row.id + '&checkin=1' })
        return
      }
      if (name === 'submit' && !(await confirm('确定提交验收吗？须至少有一个点位通过到达核验。'))) return
      try {
        await post('/api/tasks/' + row.id + (name === 'start' ? '/start' : '/submit'))
        toast(name === 'start' ? '任务已开始' : '已提交验收')
        this.$refs.list.reload()
      } catch (err) {
        uni.showModal({ title: '操作失败', content: err.message, showCancel: false })
      }
    },
  },
}
</script>
