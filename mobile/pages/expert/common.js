/**
 * 移动端专家模块公共方法：问题状态、文本输入弹窗、问题操作封装。
 * 被 pages/expert/*.vue 与 pages/qa/index.vue 共用。
 */
import { get, post } from '../../utils/request.js'
import { confirm } from '../../utils/format.js'

/** 问题状态选项：[value, label] */
export const STATUS_OPTIONS = [
  ['WAIT_ASSIGN', '待分配'], ['WAIT_ACCEPT', '待接收'], ['PROCESSING', '处理中'],
  ['WAIT_SUPPLEMENT', '待补充'], ['ANSWERED', '已答复'], ['CLOSED', '已关闭'],
]

/** 答复类型名称 */
export const REPLY_NAMES = { REPLY: '专家答复', REQUEST: '专家请求', SUPPLEMENT: '提问人补充' }

/** 通知业务类型 → 业务名称；未登记的类型来自其他模块 */
export const NOTICE_TYPES = {
  EXPERT_ASSIGN: '专家分派', SUPPLEMENT: '补充材料', REPLY: '专家答复', ACCEPT: '专家接收',
  EXPERT_CLOSED: '问题已解决', EXPERT_REVIEW: '专家申请审核',
  IDENTIFY_REVIEW: '识图复核', OBSERVATION_REVIEW: '观察复核', REVIEW: '复核结论',
  TASK: '调查任务', COMMUNITY_REVIEW: '分享审核', COMMUNITY_COMMENT: '分享评论',
  COMMUNITY_REPORT: '举报处理',
}

export function goQuestion(id) {
  uni.navigateTo({ url: '/pages/expert/question?id=' + id })
}

export function errToast(err) {
  uni.showToast({ title: (err && err.message) || '操作失败', icon: 'none' })
}

export function questionDetail(id) {
  return get('/api/expert/questions/' + id)
}

/** 问题流转操作；成功给出提示，失败抛出错误 */
export async function act(id, path, body, okMessage) {
  await post('/api/expert/questions/' + id + '/' + path, body || {})
  if (okMessage) uni.showToast({ title: okMessage, icon: 'success' })
}

export function requireLogin() {
  const pages = getCurrentPages()
  const current = pages[pages.length - 1]
  const back = current ? '/' + current.route + (current.options ? '?' + Object.keys(current.options)
    .map((k) => encodeURIComponent(k) + '=' + encodeURIComponent(current.options[k])).join('&') : '') : ''
  uni.navigateTo({ url: '/pages/home/login?redirect=' + encodeURIComponent(back) })
}

/**
 * 文本输入弹窗。resolve 文本，取消时 resolve(null)。
 * editable 弹窗在 H5、微信小程序与 App 端均支持。
 */
export function prompt(title, placeholder, options) {
  options = options || {}
  return new Promise((resolve) => {
    uni.showModal({
      title,
      editable: true,
      placeholderText: placeholder || '',
      content: options.value ? String(options.value) : '',
      success: (res) => {
        if (!res.confirm) {
          resolve(null)
          return
        }
        const text = (res.content || '').trim()
        if (options.required !== false && !text) {
          uni.showToast({ title: '请输入内容', icon: 'none' })
          resolve(undefined)
          return
        }
        resolve(text)
      },
      fail: () => resolve(null),
    }
  })
}

export { get, post, confirm }
