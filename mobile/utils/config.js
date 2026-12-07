/**
 * 移动端环境配置。
 * - H5 开发（HBuilderX 运行到浏览器）：请求同源的 /senzhi，由 manifest.json 的 devServer 代理转发到后端。
 * - H5 打包后放入后端 war 的 /m/ 目录：同样同源。
 * - App / 小程序：无法使用代理，需填写后端地址（同一局域网内电脑的 IP:端口）。
 */
const SAME_ORIGIN = '/senzhi'

function detect() {
  // #ifdef H5
  return SAME_ORIGIN
  // #endif
  // #ifndef H5
  return 'http://192.168.1.100:8090/senzhi'
  // #endif
}

export const BASE_URL = detect()

/** 图片、音频等文件的完整访问地址 */
export function fileUrl(path) {
  if (!path) return ''
  if (/^https?:\/\//.test(path)) return path
  return BASE_URL + path
}
