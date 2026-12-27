import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

// Vite 构建与开发服务器配置：开发期将 /api 代理至本地 Spring Boot 8080 端口
export default defineConfig({
  plugins: [vue()],
  build: {
    rollupOptions: {
      output: {
        // 按依赖域拆分缓存友好的公共 chunk，减小入口主包体积
        manualChunks(id) {
          if (!id.includes('node_modules')) return undefined
          if (/\/(lodash-es|@floating-ui|@popperjs|dayjs|async-validator)\//.test(id)) return 'ui-utils'
          if (id.includes('/zrender/')) return 'zrender'
          if (id.includes('/echarts/')) return 'echarts'
          if (id.includes('/@element-plus/icons-vue/')) return 'element-icons'
          if (/\/node_modules\/(vue|@vue|vue-router|pinia)\//.test(id)) return 'vue-vendor'
          if (id.includes('/axios/')) return 'axios'
          return undefined
        }
      }
    }
  },
  server: {
    port: 5173,
    host: true,
    proxy: {
      '/api': {
        target: 'http://localhost:8080',
        changeOrigin: true
      }
    }
  }
})
