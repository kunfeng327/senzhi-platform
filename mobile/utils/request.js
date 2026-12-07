/**
 * 移动端统一请求：与桌面端共用同一个 Java 后端和数据库。
 * 登录状态由服务端 HttpSession 维护：
 *   - H5 同源时浏览器自动携带 Cookie；
 *   - App / 小程序手动保存响应中的 JSESSIONID，并在后续请求头中携带。
 */
import { BASE_URL } from './config.js'

let sessionId = ''
let redirecting = false

function readSession(res) {
  const header = res.header || {}
  const setCookie = header['Set-Cookie'] || header['set-cookie']
  const list = Array.isArray(setCookie) ? setCookie : (setCookie ? [setCookie] : [])
  list.forEach((line) => {
    const hit = /JSESSIONID=([^;]+)/.exec(line)
    if (hit) sessionId = hit[1]
  })
}

export function getSessionId() {
  return sessionId
}

export function clearSession() {
  sessionId = ''
}

/** 未登录或会话过期：回到登录页并带回跳地址 */
function gotoLogin() {
  if (redirecting) return
  redirecting = true
  setTimeout(() => {
    redirecting = false
  }, 1500)
  const pages = getCurrentPages()
  const current = pages.length ? pages[pages.length - 1] : null
  const back = current && current.route ? '/' + current.route + (current.options ? '?' + Object.keys(current.options)
    .map((k) => encodeURIComponent(k) + '=' + encodeURIComponent(current.options[k])).join('&') : '') : ''
  uni.reLaunch({ url: '/pages/home/login?redirect=' + encodeURIComponent(back) })
}

function buildQuery(data) {
  if (!data) return ''
  const parts = Object.keys(data)
    .filter((k) => data[k] !== undefined && data[k] !== null && data[k] !== '')
    .map((k) => encodeURIComponent(k) + '=' + encodeURIComponent(data[k]))
  return parts.length ? '?' + parts.join('&') : ''
}

/**
 * 发起请求。成功返回 data 字段，失败 reject Error(message)。
 */
export function request(options = {}) {
  const { url, method = 'GET', data = {}, header = {}, timeout = 20000 } = options
  return new Promise((resolve, reject) => {
    if (sessionId) header.Cookie = 'JSESSIONID=' + sessionId
    uni.request({
      url: BASE_URL + url,
      method,
      data: method === 'GET' ? undefined : data,
      header,
      timeout,
      withCredentials: true,
      success(res) {
        readSession(res)
        let body = res.data
        if (typeof body === 'string') {
          try {
            body = JSON.parse(body)
          } catch (e) {
            reject(new Error('服务器返回格式错误'))
            return
          }
        }
        if (res.statusCode === 401 || (body && body.code === 401)) {
          gotoLogin()
          reject(new Error((body && body.message) || '登录已失效，请重新登录'))
          return
        }
        if (res.statusCode < 200 || res.statusCode >= 300 || !body) {
          reject(new Error((body && body.message) || ('请求失败（HTTP ' + res.statusCode + '）')))
          return
        }
        if (body.code === undefined) {
          // 少数公开接口直接返回数据本身而不套 {code,message,data} 信封，
          // 例如 /api/home/portal 同时供桌面首页 JSP 使用，改成信封会破坏桌面端。
          resolve(body)
          return
        }
        if (body.code !== 200) {
          reject(new Error(body.message || '请求失败'))
          return
        }
        resolve(body.data)
      },
      fail(err) {
        reject(new Error('网络异常，请检查后端服务是否启动（' + ((err && err.errMsg) || '未知错误') + '）'))
      },
    })
  })
}

export const get = (url, params) => request({ url: url + buildQuery(params), method: 'GET' })
export const post = (url, data) => request({ url, method: 'POST', data: data || {} })
export const del = (url, data) => request({ url, method: 'DELETE', data })

/**
 * 文件上传，页面与桌面端执行一致的类型、大小检查。
 * @param path 本地文件路径（由 uni.chooseImage / uni.chooseFile / uni.chooseMessageFile 获得）
 */
export function upload(path, visibility = 'PRIVATE', onProgress, fileName) {
  return new Promise((resolve, reject) => {
    const name = fileName || String(path).split('?')[0].split('/').pop() || 'file'
    const ext = name.split('.').pop().toLowerCase()
    const isImage = ['jpg', 'jpeg', 'png'].includes(ext)
    const isAudio = ['wav', 'mp3'].includes(ext)
    if (!isImage && !isAudio) {
      reject(new Error('仅支持 JPG、JPEG、PNG 图片或 WAV、MP3 音频'))
      return
    }
    const header = {}
    if (sessionId) header.Cookie = 'JSESSIONID=' + sessionId
    const task = uni.uploadFile({
      url: BASE_URL + '/api/files/upload',
      filePath: path,
      name: 'file',
      formData: { visibility },
      header,
      timeout: 60000,
      success(res) {
        readSession(res)
        let body = res.data
        if (typeof body === 'string') {
          try {
            body = JSON.parse(body)
          } catch (e) {
            reject(new Error('服务器返回格式错误'))
            return
          }
        }
        if (res.statusCode === 401) {
          gotoLogin()
          reject(new Error('请先登录'))
          return
        }
        if (!body || body.code !== 200) {
          reject(new Error((body && body.message) || '上传失败'))
          return
        }
        resolve(body.data)
      },
      fail() {
        reject(new Error('上传失败，请重试'))
      },
    })
    if (onProgress && task && task.onProgressUpdate) {
      task.onProgressUpdate((e) => onProgress(e.progress))
    }
  })
}

/** 选择并上传图片 */
export function chooseImage(visibility) {
  return new Promise((resolve, reject) => {
    uni.chooseImage({
      count: 1,
      sizeType: ['compressed'],
      success: (res) => {
        const file = res.tempFiles && res.tempFiles[0]
        if (file && file.size > 10 * 1024 * 1024) {
          reject(new Error('图片不能超过 10MB'))
          return
        }
        upload(res.tempFilePaths[0], visibility).then(resolve).catch(reject)
      },
      fail: () => reject(new Error('已取消选择')),
    })
  })
}

/** 选择并上传音频（App / 小程序使用 chooseFile / chooseMessageFile，H5 使用 input file） */
export function chooseAudio(visibility) {
  return new Promise((resolve, reject) => {
    const pick = (path) => {
      if (!path) {
        reject(new Error('未选择文件'))
        return
      }
      upload(path, visibility).then(resolve).catch(reject)
    }
    // #ifdef H5
    const input = document.createElement('input')
    input.type = 'file'
    input.accept = '.wav,.mp3,audio/*'
    input.onchange = () => {
      const file = input.files && input.files[0]
      if (!file) {
        reject(new Error('已取消选择'))
        return
      }
      if (file.size > 30 * 1024 * 1024) {
        reject(new Error('音频不能超过 30MB'))
        return
      }
      upload(URL.createObjectURL(file), visibility, null, file.name).then(resolve).catch(reject)
    }
    input.click()
    // #endif
    // #ifdef MP-WEIXIN
    uni.chooseMessageFile({
      count: 1,
      type: 'file',
      extension: ['wav', 'mp3'],
      success: (res) => pick(res.tempFiles && res.tempFiles[0] ? res.tempFiles[0].path : ''),
      fail: () => reject(new Error('已取消选择')),
    })
    // #endif
    // #ifdef APP-PLUS
    plus.io.chooseFile(
      { multiple: false, extension: ['.wav', '.mp3'] },
      (evt) => {
        const file = evt && evt.files && evt.files[0]
        pick(file ? file.fullPath || file.toLocalURL() : '')
      },
      (err) => reject(new Error('已取消选择'))
    )
    // #endif
  })
}

/** 下载（导出）文件：H5 直接打开地址，其余端下载后打开 */
export function download(url) {
  // #ifdef H5
  window.open(BASE_URL + url, '_blank')
  // #endif
  // #ifndef H5
  uni.downloadFile({
    url: BASE_URL + url,
    header: sessionId ? { Cookie: 'JSESSIONID=' + sessionId } : {},
    success: (res) => {
      if (res.statusCode === 200) uni.openDocument({ filePath: res.tempFilePath, showMenu: true })
      else uni.showToast({ title: '导出失败', icon: 'none' })
    },
    fail: () => uni.showToast({ title: '导出失败，请检查网络', icon: 'none' }),
  })
  // #endif
}
