/// <reference types="vitest/config" />
import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

export default defineConfig({
  plugins: [vue()],
  server: {
    port: 5173,
    strictPort: true,
    host: '127.0.0.1',
    proxy: {
      '/api': 'http://localhost:8080',
    },
  },
  test: {
    environment: 'jsdom',
  },
  build: {
    rolldownOptions: {
      output: {
        manualChunks(id) {
          if (id.includes('node_modules/zrender')) {
            return 'vendor-zrender'
          }
          if (id.includes('node_modules/echarts')) {
            const match = id.match(/echarts\/(?:lib|esm)\/(charts|components|coord|core|data|layout|model|scale|util|view|renderer|animation|chart|component|extension|loading|theme)\//)
            if (match) return `vendor-echarts-${match[1]}`
            return 'vendor-echarts-core'
          }
          if (id.includes('node_modules/element-plus')) {
            const match = id.match(/element-plus\/(?:es|lib)\/components\/([a-z0-9-]+)\//)
            if (match) return `vendor-el-${match[1]}`
            return 'vendor-element-core'
          }
          if (id.includes('node_modules/vue') || id.includes('node_modules/pinia')
            || id.includes('node_modules/vue-router')) {
            return 'vendor-vue'
          }
          return undefined
        },
      },
    },
  },
})
