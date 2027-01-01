<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { harbinCelestialAt, harbinParts } from '../utils/scenic/astronomy.js'
import { cssColor } from '../utils/scenic/color.js'
import { drawScenicLandscape } from '../utils/scenic/landscape.js'
import { buildDashboardSceneSpec, computeSceneColors } from '../utils/scenic/sceneSpec.js'

const props = withDefaults(
  defineProps<{
    /** 上部风景画高度（px），还原 DashboardScenicIsland 高画幅比例 */
    scenicHeight?: number
    /** 画布逻辑宽度（px） */
    width?: number
    /** 固定时间（默认哈尔滨冬天白天） */
    nowIso?: string
    /** 旧版本号 */
    fromVersion?: string
    /** 新版本号 */
    toVersion?: string
    /** 右上角状态标签 */
    badgeText?: string
    /** 主标题 */
    title: string
    /** 副标题 */
    subtitle: string
  }>(),
  {
    scenicHeight: 336,
    width: 1128,
    nowIso: '2026-12-15T10:30:00+08:00',
    fromVersion: 'v1.9.1',
    toVersion: 'v2.0.0',
    badgeText: '版本更新'
  }
)

const iconUrl = `${import.meta.env.BASE_URL}BetterHRBUST.png`
const canvasRef = ref<HTMLCanvasElement | null>(null)

const nowDate = computed(() => new Date(props.nowIso))

const sceneSpec = computed(() => {
  const parts = harbinParts(nowDate.value)
  const sky = harbinCelestialAt(nowDate.value)
  return buildDashboardSceneSpec({
    parts,
    sky,
    festivalId: '',
    isDark: false,
    motionEnabled: true
  })
})

const ink = computed(() => computeSceneColors(sceneSpec.value))
const inkBackground = computed(() => cssColor(ink.value.base))

function renderScenic() {
  const canvas = canvasRef.value
  if (!canvas) return
  const width = props.width
  const height = props.scenicHeight
  const dpr = 2
  canvas.width = width * dpr
  canvas.height = height * dpr
  const ctx = canvas.getContext('2d')
  if (!ctx) return
  ctx.setTransform(dpr, 0, 0, dpr, 0, 0)
  // 静态雪花采样时间 t = 1.6s，保留冬天白天飘雪层次
  drawScenicLandscape(ctx, width, height, sceneSpec.value, ink.value, 1.6, {})
}

onMounted(renderScenic)
watch([() => props.scenicHeight, () => props.width, () => props.nowIso], renderScenic)
</script>

<template>
  <!-- 1:1 复刻 DashboardScenicIsland：大圆角（含左下角与右下角圆角）+ 高风景画幅 + 内部底部功能卡片 -->
  <section
    class="relative w-full shrink-0 overflow-hidden rounded-[28px] text-white shadow-[0_22px_50px_-24px_rgba(12,24,43,0.55)]"
    :style="{ backgroundColor: inkBackground }"
  >
    <!-- 上部：冬天白天高画幅风景区 -->
    <div class="relative w-full" :style="{ height: `${scenicHeight}px` }">
      <canvas ref="canvasRef" class="absolute inset-0 h-full w-full" aria-hidden="true" />

      <!-- 轻柔文字可读性遮罩，保留冬天白天清澈蓝天与日光雪山 -->
      <div
        class="pointer-events-none absolute inset-0 bg-[linear-gradient(96deg,rgba(12,24,43,0.38)_0%,rgba(12,24,43,0.16)_46%,rgba(12,24,43,0.0)_100%)]"
      />
      <div
        class="pointer-events-none absolute inset-x-0 bottom-0 h-[84px] bg-gradient-to-t from-black/25 to-transparent"
      />

      <!-- 顶部品牌栏 + 主标题 -->
      <div class="relative z-10 flex h-full flex-col justify-between px-[36px] pb-[30px] pt-[26px]">
        <div class="flex items-center justify-between">
          <div class="flex items-center gap-3.5">
            <img
              :src="iconUrl"
              alt="BetterHRBUST"
              class="h-[52px] w-[52px] rounded-[14px] object-contain drop-shadow-[0_10px_20px_rgba(12,24,43,0.38)]"
            />
            <div>
              <div class="text-[21px] font-black leading-none tracking-[-0.02em] text-white drop-shadow-[0_2px_8px_rgba(12,24,43,0.35)]">
                BetterHRBUST
              </div>
              <div class="mt-1.5 text-[12px] font-semibold text-white/85">
                哈尔滨理工大学教务在线 · 全端第三方客户端
              </div>
            </div>
          </div>

          <div class="flex items-center gap-2.5">
            <span
              class="rounded-full border border-white/25 bg-[#0c182b]/35 px-3.5 py-[6px] text-[13px] font-semibold text-white/90"
            >
              {{ fromVersion }}
            </span>
            <svg class="size-[15px] text-white/80" viewBox="0 0 20 20" fill="none">
              <path d="M4 10h11m0 0-4-4m4 4-4 4" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" />
            </svg>
            <span
              class="rounded-full border border-white/35 bg-white px-4 py-[6px] text-[13.5px] font-black text-[#0f2544] shadow-[0_10px_24px_-8px_rgba(12,24,43,0.5)]"
            >
              {{ toVersion }} {{ badgeText }}
            </span>
          </div>
        </div>

        <div class="flex items-end justify-between gap-6">
          <div class="max-w-[780px]">
            <h1 class="text-[58px] font-black leading-[1.06] tracking-[-0.03em] text-white drop-shadow-[0_4px_16px_rgba(12,24,43,0.38)]">
              {{ title }}
            </h1>
            <p v-if="subtitle" class="mt-2 text-[17px] font-semibold leading-snug text-white/92 drop-shadow-[0_2px_8px_rgba(12,24,43,0.32)]">
              {{ subtitle }}
            </p>
          </div>

          <div class="shrink-0">
            <slot name="header-right" />
          </div>
        </div>
      </div>
    </div>

    <!-- 下部：无缝衔接在风景底色内部的功能介绍卡片区 -->
    <div v-if="$slots.bottom" class="relative z-10 px-[28px] pb-[26px] pt-[4px]">
      <slot name="bottom" />
    </div>
  </section>
</template>
