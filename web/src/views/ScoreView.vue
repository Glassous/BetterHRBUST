<template>
  <div class="space-y-6">
    <!-- 未登录提示 -->
    <UiCard v-if="showLoginPrompt" class="py-12 text-center max-w-lg mx-auto">
      <div class="w-14 h-14 rounded-full bg-[var(--md-sys-color-primary-container)] text-[var(--md-sys-color-on-primary-container)] flex items-center justify-center mx-auto mb-4">
        <Icon name="score" customClass="w-6 h-6" />
      </div>
      <h3 class="text-base font-semibold text-[var(--md-sys-color-on-surface)] mb-1.5">{{ t('common.notLoggedInTitle') }}</h3>
      <p class="text-[13px] text-[var(--md-sys-color-on-surface-variant)] mb-5">{{ t('score.loginPrompt') }}</p>
      <UiButton variant="primary" size="sm" @click="openLoginModal">{{ t('common.loginNow') }}</UiButton>
    </UiCard>

    <template v-else>
      <!-- 数据口径概要 -->
      <div class="flex flex-wrap items-center justify-between gap-2 text-[13px] text-[var(--md-sys-color-on-surface-variant)]">
        <div class="num-tabular">
          {{ t('score.scopeSummaryPrefix') }} <strong class="font-semibold text-[var(--md-sys-color-on-surface)]">{{ rawScores.length }}</strong> {{ t('score.scopeSummaryMid') }}
          <strong class="font-semibold text-[var(--md-sys-color-on-surface)]">{{ stats.courseCount }}</strong> {{ t('score.scopeSummarySuffix') }}
          <span class="mx-2 text-[var(--md-sys-color-outline-variant)]">·</span>
          <span class="text-[var(--app-color-on-surface-muted)]">{{ statsScopeNote }}</span>
        </div>
        <div class="text-[var(--app-color-on-surface-muted)] num-tabular shrink-0">{{ t('dashboard.lastSync', { time: lastSyncText }) }}</div>
      </div>

      <!-- 顶部 4 栏关键指标（按主内容宽度重排，避免 AI 面板挤压） -->
      <div class="score-metrics-grid grid gap-4 sm:gap-5">
        <!-- 主指标：MD3E Hero 容器（primaryContainer + Cookie 有机底纹 + 波浪进度条） -->
        <UiBentoCard
          tone="primary"
          shape="bento"
          decor-shape="cookie"
          decor-position="bottom-right"
          :decor-size="104"
        >
          <div class="text-[13px] font-semibold opacity-80">{{ t('score.gpaCardTitle') }}</div>
          <div class="flex items-baseline gap-1.5 mt-2">
            <span class="text-[36px] leading-none font-bold num-tabular">{{ stats.gpaAvailable ? stats.gpa.toFixed(2) : '—' }}</span>
            <span class="text-[13px] opacity-65 num-tabular">/ 5.0</span>
          </div>
          <div v-if="stats.gpaAvailable" class="mt-3">
            <UiWavyProgress :progress="Math.min(1, Math.max(0, stats.gpa / 5))" tone="primary" :label="t('score.gpaProgressAria')" />
          </div>
          <div class="text-[12.5px] opacity-75 mt-2">{{ t('score.gpaFormulaHint') }}</div>
          <div class="text-[12.5px] opacity-75 mt-1">{{ stats.gpaAvailable ? t('score.gradedSummary', { count: stats.gradedCourseCount, credits: stats.gradedCredits }) : t('score.noGradedRequired') }}</div>
        </UiBentoCard>

        <UiBentoCard tone="surface" shape="bento">
          <div class="text-[13px] font-medium text-[var(--app-color-on-surface-muted)]">{{ t('dashboard.weightedAverage') }}</div>
          <div class="text-[34px] leading-tight font-bold text-[var(--md-sys-color-on-surface)] num-tabular mt-2">{{ stats.gpaAvailable ? stats.weightedAvg.toFixed(1) : '—' }}</div>
          <div class="text-[13px] text-[var(--app-color-success)] mt-2 num-tabular font-semibold">{{ t('score.excellenceRateValue', { rate: stats.gpaAvailable ? stats.excellentRate + '%' : '—' }) }}</div>
        </UiBentoCard>

        <UiBentoCard tone="surface" shape="bento">
          <div class="text-[13px] font-medium text-[var(--app-color-on-surface-muted)]">{{ t('score.earnedVsTotal') }}</div>
          <div class="text-[34px] leading-tight font-bold text-[var(--md-sys-color-on-surface)] num-tabular mt-2">
            {{ stats.earnedCredits }} <span class="text-sm font-normal text-[var(--app-color-on-surface-muted)]">/ {{ stats.totalCredits }}</span>
          </div>
          <div class="text-[12.5px] text-[var(--app-color-on-surface-muted)] mt-2 leading-snug">{{ earnedCreditsNote }}</div>
        </UiBentoCard>

        <UiBentoCard
          :tone="stats.failedCount > 0 ? 'error' : 'surface'"
          shape="bento"
          :decor-shape="stats.failedCount > 0 ? 'clover' : ''"
          decor-position="bottom-right"
          :decor-size="88"
        >
          <div class="text-[13px] font-medium" :class="stats.failedCount > 0 ? 'opacity-80' : 'text-[var(--app-color-on-surface-muted)]'">{{ t('score.failedCountTitle') }}</div>
          <div
            :class="[
              'text-[34px] leading-tight font-bold num-tabular mt-2',
              stats.failedCount > 0 ? '' : 'text-[var(--md-sys-color-on-surface)]'
            ]"
          >
            {{ stats.failedCount }}
          </div>
          <div class="text-[13px] mt-2 num-tabular" :class="stats.failedCount > 0 ? 'opacity-80' : 'text-[var(--app-color-on-surface-muted)]'">
            {{ t('score.failedCreditsSummary', { n: stats.failedCredits }) }}
          </div>
        </UiBentoCard>
      </div>

      <GradeForecastPanel :key="[userProfile.studentNumber, currentSemester.yearId, currentSemester.termId].join(':')" :courses="currentCourses" :scores="rawScores" />

      <!-- 特色学业算法：横向无叠框三栏索引 -->
      <UiCard :title="t('score.algorithmsTitle')" bodyClass="p-0">
        <template #header-action>
          <span class="text-[13px] text-[var(--app-color-on-surface-muted)]">{{ t('score.algorithmsThresholdHint') }}</span>
        </template>

        <div class="score-algo-grid grid gap-4 p-4 sm:p-5">
          <!-- ① 学位证算法 -->
          <div class="p-5 space-y-2.5 rounded-[var(--md-sys-shape-corner-large)] bg-[var(--md-sys-color-surface-container-low)]">
            <div class="flex items-center justify-between gap-2">
              <span class="text-sm font-semibold text-[var(--md-sys-color-on-surface)]">{{ t('dashboard.degreeGpa') }}</span>
              <UiBadge size="sm" :variant="!stats.degree.gpaAvailable ? 'outline' : stats.degree.qualified ? 'success' : 'warning'">
                {{ !stats.degree.gpaAvailable ? t('score.noGradesBadge') : stats.degree.qualified ? t('score.qualified') : t('score.notQualified') }}
              </UiBadge>
            </div>
            <div class="text-[28px] leading-tight font-bold text-[var(--md-sys-color-on-surface)] num-tabular">{{ stats.degree.gpaAvailable ? stats.degree.gpa.toFixed(2) : '—' }}</div>
            <div class="text-[13px] text-[var(--md-sys-color-on-surface-variant)] leading-relaxed num-tabular">
              {{ t('score.degreeDesc', { threshold: stats.degree.threshold.toFixed(1) }) }}
            </div>
            <div class="text-[13px]" :class="stats.degree.allPassed ? 'text-[var(--app-color-success)]' : 'text-[var(--app-color-danger)]'">
              {{ t('score.degreeExcludedHint') }}
            </div>
            <div class="pt-1">
              <GpaCalculationHelp />
            </div>
          </div>

          <!-- ② 推免成绩条件 -->
          <RecommendStatusCard :result="stats.recommend" />

          <!-- ③ 学业风险预警 -->
          <div class="p-5 space-y-2.5 rounded-[var(--md-sys-shape-corner-large)] bg-[var(--md-sys-color-surface-container-low)]">
            <div class="flex items-center justify-between gap-2">
              <span class="text-sm font-semibold text-[var(--md-sys-color-on-surface)]">{{ t('score.academicWarning') }}</span>
              <UiBadge
                size="sm"
                :variant="stats.risk.level === 'none' ? 'success' : 'danger'"
              >
                {{ stats.risk.label }}
              </UiBadge>
            </div>
            <div
              class="text-[28px] leading-tight font-bold num-tabular"
              :class="stats.risk.level === 'none' ? 'text-[var(--md-sys-color-on-surface)]' : 'text-[var(--app-color-danger)]'"
            >
              {{ stats.risk.failedCredits }} <span class="text-sm font-normal text-[var(--app-color-on-surface-muted)]">{{ t('program.creditsUnit') }}</span>
            </div>
            <div class="text-[13px] text-[var(--md-sys-color-on-surface-variant)] leading-relaxed">
              {{ stats.risk.description }}
            </div>
          </div>
        </div>
      </UiCard>

      <!-- 走势图与成绩分布 -->
      <div class="score-chart-grid grid gap-5 sm:gap-6">
        <!-- 各学期 GPA 走向趋势（可交互探查点位） -->
        <UiCard :title="t('score.trendTitle')">
          <template v-if="activeTrendPoint" #header-action>
            <div class="text-[13px] text-[var(--md-sys-color-on-surface-variant)] num-tabular bg-[var(--md-sys-color-surface-container-low)] px-3 py-1 rounded-full border border-[var(--app-color-outline-hairline)]">
              {{ activeTrendPoint.label }} · GPA <strong class="text-[var(--md-sys-color-primary)] font-semibold">{{ activeTrendPoint.val }}</strong> ({{ t('score.trendPointSummary', { count: activeTrendPoint.count, credits: activeTrendPoint.credits }) }})
            </div>
          </template>

          <div v-if="trendPoints.length === 0" class="min-h-16 py-4 flex items-center justify-center text-[13px] text-[var(--app-color-on-surface-muted)]">
            {{ t('score.noTermGpa') }}
          </div>
          <div v-else class="h-58 w-full flex flex-col justify-end">
            <svg class="w-full h-50 overflow-visible" viewBox="0 0 540 180">
              <defs>
                <linearGradient id="gpaAreaFill" x1="0" y1="0" x2="0" y2="1">
                  <stop offset="0%" stop-color="var(--md-sys-color-primary)" stop-opacity="0.24" />
                  <stop offset="100%" stop-color="var(--md-sys-color-primary)" stop-opacity="0.01" />
                </linearGradient>
              </defs>

              <!-- 水平刻度格线 -->
              <g v-for="tick in yTicks" :key="tick.label">
                <line
                  x1="44"
                  :y1="tick.y"
                  x2="516"
                  :y2="tick.y"
                  stroke="var(--app-color-outline-hairline)"
                  :stroke-dasharray="tick.label === '0.0' ? undefined : '4 4'"
                />
                <text x="36" :y="tick.y + 4" text-anchor="end" class="text-xs num-tabular" fill="var(--app-color-on-surface-muted)">{{ tick.label }}</text>
              </g>

              <!-- 面积填充 -->
              <polygon
                v-if="trendPoints.length > 1"
                class="chart-area-reveal"
                :points="trendAreaPolygon"
                fill="url(#gpaAreaFill)"
              />

              <!-- 折线 -->
              <polyline
                v-if="trendPoints.length > 1"
                class="chart-line-draw"
                :points="trendPolyline"
                fill="none"
                stroke="var(--md-sys-color-primary)"
                stroke-width="2.75"
                stroke-linecap="round"
                stroke-linejoin="round"
              />

              <!-- 数据点与交互 -->
              <g
                v-for="(p, i) in trendPoints"
                :key="p.label"
                class="cursor-pointer outline-none"
                tabindex="0"
                :aria-label="`${p.label} GPA ${p.val}`"
                @mouseenter="hoveredTrendIndex = i"
                @focus="hoveredTrendIndex = i"
                @mouseleave="hoveredTrendIndex = -1"
              >
                <circle :cx="p.x" :cy="p.y" r="15" fill="transparent" />
                <circle
                  v-if="activeTrendIndex === i"
                  :cx="p.x"
                  :cy="p.y"
                  r="11"
                  fill="var(--app-color-primary-soft)"
                />
                <circle
                  :cx="p.x"
                  :cy="p.y"
                  :r="activeTrendIndex === i ? 6 : 4.5"
                  fill="var(--app-color-card-surface)"
                  stroke="var(--md-sys-color-primary)"
                  :stroke-width="activeTrendIndex === i ? 3 : 2.25"
                  class="transition-all duration-150"
                />
                <text
                  :x="p.x"
                  :y="p.y - 13"
                  text-anchor="middle"
                  class="text-xs font-semibold num-tabular transition-colors duration-150"
                  :fill="activeTrendIndex === i ? 'var(--md-sys-color-primary)' : 'var(--md-sys-color-on-surface)'"
                >
                  {{ p.val }}
                </text>
                <text :x="p.x" y="168" text-anchor="middle" class="text-xs num-tabular" fill="var(--app-color-on-surface-muted)">
                  {{ p.label }}
                </text>
              </g>
            </svg>
          </div>
        </UiCard>

        <!-- 必修课成绩分段分布 -->
        <UiCard :title="t('score.distTitle')">
          <div v-if="!stats.gpaAvailable" class="min-h-16 py-4 flex items-center justify-center text-[13px] text-[var(--app-color-on-surface-muted)]">{{ t('score.noGradedRequired') }}</div>
          <div v-else class="h-58 flex flex-col justify-center space-y-4">
            <div v-for="seg in distribution" :key="seg.label">
              <div class="flex justify-between text-[13px] mb-1.5">
                <span class="text-[var(--md-sys-color-on-surface-variant)] font-medium">{{ seg.label }}</span>
                <span class="text-[var(--md-sys-color-on-surface)] font-semibold num-tabular">{{ t('score.distCountPercent', { count: seg.count, percent: seg.percent }) }}</span>
              </div>
              <div class="w-full h-2.5 rounded-full bg-[var(--md-sys-color-surface-container-low)] overflow-hidden">
                <div
                  class="h-full rounded-full transition-[width] duration-500 ease-out"
                  :class="seg.colorClass"
                  :style="{ width: `${seg.percent}%` }"
                />
              </div>
            </div>
          </div>
        </UiCard>
      </div>

      <!-- 搜索与筛选控制区 -->
      <UiCard bodyClass="p-4 sm:p-5">
        <div class="flex flex-col lg:flex-row lg:items-center justify-between gap-3.5">
          <div class="flex flex-wrap items-center gap-3">
            <div class="w-full sm:w-68">
              <UiInput
                v-model="searchQuery"
                :placeholder="t('score.searchPlaceholderShort')"
                size="sm"
                clearable
              >
                <template #prefix>
                  <Icon name="search" customClass="w-4 h-4" />
                </template>
              </UiInput>
            </div>

            <div class="flex items-center gap-2">
              <span class="text-[13px] text-[var(--app-color-on-surface-muted)] shrink-0">{{ t('score.termLabel') }}</span>
              <UiSelect
                v-model="selectedSemester"
                :items="semesterItems"
                :aria-label="t('score.filterByTerm')"
                size="sm"
                custom-class="min-w-[8.5rem]"
              />
            </div>
          </div>

          <div class="flex flex-wrap items-center gap-2.5">
            <UiTabs
              :items="[
                { label: t('score.propAll'), value: 'all' },
                { label: t('courseType.required'), value: 'required' },
                { label: t('courseType.restrictedElective'), value: 'limited' },
                { label: t('courseType.freeElective'), value: 'elective' },
                { label: t('classroom.legendOther'), value: 'other' }
              ]"
              v-model="selectedProperty"
            />

            <UiTabs
              :items="[
                { label: t('score.statusAll'), value: 'all' },
                { label: t('score.statusPassed'), value: 'passed' },
                { label: t('score.statusFailed'), value: 'failed' },
                { label: t('score.statusPending'), value: 'pending' }
              ]"
              v-model="selectedPassStatus"
            />
          </div>
        </div>
      </UiCard>

      <!-- 成绩总表 -->
      <div
        tabindex="0"
        role="region"
        :aria-label="t('score.tableAria')"
        class="deferred-section rounded-[var(--md-sys-shape-corner-extra-large)] bg-[var(--md-sys-color-surface-container-low)] overflow-x-auto"
      >
        <div v-if="syncing && scores.length === 0" class="p-12 text-center text-[13px] text-[var(--app-color-on-surface-muted)]">
          <UiLoadingIndicator size="md" customClass="mx-auto mb-2 text-[var(--md-sys-color-primary)]" />
          {{ t('score.loadingScores') }}
        </div>
        <table v-else class="w-full min-w-[1040px] text-left border-collapse text-[13px]">
          <caption class="sr-only">{{ t('score.tableCaption') }}</caption>
          <thead>
            <tr class="border-b border-[var(--app-color-outline-hairline)] bg-[var(--md-sys-color-surface-container)] text-[var(--md-sys-color-on-surface-variant)] font-semibold">
              <th scope="col" class="whitespace-nowrap p-4 pl-6">{{ t('score.colTerm') }}</th>
              <th scope="col" class="whitespace-nowrap p-4">{{ t('courseSearch.colCode') }}</th>
              <th scope="col" class="whitespace-nowrap p-4">{{ t('score.courseName') }}</th>
              <th scope="col" class="whitespace-nowrap p-4">{{ t('program.courseGroup') }}</th>
              <th scope="col" class="whitespace-nowrap p-4 text-center">{{ t('score.credit') }}</th>
              <th scope="col" class="whitespace-nowrap p-4 text-center">{{ t('score.gradePoint') }}</th>
              <th scope="col" class="whitespace-nowrap p-4">{{ t('score.courseType') }}</th>
              <th scope="col" class="whitespace-nowrap p-4">{{ t('score.examType') }}</th>
              <th scope="col" class="whitespace-nowrap p-4 pr-6 text-right font-semibold text-[var(--md-sys-color-on-surface)]">{{ t('score.scoreValue') }}</th>
            </tr>
          </thead>
          <tbody class="divide-y divide-[var(--app-color-outline-hairline)]">
            <tr
              v-for="row in filteredScores"
              :key="row.rowKey"
              class="hover:bg-[var(--md-sys-color-surface-container-low)]/55 transition-colors"
            >
              <td class="p-4 pl-6 text-[var(--md-sys-color-on-surface-variant)] whitespace-nowrap num-tabular">
                <div>{{ row.year }} ({{ row.term }})</div>
                <div v-if="row.recordCount > 1" class="text-xs text-[var(--app-color-on-surface-muted)] mt-0.5">
                  {{ t('score.mergedRecords', { n: row.recordCount }) }}
                </div>
              </td>
              <td class="p-4 font-mono text-[var(--md-sys-color-on-surface-variant)] num-tabular">{{ row.courseId }}</td>
              <td class="p-4 text-sm font-medium text-[var(--md-sys-color-on-surface)]">
                {{ row.courseName }}
                <UiBadge v-if="row.isRetake" size="sm" variant="outline" class="ml-1.5">{{ t('score.makeupRetakeBadge') }}</UiBadge>
              </td>
              <td class="p-4 text-[var(--md-sys-color-on-surface-variant)]">{{ row.courseGroup || '—' }}</td>
              <td class="p-4 text-center font-medium num-tabular text-[var(--md-sys-color-on-surface)]">{{ row.credit }}</td>
              <td class="p-4 text-center font-mono num-tabular text-[var(--md-sys-color-on-surface-variant)]">{{ row.gradePoint === null ? '—' : row.gradePoint.toFixed(1) }}</td>
              <td class="p-4">
                <UiBadge size="sm" :variant="isRequired(row.property) ? 'default' : 'outline'">{{ translateCourseType(row.property) }}</UiBadge>
              </td>
              <td class="p-4 text-[var(--md-sys-color-on-surface-variant)] whitespace-nowrap">{{ row.examType }}</td>
              <td class="p-4 pr-6 text-right whitespace-nowrap">
                <span
                  :class="[
                    'px-3 py-1 rounded-full text-[13px] font-semibold num-tabular inline-block',
                    row.pending ? 'bg-[var(--md-sys-color-surface-container)] text-[var(--md-sys-color-on-surface-variant)]' : getScoreClass(row.score)
                  ]"
                >
                  {{ row.score ? translateGradeLevel(row.score) : (row.pending ? t('score.statusPending') : '—') }}
                </span>
              </td>
            </tr>
            <tr v-if="filteredScores.length === 0">
              <td colspan="9" class="p-10 text-center text-[13px] text-[var(--app-color-on-surface-muted)]">
                {{ t('score.noMatchingScores') }}
              </td>
            </tr>
          </tbody>
        </table>
      </div>
    </template>
  </div>
</template>

<script setup>
import { ref, computed, watch } from 'vue';
import UiLoadingIndicator from '@/components/ui/UiLoadingIndicator.vue';
import GradeForecastPanel from '@/components/GradeForecastPanel.vue';
import RecommendStatusCard from '@/components/RecommendStatusCard.vue';
import GpaCalculationHelp from '@/components/GpaCalculationHelp.vue';
import UiCard from '@/components/ui/UiCard.vue';
import UiBentoCard from '@/components/ui/UiBentoCard.vue';
import UiWavyProgress from '@/components/ui/UiWavyProgress.vue';
import UiButton from '@/components/ui/UiButton.vue';
import UiInput from '@/components/ui/UiInput.vue';
import UiSelect from '@/components/ui/UiSelect.vue';
import UiTabs from '@/components/ui/UiTabs.vue';
import UiBadge from '@/components/ui/UiBadge.vue';
import Icon from '@/components/icons/Icon.vue';
import { useSession } from '@/composables/useSession.js';
import { useAcademicData } from '@/composables/useAcademicData.js';
import {
  buildAcademicStats,
  countedCourses,
  dedupeScores,
  semesterGpaSeries,
  hasGradedScore,
  gradePoint,
  isRequired,
  parseScoreValue,
  resolveProperty,
  semesterSortKey,
  EARNED_CREDITS_NOTE,
  STATS_SCOPE_NOTE
} from '@/services/academic/stats.js';
import { useI18n } from '@/composables/useI18n.js';

const { t, translateCourseType, translateGradeLevel } = useI18n();

const { isLoggedIn, isSessionExpired, openLoginModal, currentSemester, userProfile } = useSession();
const { scores: rawScores, currentCourses, syncing, lastSyncText } = useAcademicData();

const searchQuery = ref('');
const selectedSemester = ref('all');
const selectedProperty = ref('all');
const selectedPassStatus = ref('all');
const hoveredTrendIndex = ref(-1);

const showLoginPrompt = computed(() => !isLoggedIn.value && !isSessionExpired.value);

const earnedCreditsNote = EARNED_CREDITS_NOTE;
const statsScopeNote = STATS_SCOPE_NOTE;

const scores = computed(() => {
  return dedupeScores(rawScores.value).map(item => ({
    ...item,
    rowKey: `${item.courseId || item.courseName}-${item.courseSeq || ''}-${item.year}${item.term}`,
    propertyKey: resolveProperty(item.property),
    gradePoint: hasGradedScore(item) ? gradePoint(item.score) : null
  }));
});

const stats = computed(() => buildAcademicStats(rawScores.value, { profile: userProfile }));

const countedRecords = computed(() => countedCourses(rawScores.value));

const yTicks = Array.from({ length: 6 }, (_, i) => ({
  label: (5 - i).toFixed(1), y: 24 + i * 24
}));

const trendPoints = computed(() => {
  const terms = semesterGpaSeries(rawScores.value);
  const step = terms.length > 1 ? 432 / (terms.length - 1) : 0;
  return terms.map(({ label, gpa, count, credits }, idx) => ({
    label,
    val: gpa.toFixed(2),
    x: terms.length === 1 ? 280 : Math.round(64 + idx * step),
    // 五分制包括真实的 0 绩点，不得把它挤在 1 的格线上。
    y: Math.round(144 - Math.max(0, Math.min(5, gpa)) * 24),
    count,
    credits
  }));
});

const activeTrendIndex = computed(() => {
  if (trendPoints.value.length === 0) return -1;
  if (hoveredTrendIndex.value >= 0 && hoveredTrendIndex.value < trendPoints.value.length) {
    return hoveredTrendIndex.value;
  }
  return trendPoints.value.length - 1;
});

const activeTrendPoint = computed(() =>
  activeTrendIndex.value >= 0 ? trendPoints.value[activeTrendIndex.value] : null
);

const trendPolyline = computed(() => {
  return trendPoints.value.map(p => `${p.x},${p.y}`).join(' ');
});

const trendAreaPolygon = computed(() => {
  if (trendPoints.value.length < 2) return '';
  const first = trendPoints.value[0];
  const last = trendPoints.value[trendPoints.value.length - 1];
  return `${first.x},144 ${trendPolyline.value} ${last.x},144`;
});

const distribution = computed(() => {
  const scored = countedRecords.value.filter(hasGradedScore);
  const total = scored.length || 1;
  const segs = { exc: 0, good: 0, fair: 0, pass: 0, fail: 0 };
  scored.forEach(s => {
    const n = parseScoreValue(s.score).estimated;
    if (n >= 90 || s.score === '优秀' || s.score === '优') segs.exc += 1;
    else if (n >= 80 || s.score === '良好' || s.score === '良') segs.good += 1;
    else if (n >= 70 || s.score === '中等' || s.score === '中') segs.fair += 1;
    else if (n >= 60 || s.score === '及格' || s.score === '合格') segs.pass += 1;
    else segs.fail += 1;
  });

  return [
    { label: t('score.dist90'), count: segs.exc, percent: Math.round((segs.exc / total) * 100), colorClass: 'bg-[var(--md-sys-color-primary)]' },
    { label: t('score.dist80'), count: segs.good, percent: Math.round((segs.good / total) * 100), colorClass: 'bg-[var(--md-sys-color-primary)]/75' },
    { label: t('score.dist70'), count: segs.fair, percent: Math.round((segs.fair / total) * 100), colorClass: 'bg-[var(--md-sys-color-primary)]/50' },
    { label: t('score.dist60'), count: segs.pass, percent: Math.round((segs.pass / total) * 100), colorClass: 'bg-[var(--app-color-on-surface-muted)]/55' },
    { label: t('score.distBelow60'), count: segs.fail, percent: Math.round((segs.fail / total) * 100), colorClass: 'bg-[var(--app-color-danger)]' }
  ];
});

const semesterItems = computed(() => {
  const map = new Map();
  scores.value.forEach(item => {
    const key = `${item.year} ${item.term}`;
    if (!map.has(key)) map.set(key, { value: key, label: key, year: item.year, term: item.term });
  });
  const list = Array.from(map.values())
    .sort((a, b) => semesterSortKey(b.year, b.term) - semesterSortKey(a.year, a.term))
    .map(({ value, label }) => ({ value, label }));
  return [{ value: 'all', label: t('score.allTerms') }, ...list];
});

watch(semesterItems, items => {
  if (selectedSemester.value !== 'all' && !items.some(i => i.value === selectedSemester.value)) {
    selectedSemester.value = 'all';
  }
});

const filteredScores = computed(() => {
  return scores.value.filter(item => {
    if (searchQuery.value) {
      const q = searchQuery.value.toLowerCase();
      const matchName = (item.courseName || '').toLowerCase().includes(q);
      const matchId = (item.courseId || '').toLowerCase().includes(q);
      if (!matchName && !matchId) return false;
    }
    if (selectedSemester.value !== 'all' && `${item.year} ${item.term}` !== selectedSemester.value) {
      return false;
    }
    if (selectedProperty.value !== 'all' && item.propertyKey !== selectedProperty.value) {
      return false;
    }
    if (selectedPassStatus.value === 'passed' && (!item.passed || item.pending)) return false;
    if (selectedPassStatus.value === 'failed' && (item.passed || item.pending)) return false;
    if (selectedPassStatus.value === 'pending' && !item.pending) return false;

    return true;
  });
});

// 严格保留：低于 70 分带 text-rose-* 语义类，70 分及以上绝不带 text-rose-*
function getScoreClass(score) {
  const n = parseFloat(score);
  if (!isNaN(n)) {
    if (n >= 90) return 'bg-[var(--app-color-primary-soft)] text-[var(--md-sys-color-primary)] border border-[var(--app-color-primary-border)]';
    if (n >= 80) return 'bg-[var(--md-sys-color-surface-container-low)] text-[var(--md-sys-color-on-surface)]';
    if (n >= 70) return 'bg-[var(--md-sys-color-surface-container-low)] text-[var(--md-sys-color-on-surface-variant)]';
    return 'bg-[var(--app-color-danger-container)] text-rose-600 dark:text-rose-400';
  }
  if (score === '优秀' || score === '优') return 'bg-[var(--app-color-primary-soft)] text-[var(--md-sys-color-primary)] border border-[var(--app-color-primary-border)]';
  if (score === '良好' || score === '良') return 'bg-[var(--md-sys-color-surface-container-low)] text-[var(--md-sys-color-on-surface)]';
  if (score === '中等' || score === '中') return 'bg-[var(--md-sys-color-surface-container-low)] text-[var(--md-sys-color-on-surface-variant)]';
  return 'bg-[var(--app-color-danger-container)] text-rose-600 dark:text-rose-400';
}
</script>
