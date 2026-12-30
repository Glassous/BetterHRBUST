<template>
  <div class="space-y-6">
    <!-- 工具栏：学期 / 校区 -->
    <UiCard :title="t('process.cardTitle')" :subtitle="t('process.cardSubtitle')">
      <template #header-action>
        <a
          :href="source"
          target="_blank"
          rel="noopener noreferrer"
          class="inline-flex items-center gap-1.5 text-[13px] font-medium text-[var(--md-sys-color-primary)] hover:underline"
        >
          <span class="hidden sm:inline">{{ t('process.viewOfficialTable') }}</span>
          <span class="sm:hidden">{{ t('process.officialShort') }}</span>
          <Icon name="external-link" customClass="w-3.5 h-3.5" />
        </a>
      </template>

      <div class="flex flex-wrap items-center gap-2.5">
        <div class="flex min-w-0 items-center gap-2.5">
          <UiButton
            size="sm"
            variant="outline"
            :aria-label="t('process.earlierTermAria')"
            :disabled="semesterIndex >= semesters.length - 1"
            @click="stepSemester(1)"
          >
            <Icon name="chevron-left" customClass="w-4 h-4" />
          </UiButton>

          <UiSelect
            v-model="semesterModel"
            :items="semesterItems"
            :aria-label="t('process.selectTermAria')"
            custom-class="min-w-[8.5rem] flex-1 sm:min-w-[13rem] sm:flex-none"
          />

          <UiButton
            size="sm"
            variant="outline"
            :aria-label="t('process.newerTermAria')"
            :disabled="semesterIndex <= 0"
            @click="stepSemester(-1)"
          >
            <Icon name="chevron-right" customClass="w-4 h-4" />
          </UiButton>
        </div>

        <UiButton v-if="!isDefaultSemester" size="sm" variant="ghost" @click="goToCurrentSemester">
          {{ activeSemesterId ? t('process.backToCurrentTerm') : t('process.backToLatestTerm') }}
        </UiButton>

        <UiTabs v-if="campusItems.length > 1" v-model="campusModel" :items="campusItems" />
      </div>

      <template #footer>
        <div class="flex flex-wrap items-center justify-between gap-2 text-[12px] text-[var(--app-color-on-surface-muted)] num-tabular">
          <span>{{ t('process.summaryLine', { span: semesterSpan, weeks: weekCount, campuses: campuses.length, classes: totalClasses }) }}</span>
          <span>
            {{ t('process.freshnessLine', { source: freshness.sourceUpdatedAt || t('process.unlabeled'), updated: freshness.updatedAt || t('process.unlabeled') }) }}
            <span v-if="freshness.stale" class="ml-2 rounded-[var(--app-shape-badge)] bg-[var(--app-color-warning-container)] px-1.5 py-0.5 text-[var(--app-color-warning)]">
              {{ t('process.staleWarning') }}
            </span>
          </span>
        </div>
        <p v-if="calendarBehind" class="mt-1.5 text-[12px] text-[var(--app-color-warning)]">
          {{ t('process.calendarBehind') }}
        </p>
      </template>
    </UiCard>

    <!-- 主视觉：我这个班现在处于什么阶段 -->
    <UiCard v-if="heroEntry" body-class="p-0">
      <!-- 推测身份时先请用户确认，确认后写入本地 -->
      <div
        v-if="heroIsGuess"
        class="flex flex-wrap items-center justify-between gap-2 rounded-t-[var(--md-sys-shape-corner-extra-large)] border-b border-[var(--app-color-primary-border)] bg-[var(--app-color-primary-soft)]/60 px-5 py-2.5 text-[12px] sm:px-6"
      >
        <span class="text-[var(--md-sys-color-on-surface-variant)]">
          {{ t('process.guessPrefix') }}
          <span class="font-semibold text-[var(--md-sys-color-on-surface)]">{{ heroEntry.name }}</span>
          <span class="text-[var(--app-color-on-surface-muted)]"> ({{ heroEntry.campus }})</span>
        </span>
        <span class="flex items-center gap-1">
          <button
            type="button"
            class="cursor-pointer rounded-[var(--app-shape-badge)] px-2 py-0.5 font-medium text-[var(--md-sys-color-primary)] hover:bg-[var(--app-color-primary-soft)]"
            @click="confirmGuess"
          >
            {{ t('process.confirmClass') }}
          </button>
          <button
            type="button"
            class="cursor-pointer rounded-[var(--app-shape-badge)] px-2 py-0.5 text-[var(--md-sys-color-on-surface-variant)] hover:bg-[var(--md-sys-color-surface-container-low)]"
            @click="openPicker"
          >
            {{ t('process.changeClassShort') }}
          </button>
        </span>
      </div>

      <div class="px-5 pt-4 sm:px-6">
        <div class="flex items-center justify-between gap-2.5">
          <div class="flex min-w-0 flex-wrap items-center gap-2.5">
            <span class="text-[15px] font-semibold text-[var(--md-sys-color-on-surface)]">{{ heroEntry.name }}</span>
            <UiBadge size="sm" variant="default">{{ heroEntry.campus }}</UiBadge>
            <span class="text-[12px] text-[var(--app-color-on-surface-muted)]">{{ t('process.weeklyHours', { hours: heroEntry.hours || '—' }) }}</span>
          </div>
          <UiButton v-if="!heroIsGuess" size="sm" variant="ghost" custom-class="shrink-0" @click="openPicker">
            {{ t('process.changeClass') }}
          </UiButton>
        </div>

        <div class="mt-3 grid gap-5 lg:grid-cols-[minmax(0,1fr)_auto] lg:items-end">
          <!-- 现在处于 -->
          <div class="min-w-0">
            <div class="flex flex-wrap items-center gap-2 text-[12px]">
              <span
                v-if="currentWeek"
                class="inline-flex items-center gap-1.5 rounded-full bg-[var(--app-color-primary-soft)] px-2.5 py-1 font-medium text-[var(--md-sys-color-primary)] num-tabular"
              >
                <Icon name="process" customClass="w-3.5 h-3.5" />
                {{ t('process.weekOfTotal', { current: currentWeek, total: weekCount }) }}
              </span>
              <span class="text-[var(--app-color-on-surface-muted)]">{{ semester.label }}</span>
              <span v-if="weekSpanText" class="text-[var(--app-color-on-surface-muted)] num-tabular">{{ weekSpanText }}</span>
            </div>

            <h2 class="mt-2.5 text-[24px] font-bold leading-tight tracking-tight text-[var(--md-sys-color-on-surface)] sm:text-[28px]">
              {{ currentStageTitle }}
            </h2>
            <p v-if="currentStageDetail" class="mt-1.5 text-[13px] leading-relaxed text-[var(--md-sys-color-on-surface-variant)]">{{ currentStageDetail }}</p>
          </div>

          <!-- 三个一眼能读的指标 -->
          <dl v-if="currentWeek" class="grid grid-cols-3 gap-2 lg:w-[22rem]">
            <div
              v-for="metric in metrics"
              :key="metric.label"
              class="rounded-[var(--md-sys-shape-corner-large)] border border-[var(--app-color-outline-hairline)] bg-[var(--md-sys-color-surface-container-low)]/45 px-2.5 py-2"
            >
              <dt class="text-[11px] text-[var(--app-color-on-surface-muted)]">{{ metric.label }}</dt>
              <dd class="mt-0.5 text-[15px] font-semibold leading-tight text-[var(--md-sys-color-on-surface)]">{{ metric.value }}</dd>
              <dd v-if="metric.hint" class="mt-0.5 text-[11px] leading-snug text-[var(--app-color-on-surface-muted)]">{{ metric.hint }}</dd>
            </div>
          </dl>
        </div>

        <!-- 整学期色带：向两侧多伸出一截，近乎通栏；阶段名在带子外面 -->
        <div class="mt-5 -mx-5 sm:-mx-6">
          <ProcessTimeline
            :segments="heroStages"
            :week-count="weekCount"
            :current-week="currentWeek"
            :first-date="firstMonday"
            :last-date="lastSunday"
            show-labels
          />
        </div>
      </div>

      <!-- 我这个班的学期阶段 -->
      <div class="mt-4 border-t border-[var(--app-color-outline-hairline)] px-5 py-4 sm:px-6">
        <div class="mb-1.5 flex items-center justify-between">
          <h3 class="text-[13px] font-semibold text-[var(--md-sys-color-on-surface)]">{{ t('process.classStagesTitle') }}</h3>
          <span class="text-[12px] text-[var(--app-color-on-surface-muted)]">{{ t('process.classStagesSummary', { stages: heroStages.length, weeks: weekCount }) }}</span>
        </div>
        <ProcessStageList :segments="heroStages" :weeks="semester.weeks" :current-week="currentWeek" />
      </div>
    </UiCard>

    <UiCard v-else-if="myClass" :title="t('process.myClassTitle')">
      <p class="text-[13px] leading-relaxed text-[var(--md-sys-color-on-surface-variant)]">
        {{ t('process.classNotFound', { name: myClass.name }) }}
      </p>
      <div class="mt-4 flex flex-wrap gap-2">
        <UiButton size="sm" variant="primary" @click="openPicker">{{ t('process.changeClass') }}</UiButton>
        <UiButton size="sm" variant="ghost" @click="clearMyClass">{{ t('common.clear') }}</UiButton>
      </div>
    </UiCard>

    <!-- 未指定班级：先给出本校区本周的整体情况 -->
    <UiCard v-else :title="currentWeek ? t('process.thisWeekStage') : semester.label">
      <div class="flex flex-wrap items-start justify-between gap-4">
        <div class="min-w-0">
          <div v-if="currentWeek" class="flex flex-wrap items-center gap-2 text-[12px] text-[var(--app-color-on-surface-muted)]">
            <span class="inline-flex items-center gap-1.5 rounded-full bg-[var(--app-color-primary-soft)] px-2.5 py-1 font-medium text-[var(--md-sys-color-primary)] num-tabular">
              <Icon name="process" customClass="w-3.5 h-3.5" />
              {{ t('process.weekOfTotal', { current: currentWeek, total: weekCount }) }}
            </span>
            <span>{{ campus?.name }} · {{ semester.label }}</span>
          </div>

          <h2 class="mt-2.5 text-[22px] font-bold leading-tight text-[var(--md-sys-color-on-surface)] sm:text-[26px]">
            {{ campusTopStage && currentWeek ? campusTopStage.label : termStatusTitle }}
          </h2>
          <p class="mt-1.5 text-[13px] leading-relaxed text-[var(--md-sys-color-on-surface-variant)]">
            <template v-if="campusTopStage && currentWeek">
              {{ t('process.campusSnapshotDesc', { campus: campus?.name || '', count: campusTopStage.count }) }}
            </template>
            <template v-else>
              {{ termStatusDetail }} {{ t('process.pickClassHint') }}
            </template>
          </p>

          <div v-if="weekSnapshot.length" class="mt-3 flex flex-wrap gap-1.5">
            <span
              v-for="item in weekSnapshot.slice(0, 5)"
              :key="item.key"
              class="inline-flex items-center gap-1.5 rounded-full border border-[var(--app-color-outline-hairline)] px-2.5 py-1 text-[12px] text-[var(--md-sys-color-on-surface-variant)]"
            >
              <span :class="['h-2 w-2 rounded-full', stageDotClass(item.group)]" :style="stageDotStyle(item.group, item.key)"></span>
              {{ item.label }}
              <span class="font-semibold text-[var(--md-sys-color-on-surface)] num-tabular">{{ item.count }}</span>
            </span>
          </div>
        </div>

        <UiButton size="sm" variant="primary" @click="openPicker">{{ t('process.selectMyClass') }}</UiButton>
      </div>
    </UiCard>

    <!-- 全部班级：默认收起，需要横向比较时再打开 -->
    <UiCard body-class="p-0">
      <details class="group" @toggle="allOpen = $event.target.open">
        <summary
          class="flex cursor-pointer list-none items-center justify-between gap-3 px-5 py-4 [&::-webkit-details-marker]:hidden sm:px-6"
        >
          <div>
            <h3 class="text-base font-semibold text-[var(--md-sys-color-on-surface)]">{{ t('process.allClassesTitle') }}</h3>
            <p class="mt-0.5 text-[13px] text-[var(--app-color-on-surface-muted)]">
              {{ t('process.allClassesSubtitle', { patterns: patternCount, classes: totalClasses }) }}
            </p>
          </div>
          <Icon name="chevron-down" customClass="w-4 h-4 shrink-0 text-[var(--app-color-on-surface-muted)] transition-transform group-open:rotate-180" />
        </summary>

        <div v-if="allOpen" class="border-t border-[var(--app-color-outline-hairline)]">
          <div class="flex flex-wrap items-center gap-3 px-5 py-3.5 sm:px-6">
            <div class="min-w-56 flex-1">
              <UiInput v-model="queryModel" :aria-label="t('process.searchClassAria')" :placeholder="t('process.searchClassPlaceholder')" clearable>
                <template #prefix>
                  <Icon name="search" customClass="w-4 h-4" />
                </template>
              </UiInput>
            </div>
            <UiTabs v-model="viewModel" :items="viewItems" />
            <span class="text-[12px] text-[var(--app-color-on-surface-muted)] num-tabular">
              {{ t('process.groupsAndClasses', { groups: groups.length, classes: filteredClasses.length }) }}
            </span>
          </div>

          <p v-if="!filteredClasses.length" class="px-6 py-12 text-center text-[13px] text-[var(--app-color-on-surface-muted)]">
            {{ t('process.noMatchingClass') }}
          </p>

          <!-- 按进程 -->
          <div v-else-if="view === 'pattern'" class="divide-y divide-[var(--app-color-outline-hairline)] border-t border-[var(--app-color-outline-hairline)]">
            <details v-for="group in groups" :key="group.patternIndex" class="group">
              <summary
                class="flex cursor-pointer list-none items-center gap-3 px-5 py-3 transition-colors hover:bg-[var(--md-sys-color-surface-container-low)]/50 [&::-webkit-details-marker]:hidden sm:px-6"
              >
                <div class="min-w-0 flex-1 space-y-1.5">
                  <ProcessTimeline compact :segments="group.segments" :week-count="weekCount" :current-week="currentWeek" />
                  <div class="truncate text-[12px] text-[var(--app-color-on-surface-muted)]">{{ group.summary }}</div>
                </div>
                <span class="shrink-0 text-[12px] text-[var(--app-color-on-surface-muted)] num-tabular">{{ t('process.classCount', { n: group.classes.length }) }}</span>
                <Icon name="chevron-down" customClass="w-4 h-4 shrink-0 text-[var(--app-color-on-surface-muted)] transition-transform group-open:rotate-180" />
              </summary>

              <div class="grid gap-5 border-t border-[var(--app-color-outline-hairline)] bg-[var(--md-sys-color-surface-container-low)]/30 px-5 py-4 md:grid-cols-2 sm:px-6">
                <ProcessStageList :segments="group.segments" :weeks="semester.weeks" :current-week="currentWeek" />
                <div>
                  <div class="mb-2 text-[12px] font-medium text-[var(--app-color-on-surface-muted)]">{{ t('process.sameProgressClasses') }}</div>
                  <div class="flex flex-wrap gap-1.5">
                    <span
                      v-for="item in group.classes"
                      :key="item.name"
                      :class="[
                        'rounded-[var(--app-shape-badge)] border px-2 py-0.5 text-[12px]',
                        item.name === heroEntry?.name
                          ? 'border-[var(--app-color-primary-border)] bg-[var(--app-color-primary-soft)] text-[var(--md-sys-color-primary)] font-semibold'
                          : 'border-[var(--app-color-outline-hairline)] bg-[var(--app-color-card-surface)] text-[var(--md-sys-color-on-surface-variant)]'
                      ]"
                    >
                      {{ item.name }}
                    </span>
                  </div>
                </div>
              </div>
            </details>
          </div>

          <!-- 按班级 -->
          <div v-else class="divide-y divide-[var(--app-color-outline-hairline)] border-t border-[var(--app-color-outline-hairline)]">
            <div
              v-for="item in filteredClasses"
              :key="item.name"
              class="flex flex-wrap items-center gap-3 px-5 py-2.5 sm:px-6"
            >
              <span
                :class="[
                  'min-w-0 flex-1 truncate text-[13px] sm:w-40 sm:flex-none',
                  item.name === heroEntry?.name ? 'font-semibold text-[var(--md-sys-color-primary)]' : 'text-[var(--md-sys-color-on-surface)]'
                ]"
              >
                {{ item.name }}
                <span v-if="item.name === heroEntry?.name" class="ml-1 text-[11px]">★</span>
              </span>
              <span class="w-14 shrink-0 text-[12px] text-[var(--app-color-on-surface-muted)] num-tabular">{{ t('course.hoursCount', { n: item.hours || '—' }) }}</span>
              <div class="min-w-56 flex-1">
                <ProcessTimeline compact :segments="segmentsOf(item.patternIndex)" :week-count="weekCount" :current-week="currentWeek" />
              </div>
              <span class="w-full text-[12px] text-[var(--app-color-on-surface-muted)] lg:w-auto lg:max-w-[24rem] lg:truncate">
                {{ summaryOf(segmentsOf(item.patternIndex)) }}
              </span>
            </div>
          </div>
        </div>
      </details>
    </UiCard>

    <!-- 全表对照：默认收起，需要逐格核对原表时再打开 -->
    <UiCard body-class="p-0">
      <details class="group" @toggle="rawOpen = $event.target.open">
        <summary
          class="flex cursor-pointer list-none items-center justify-between gap-3 px-5 py-4 [&::-webkit-details-marker]:hidden sm:px-6"
        >
          <div>
            <h3 class="text-base font-semibold text-[var(--md-sys-color-on-surface)]">{{ t('process.rawTableTitle') }}</h3>
            <p class="mt-0.5 text-[13px] text-[var(--app-color-on-surface-muted)]">
              {{ t('process.rawTableSubtitle') }}
            </p>
          </div>
          <Icon name="chevron-down" customClass="w-4 h-4 shrink-0 text-[var(--app-color-on-surface-muted)] transition-transform group-open:rotate-180" />
        </summary>

        <div v-if="rawOpen" class="border-t border-[var(--app-color-outline-hairline)] p-4 sm:p-5">
          <ProcessRawTable
            :classes="filteredClasses"
            :patterns="patterns"
            :weeks="semester.weeks"
            :current-week="currentWeek"
            :mine="heroEntry?.name || ''"
          />
        </div>
      </details>
    </UiCard>

    <!-- 符号说明：默认收起 -->
    <UiCard body-class="p-0">
      <details class="group">
        <summary
          class="flex cursor-pointer list-none items-center justify-between gap-3 px-5 py-4 [&::-webkit-details-marker]:hidden sm:px-6"
        >
          <div>
            <h3 class="text-base font-semibold text-[var(--md-sys-color-on-surface)]">{{ t('process.symbolsTitle') }}</h3>
            <p class="mt-0.5 text-[13px] text-[var(--app-color-on-surface-muted)]">{{ t('process.symbolsSubtitle') }}</p>
          </div>
          <Icon name="chevron-down" customClass="w-4 h-4 shrink-0 text-[var(--app-color-on-surface-muted)] transition-transform group-open:rotate-180" />
        </summary>

        <div class="border-t border-[var(--app-color-outline-hairline)] px-5 py-4 sm:px-6">
          <div class="grid gap-5 sm:grid-cols-2 xl:grid-cols-3">
            <div v-for="group in legends" :key="group.group">
              <div class="mb-2 flex items-center gap-2">
                <span :class="['h-2.5 w-2.5 rounded-full', stageDotClass(group.group)]" :style="stageDotStyle(group.group)"></span>
                <span class="text-[13px] font-semibold text-[var(--md-sys-color-on-surface)]">{{ group.label }}</span>
              </div>
              <div class="flex flex-wrap gap-1.5">
                <span
                  v-for="symbol in group.symbols"
                  :key="symbol.key"
                  class="inline-flex items-center gap-1 rounded-[var(--app-shape-badge)] border border-[var(--app-color-outline-hairline)] bg-[var(--md-sys-color-surface-container-low)]/60 px-2 py-0.5 text-[12px] text-[var(--md-sys-color-on-surface-variant)]"
                >
                  <span class="h-1.5 w-1.5 rounded-full" :style="stageDotStyle(group.group, symbol.key)"></span>
                  <span class="font-mono text-[var(--md-sys-color-on-surface)]">{{ symbol.glyph }}</span>
                  {{ symbol.label }}
                </span>
              </div>
            </div>
          </div>

          <div class="mt-5 space-y-2 border-t border-[var(--app-color-outline-hairline)] pt-4 text-[12px] text-[var(--app-color-on-surface-muted)]">
            <p>
              {{ t('process.symbolsNote1Before') }}<span class="font-mono">{{ undocumented.join(' ') }}</span>{{ t('process.symbolsNote1After') }}
            </p>
            <p>
              {{ t('process.symbolsNote2Before') }}
              <a :href="source" target="_blank" rel="noopener noreferrer" class="text-[var(--md-sys-color-primary)] hover:underline">{{ t('process.officialTableLink') }}</a>{{ t('process.symbolsNote2After') }}
            </p>
            <details v-if="freshness.warnings.length">
              <summary class="cursor-pointer list-none text-[var(--md-sys-color-primary)] [&::-webkit-details-marker]:hidden">
                {{ t('process.warningsSummary', { count: freshness.warnings.length }) }}
              </summary>
              <ul class="mt-2 list-disc space-y-1 rounded-[var(--md-sys-shape-corner-large)] bg-[var(--md-sys-color-surface-container-low)] p-3 pl-6 leading-relaxed">
                <li v-for="(item, index) in freshness.warnings" :key="index">{{ item }}</li>
              </ul>
            </details>
            <details class="group">
              <summary class="cursor-pointer list-none text-[var(--md-sys-color-primary)] [&::-webkit-details-marker]:hidden">
                {{ t('process.viewRawLegend') }}
              </summary>
              <div class="mt-2 space-y-1 rounded-[var(--md-sys-shape-corner-large)] bg-[var(--md-sys-color-surface-container-low)] p-3 leading-relaxed">
                <p v-for="(line, index) in semester.legend || []" :key="index" class="break-words">{{ line }}</p>
                <p v-if="!(semester.legend || []).length">{{ t('process.noRawLegend') }}</p>
              </div>
            </details>
          </div>
        </div>
      </details>
    </UiCard>

    <!-- 选班弹窗 -->
    <UiModal v-model="pickerOpen" :title="t('process.selectMyClass')">
      <div class="space-y-3.5">
        <UiInput v-model="pickerQuery" :aria-label="t('process.searchClassAria')" :placeholder="t('process.searchClassPlaceholder')" clearable>
          <template #prefix>
            <Icon name="search" customClass="w-4 h-4" />
          </template>
        </UiInput>

        <UiTabs v-if="campuses.length > 1" v-model="pickerCampus" :items="campusItems" />

        <div v-overlay-scroll class="max-h-[52vh] divide-y divide-[var(--app-color-outline-hairline)] overflow-y-auto rounded-[var(--md-sys-shape-corner-large)] border border-[var(--app-color-outline-hairline)]">
          <button
            v-for="item in pickerResults"
            :key="item.name"
            type="button"
            class="flex w-full cursor-pointer items-center justify-between gap-3 px-4 py-2.5 text-left text-[13px] transition-colors hover:bg-[var(--md-sys-color-surface-container-low)]"
            @click="chooseClass(item)"
          >
            <span class="truncate text-[var(--md-sys-color-on-surface)]">{{ item.name }}</span>
            <span class="shrink-0 text-[12px] text-[var(--app-color-on-surface-muted)] num-tabular">{{ t('course.hoursCount', { n: item.hours || '—' }) }}</span>
          </button>
          <p v-if="!pickerResults.length" class="px-4 py-8 text-center text-[13px] text-[var(--app-color-on-surface-muted)]">
            {{ t('process.noMatchingClassShort') }}
          </p>
        </div>
      </div>
    </UiModal>
  </div>
</template>

<script setup>
import { computed, ref } from 'vue';
import { useTeachingProcess } from '@/composables/useTeachingProcess.js';
import { stageInsights, summaryOf } from '@/utils/teachingProcess.js';
import { UNDOCUMENTED_GLYPHS, legendGroups, stageDotClass, stageDotStyle } from '@/utils/teachingProcessSymbols.js';
import UiBadge from '@/components/ui/UiBadge.vue';
import UiButton from '@/components/ui/UiButton.vue';
import UiCard from '@/components/ui/UiCard.vue';
import UiInput from '@/components/ui/UiInput.vue';
import UiModal from '@/components/ui/UiModal.vue';
import UiSelect from '@/components/ui/UiSelect.vue';
import UiTabs from '@/components/ui/UiTabs.vue';
import Icon from '@/components/icons/Icon.vue';
import ProcessTimeline from '@/components/teaching-process/ProcessTimeline.vue';
import ProcessStageList from '@/components/teaching-process/ProcessStageList.vue';
import ProcessRawTable from '@/components/teaching-process/ProcessRawTable.vue';
import { useI18n } from '@/composables/useI18n.js';

const { t } = useI18n();

const {
  source,
  patterns,
  semesters,
  semester,
  semesterId,
  campuses,
  campus,
  filteredClasses,
  query,
  view,
  groups,
  patternCount,
  weekCount,
  currentWeek,
  progress,
  activeSemesterId,
  currentSemesterId,
  isDefaultSemester,
  myClass,
  myClassEntry,
  myClassGuess,
  weekSnapshot,
  freshness,
  calendarBehind,
  segmentsOf,
  stagesOfEntry,
  setSemester,
  setCampus,
  setQuery,
  setView,
  setMyClass,
  clearMyClass,
  confirmGuess,
  goToCurrentSemester
} = useTeachingProcess();

const semesterIndex = computed(() => semesters.findIndex(item => item.id === semesterId.value));

const semesterModel = computed({
  get: () => semesterId.value,
  set: value => setSemester(value)
});

const semesterItems = computed(() =>
  semesters.map(item => {
    const isNow = item.id === activeSemesterId.value;
    const suffix = isNow ? t('process.badgeCurrent') : item.id === currentSemesterId.value ? t('process.badgeLatest') : '';
    return {
      label: suffix ? `${item.label} · ${suffix}` : item.label,
      value: item.id
    };
  })
);

const campusModel = computed({
  get: () => campus.value?.name || '',
  set: value => setCampus(value)
});

const campusItems = computed(() => campuses.value.map(item => ({ label: item.name, value: item.name })));

const queryModel = computed({
  get: () => query.value,
  set: value => setQuery(value)
});

const viewModel = computed({
  get: () => view.value,
  set: value => setView(value)
});

const viewItems = computed(() => [
  { label: t('process.viewByPattern'), value: 'pattern' },
  { label: t('process.viewByClass'), value: 'class' }
]);

const legends = computed(() => legendGroups());
const undocumented = UNDOCUMENTED_GLYPHS;

const totalClasses = computed(() => campuses.value.reduce((sum, item) => sum + item.classes.length, 0));

const semesterSpan = computed(() => {
  const weeks = semester.value?.weeks || [];
  if (!weeks.length) return '—';
  return `${dayOf(weeks[0].mon)} – ${dayOf(weeks[weeks.length - 1].sun)}`;
});

const firstMonday = computed(() => (semester.value?.weeks[0] ? dayOf(semester.value.weeks[0].mon) : ''));
const lastSunday = computed(() => {
  const weeks = semester.value?.weeks || [];
  return weeks.length ? dayOf(weeks[weeks.length - 1].sun) : '';
});

function dayOf(iso) {
  if (!iso) return '';
  const [, month, day] = iso.split('-');
  return `${Number(month)}/${day}`;
}

function stepSemester(delta) {
  const target = semesters[semesterIndex.value + delta];
  if (target) setSemester(target.id);
}

/* ---------------- 主视觉：我的班级 / 推测的班级 ---------------- */

/** 学籍档案推测出的班级记录（找得到才用），只用于展示，确认后才落库 */
const guessEntry = computed(() => {
  const guess = myClassGuess.value;
  if (!guess) return null;
  for (const item of campuses.value) {
    const found = item.classes.find(entry => entry[0] === guess.name);
    if (found) return { name: found[0], hours: found[1], patternIndex: found[2], campus: item.name };
  }
  return null;
});

const heroEntry = computed(() => myClassEntry.value || guessEntry.value);
const heroIsGuess = computed(() => !myClassEntry.value && Boolean(guessEntry.value));
const heroStages = computed(() => (heroEntry.value ? segmentsOf(heroEntry.value.patternIndex) : []));

const insights = computed(() => stageInsights(heroStages.value, currentWeek.value || 0, weekCount.value));
const heroActiveStages = computed(() => stagesOfEntry(heroEntry.value, currentWeek.value));

const termStatusTitle = computed(() => ({
  ended: t('process.statusEnded'),
  upcoming: t('process.statusUpcoming'),
  unknown: t('process.statusUnknown'),
  active: t('process.statusActiveEmpty')
})[progress.value.phase]);
const termStatusDetail = computed(() => {
  const weeks = semester.value?.weeks;
  if (progress.value.phase === 'ended') return t('process.detailEnded', { date: weeks.at(-1).sun });
  if (progress.value.phase === 'upcoming') return t('process.detailUpcoming', { date: weeks[0].mon });
  return '';
});

const currentStageTitle = computed(() => {
  if (!currentWeek.value) return termStatusTitle.value;
  const labels = heroActiveStages.value.map(part => part.label).filter(Boolean);
  return labels.length ? labels.join(' / ') : t('process.noStageThisWeek');
});

const currentStageDetail = computed(() => {
  const segment = insights.value.current;
  if (!currentWeek.value) return termStatusDetail.value;
  if (!segment) return t('process.noScheduleThisWeek');
  const total = Math.max(1, Math.round(segment.weekCount));
  if (segment.group === 'idle') return t('process.stageDetailIdle', { start: segment.startWeek, end: segment.endWeek, total });
  return t('process.stageDetailActive', { start: segment.startWeek, end: segment.endWeek, total, elapsed: insights.value.currentElapsed });
});

const weekSpanText = computed(() => {
  const week = semester.value?.weeks?.find(w => w.w === currentWeek.value);
  if (!week) return '';
  return `${dayOf(week.mon)} – ${dayOf(week.sun)}`;
});

const metrics = computed(() => {
  const info = insights.value;
  if (!currentWeek.value) return [];

  const vacationValue = info.vacation ? (info.vacationIn > 0 ? t('process.inWeeks', { n: info.vacationIn }) : t('week.holiday')) : t('process.unlabeled');

  return [
    {
      label: info.current?.key === 'vacation' ? t('process.metricVacationLeft') : t('process.metricStageLeft'),
      value: info.currentRemaining ? t('process.weeksUnit', { n: info.currentRemaining }) : '—',
      hint: info.current ? t('process.untilWeek', { n: info.current.endWeek }) : ''
    },
    {
      label: t('process.metricNextStage'),
      value: info.next ? info.next.short : t('common.none'),
      hint: info.next ? t('process.nextStageHint', { inWeeks: info.nextIn, start: info.next.startWeek }) : t('process.lastStageOfTerm')
    },
    {
      label: t('process.metricUntilVacation'),
      value: vacationValue,
      hint: info.vacation ? t('process.fromWeek', { n: info.vacation.startWeek }) : t('process.noVacationMarked')
    }
  ];
});

/** 未指定班级时，本校区本周最多的安排 */
const campusTopStage = computed(
  () => weekSnapshot.value.find(item => item.group !== 'idle') || weekSnapshot.value[0] || null
);

/* ---------------- 选班弹窗 ---------------- */

const pickerOpen = ref(false);
const pickerQuery = ref('');
const pickerCampus = ref('');

const pickerResults = computed(() => {
  const target = campuses.value.find(item => item.name === pickerCampus.value) || campuses.value[0];
  const keyword = pickerQuery.value.trim().toLowerCase();
  const list = (target?.classes || []).map(([name, hours]) => ({ name, hours }));
  return (keyword ? list.filter(item => item.name.toLowerCase().includes(keyword)) : list).slice(0, 80);
});

function openPicker() {
  pickerQuery.value = '';
  pickerCampus.value = campus.value?.name || campuses.value[0]?.name || '';
  pickerOpen.value = true;
}

function chooseClass(item) {
  setMyClass(item.name, pickerCampus.value);
  pickerOpen.value = false;
}

/* ---------------- 折叠区懒渲染 ---------------- */

const allOpen = ref(false);
const rawOpen = ref(false);
</script>
