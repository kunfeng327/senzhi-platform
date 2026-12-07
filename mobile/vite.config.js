import { defineConfig } from 'vite'
import uni from '@dcloudio/vite-plugin-uni'

/**
 * 命令行运行 H5（npm run dev:h5）。
 * manifest.json 里的 devServer 只对 HBuilderX 生效，命令行走这里的 server 配置。
 * 移动端请求同源 /senzhi，由下面的 proxy 转发到本机后端，避免跨域和 Cookie 问题。
 */
export default defineConfig({
  plugins: [uni()],
  server: {
    host: '127.0.0.1',
    port: 8081,
    strictPort: true,
    proxy: {
      '^/senzhi': {
        target: 'http://127.0.0.1:8090',
        changeOrigin: true,
      },
    },
  },
})