import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

// 介绍页为纯静态单页：不请求教务系统，无需任何代理。
export default defineConfig({
  base: './',
  plugins: [vue()],
  server: {
    port: 5174,
    host: '0.0.0.0'
  },
  preview: {
    port: 5174,
    host: '0.0.0.0'
  }
})
