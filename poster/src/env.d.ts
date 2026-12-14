/// <reference types="vite/client" />

declare module '*.vue' {
  import type { DefineComponent } from 'vue'
  const component: DefineComponent<{}, {}, any>
  export default component
}

declare module '../utils/scenic/*.js' {
  const anyExport: Record<string, any>
  export const harbinParts: (date: Date) => Record<string, any>
  export const harbinCelestialAt: (date: Date) => Record<string, any>
  export const buildDashboardSceneSpec: (opts: Record<string, any>) => Record<string, any>
  export const computeSceneColors: (spec: Record<string, any>) => { base: any; [key: string]: any }
  export const cssColor: (c: any) => string
  export const drawScenicLandscape: (
    ctx: CanvasRenderingContext2D,
    w: number,
    h: number,
    spec: Record<string, any>,
    ink: Record<string, any>,
    t: number,
    images?: Record<string, any>
  ) => void
  export default anyExport
}
