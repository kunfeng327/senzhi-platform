<template>
  <view class="sz-page">
    <!-- 无权限：游客、普通用户、作业人员不能使用单位管理 -->
    <view v-if="!allowed" class="sz-tip">{{ noRights }}</view>

    <!-- 成员管理面板 -->
    <view v-else-if="membersOf" class="sz-card-box">
      <view class="sz-section-title">{{ membersOf.name }} · 成员管理</view>
      <view class="sz-muted">一个用户同一时间只能属于一个单位；移出单位后不再是本单位成员。</view>
      <view v-if="canEditMembers" class="sz-member-add">
        <view class="sz-row">
          <picker mode="selector" :range="userLabels" @change="onPickUser" class="sz-flex">
            <view class="sz-input sz-picker">{{ userIndex < 0 ? '选择要添加的用户' : userLabels[userIndex] }} ▾</view>
          </picker>
        </view>
        <input v-model="duty" class="sz-input" placeholder="成员职责，如：地面走查作业人员" maxlength="64" />
        <view class="sz-btn-primary sz-add-btn" @click="addMember">添加成员</view>
      </view>
      <view v-if="members.length === 0" class="sz-empty">暂无成员</view>
      <view v-for="m in members" :key="m.member_id" class="sz-member">
        <view class="sz-member-main">
          <view class="sz-member-name">{{ m.real_name }} <text class="sz-muted">{{ m.username }}</text></view>
          <view class="sz-muted">{{ m.duty || '未设置职责' }}</view>
        </view>
        <sz-badge :value="m.status" />
        <view v-if="canEditMembers && m.status === 'ACTIVE' && m.user_id !== me.id" class="sz-btn-outline sz-member-op" @click="removeMember(m)">移出</view>
      </view>
      <view class="sz-btn-outline sz-back" @click="membersOf = null">返回单位列表</view>
    </view>

    <!-- 单位列表 -->
    <sz-list v-else ref="list" :config="config" :auto-load="false" @action="onAction" />
  </view>
</template>

<script>
/**
 * 单位管理（移动端）：单位列表、新增/编辑/删除（仅系统管理员）、成员管理（系统管理员或本单位管理者）。
 */
import { get, post } from '../../utils/request.js'
import { refreshMe, isAdmin, hasRole } from '../../utils/auth.js'
import { confirm, toast } from '../../utils/format.js'

const STATUS = [['ACTIVE', '启用'], ['DISABLED', '停用']]

export default {
  data() {
    return {
      me: null,
      loaded: false,
      membersOf: null,
      members: [],
      users: [],
      userIndex: -1,
      duty: '',
    }
  },
  computed: {
    allowed() {
      return !!this.me && (isAdmin() || hasRole('ORG_MANAGER'))
    },
    admin() {
      return isAdmin()
    },
    noRights() {
      if (!this.loaded) return ''
      return this.me ? '仅系统管理员与单位管理者可使用单位管理' : '游客无此权限，请先登录'
    },
    canEditMembers() {
      return this.admin || (this.me && this.membersOf && this.me.orgId === this.membersOf.id)
    },
    userLabels() {
      return this.users.map((u) => u.real_name + '（' + u.username + '）')
    },
    config() {
      return {
        api: '/api/organizations',
        titleKey: 'name',
        badgeKey: 'status',
        typeLabel: '单位',
        emptyText: this.allowed ? '暂无单位' : '',
        columns: [
          { key: 'intro', title: '简介', list: true },
          { key: 'member_count', title: '成员数', type: 'number' },
          { key: 'project_count', title: '项目数', type: 'number' },
          { key: 'area_count', title: '作业区数', type: 'number' },
        ],
        filters: [{ key: 'status', label: '状态', options: STATUS }],
        canDelete: () => (this.admin ? true : '仅系统管理员可删除单位'),
        actions: [
          { name: 'members', title: '成员管理', show: () => this.admin || hasRole('ORG_MANAGER') },
          { name: 'projects', title: '项目' },
        ],
        // 新增、编辑仅系统管理员
        form: this.admin ? {
          addTitle: '新增单位',
          editTitle: '编辑单位',
          fields: [
            { key: 'name', label: '单位名称', required: true, maxlength: 64 },
            { key: 'intro', label: '单位简介', type: 'textarea', maxlength: 500 },
            { key: 'status', label: '状态', type: 'select', options: STATUS, default: 'ACTIVE' },
          ],
          beforeSubmit: (values) => ({ name: values.name, intro: values.intro, status: values.status || 'ACTIVE' }),
        } : false,
      }
    },
  },
  onShow() {
    refreshMe().then((user) => {
      this.me = user
      this.loaded = true
      // 回到页面时刷新：成员、项目数量可能已变化
      if (this.allowed && !this.membersOf && this.$refs.list) this.$refs.list.reload()
      if (this.membersOf) this.loadMembers()
    })
  },
  methods: {
    onAction(name, row) {
      if (name === 'projects') {
        uni.navigateTo({ url: '/pages/area/project?orgId=' + row.id })
        return
      }
      this.membersOf = row
      this.userIndex = -1
      this.duty = ''
      this.loadMembers()
      if (this.admin || this.me.orgId === row.id) this.loadUsers()
    },
    async loadMembers() {
      try {
        this.members = await get('/api/organizations/' + this.membersOf.id + '/members')
      } catch (err) {
        this.members = []
        toast(err.message)
      }
    },
    /** 用户下拉：不带 role 参数；已属于其他单位的用户由服务端拒绝并提示 */
    async loadUsers() {
      try {
        const data = await get('/api/auth/options', { pageNum: 1, pageSize: 100 })
        this.users = (data && data.list) || []
      } catch (err) {
        this.users = []
        toast(err.message)
      }
    },
    onPickUser(e) {
      this.userIndex = Number(e.detail.value)
    },
    async addMember() {
      if (this.userIndex < 0) {
        toast('请选择要添加的用户')
        return
      }
      try {
        await post('/api/organizations/' + this.membersOf.id + '/members', {
          userId: this.users[this.userIndex].id,
          duty: this.duty,
        })
        toast('成员已添加')
        this.duty = ''
        this.userIndex = -1
        this.loadMembers()
      } catch (err) {
        uni.showModal({ title: '添加失败', content: err.message, showCancel: false })
      }
    },
    async removeMember(m) {
      const ok = await confirm('确定将「' + m.real_name + '」移出单位「' + this.membersOf.name + '」吗？')
      if (!ok) return
      try {
        await post('/api/organizations/' + this.membersOf.id + '/members/' + m.user_id + '/remove')
        toast('该成员已移出单位')
        this.loadMembers()
      } catch (err) {
        uni.showModal({ title: '无法移出', content: err.message, showCancel: false })
      }
    },
  },
}
</script>

<style scoped>
.sz-flex { flex: 1; }
.sz-picker { display: flex; align-items: center; }
.sz-member-add { margin: 16rpx 0; }
.sz-member-add .sz-input { margin-bottom: 12rpx; }
.sz-add-btn { margin-top: 4rpx; }
.sz-member { display: flex; align-items: center; padding: 16rpx 0; border-bottom: 1rpx solid #eef0ee; }
.sz-member-main { flex: 1; min-width: 0; font-size: 28rpx; }
.sz-member-name { font-weight: 600; }
.sz-member-op { margin-left: 14rpx; padding: 0 24rpx; flex-shrink: 0; }
.sz-back { margin-top: 20rpx; }
</style>
