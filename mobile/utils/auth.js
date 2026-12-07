/**
 * 移动端登录状态与角色判断。会话真伪以服务端为准，这里只缓存展示所需的信息。
 */
import { get, post, clearSession } from './request.js'

const KEY = 'sz_me'
let me = null

export function loadMe() {
  try {
    me = uni.getStorageSync(KEY) || null
  } catch (e) {
    me = null
  }
  return me
}

export function getMe() {
  if (!me) loadMe()
  return me
}

export function setMe(user) {
  me = user || null
  if (me) uni.setStorageSync(KEY, me)
  else uni.removeStorageSync(KEY)
}

export function isLogin() {
  return !!getMe()
}

export function hasRole(code) {
  const user = getMe()
  return !!(user && (user.roles || []).indexOf(code) >= 0)
}

export function isAdmin() {
  return hasRole('SUPER_ADMIN') || hasRole('ADMIN')
}

/** 向服务端确认当前会话；失效则清除本地缓存 */
export function refreshMe() {
  return get('/api/auth/me').then((user) => {
    setMe(user)
    return user
  }).catch(() => {
    setMe(null)
    return null
  })
}

export function logout() {
  return post('/api/auth/logout').catch(() => null).then(() => {
    setMe(null)
    clearSession()
  })
}

export function roleNames(user) {
  const names = {
    SUPER_ADMIN: '超级管理员', ADMIN: '系统管理员', ORG_MANAGER: '单位管理者',
    WORKER: '作业人员', EXPERT: '专家', USER: '注册用户',
  }
  return ((user && user.roles) || []).map((r) => names[r] || r).join('、')
}
