/**
 * 移动端展示格式化。
 */
export const STATUS_NAMES = {
  DRAFT: '草稿', PENDING: '待审核/待处理', PUBLISHED: '已发布', REJECTED: '退回修改', OFFLINE: '已下架',
  ACTIVE: '启用', DISABLED: '禁用', SUCCESS: '成功', FAILED: '失败', RUNNING: '处理中',
  WAIT_ASSIGN: '待分配', WAIT_ACCEPT: '待接收', PROCESSING: '处理中', WAIT_SUPPLEMENT: '待补充',
  ANSWERED: '已答复', CLOSED: '已关闭', APPROVED: '通过/已认证', NEED_MATERIAL: '需补充材料',
  UNCERTAIN: '暂不能确定', CONFIRMED: '已确认', SUBMITTED: '已提交', NEED_FIX: '需补正',
  WAIT_START: '待开始', IN_PROGRESS: '进行中', WAIT_ACCEPTANCE: '待验收', COMPLETED: '已完成',
  CANCELLED: '已取消', HANDLED: '已处理', PASS: '通过', RETURN: '退回', GROUND: '地面走查',
  DRONE: '无人机巡查', WHOLE: '整个作业区', ZONE: '作业分区', POLYGON: '多边形',
  HIGH: '高', NORMAL: '中', LOW: '低', ANIMAL: '动物', PLANT: '植物', IMAGE: '图像', AUDIO: '音频',
  RECT: '矩形', CIRCLE: '圆形', GPS: 'GPS/系统定位', MAP: '地图选点', MANUAL: '手工输入',
  SIMULATED: '测试模拟', PUBLIC: '公开', PRIVATE: '私有', FUZZY: '模糊位置', PRECISE: '精确位置',
  NOTE: '观察笔记', SCIENCE: '科普分享', ID_HELP: '求鉴定', INDIVIDUAL: '个体比对', COUNT: '目标计数',
}

export const STATUS_TYPES = {
  SUCCESS: 'success', PUBLISHED: 'success', APPROVED: 'success', ACTIVE: 'success', COMPLETED: 'success',
  ANSWERED: 'success', PASS: 'success', HANDLED: 'success', CONFIRMED: 'success', CLOSED: 'muted',
  FAIL: 'danger', FAILED: 'danger', DISABLED: 'danger', OFFLINE: 'danger', REJECTED: 'danger', CANCELLED: 'muted',
  DRAFT: 'muted', PENDING: 'warn', WAIT_ASSIGN: 'warn', WAIT_ACCEPT: 'warn', WAIT_START: 'warn',
  NEED_FIX: 'warn', NEED_MATERIAL: 'warn', WAIT_SUPPLEMENT: 'warn', RETURN: 'warn',
  RUNNING: 'info', PROCESSING: 'info', IN_PROGRESS: 'info', WAIT_ACCEPTANCE: 'info', UNCERTAIN: 'info',
  SUBMITTED: 'info', HIGH: 'danger', ANIMAL: 'info', PLANT: 'success', IMAGE: 'info', AUDIO: 'info',
}

export function statusName(value) {
  if (value === undefined || value === null || value === '') return '—'
  return STATUS_NAMES[value] || String(value)
}

export function statusType(value) {
  return STATUS_TYPES[value] || 'muted'
}

function pad(n) {
  return n < 10 ? '0' + n : '' + n
}

/** yyyy-MM-dd HH:mm:ss -> yyyy-MM-dd HH:mm（日期自动格式化） */
export function fmtDate(value, withTime) {
  if (!value) return ''
  const text = String(value).replace('T', ' ')
  if (/^\d{4}-\d{2}-\d{2}/.test(text)) {
    return withTime === false ? text.substring(0, 10) : text.substring(0, 16)
  }
  const d = new Date(value)
  if (isNaN(d.getTime())) return text
  const base = d.getFullYear() + '-' + pad(d.getMonth() + 1) + '-' + pad(d.getDate())
  return withTime === false ? base : base + ' ' + pad(d.getHours()) + ':' + pad(d.getMinutes())
}

export function fmtNum(value, digits) {
  if (value === undefined || value === null || value === '') return '—'
  const n = Number(value)
  if (isNaN(n)) return String(value)
  return digits !== undefined ? n.toFixed(digits) : String(n)
}

/** 经纬度显示 6 位小数：经度在前、纬度在后 */
export function fmtLngLat(lng, lat) {
  if (lng === undefined || lng === null || lat === undefined || lat === null) return '未设置'
  return Number(lng).toFixed(6) + ', ' + Number(lat).toFixed(6)
}

export function toast(message, type) {
  uni.showToast({ title: String(message), icon: type === 'error' ? 'none' : 'none', duration: 2200 })
}

export function confirm(content, title) {
  return new Promise((resolve) => {
    uni.showModal({
      title: title || '请确认',
      content,
      success: (res) => resolve(!!res.confirm),
      fail: () => resolve(false),
    })
  })
}

/** 显示批量操作结果：成功项数、失败项及原因 */
export function showBatchResult(result) {
  const failures = (result && result.failures) || []
  if (!failures.length) {
    uni.showToast({ title: '操作成功，共 ' + (result ? result.success : 0) + ' 项', icon: 'success' })
    return
  }
  uni.showModal({
    title: '部分成功',
    content: '成功 ' + result.success + ' 项，失败 ' + result.fail + ' 项：\n'
      + failures.slice(0, 5).map((f) => '· ' + f.id + '：' + f.reason).join('\n'),
    showCancel: false,
  })
}
