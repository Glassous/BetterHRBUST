import type { Component } from 'vue'
import Release240Poster from './Release240Poster.vue'
import Release230Poster from './Release230Poster.vue'
import Release220Poster from './Release220Poster.vue'
import Release200Poster from './Release200Poster.vue'
import Release191Poster from './Release191Poster.vue'
import Release180Poster from './Release180Poster.vue'
import Release170Poster from './Release170Poster.vue'
import PlatformQaPoster from './PlatformQaPoster.vue'

export interface PosterItem {
  /** 唯一 id，同时用作组件 key */
  id: string
  /** 列表里显示的名称 */
  name: string
  /** 列表里显示的副标题（版本号 / 主题） */
  meta: string
  /** 画布尺寸（导出按 2 倍图） */
  width: number
  height: number
  /** 下载文件名 */
  fileName: string
  component: Component
}

// 海报清单：新增海报时写一个 xxxPoster.vue（固定宽高、内容硬编码），在这里追加一项即可。
// 只有一张海报时不会显示切换按钮。
export const posters: PosterItem[] = [
  {
    id: 'release-2.4.0',
    name: '版本更新 · 桌面端提速 & iOS 30+ 优化',
    meta: 'v2.3.0 → v2.4.0',
    width: 1200,
    height: 1600,
    fileName: 'BetterHRBUST-v2.4.0-更快更稳更顺手.png',
    component: Release240Poster
  },
  {
    id: 'release-2.3.0',
    name: '版本更新 · aTrust 修复 & 选课上线',
    meta: 'v2.2.0 → v2.3.0',
    width: 1200,
    height: 1600,
    fileName: 'BetterHRBUST-v2.3.0-aTrust修复与选课.png',
    component: Release230Poster
  },
  {
    id: 'release-2.2.0',
    name: '版本更新 · aTrust / macOS / iOS',
    meta: 'v2.1.0 → v2.2.0',
    width: 1200,
    height: 1600,
    fileName: 'BetterHRBUST-v2.2.0-aTrust与苹果生态.png',
    component: Release220Poster
  },
  {
    id: 'release-2.0.0',
    name: '版本更新 · 一键评教 & 校园服务',
    meta: 'v1.9.1 → v2.0.0',
    width: 1200,
    height: 1600,
    fileName: 'BetterHRBUST-v2.0.0-功能更新.png',
    component: Release200Poster
  },
  {
    id: 'release-1.9.1',
    name: '版本更新 · 教务登录修复',
    meta: 'v1.9.0 → v1.9.1',
    width: 1200,
    height: 1600,
    fileName: 'BetterHRBUST-v1.9.1-教务登录修复.png',
    component: Release191Poster
  },
  {
    id: 'release-1.8.0',
    name: '版本更新 · 纯 Go 原生桌面端 & 考试排序修复',
    meta: 'v1.7.0 → v1.8.0',
    width: 1200,
    height: 1600,
    fileName: 'BetterHRBUST-v1.8.0-纯Go原生桌面端.png',
    component: Release180Poster
  },
  {
    id: 'release-1.7.0',
    name: '版本更新 · 门户直达 & AI 随行',
    meta: 'v1.6.0 → v1.7.0',
    width: 1200,
    height: 1600,
    fileName: 'BetterHRBUST-v1.7.0-门户与AI助手.png',
    component: Release170Poster
  },
  {
    id: 'qa-platforms',
    name: '平台答疑 · MacOS / iOS / 鸿蒙 / 网页',
    meta: 'Q&A · 平台支持',
    width: 1200,
    height: 1600,
    fileName: 'BetterHRBUST-平台答疑.png',
    component: PlatformQaPoster
  }
]
