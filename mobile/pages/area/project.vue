<template>
  <view class="sz-page">
    <!-- 项目列表 -->
    <sz-list v-if="!current" ref="list" :config="config" @detail="openDetail" @action="onAction" />

    <!-- 项目详情：信息、成员维护、任务列表 -->
    <view v-else class="sz-card-box">
      <view class="sz-section-title">{{ current.name }}</view>
      <view class="sz-kv"><text class="sz-kv-label">项目编号</text><text class="sz-kv-value">{{ current.project_no }}</text></view>
      <view class="sz-kv"><text class="sz-kv-label">所属单位</text><text class="sz-kv-value">{{ current.org_name || current.org_id }}</text></view>
      <view class="sz-kv"><text class="sz-kv-label">负责人</text><text class="sz-kv-value">{{ current.leader_name || '—' }}</text></view>
      <view class="sz-kv"><text class="sz-kv-label">起止日期</text><text class="sz-kv-value">{{ fmtDate(current.start_date, false) }} ~ {{ fmtDate(current.end_date, false) }}</text></view>
      <view class="sz-kv"><text class="sz-kv-label">状态</text><text class="sz-kv-value"><sz-badge :value="current.status" /></text></view>
      <view class="sz-kv"><text class="sz-kv-label">项目说明</text><text class="sz-kv-value">{{ current.description || '—' }}</text></view>

      <view class="sz-section-title">项目成员（{{ detail.members.length }} 人）</view>
      <view v-if="detail.can_manage" class="sz-muted">点击勾选或取消；负责人自动成为成员，成员须属于项目所属单位。</view>
      <view v-for="u in candidates" :key="u.id" class="sz-member" @click="detail.can_manage && toggle(u.id)">
        <view class="sz-checkbox" :class="{ on: selected.indexOf(u.id) >= 0 }"></view>
        <text class="sz-member-name">{{ u.name }}（{{ u.username }}）{{ u.id === detail.leader_id ? ' · 负责人' : '' }}</text>
      </view>
      <view v-if="detail.can_manage" class="sz-btn-primary sz-save" @click="saveMembers">保存成员</view>

      <view class="sz-section-title">项目任务（{{ detail.task_count || 0 }} 个）</view>
      <view v-if="taskError" class="sz-tip">{{ taskError }}</view>
      <view v-else-if="!tasks.length" class="sz-muted">该项目下暂无调查任务</view>
      <view v-for="t in tasks" :key="t.id" class="sz-task">
        <text class="sz-task-no">{{ t.task_no }}</text>
        <sz-badge :value="t.status" />
        <text class="sz-muted">{{ statusName(t.exec_type) }} · {{ fmtDate(t.start_time) }} ~ {{ fmtDate(t.end_time) }}</text>
      </view>
      <view class="sz-btn-outline sz-back" @click="goTasks">在“调查任务”中查看全部</view>
      <view class="sz-btn-outline sz-back" @click="closeDetail">返回项目列表</view>
    </view>
  </view>
</template>

<script>
/**
 * 项目管理（移动端）：项目列表、新增/编辑，项目详情内的成员维护与任务列表。支持 ?orgId=。
 */
import { get, post } from '../../utils/request.js'
import { refreshMe, isAdmin, hasRole } from '../../utils/auth.js'
import { fmtDate, statusName, confirm, toast } from '../../utils/format.js'

const STATUS = [['ACTIVE', '进行中'], ['CLOSED', '已结项']]

export default {
  data() {
    return {
      me: null,
      orgId: null,
      orgOptions: [],
      userOptions: [],
      current: null,
      detail: { members: [], can_manage: false },
      selected: [],
      tasks: [],
      taskError: '',
    }
  },
  computed: {
    admin() {
      return isAdmin()
    },
    canManage() {
      return this.admin || hasRole('ORG_MANAGER')
    },
    candidates() {
      const inProject = this.detail.members.map((m) => ({ id: m.user_id, name: m.real_name, username: m.username }))
      const seen = {}
      return inProject.concat(this.userOptions).filter((u) => (seen[u.id] ? false : (seen[u.id] = true)))
    },
    config() {
      const fields = [{ key: 'name', label: '项目名称', required: true, maxlength: 64 }]
      if (this.admin) {
        fields.push({ key: 'orgId', label: '所属单位', type: 'select', required: true, url: '/api/organizations/options' })
        // 系统管理员可为任意单位指定负责人，成员归属由服务端校验
        fields.push({ key: 'leaderId', label: '项目负责人', type: 'select', url: '/api/organizations/users' })
      } else {
        fields.push({ key: 'leaderId', label: '项目负责人', type: 'select', url: '/api/organizations/' + ((this.me && this.me.orgId) || 0) + '/member-options' })
      }
      fields.push(
        { key: 'status', label: '状态', type: 'select', options: STATUS, default: 'ACTIVE' },
        { key: 'startDate', label: '开始日期', type: 'date' },
        { key: 'endDate', label: '结束日期', type: 'date' },
        { key: 'description', label: '项目说明', type: 'textarea', maxlength: 500 },
      )
      return {
        api: '/api/projects',
        titleKey: 'name',
        badgeKey: 'status',
        typeLabel: '项目',
        fixedParams: this.orgId ? { orgId: this.orgId } : {},
        emptyText: '暂无项目',
        columns: [
          { key: 'org_name', title: '所属单位' },
          { key: 'leader_name', title: '负责人' },
          { key: 'status', title: '状态', type: 'badge' },
          { key: 'member_count', title: '成员数', type: 'number' },
          { key: 'task_count', title: '任务数', type: 'number' },
        ],
        filters: [{ key: 'status', label: '状态', options: STATUS }],
        actions: [{ name: 'detail', title: '详情' }],
        canDelete: () => (this.canManage ? true : '仅系统管理员或本单位管理者可删除项目'),
        form: this.canManage ? {
          addTitle: '新增项目',
          editTitle: '编辑项目',
          fields,
          beforeSubmit: (values) => ({
            name: values.name,
            status: values.status || 'ACTIVE',
            leaderId: values.leaderId || null,
            startDate: values.startDate || null,
            endDate: values.endDate || null,
            description: values.description,
            // 单位管理者的项目固定属于本单位，由服务端决定
            orgId: this.admin ? values.orgId : undefined,
          }),
        } : false,
      }
    },
  },
  onLoad(options) {
    this.orgId = options && options.orgId ? options.orgId : null
    if (this.orgId) uni.setNavigationBarTitle({ title: '单位项目' })
  },
  onShow() {
    refreshMe().then((user) => {
      this.me = user
      // 回到页面时刷新列表与详情
      this.$nextTick(() => {
        if (!this.current && this.$refs.list) this.$refs.list.reload()
        if (this.current) this.loadDetail(this.current.id)
      })
    })
  },
  methods: {
    fmtDate,
    statusName,
    onAction(name, row) {
      this.openDetail(row)
    },
    async loadDetail(id) {
      try {
        const detail = await get('/api/projects/' + id)
        this.detail = detail
        this.current = Object.assign({}, this.current, detail)
        this.selected = detail.members.map((m) => m.user_id)
        this.loadCandidates(detail.org_id)
        this.loadTasks(detail.id)
      } catch (err) {
        // 403：系统拒绝非授权操作（不能访问其他单位的项目）
        uni.showModal({ title: '无法查看', content: err.message, showCancel: false })
      }
    },
    openDetail(row) {
      this.current = Object.assign({}, row)
      this.detail = { members: [], can_manage: false }
      this.tasks = []
      this.taskError = ''
      this.loadDetail(row.id)
    },
    closeDetail() {
      // 列表组件重新挂载后会自动查询
      this.current = null
    },
    async loadCandidates(orgId) {
      try {
        this.userOptions = await get('/api/organizations/' + orgId + '/member-options')
      } catch (err) {
        this.userOptions = []
      }
    },
    toggle(userId) {
      const index = this.selected.indexOf(userId)
      if (index >= 0 && userId !== this.detail.leader_id) this.selected.splice(index, 1)
      else if (index < 0) this.selected.push(userId)
    },
    async saveMembers() {
      try {
        await post('/api/projects/' + this.detail.id + '/members', { userIds: this.selected })
        toast('项目成员已更新')
        this.loadDetail(this.detail.id)
      } catch (err) {
        uni.showModal({ title: '保存失败', content: err.message, showCancel: false })
      }
    },
    /** 项目下的任务由任务模块提供；未登录、无权限或接口未就绪时给出提示 */
    async loadTasks(projectId) {
      try {
        const data = await get('/api/tasks', { projectId, pageNum: 1, pageSize: 50 })
        this.tasks = (data && data.list) || []
      } catch (err) {
        this.tasks = []
        this.taskError = '任务加载失败：' + err.message
      }
    },
    goTasks() {
      uni.navigateTo({ url: '/pages/task/index?projectId=' + this.detail.id })
    },
  },
}
</script>

<style scoped>
.sz-member { display: flex; align-items: center; min-height: 68rpx; font-size: 28rpx; }
.sz-checkbox { width: 36rpx; height: 36rpx; margin-right: 18rpx; border: 2rpx solid #cbd5e1; border-radius: 8rpx; flex-shrink: 0; }
.sz-checkbox.on { background: #166534; border-color: #166534; }
.sz-member-name { word-break: break-all; }
.sz-save { margin-top: 16rpx; }
.sz-task { display: flex; flex-wrap: wrap; align-items: center; gap: 12rpx; padding: 12rpx 0; border-bottom: 1rpx solid #eef0ee; font-size: 26rpx; }
.sz-task-no { font-weight: 600; }
.sz-back { margin-top: 16rpx; }
</style>
