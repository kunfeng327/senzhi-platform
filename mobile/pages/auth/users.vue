<template>
  <view class="sz-page">
    <view v-if="!allowed" class="sz-tip">账号管理仅系统管理员或单位管理者可用。</view>
    <sz-list v-else ref="list" :config="config" @action="onAction" @detail="openEdit" />
    <sz-form ref="roleForm" :fields="roleFields" title="角色授权" @submit="saveRoles" />
    <sz-form ref="pwdForm" :fields="pwdFields" title="重置密码" @submit="resetPassword" />
  </view>
</template>

<script>
/**
 * 账号与权限：系统管理员管理全部账号，单位管理者只能管理本单位成员。
 * 授权规则由服务端执行（超级管理员权限仅超级管理员可授予；禁止降权最后一个超级管理员）。
 */
import { getMe, isAdmin, hasRole } from '../../utils/auth.js'
import { post } from '../../utils/request.js'
import { confirm } from '../../utils/format.js'

const ROLES = [
  { value: 'SUPER_ADMIN', label: '超级管理员' }, { value: 'ADMIN', label: '系统管理员' },
  { value: 'ORG_MANAGER', label: '单位管理者' }, { value: 'EXPERT', label: '专家' },
  { value: 'WORKER', label: '作业人员' }, { value: 'USER', label: '注册用户' },
]

export default {
  data() {
    const me = getMe()
    const admin = isAdmin()
    const allowed = !!me && (admin || hasRole('ORG_MANAGER'))
    // 单位管理者只能授予普通用户、作业人员
    const grantable = ROLES.filter((r) => admin || r.value === 'USER' || r.value === 'WORKER')
    return {
      me,
      admin,
      allowed,
      target: null,
      config: {
        api: '/api/admin/users',
        titleKey: 'username',
        typeLabel: '账号',
        badgeKey: 'status',
        keywordPlaceholder: '用户名 / 姓名',
        filters: [
          { key: 'role', label: '角色', type: 'select', options: ROLES },
          { key: 'status', label: '状态', type: 'select', options: [{ value: 'ACTIVE', label: '启用' }, { value: 'DISABLED', label: '禁用' }] },
        ],
        columns: [
          { key: 'real_name', title: '姓名' },
          { key: 'role_names', title: '角色' },
          { key: 'org_name', title: '所属单位', render: (v) => v || '—' },
          { key: 'email', title: '邮箱', render: (v) => v || '—' },
          { key: 'phone', title: '电话', render: (v) => v || '—' },
        ],
        canDelete: (row) => {
          if (row.id === me.id) return '不能删除当前登录账号'
          return admin || row.org_id === me.org_id ? true : '只能管理本单位成员'
        },
        form: {
          fields: [
            { key: 'username', label: '用户名（4-20 位字母、数字或下划线）', required: true },
            { key: 'realName', label: '姓名', required: true },
            { key: 'password', label: '初始密码（留则为 123456）' },
            { key: 'email', label: '邮箱' },
            { key: 'phone', label: '电话' },
            { key: 'orgId', label: '所属单位编号', type: 'number', help: admin ? '' : '单位管理者创建的账号固定属于本单位' },
            { key: 'roleCodes', label: '角色', type: 'select', required: true, options: grantable, help: '创建时授予' },
          ],
          // 编辑时接口只接受姓名、邮箱、电话、单位；用户名与角色不在此修改
          beforeSubmit: (v, editing) => {
            if (editing) {
              const body = { realName: v.realName, email: v.email, phone: v.phone }
              if (admin) body.orgId = editing.org_id
              return body
            }
            const body = { username: v.username, realName: v.realName, email: v.email, phone: v.phone, roleCodes: v.roleCodes }
            if (admin && v.orgId) body.orgId = Number(v.orgId)
            if (v.password) body.password = v.password
            return body
          },
        },
        actions: [
          { name: 'grant', title: '授权' },
          { name: 'reset', title: '重置密码' },
          { name: 'disable', title: '禁用', show: (row) => row.status === 'ACTIVE' && row.id !== me.id },
          { name: 'enable', title: '启用', show: (row) => row.status === 'DISABLED' },
        ],
      },
      roleFields: [{ key: 'roleCodes', label: '角色（保存后账号只保留所选的一个角色）', type: 'select', required: true, options: grantable,
        help: admin ? '只有超级管理员可授予超级管理员权限' : '单位管理者只能授予普通用户或作业人员' }],
      pwdFields: [{ key: 'newPassword', label: '新密码（6-32 位）', required: true }],
    }
  },
  methods: {
    /** 点击记录进入编辑：列表行为下划线列名，转成表单字段 */
    openEdit(row) {
      this.$refs.list.openForm(row, {
        realName: row.real_name, email: row.email, phone: row.phone, orgId: row.org_id, roleCodes: '',
      })
    },
    async onAction(name, row) {
      if (name === 'grant') {
        this.target = row
        this.$refs.roleForm.open(row, { roleCodes: (row.role_codes || '').split(',')[0] })
      } else if (name === 'reset') {
        this.target = row
        this.$refs.pwdForm.open(row, {})
      } else if (name === 'disable' || name === 'enable') {
        const next = name === 'enable' ? 'ACTIVE' : 'DISABLED'
        const ok = await confirm('确定' + (next === 'ACTIVE' ? '启用' : '禁用') + '账号「' + row.username + '」吗？')
        if (!ok) return
        try {
          await post('/api/admin/users/' + row.id + '/status', { status: next })
          uni.showToast({ title: '状态已更新', icon: 'success' })
          this.$refs.list.reload()
        } catch (err) {
          uni.showToast({ title: err.message, icon: 'none' })
        }
      }
    },
    async saveRoles(values, done) {
      try {
        await post('/api/admin/users/' + this.target.id + '/roles', { roleCodes: values.roleCodes })
        done(null)
        uni.showToast({ title: '授权成功', icon: 'success' })
        this.$refs.list.reload()
      } catch (err) {
        done(err.message)
      }
    },
    async resetPassword(values, done) {
      try {
        await post('/api/admin/users/' + this.target.id + '/reset-password', { newPassword: values.newPassword })
        done(null)
        uni.showToast({ title: '密码已重置', icon: 'success' })
      } catch (err) {
        done(err.message)
      }
    },
  },
}
</script>
