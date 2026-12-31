<template>
  <div class="space-y-6">
    <!-- 未登录提示 -->
    <UiCard v-if="showLoginPrompt" class="py-12 text-center max-w-lg mx-auto">
      <div class="w-14 h-14 rounded-full bg-[var(--md-sys-color-primary-container)] text-[var(--md-sys-color-on-primary-container)] flex items-center justify-center mx-auto mb-4">
        <Icon name="timetable" customClass="w-6 h-6" />
      </div>
      <h3 class="text-base font-semibold text-[var(--md-sys-color-on-surface)] mb-1.5">{{ t('common.notLoggedInTitle') }}</h3>
      <p class="text-[13px] text-[var(--md-sys-color-on-surface-variant)] mb-5">{{ t('timetable.loginPrompt') }}</p>
      <UiButton variant="primary" size="sm" @click="openLoginModal">{{ t('common.loginNow') }}</UiButton>
    </UiCard>

    <UiCard v-else-if="isHolidayEgg && !showSemesterTimetable" class="py-10 px-6 text-center max-w-xl mx-auto">
      <img
        :src="holidayEggImage"
        :alt="holidayEggSubtitle"
        class="w-64 sm:w-72 h-auto mx-auto mb-5 rounded-3xl object-contain"
      />
      <h3 class="text-2xl font-bold text-[var(--md-sys-color-on-surface)] tracking-tight mb-1.5">{{ t('dashboard.happyHoliday') }}</h3>
      <p class="text-[14px] text-[var(--md-sys-color-on-surface-variant)] mb-6">{{ holidayEggSubtitle }}</p>
      <UiButton variant="primary" size="md" @click="showSemesterTimetable = true">
        {{ t('timetable.viewTermTimetable') }}
      </UiButton>
    </UiCard>

    <template v-else>
      <!-- 工具栏：周次定位、筛选与导出 -->
      <UiCard bodyClass="p-4 sm:p-5">
        <div class="flex flex-wrap items-center justify-between gap-3">
          <!-- 左侧：周次控制 + 本周筛选 -->
          <div class="flex flex-wrap items-center gap-2.5">
            <div ref="weekPickerAnchorRef" class="relative flex items-center gap-1.5">
              <button
                type="button"
                :aria-label="t('timetable.prevWeek')"
                :disabled="selectedWeek <= 1"
                class="w-9 h-9 rounded-full bg-[var(--md-sys-color-surface-container-high)] hover:bg-[var(--md-sys-color-surface-container-highest)] disabled:opacity-40 disabled:cursor-not-allowed cursor-pointer text-[var(--md-sys-color-on-surface-variant)] hover:text-[var(--md-sys-color-on-surface)] flex items-center justify-center transition-all duration-200 active:scale-95"
                @click="prevWeek"
              >
                <Icon name="chevron-left" customClass="w-4 h-4" />
              </button>

              <!-- 触发器近邻的上下文周次选择浮层 -->
              <button
                ref="weekTriggerRef"
                type="button"
                :popovertarget="supportsPopover ? weekPickerId : undefined"
                :aria-expanded="showWeekPicker"
                :aria-controls="weekPickerId"
                :style="weekTriggerStyle"
                class="h-9 px-4 rounded-full bg-[var(--app-color-card-surface)] hover:bg-[var(--md-sys-color-surface-container-low)] cursor-pointer min-w-[7.5rem] flex items-center justify-center gap-1.5 transition-all duration-200 active:scale-[0.98]"
                :title="t('timetable.pickWeekTitle')"
                @click="!supportsPopover && (showWeekPicker = !showWeekPicker)"
              >
                <span class="text-[13px] sm:text-sm font-semibold text-[var(--md-sys-color-on-surface)] num-tabular">
                  {{ formatWeek(selectedWeek) }}
                </span>
                <Icon
                  name="chevron-down"
                  customClass="w-3.5 h-3.5 text-[var(--app-color-on-surface-muted)] transition-transform duration-200"
                  :class="showWeekPicker ? 'rotate-180' : ''"
                />
              </button>

              <button
                type="button"
                :aria-label="t('timetable.nextWeek')"
                :disabled="selectedWeek >= semesterTeachingWeeks"
                class="w-9 h-9 rounded-full bg-[var(--md-sys-color-surface-container-high)] hover:bg-[var(--md-sys-color-surface-container-highest)] disabled:opacity-40 disabled:cursor-not-allowed cursor-pointer text-[var(--md-sys-color-on-surface-variant)] hover:text-[var(--md-sys-color-on-surface)] flex items-center justify-center transition-all duration-200 active:scale-95"
                @click="nextWeek"
              >
                <Icon name="chevron-right" customClass="w-4 h-4" />
              </button>

              <!-- 上下文选周弹出面板（Top Layer + 锚点自适应翻转） -->
              <div
                :id="weekPickerId"
                ref="weekPickerRef"
                :popover="supportsPopover ? 'auto' : undefined"
                :aria-label="t('timetable.pickWeekTitle')"
                :style="weekPanelStyle"
                :class="[
                  'week-picker-panel z-30 w-[min(320px,calc(100vw-2rem))] rounded-[var(--md-sys-shape-corner-extra-small)] bg-[var(--md-sys-color-surface-container)] p-4 shadow-[var(--md-sys-elevation-level2)] border-0',
                  supportsPopover ? '' : (showWeekPicker ? 'absolute left-0 top-[calc(100%+8px)] block' : 'hidden')
                ]"
                @toggle="onWeekPickerToggle"
              >
                <div class="flex items-center justify-between gap-2 mb-2.5">
                  <span class="text-xs font-semibold text-[var(--md-sys-color-on-surface)]">{{ t('timetable.pickWeekTitle') }}</span>
                  <span class="text-xs text-[var(--app-color-on-surface-muted)] num-tabular">
                    {{ calendarWeekCountKnown ? t('timetable.totalWeeksKnown', { n: semesterTeachingWeeks }) : t('timetable.totalWeeksTentative', { n: semesterTeachingWeeks }) }}
                  </span>
                </div>
                <div class="grid grid-cols-5 gap-1.5">
                  <button
                    v-for="w in semesterTeachingWeeks"
                    :key="w"
                    type="button"
                    :aria-pressed="w === selectedWeek"
                    :class="[
                      'h-10 rounded-full flex flex-col items-center justify-center gap-0.5 cursor-pointer select-none transition-colors num-tabular',
                      w === selectedWeek
                        ? 'bg-[var(--md-sys-color-secondary-container)] text-[var(--md-sys-color-on-secondary-container)] font-semibold'
                        : w === currentWeek
                          ? 'bg-[var(--app-color-success-container)] text-[var(--app-color-success)] font-semibold'
                          : 'text-[var(--md-sys-color-on-surface)] hover:bg-[var(--md-sys-color-surface-container-highest)]'
                    ]"
                    @click="pickWeek(w)"
                  >
                    <span class="text-xs leading-none">{{ w }}</span>
                    <span v-if="w === currentWeek && w !== selectedWeek" class="w-1 h-1 rounded-full bg-[var(--app-color-success)]" />
                  </button>
                </div>
              </div>
            </div>

            <button
              type="button"
              :class="[
                'h-9 px-4 text-[13px] font-medium rounded-full cursor-pointer transition-colors duration-200 active:scale-[0.98]',
                onlyCurrentWeek
                  ? 'bg-[var(--md-sys-color-secondary-container)] text-[var(--md-sys-color-on-secondary-container)]'
                  : 'bg-transparent text-[var(--md-sys-color-on-surface-variant)] hover:text-[var(--md-sys-color-on-surface)] hover:bg-[var(--md-sys-color-surface-container-high)]'
              ]"
              @click="toggleOnlyCurrentWeek"
            >
              {{ t('timetable.onlyCurrentWeek') }}
            </button>

            <span
              v-if="scheduleAdvance.semesterCoursesFinished && !isSchoolHoliday"
              class="h-9 px-3.5 text-[13px] rounded-full bg-[var(--md-sys-color-tertiary-container)] text-[var(--md-sys-color-on-tertiary-container)] inline-flex items-center gap-1.5 select-none font-medium"
            >
              {{ t('timetable.termFinishedBanner') }}
            </span>
            <span
              v-else-if="mobileLayout === 'week' && scheduleAdvance.weekFinished && scheduleAdvance.hasNextWeek && selectedWeek === scheduleAdvance.nextWeek"
              class="h-9 px-3.5 text-[13px] rounded-full bg-[var(--md-sys-color-secondary-container)] text-[var(--md-sys-color-on-secondary-container)] inline-flex items-center gap-1.5 select-none font-medium"
            >
              {{ t('timetable.weekFinishedNext') }}
            </span>
            <span
              v-else-if="mobileLayout === 'day' && scheduleAdvance.todayFinished && scheduleAdvance.tomorrowWeek === selectedWeek && mobileSelectedDay === scheduleAdvance.tomorrowDay"
              class="h-9 px-3.5 text-[13px] rounded-full bg-[var(--md-sys-color-secondary-container)] text-[var(--md-sys-color-on-secondary-container)] inline-flex items-center gap-1.5 select-none font-medium"
            >
              {{ t('timetable.todayFinishedTomorrow') }}
            </span>

            <span
              v-if="selectedWeek === currentWeek"
              class="h-9 px-3.5 text-[13px] rounded-full bg-[var(--app-color-success-container)] text-[var(--app-color-success)] inline-flex items-center gap-1.5 select-none font-medium"
            >
              <span class="w-1.5 h-1.5 rounded-full bg-[var(--app-color-success)]"></span>
              {{ isSchoolHoliday ? t('week.holiday') : t('timetable.currentWeekBadge') }}
            </span>
            <button
              v-else
              type="button"
              class="h-9 px-3.5 text-[13px] rounded-full bg-[var(--md-sys-color-primary-container)] text-[var(--md-sys-color-on-primary-container)] hover:brightness-[0.98] cursor-pointer transition-all duration-200 active:scale-[0.98] inline-flex items-center gap-1.5 font-medium"
              @click="backToCurrentWeek"
            >
              <Icon name="refresh" customClass="w-3.5 h-3.5" />
              {{ t('timetable.backToCurrentWeek') }}
            </button>
          </div>

          <!-- 右侧：快捷编辑、调课模式、视图切换、导出 ICS -->
          <div class="flex flex-wrap items-center gap-2">
            <UiButton size="sm" variant="secondary" @click="openQuickAdd()">
              <template #prefix>
                <Icon name="plus" customClass="w-3.5 h-3.5" />
              </template>
              {{ t('timetable.addLabOrCourse') }}
            </UiButton>

            <UiButton size="sm" variant="outline" @click="showNoticeImportModal = true">
              {{ t('timetable.aiImportNotice') }}
            </UiButton>

            <UiButton
              size="sm"
              :variant="rescheduleMode ? 'primary' : 'outline'"
              :aria-pressed="rescheduleMode"
              @click="toggleRescheduleMode"
            >
              <template #prefix>
                <Icon name="swap" customClass="w-3.5 h-3.5" />
              </template>
              {{ rescheduleMode ? t('timetable.exitReschedule') : t('timetable.rescheduleMode') }}
            </UiButton>

            <UiTabs
              :items="[
                { label: t('timetable.combineView'), value: 'combine' },
                { label: t('timetable.baseView'), value: 'base' }
              ]"
              v-model="viewMode"
            />

            <UiTabs
              :items="[
                { label: t('timetable.weekView'), value: 'week' },
                { label: t('timetable.dayView'), value: 'day' }
              ]"
              v-model="layoutMode"
            />

            <button
              v-if="layoutMode === 'week' && canHideWeekend"
              type="button"
              :class="[
                'h-9 px-3.5 text-[13px] font-medium rounded-full cursor-pointer transition-colors duration-200 active:scale-[0.98]',
                hideEmptyWeekend
                  ? 'bg-[var(--md-sys-color-secondary-container)] text-[var(--md-sys-color-on-secondary-container)]'
                  : 'bg-transparent text-[var(--md-sys-color-on-surface-variant)] hover:text-[var(--md-sys-color-on-surface)] hover:bg-[var(--md-sys-color-surface-container-high)]'
              ]"
              @click="toggleHideEmptyWeekend"
            >
              {{ hideEmptyWeekend ? t('timetable.weekendHidden') : t('timetable.hideEmptyWeekend') }}
            </button>

            <UiButton size="sm" variant="outline" @click="exportIcs">
              <template #prefix>
                <Icon name="download" customClass="w-3.5 h-3.5" />
              </template>
              {{ t('timetable.exportIcsShort') }}
            </UiButton>
          </div>
        </div>

        <!-- 调课模式引导条 -->
        <div
          v-if="rescheduleMode"
          class="mt-3 flex flex-wrap items-center justify-between gap-2.5 rounded-[var(--md-sys-shape-corner-large)] bg-[var(--md-sys-color-secondary-container)] text-[var(--md-sys-color-on-secondary-container)] px-4 py-2.5 text-[13px]"
        >
          <div class="flex items-center gap-2 min-w-0">
            <Icon name="swap" customClass="w-4 h-4 shrink-0" />
            <span v-if="!rescheduleSource">
              {{ t('timetable.rescheduleBannerIdle', { week: formatWeek(selectedWeek) }) }}
            </span>
            <span v-else class="truncate">
              {{ t('timetable.rescheduleBannerSelectedPrefix') }}<strong>{{ rescheduleSource.courseName }}</strong>{{ t('timetable.rescheduleBannerSelectedSuffix', { slot: rescheduleSourceLabel }) }}
            </span>
          </div>
          <div class="flex items-center gap-2 shrink-0">
            <UiButton
              v-if="rescheduleSource"
              size="sm"
              variant="primary"
              @click="openRescheduleModalWithSource(rescheduleSource)"
            >
              {{ t('timetable.chooseTargetSlot') }}
            </UiButton>
            <UiButton
              v-if="rescheduleSource"
              size="sm"
              variant="outline"
              @click="rescheduleSource = null"
            >
              {{ t('timetable.reselectCourse') }}
            </UiButton>
            <UiButton size="sm" variant="ghost" @click="exitRescheduleMode">
              {{ t('dashboard.exit') }}
            </UiButton>
          </div>
        </div>

        <!-- 教务阶段：所选周次在本科教学进程表里的安排 -->
        <button
          v-if="stageHint"
          type="button"
          class="mt-3 flex w-full cursor-pointer flex-wrap items-center justify-between gap-2 rounded-[var(--md-sys-shape-corner-large)] bg-[var(--md-sys-color-primary-container)] px-4 py-2.5 text-left text-[12px] transition-all duration-200 hover:brightness-[0.98]"
          @click="$emit('navigate', 'process')"
        >
          <span class="flex flex-wrap items-center gap-2 text-[var(--md-sys-color-on-primary-container)]/80">
            <Icon name="process" customClass="w-3.5 h-3.5 text-[var(--md-sys-color-on-primary-container)]" />
            <span>{{ t('timetable.weekStageLabel', { week: formatWeek(selectedWeek) }) }}</span>
            <span class="inline-flex items-center gap-1.5 font-medium text-[var(--md-sys-color-on-primary-container)]">
              <span
                v-for="part in stageHint.parts"
                :key="part.key"
                :class="['h-2 w-2 rounded-full', stageDotClass(part.group)]"
                :style="stageDotStyle(part.group, part.key)"
              ></span>
              {{ stageHint.text }}
            </span>
          </span>
          <span class="inline-flex items-center gap-1 font-medium text-[var(--md-sys-color-on-primary-container)]">
            {{ t('timetable.viewProcessLink') }}
            <Icon name="chevron-right" customClass="w-3.5 h-3.5" />
          </span>
        </button>

        <div class="mt-3 pt-3 border-t border-[var(--app-color-outline-hairline)] flex flex-wrap items-center justify-between gap-2 text-xs text-[var(--app-color-on-surface-muted)]">
          <span>{{ t('dashboard.lastSync', { time: lastSyncText }) }}</span>
          <span v-if="rescheduleMode">{{ t('timetable.rescheduleFooterHint', { week: formatWeek(selectedWeek) }) }}</span>
          <span v-else>{{ t('timetable.defaultFooterHint') }}</span>
        </div>
        <LegacyLocalSchedules :records="legacyOverrides" :scope="localOverlayScope" @adopt="onAdoptLegacy" />
      </UiCard>
      <OfficialScheduleChanges :changes="officialChanges" :read="officialChangesRead" :revision="officialChangesRevision" :read-error="officialChangesReadError" @set-read="setChangesRead" />

      <!-- 加载状态 -->
      <div v-if="loading" class="p-16 rounded-[var(--md-sys-shape-corner-extra-large)] bg-[var(--md-sys-color-surface-container-low)] text-center text-xs text-[var(--app-color-on-surface-muted)]">
        <UiLoadingIndicator size="lg" customClass="mx-auto mb-2.5 text-[var(--md-sys-color-primary)]" />
        {{ t('timetable.loading') }}
      </div>

      <template v-else>
        <!-- 日视图时间轴（按日模式在全端可用） -->
        <div v-if="layoutMode === 'day'" class="space-y-3.5">
          <!-- 星期选择条 -->
          <div class="grid grid-cols-7 gap-1 p-1.5 rounded-[var(--md-sys-shape-corner-extra-large)] bg-[var(--md-sys-color-surface-container-low)]">
            <button
              v-for="(dayName, dIdx) in shortDaysOfWeek"
              :key="dayName"
              type="button"
              :class="[
                'py-2 rounded-full flex flex-col items-center justify-center gap-1 cursor-pointer transition-colors num-tabular',
                mobileSelectedDay === dIdx + 1
                  ? 'bg-[var(--md-sys-color-secondary-container)] text-[var(--md-sys-color-on-secondary-container)] font-semibold'
                  : isTodayColumn(dIdx + 1)
                    ? 'bg-[var(--md-sys-color-primary-container)] text-[var(--md-sys-color-on-primary-container)] font-semibold'
                    : 'text-[var(--md-sys-color-on-surface-variant)] hover:bg-[var(--md-sys-color-surface-container-high)]'
              ]"
              @click="mobileSelectedDay = dIdx + 1"
            >
              <span class="text-xs leading-none">{{ dayName }}</span>
              <span class="text-xs leading-none opacity-80">{{ dateForDay(dIdx + 1).slice(0, 5) }}</span>
              <span
                class="w-1.5 h-1.5 rounded-full"
                :class="dayHasCourses(dIdx + 1)
                  ? (mobileSelectedDay === dIdx + 1 ? 'bg-[var(--md-sys-color-on-secondary-container)]' : 'bg-[var(--md-sys-color-primary)]')
                  : 'bg-transparent'"
              />
            </button>
          </div>

          <!-- 当日节次时间轴（空节次保留时间刻度高度） -->
          <div class="rounded-[var(--md-sys-shape-corner-extra-large)] bg-[var(--md-sys-color-surface-container-low)] divide-y divide-[var(--app-color-outline-hairline)] overflow-hidden">
            <div
              v-for="slot in activeSlots"
              :key="slot.period"
              class="flex items-stretch min-h-[56px]"
            >
              <div class="w-24 shrink-0 px-2.5 py-2.5 border-r border-[var(--app-color-outline-hairline)] bg-[var(--md-sys-color-surface-container)]/60 flex flex-col justify-center items-center text-center num-tabular">
                <span class="text-xs font-semibold text-[var(--md-sys-color-on-surface)]">
                  {{ viewMode === 'combine' ? t('timetable.periodBlock', { n: slot.period }) : t('timetable.period', { n: slot.period }) }}
                </span>
                <span class="text-xs text-[var(--app-color-on-surface-muted)] font-mono mt-0.5">{{ slot.time }}</span>
                <span
                  v-if="daySlotStatus(slot)"
                  :class="[
                    'mt-1 px-1.5 py-0.5 rounded-full text-[10px] font-medium leading-none',
                    daySlotStatus(slot).cls
                  ]"
                >
                  {{ daySlotStatus(slot).label }}
                </span>
              </div>
              <div
                :class="[
                  'flex-1 p-2 flex flex-col gap-2 justify-center min-w-0 transition-colors',
                  isDragTargetCell(mobileSelectedDay, slot.period) ? 'bg-[var(--md-sys-color-primary-container)]/45 ring-2 ring-inset ring-[var(--md-sys-color-primary)]' : ''
                ]"
                @dragover="onCellDragOver(mobileSelectedDay, slot.period, $event)"
                @dragleave="onCellDragLeave(mobileSelectedDay, slot.period, $event)"
                @drop="onCellDrop(mobileSelectedDay, slot.period, $event)"
              >
                <template v-if="getVisibleCoursesForSlot(mobileSelectedDay, slot.period).length > 0">
                  <TimetableCourseCard
                    v-for="course in getVisibleCoursesForSlot(mobileSelectedDay, slot.period)"
                    :key="courseKey(course)"
                    :course="course"
                    :credit="creditOf(course)"
                    :exam-way="examWayOf(course)"
                    :active="isCourseActiveThisWeek(course)"
                    :expanded="expandedLayout === 'mobile-day' && expandedCourseKey === courseKey(course)"
                    :view-mode="viewMode"
                    :reschedule-mode="rescheduleMode"
                    :selected-for-reschedule="rescheduleMode && courseKey(rescheduleSource) === courseKey(course)"
                    @open="onCourseOpen($event, 'mobile-day')"
                    @close="onCourseClose"
                    @select-reschedule="onSelectReschedule"
                    @drag-start="onCardDragStart"
                    @drag-end="onCardDragEnd"
                    @open-moved-out="onOpenMovedOut"
                    @edit="openEditCustomCourse"
                    @reschedule="openRescheduleModalWithSource"
                    @restore="onRestoreReschedule"
                    @delete="onDeleteCustomCourse"
                    @hide-week="onHideCourseThisWeek"
                    @restore-cancelled="onRestoreCancelledCourse"
                  />
                  <button
                    v-if="rescheduleMode && rescheduleSource && isValidRescheduleTarget(mobileSelectedDay, slot.period)"
                    type="button"
                    class="w-full py-1.5 px-3 rounded-[var(--md-sys-shape-corner-medium)] border border-dashed border-[var(--md-sys-color-primary)] text-xs font-medium text-[var(--md-sys-color-primary)] bg-[var(--md-sys-color-primary-container)]/35 hover:bg-[var(--md-sys-color-primary-container)]/60 cursor-pointer transition-colors"
                    @click="openRescheduleForTarget(mobileSelectedDay, slot.period)"
                  >
                    {{ t('timetable.moveToThisSlot') }}
                  </button>
                  <button
                    v-else-if="!rescheduleMode"
                    type="button"
                    class="self-start inline-flex items-center gap-1 px-2.5 py-1 rounded-full text-xs text-[var(--app-color-on-surface-muted)] hover:text-[var(--md-sys-color-primary)] hover:bg-[var(--md-sys-color-surface-container-high)] cursor-pointer transition-colors"
                    @click="openQuickAdd(mobileSelectedDay, slot.period)"
                  >
                    <Icon name="plus" customClass="w-3.5 h-3.5" />
                    <span>{{ t('timetable.addLabShort') }}</span>
                  </button>
                </template>
                <template v-else>
                  <button
                    v-if="rescheduleMode && rescheduleSource && isValidRescheduleTarget(mobileSelectedDay, slot.period)"
                    type="button"
                    class="w-full h-full min-h-[40px] rounded-[var(--md-sys-shape-corner-medium)] border border-dashed border-[var(--md-sys-color-primary)] text-xs font-medium text-[var(--md-sys-color-primary)] bg-[var(--md-sys-color-primary-container)]/30 hover:bg-[var(--md-sys-color-primary-container)]/55 cursor-pointer transition-colors"
                    @click="openRescheduleForTarget(mobileSelectedDay, slot.period)"
                  >
                    {{ t('timetable.tapMoveTo', { slot: viewMode === 'combine' ? t('timetable.periodBlock', { n: slot.period }) : t('timetable.period', { n: slot.period }) }) }}
                  </button>
                  <span
                    v-else-if="rescheduleMode && rescheduleSource && !isValidRescheduleTarget(mobileSelectedDay, slot.period)"
                    class="text-xs text-[var(--app-color-on-surface-muted)] px-1"
                  >
                    {{ t('timetable.originalSlot') }}
                  </span>
                  <button
                    v-else-if="!rescheduleMode"
                    type="button"
                    class="w-full h-full min-h-[40px] rounded-[var(--md-sys-shape-corner-medium)] border border-dashed border-transparent hover:border-[var(--md-sys-color-outline-variant)] hover:bg-[var(--md-sys-color-surface-container)]/70 flex items-center gap-1.5 px-2.5 text-[13px] text-[var(--app-color-on-surface-muted)]/75 hover:text-[var(--md-sys-color-primary)] cursor-pointer transition-colors"
                    @click="openQuickAdd(mobileSelectedDay, slot.period)"
                  >
                    <Icon name="plus" customClass="w-3.5 h-3.5" />
                    <span>{{ t('timetable.addLabOrCourse') }}</span>
                  </button>
                  <span v-else class="text-[13px] text-[var(--app-color-on-surface-muted)]/65 px-1">{{ t('timetable.noClass') }}</span>
                </template>
              </div>
            </div>
          </div>
        </div>

        <!-- 整周课表矩阵 -->
        <div
          v-else
          class="rounded-[var(--md-sys-shape-corner-extra-large)] bg-[var(--md-sys-color-surface-container-low)] overflow-x-auto"
        >
          <div :class="visibleDayColumns.length <= 5 ? 'min-w-[720px]' : 'min-w-[980px]'">
            <!-- 星期表头 -->
            <div
              class="grid bg-[var(--md-sys-color-surface-container)] text-[13px] font-semibold text-[var(--md-sys-color-on-surface-variant)]"
              :style="{ gridTemplateColumns: gridTemplate }"
            >
              <div class="p-3 text-center text-[var(--app-color-on-surface-muted)] border-r border-[var(--app-color-outline-hairline)] flex items-center justify-center">
                {{ t('timetable.periodTimeCol') }}
              </div>
              <div
                v-for="dayCol in visibleDayColumns"
                :key="dayCol.dayName"
                :class="[
                  'p-2.5 text-center border-r border-[var(--app-color-outline-hairline)] last:border-r-0 transition-colors relative',
                  isTodayColumn(dayCol.dayNum) ? 'bg-[var(--md-sys-color-primary-container)] text-[var(--md-sys-color-on-primary-container)]' : ''
                ]"
              >
                <div class="flex items-center justify-center gap-1.5 text-sm font-semibold">
                  <span>{{ dayCol.dayName }}</span>
                  <span v-if="isTodayColumn(dayCol.dayNum)" class="w-1.5 h-1.5 rounded-full bg-[var(--md-sys-color-primary)]"></span>
                </div>
                <div class="mt-0.5 text-xs font-normal num-tabular opacity-80">{{ dateForDay(dayCol.dayNum) }}</div>
                <span
                  v-if="isTodayColumn(dayCol.dayNum)"
                  class="absolute inset-x-0 bottom-0 h-[2px] bg-[var(--md-sys-color-primary)]"
                />
              </div>
            </div>

            <!-- 节次网格行 -->
            <div
              v-for="slot in activeSlots"
              :key="slot.period"
              :class="[
                'grid border-b border-[var(--app-color-outline-hairline)] last:border-b-0',
                isRowOccupied(slot.period) ? 'min-h-[118px]' : 'min-h-[48px]'
              ]"
              :style="{ gridTemplateColumns: gridTemplate }"
            >
              <!-- 节次与时间 -->
              <div
                class="p-2 border-r border-[var(--app-color-outline-hairline)] bg-[var(--md-sys-color-surface-container)]/55 flex flex-col justify-center items-center text-center num-tabular"
              >
                <span class="text-xs font-semibold text-[var(--md-sys-color-on-surface)]">
                  {{ viewMode === 'combine' ? t('timetable.periodBlock', { n: slot.period }) : t('timetable.period', { n: slot.period }) }}
                </span>
                <span class="text-xs text-[var(--app-color-on-surface-muted)] font-mono mt-0.5 leading-tight">
                  {{ slot.time }}
                </span>
              </div>

              <!-- 星期单元格（支持隐藏无课周末） -->
              <div
                v-for="{ dayNum } in visibleDayColumns"
                :key="dayNum"
                :class="[
                  'tt-grid-cell group p-1.5 border-r border-[var(--app-color-outline-hairline)] last:border-r-0 flex flex-col gap-1.5 relative min-w-0 transition-colors',
                  isTodayColumn(dayNum) ? 'bg-[var(--md-sys-color-primary-container)]/35' : '',
                  rescheduleMode && rescheduleSource && isValidRescheduleTarget(dayNum, slot.period)
                    ? 'cursor-pointer hover:bg-[var(--md-sys-color-primary-container)]/35'
                    : '',
                  isDragTargetCell(dayNum, slot.period)
                    ? 'bg-[var(--md-sys-color-primary-container)]/50 ring-2 ring-inset ring-[var(--md-sys-color-primary)]'
                    : '',
                  rescheduleMode && rescheduleSource && !isValidRescheduleTarget(dayNum, slot.period)
                    ? 'bg-[var(--md-sys-color-surface-container)]/75'
                    : ''
                ]"
                @click="onGridCellClick(dayNum, slot.period)"
                @dragover="onCellDragOver(dayNum, slot.period, $event)"
                @dragleave="onCellDragLeave(dayNum, slot.period, $event)"
                @drop="onCellDrop(dayNum, slot.period, $event)"
              >
                <!-- 调课模式目标格落位提示 -->
                <div
                  v-if="rescheduleMode && rescheduleSource"
                  :class="[
                    'pointer-events-none flex items-center justify-center rounded-[var(--md-sys-shape-corner-medium)] text-[11px] font-medium transition-opacity',
                    getVisibleCoursesForSlot(dayNum, slot.period).length === 0 ? 'flex-1 py-2' : 'py-1',
                    isDragTargetCell(dayNum, slot.period)
                      ? 'border border-solid border-[var(--md-sys-color-primary)] text-[var(--md-sys-color-primary)] opacity-100'
                      : isValidRescheduleTarget(dayNum, slot.period)
                        ? 'border border-dashed border-[var(--md-sys-color-primary)]/50 text-[var(--md-sys-color-primary)] opacity-0 group-hover:opacity-100'
                        : 'text-[var(--app-color-on-surface-muted)] opacity-85'
                  ]"
                >
                  {{ isDragTargetCell(dayNum, slot.period) ? t('timetable.dropHere') : (isValidRescheduleTarget(dayNum, slot.period) ? t('timetable.clickOrDropHere') : t('timetable.originSlotShort')) }}
                </div>

                <!-- 每节课就是一张卡片：点开后同一节点由 GSAP Flip 展开成详情大卡 -->
                <TimetableCourseCard
                  v-for="course in getVisibleCoursesForSlot(dayNum, slot.period)"
                  :key="courseKey(course)"
                  :course="course"
                  :credit="creditOf(course)"
                  :exam-way="examWayOf(course)"
                  :active="isCourseActiveThisWeek(course)"
                  :expanded="expandedLayout === 'desktop-grid' && expandedCourseKey === courseKey(course)"
                  :view-mode="viewMode"
                  :reschedule-mode="rescheduleMode"
                  :selected-for-reschedule="rescheduleMode && courseKey(rescheduleSource) === courseKey(course)"
                  @open="onCourseOpen($event, 'desktop-grid')"
                  @close="onCourseClose"
                  @select-reschedule="onSelectReschedule"
                  @drag-start="onCardDragStart"
                  @drag-end="onCardDragEnd"
                  @open-moved-out="onOpenMovedOut"
                  @edit="openEditCustomCourse"
                  @reschedule="openRescheduleModalWithSource"
                  @restore="onRestoreReschedule"
                  @delete="onDeleteCustomCourse"
                  @hide-week="onHideCourseThisWeek"
                  @restore-cancelled="onRestoreCancelledCourse"
                />

                <!-- 快捷加课按钮（悬停/聚焦显示，触屏设备常驻可见） -->
                <button
                  v-if="!rescheduleMode"
                  type="button"
                  :aria-label="t('timetable.addAtSlotAria', { day: daysOfWeek[dayNum - 1], slot: viewMode === 'combine' ? t('timetable.periodBlock', { n: slot.period }) : t('timetable.period', { n: slot.period }) })"
                  :title="t('timetable.addAtSlotTitle', { day: daysOfWeek[dayNum - 1], slot: viewMode === 'combine' ? t('timetable.periodBlock', { n: slot.period }) : t('timetable.period', { n: slot.period }) })"
                  :class="[
                    'tt-cell-add',
                    getVisibleCoursesForSlot(dayNum, slot.period).length === 0 ? 'tt-cell-add--empty' : 'tt-cell-add--corner'
                  ]"
                  @click.stop="openQuickAdd(dayNum, slot.period)"
                >
                  <Icon name="plus" customClass="w-3.5 h-3.5" />
                  <span v-if="getVisibleCoursesForSlot(dayNum, slot.period).length === 0" class="text-[11px] font-medium">{{ t('common.add') }}</span>
                </button>
              </div>
            </div>
          </div>
        </div>
      </template>

      <!-- 已停课课程 -->
      <UiCard v-if="timetableCancelledCourses.length > 0" :title="t('timetable.cancelledTitle')" bodyClass="p-0">
        <div class="divide-y divide-[var(--app-color-outline-hairline)] text-[13px]">
          <div
            v-for="item in timetableCancelledCourses"
            :key="item.id"
            class="px-5 py-3.5 flex flex-wrap items-center justify-between gap-2"
          >
            <div>
              <span class="text-[14px] font-medium text-[var(--md-sys-color-on-surface)]">{{ item.sourceMatch?.courseName }}</span>
              <span class="text-[var(--app-color-on-surface-muted)] ml-2 num-tabular">
                {{ `${formatWeek(item.week)} · ${formatWeekday(item.sourceMatch?.originDay)} ${t('timetable.periodBlock', { n: item.sourceMatch?.originCombineSection })}` }}
              </span>
            </div>
            <UiButton size="sm" variant="ghost" @click="onRestoreCancelledCourse(item.id)">{{ t('timetable.restoreDisplay') }}</UiButton>
          </div>
        </div>
      </UiCard>

      <!-- 未固定节次课程 -->
      <UiCard v-if="unarrangedCourses.length > 0" :title="t('timetable.unarrangedTitle')" bodyClass="p-0">
        <div class="divide-y divide-[var(--app-color-outline-hairline)] text-[13px]">
          <div
            v-for="item in unarrangedCourses"
            :key="item.courseId + item.courseName"
            class="px-5 py-3.5 flex flex-wrap items-center justify-between gap-2"
          >
            <div>
              <span class="text-[14px] font-medium text-[var(--md-sys-color-on-surface)]">{{ item.courseName }}</span>
              <span class="text-[var(--app-color-on-surface-muted)] ml-2 font-mono num-tabular">{{ item.courseId }}</span>
            </div>
            <div class="text-[var(--md-sys-color-on-surface-variant)] flex flex-wrap items-center gap-x-4 gap-y-1 num-tabular">
              <span>{{ t('timetable.teacherLabel', { name: item.teacher || t('exam.tbd') }) }}</span>
              <span>{{ t('timetable.weeksLabel', { weeks: item.weeks || t('timetable.fullTerm') }) }}</span>
              <UiButton size="sm" variant="ghost" @click="openQuickAddFromUnarranged(item)">
                <template #prefix>
                  <Icon name="plus" customClass="w-3.5 h-3.5" />
                </template>
                {{ t('timetable.addToGrid') }}
              </UiButton>
            </div>
          </div>
        </div>
      </UiCard>

      <!-- 添加 / 编辑实验与自定义课程弹窗 -->
      <TimetableCourseEditorModal
        v-model="showEditorModal"
        :initial-data="editorInitialData"
        :max-weeks="semesterTeachingWeeks"
        :current-courses="currentCourses"
        :unarranged-courses="unarrangedCourses"
        @save="onSaveCustomCourse"
        @delete="onDeleteCustomCourseById"
      />

      <!-- 临时调课弹窗（支持跨周） -->
      <TimetableRescheduleModal
        v-model="showRescheduleModal"
        :week="selectedWeek"
        :max-weeks="semesterTeachingWeeks"
        :view-mode="viewMode"
        :source-match="rescheduleModalState.sourceMatch"
        :existing-id="rescheduleModalState.existingId"
        :initial-target-week="rescheduleModalState.targetWeek"
        :initial-target-day="rescheduleModalState.targetDay"
        :initial-target-period="rescheduleModalState.targetPeriod"
        :initial-location="rescheduleModalState.location"
        :initial-teacher="rescheduleModalState.teacher"
        :initial-note="rescheduleModalState.note"
        @save="onSaveReschedule"
        @restore="onRestoreRescheduleById"
      />

      <!-- AI 通知调课/补课导入弹窗 -->
      <TimetableNoticeImportModal
        v-model="showNoticeImportModal"
        :current-week="selectedWeek"
        :raw-cells="timetableCombine.cells"
        @apply="onApplyNoticeImport"
      />
    </template>
  </div>
</template>

<script setup>
import { ref, reactive, computed, watch, onMounted, onBeforeUnmount, useId, nextTick } from 'vue';
import UiLoadingIndicator from '@/components/ui/UiLoadingIndicator.vue';
import OfficialScheduleChanges from '@/components/timetable/OfficialScheduleChanges.vue';
import LegacyLocalSchedules from '@/components/timetable/LegacyLocalSchedules.vue';
import UiCard from '@/components/ui/UiCard.vue';
import UiButton from '@/components/ui/UiButton.vue';
import UiBadge from '@/components/ui/UiBadge.vue';
import UiTabs from '@/components/ui/UiTabs.vue';
import TimetableCourseCard from '@/components/timetable/TimetableCourseCard.vue';
import TimetableCourseEditorModal from '@/components/timetable/TimetableCourseEditorModal.vue';
import TimetableRescheduleModal from '@/components/timetable/TimetableRescheduleModal.vue';
import TimetableNoticeImportModal from '@/components/timetable/TimetableNoticeImportModal.vue';
import Icon from '@/components/icons/Icon.vue';
import { storageGetItem, storageSetItem } from '@/services/storage.js';
import { useSession } from '@/composables/useSession.js';
import { useAcademicData } from '@/composables/useAcademicData.js';
import { useTeachingProcess } from '@/composables/useTeachingProcess.js';
import { useToast } from '@/composables/useToast.js';
import { BASE_SLOT_TIMES, COMBINE_SLOT_TIMES, getCourseTimeRange, parseSlotRangeText } from '@/utils/periodTimes.js';
import {
  buildEffectiveTimetableCells,
  buildRescheduleSourceMatch,
  formatDaySectionLabel,
  isDifferentRescheduleTarget
} from '@/utils/timetableOverrides.js';

import { timetableDayDate, resolveScheduleAdvance } from '@/utils/timetableDates.js';
import holidayWinterImg from '@/assets/holiday-winter.webp';
import holidaySummerImg from '@/assets/holiday-summer.webp';
import { teachingWeekOn } from '@/utils/schoolCalendar.js';
import { isCourseActiveInWeek } from '@/utils/courseWeeks.js';
import { buildIcsCalendar, downloadIcs } from '@/utils/ics.js';
import { stageDotClass, stageDotStyle } from '@/utils/teachingProcessSymbols.js';
import { computeAnchoredFixedStyle, supportsAnchorPositionArea } from '@/utils/topLayer.js';
import { useI18n } from '@/composables/useI18n.js';

const { t, formatWeekday, formatWeek } = useI18n();

defineEmits(['navigate']);

const { isLoggedIn, isSessionExpired, currentWeek, semesterTeachingWeeks, calendarWeekCountKnown, isSchoolHoliday, openLoginModal } = useSession();
const {
  officialChanges, officialChangesRead, officialChangesRevision, officialChangesReadError, setChangesRead, refreshOfficialScheduleClock,
  timetableCombine,
  timetableBase,
  localOverlayScope, legacyOverrides, adoptLegacyOverride,
  timetableReschedules,
  timetableCustomCourses,
  timetableCancelledCourses,
  exams,
  syncing,
  lastSyncText,
  currentCourses,
  upsertTimetableReschedule,
  removeTimetableReschedule,
  upsertCustomCourse,
  removeCustomCourse,
  addTimetableCancelledCourse,
  removeTimetableCancelledCourse
} = useAcademicData();
const { stagesOfWeek, isCurrentSemester: processIsCurrentSemester, myClassEntry: processMyClass } = useTeachingProcess();
const { showToast } = useToast();

const showLoginPrompt = computed(() => !isLoggedIn.value && !isSessionExpired.value);

const selectedWeek = ref(currentWeek.value);
const autoAdvanceApplied = ref(false);
const showSemesterTimetable = ref(false);

/**
 * 所选周次的教务阶段；进程表与当前学期不一致时不展示，避免误导。
 * 指定了「我的班级」就显示本班安排，否则退回本周班级分布里最主要的安排。
 */
const stageHint = computed(() => {
  if (!processIsCurrentSemester.value) return null;
  const parts = stagesOfWeek(selectedWeek.value);
  if (!parts.length) return null;
  const meaningful = parts.filter(part => part.group !== 'idle');
  if (!meaningful.length) return { text: t('timetable.regularClasses'), parts: [] };
  if (processMyClass.value) {
    return { text: meaningful.map(part => part.short || part.label).join(' / '), parts: meaningful };
  }
  const top = meaningful[0];
  return { text: `${top.short || top.label} (${t('process.classCount', { n: top.count })})`, parts: [top] };
});

/** 「仅看本周课程」开关：持久化到本地，下次进入课表页沿用 */
const ONLY_CURRENT_WEEK_KEY = 'better_hrbust_timetable_only_current_week';
const onlyCurrentWeek = ref(storageGetItem(ONLY_CURRENT_WEEK_KEY) === 'true');

function toggleOnlyCurrentWeek() {
  onlyCurrentWeek.value = !onlyCurrentWeek.value;
  try {
    storageSetItem(ONLY_CURRENT_WEEK_KEY, String(onlyCurrentWeek.value));
  } catch {
    // 存储不可用时仅本次会话生效
  }
}

const HIDE_WEEKEND_KEY = 'better_hrbust_timetable_hide_empty_weekend';
const hideEmptyWeekend = ref(storageGetItem(HIDE_WEEKEND_KEY) !== 'false');

function toggleHideEmptyWeekend() {
  hideEmptyWeekend.value = !hideEmptyWeekend.value;
  try {
    storageSetItem(HIDE_WEEKEND_KEY, String(hideEmptyWeekend.value));
  } catch {
    // 忽略存储错误
  }
}

const viewMode = ref('combine'); // 'combine' | 'base'
const currentDayIndex = ref(new Date().getDay() || 7);
const mobileSelectedDay = ref(new Date().getDay() || 7);
const isNarrowViewport = typeof window !== 'undefined' && window.innerWidth < 768;
const layoutMode = ref(isNarrowViewport ? 'day' : 'week'); // 'day' | 'week'
const mobileLayout = layoutMode;

const activeTimetable = computed(() =>
  viewMode.value === 'combine' ? timetableCombine.value : timetableBase.value
);
const rawCourses = computed(() => activeTimetable.value.cells || []);
const courses = computed(() =>
  buildEffectiveTimetableCells({
    rawCells: rawCourses.value,
    week: selectedWeek.value,
    viewMode: viewMode.value,
    reschedules: timetableReschedules.value,
    customCourses: timetableCustomCourses.value,
    cancelledCourses: timetableCancelledCourses.value,
    exams: exams.value,
    weekForDate: teachingWeekOn
  })
);
const unarrangedCourses = computed(() => activeTimetable.value.unarranged || []);
const loading = computed(() => syncing.value && activeTimetable.value.cells.length === 0);

const scheduleAdvance = computed(() =>
  resolveScheduleAdvance({
    rawCells: timetableCombine.value?.cells || [],
    reschedules: timetableReschedules.value,
    customCourses: timetableCustomCourses.value,
    cancelledCourses: timetableCancelledCourses.value,
    exams: exams.value,
    currentWeek: currentWeek.value,
    semesterTeachingWeeks: semesterTeachingWeeks.value,
    isSchoolHoliday: isSchoolHoliday.value,
    now: new Date(),
    weekForDate: teachingWeekOn
  })
);

const hasTimetableData = computed(() =>
  rawCourses.value.length > 0 ||
  unarrangedCourses.value.length > 0 ||
  (timetableCustomCourses.value?.length || 0) > 0
);
const isHolidayEgg = computed(() =>
  hasTimetableData.value &&
  (isSchoolHoliday.value || scheduleAdvance.value.semesterCoursesFinished) &&
  !scheduleAdvance.value.hasUpcomingExams
);
const holidayEggImage = computed(() =>
  scheduleAdvance.value.holidaySeason === 'winter' ? holidayWinterImg : holidaySummerImg
);
const holidayEggSubtitle = computed(() =>
  scheduleAdvance.value.holidaySeason === 'winter' ? t('timetable.enjoyWinter') : t('timetable.enjoySummer')
);

watch(
  [() => rawCourses.value.length, () => currentWeek.value, () => layoutMode.value],
  ([len]) => {
    if (autoAdvanceApplied.value || len === 0) return;
    autoAdvanceApplied.value = true;
    const adv = scheduleAdvance.value;
    if (layoutMode.value === 'day' && adv.todayFinished && adv.tomorrowWeek) {
      selectedWeek.value = adv.tomorrowWeek;
      mobileSelectedDay.value = adv.tomorrowDay;
    } else if (adv.weekFinished && adv.hasNextWeek) {
      selectedWeek.value = adv.nextWeek;
    }
  },
  { immediate: true }
);

/**
 * 课表单元格不含学分：用「课程名 + 课序号」关联本学期课程列表（currcourse.jsdo）。
 * 课序号缺失时，仅在同名课程学分唯一时按课程名回退，避免串到其他教学班。
 */
const courseCreditIndex = computed(() => {
  const byKey = new Map();
  const byId = new Map();
  const byName = new Map();
  for (const c of currentCourses.value || []) {
    const name = String(c.courseName || '').trim();
    const id = String(c.courseId || '').trim();
    const credit = Number(c.credit);
    if (!name || !Number.isFinite(credit)) continue;
    const key = `${name}#${String(c.courseSeq || '').trim()}`;
    if (!byKey.has(key)) byKey.set(key, new Set());
    byKey.get(key).add(credit);
    if (id) {
      if (!byId.has(id)) byId.set(id, new Set());
      byId.get(id).add(credit);
    }
    if (!byName.has(name)) byName.set(name, new Set());
    byName.get(name).add(credit);
  }
  return { byKey, byId, byName };
});

function creditOf(course) {
  if (!course) return null;
  if (Number.isFinite(Number(course.credit)) && course.credit !== null) return Number(course.credit);
  const name = String(course.courseName || '').trim();
  const seq = String(course.courseSeq || '').trim();
  const id = String(course.courseId || '').trim();
  const keyCredits = courseCreditIndex.value.byKey.get(`${name}#${seq}`);
  if (keyCredits && keyCredits.size === 1) return [...keyCredits][0];
  if (id) {
    const idCredits = courseCreditIndex.value.byId.get(id);
    if (idCredits && idCredits.size === 1) return [...idCredits][0];
  }
  const nameCredits = seq ? null : courseCreditIndex.value.byName.get(name);
  return nameCredits && nameCredits.size === 1 ? [...nameCredits][0] : null;
}

/** 课表单元格不含考核方式：按与学分相同的键关联本学期课程列表（currcourse.jsdo）。 */
const courseExamWayIndex = computed(() => {
  const byKey = new Map();
  const byId = new Map();
  const byName = new Map();
  for (const c of currentCourses.value || []) {
    const name = String(c.courseName || '').trim();
    const id = String(c.courseId || '').trim();
    const way = String(c.examWay || '').trim();
    if (!name || !way) continue;
    const key = `${name}#${String(c.courseSeq || '').trim()}`;
    if (!byKey.has(key)) byKey.set(key, new Set());
    byKey.get(key).add(way);
    if (id) {
      if (!byId.has(id)) byId.set(id, new Set());
      byId.get(id).add(way);
    }
    if (!byName.has(name)) byName.set(name, new Set());
    byName.get(name).add(way);
  }
  return { byKey, byId, byName };
});

function examWayOf(course) {
  if (!course) return '';
  if (typeof course.examWay === 'string' && course.examWay.trim()) return course.examWay.trim();
  const name = String(course.courseName || '').trim();
  const seq = String(course.courseSeq || '').trim();
  const id = String(course.courseId || '').trim();
  const keyWays = courseExamWayIndex.value.byKey.get(`${name}#${seq}`);
  if (keyWays && keyWays.size === 1) return [...keyWays][0];
  if (id) {
    const idWays = courseExamWayIndex.value.byId.get(id);
    if (idWays && idWays.size === 1) return [...idWays][0];
  }
  const nameWays = seq ? null : courseExamWayIndex.value.byName.get(name);
  return nameWays && nameWays.size === 1 ? [...nameWays][0] : '';
}

/** 当前展开为详情大卡的课程（过渡与关闭动作由卡片自身完成） */
const selectedCourse = ref(null);
/**
 * 课程稳定标识：缓存数据可能被响应式代理包裹，直接比较对象引用不可靠，
 * 因此用「课程名 + 排课 ID」判断哪张卡处于展开态。
 */
function courseKey(course) {
  return course ? `${course.courseName}｜${course.id ?? ''}` : '';
}
const expandedCourseKey = computed(() => courseKey(selectedCourse.value));
const expandedLayout = ref('');
const showWeekPicker = ref(false);
const weekPickerAnchorRef = ref(null);
const weekTriggerRef = ref(null);
const weekPickerRef = ref(null);
const weekUid = useId().replace(/[^a-zA-Z0-9_-]/g, '');
const weekPickerId = `week-picker-${weekUid}`;
const weekAnchorName = `--week-picker-${weekUid}`;
const supportsPopover = typeof HTMLElement !== 'undefined' && Object.hasOwn(HTMLElement.prototype, 'popover');
const supportsAnchor = supportsAnchorPositionArea();
const weekFallbackStyle = ref({});
const weekTriggerStyle = computed(() => (supportsPopover && supportsAnchor ? { anchorName: weekAnchorName } : undefined));
const weekPanelStyle = computed(() => {
  if (!supportsPopover) return undefined;
  return supportsAnchor ? { positionAnchor: weekAnchorName } : weekFallbackStyle.value;
});

const daysOfWeek = computed(() => [1, 2, 3, 4, 5, 6, 7].map(d => formatWeekday(d)));
const shortDaysOfWeek = computed(() => [1, 2, 3, 4, 5, 6, 7].map(d => formatWeekday(d)));

function dateForDay(day) {
  return timetableDayDate(currentWeek.value, selectedWeek.value, day);
}

const activeSlots = computed(() => {
  return viewMode.value === 'combine' ? COMBINE_SLOT_TIMES : BASE_SLOT_TIMES;
});

function prevWeek() {
  if (selectedWeek.value > 1) selectedWeek.value -= 1;
}

function nextWeek() {
  if (selectedWeek.value < semesterTeachingWeeks.value) selectedWeek.value += 1;
}

function isCourseActiveThisWeek(course) {
  return !course?.isCancelled && isCourseActiveInWeek(course, selectedWeek.value);
}

function pickWeek(week) {
  selectedWeek.value = week;
  if (supportsPopover && weekPickerRef.value?.matches?.(':popover-open')) {
    try { weekPickerRef.value.hidePopover(); } catch {}
  } else {
    showWeekPicker.value = false;
  }
}

function backToCurrentWeek() {
  selectedWeek.value = currentWeek.value;
}

function isTodayColumn(dayNum) {
  const now = new Date();
  const isShiftedToNextWeek =
    layoutMode.value === 'week' &&
    scheduleAdvance.value.weekFinished &&
    scheduleAdvance.value.hasNextWeek &&
    selectedWeek.value === scheduleAdvance.value.nextWeek;
  if (isSchoolHoliday.value || isShiftedToNextWeek || selectedWeek.value !== currentWeek.value) {
    return false;
  }
  const todayWeekday = now.getDay() || 7;
  if (dayNum !== todayWeekday) return false;
  const colDate = timetableDayDate(currentWeek.value, selectedWeek.value, dayNum, now);
  const todayDate = `${String(now.getMonth() + 1).padStart(2, '0')}/${String(now.getDate()).padStart(2, '0')}`;
  return !colDate || colDate === todayDate;
}

function daySlotStatus(slot) {
  if (!isTodayColumn(mobileSelectedDay.value)) return null;
  if (getVisibleCoursesForSlot(mobileSelectedDay.value, slot.period).length === 0) return null;
  const range = parseSlotRangeText(slot?.time);
  if (!range) return null;
  const now = new Date();
  const nowMinutes = now.getHours() * 60 + now.getMinutes();
  if (nowMinutes >= range.startMinutes && nowMinutes <= range.endMinutes) {
    return { label: t('timetable.slotOngoing'), cls: 'bg-[var(--app-color-success-container)] text-[var(--app-color-success)]' };
  }
  if (nowMinutes < range.startMinutes && range.startMinutes - nowMinutes <= 45) {
    return { label: t('timetable.slotUpcoming'), cls: 'bg-[var(--md-sys-color-primary-container)] text-[var(--md-sys-color-on-primary-container)]' };
  }
  if (nowMinutes > range.endMinutes) {
    return { label: t('exam.finished'), cls: 'bg-[var(--md-sys-color-surface-container-highest)] text-[var(--app-color-on-surface-muted)]' };
  }
  return null;
}


const visibleCourses = computed(() =>
  courses.value.filter(c => !onlyCurrentWeek.value || isCourseActiveThisWeek(c))
);

const hasAnyCourse = computed(() => visibleCourses.value.length > 0);
const occupiedSections = computed(() => new Set(visibleCourses.value.map(c => c.sectionIndex)));
const occupiedDays = computed(() => new Set(visibleCourses.value.map(c => c.day)));

function dayHasCourses(day) {
  return visibleCourses.value.some(c => c.day === day);
}

function isRowOccupied(period) {
  return !hasAnyCourse.value || occupiedSections.value.has(period);
}

function isDayOccupied(day) {
  return !hasAnyCourse.value || occupiedDays.value.has(day);
}

const canHideWeekend = computed(() =>
  hasAnyCourse.value && !dayHasCourses(6) && !dayHasCourses(7)
);

const visibleDayColumns = computed(() => {
  const all = daysOfWeek.value.map((dayName, idx) => ({ dayName, dayNum: idx + 1 }));
  if (hideEmptyWeekend.value && canHideWeekend.value) {
    return all.slice(0, 5);
  }
  return all;
});

const gridTemplate = computed(() => {
  const dayCols = visibleDayColumns.value.map(col =>
    isDayOccupied(col.dayNum) ? 'minmax(124px, 1fr)' : 'minmax(56px, 0.28fr)'
  );
  return `96px ${dayCols.join(' ')}`;
});

function getVisibleCoursesForSlot(day, period) {
  return visibleCourses.value.filter(c => c.day === day && c.sectionIndex === period);
}

/** 卡片请求展开：只是标记「这张卡处于展开态」，过渡与关闭都由卡片自己完成 */
function onCourseOpen(course, layout = '') {
  expandedLayout.value = layout;
  selectedCourse.value = course;
}

/** 卡片请求收起：清掉展开标记，节点按正常流回到课表网格 */
function onCourseClose() {
  selectedCourse.value = null;
  expandedLayout.value = '';
}

// ---------------- 调课模式与快捷加课 ----------------

const rescheduleMode = ref(false);
const rescheduleSource = ref(null);
const dragOverTarget = ref(null);
const showEditorModal = ref(false);
const showNoticeImportModal = ref(false);
const editorInitialData = ref(null);

const showRescheduleModal = ref(false);
const rescheduleModalState = reactive({
  sourceMatch: null,
  existingId: '',
  targetDay: 1,
  targetPeriod: 1,
  location: '',
  teacher: '',
  note: '',
  customRecord: null
});

const rescheduleSourceLabel = computed(() => {
  if (!rescheduleSource.value) return '';
  return formatDaySectionLabel(rescheduleSource.value.day, rescheduleSource.value.sectionIndex, viewMode.value);
});

function toggleRescheduleMode() {
  if (rescheduleMode.value) {
    exitRescheduleMode();
  } else {
    selectedCourse.value = null;
    rescheduleSource.value = null;
    rescheduleMode.value = true;
  }
}

function exitRescheduleMode() {
  rescheduleMode.value = false;
  rescheduleSource.value = null;
  dragOverTarget.value = null;
}

watch([selectedWeek, viewMode], () => {
  rescheduleSource.value = null;
  dragOverTarget.value = null;
});

function isDragTargetCell(day, period) {
  return Boolean(
    rescheduleMode.value &&
    rescheduleSource.value &&
    dragOverTarget.value &&
    dragOverTarget.value.day === day &&
    dragOverTarget.value.period === period &&
    isValidRescheduleTarget(day, period)
  );
}

function onCardDragStart(course) {
  if (!rescheduleMode.value || !isCourseActiveThisWeek(course)) return;
  rescheduleSource.value = course;
  dragOverTarget.value = null;
}

function onCardDragEnd() {
  dragOverTarget.value = null;
}

function onCellDragOver(day, period, event) {
  if (!rescheduleMode.value || !rescheduleSource.value) return;
  event.preventDefault();
  const valid = isValidRescheduleTarget(day, period);
  if (event.dataTransfer) {
    event.dataTransfer.dropEffect = valid ? 'move' : 'none';
  }
  dragOverTarget.value = valid ? { day, period } : null;
}

function onCellDragLeave(day, period, event) {
  if (!dragOverTarget.value) return;
  if (event.currentTarget && event.relatedTarget && event.currentTarget.contains(event.relatedTarget)) {
    return;
  }
  if (dragOverTarget.value.day === day && dragOverTarget.value.period === period) {
    dragOverTarget.value = null;
  }
}

function onCellDrop(day, period, event) {
  if (!rescheduleMode.value || !rescheduleSource.value) return;
  event.preventDefault();
  dragOverTarget.value = null;
  openRescheduleForTarget(day, period);
}

function isValidRescheduleTarget(day, period) {
  if (!rescheduleSource.value) return false;
  const match = buildRescheduleSourceMatch(rescheduleSource.value, viewMode.value);
  return isDifferentRescheduleTarget(match, day, period, viewMode.value);
}

function onSelectReschedule(course) {
  if (!rescheduleSource.value) {
    if (!isCourseActiveThisWeek(course)) {
      showToast({
        title: t('timetable.toastNotThisWeek'),
        message: t('timetable.toastNotThisWeekMsg'),
        type: 'warning'
      });
      return;
    }
    rescheduleSource.value = course;
    return;
  }
  if (courseKey(rescheduleSource.value) === courseKey(course)) {
    rescheduleSource.value = null;
    return;
  }
  openRescheduleForTarget(course.day, course.sectionIndex);
}

function onGridCellClick(day, period) {
  if (!rescheduleMode.value || !rescheduleSource.value) return;
  openRescheduleForTarget(day, period);
}

function openRescheduleForTarget(targetDay, targetPeriod) {
  if (!requireOverlayTerm()) return;
  if (!rescheduleSource.value) return;
  const source = rescheduleSource.value;
  const match = buildRescheduleSourceMatch(source, viewMode.value);
  if (!isDifferentRescheduleTarget(match, targetDay, targetPeriod, viewMode.value)) {
    showToast({
      title: t('timetable.toastSameTarget'),
      message: t('timetable.toastSameTargetMsg'),
      type: 'warning'
    });
    return;
  }
  rescheduleModalState.sourceMatch = match;
  rescheduleModalState.existingId = source.rescheduleRecord?.id || '';
  rescheduleModalState.targetDay = targetDay;
  rescheduleModalState.targetPeriod = targetPeriod;
  rescheduleModalState.location = source.location || match.originLocation || '';
  rescheduleModalState.teacher = source.teacher || match.originTeacher || '';
  rescheduleModalState.note = source.note || '';
  rescheduleModalState.customRecord = source.isCustomCourse ? source.customRecord : null;
  showRescheduleModal.value = true;
}

function openRescheduleModalWithSource(course) {
  if (!requireOverlayTerm()) return;
  if (!course || course.isMovedOut) return;
  const match = buildRescheduleSourceMatch(course, viewMode.value);
  const defaultPeriod = viewMode.value === 'base'
    ? (course.sectionIndex === 1 ? 3 : 1)
    : (course.sectionIndex === 1 ? 2 : 1);
  rescheduleModalState.sourceMatch = match;
  rescheduleModalState.existingId = course.rescheduleRecord?.id || '';
  rescheduleModalState.targetWeek = course.rescheduleRecord?.targetWeek || selectedWeek.value;
  rescheduleModalState.targetDay = course.day;
  rescheduleModalState.targetPeriod = defaultPeriod;
  rescheduleModalState.location = course.location || match.originLocation || '';
  rescheduleModalState.teacher = course.teacher || match.originTeacher || '';
  rescheduleModalState.note = course.note || '';
  rescheduleModalState.customRecord = course.isCustomCourse ? course.customRecord : null;
  showRescheduleModal.value = true;
}

function onOpenMovedOut(course) {
  if (rescheduleMode.value && rescheduleSource.value) {
    openRescheduleForTarget(course.day, course.sectionIndex);
    return;
  }
  const record = course?.rescheduleRecord;
  if (!record) return;
  rescheduleModalState.sourceMatch = record.sourceMatch;
  rescheduleModalState.existingId = record.id;
  rescheduleModalState.targetWeek = record.targetWeek || record.week;
  rescheduleModalState.targetDay = record.targetDay;
  rescheduleModalState.targetPeriod = viewMode.value === 'base' ? record.targetBaseSection : record.targetCombineSection;
  rescheduleModalState.location = record.location;
  rescheduleModalState.teacher = record.teacher;
  rescheduleModalState.note = record.note;
  rescheduleModalState.customRecord = null;
  showRescheduleModal.value = true;
}

function requireOverlayTerm() {
  if (localOverlayScope.value) return true;
  showToast({title: t('timetable.toastSyncBeforeEdit'),type:'error'});
  return false;
}
function onAdoptLegacy(kind,id) {
  if (requireOverlayTerm() && adoptLegacyOverride(kind,id)) showToast({title: t('timetable.toastAdopted'),type:'success'});
}

function onSaveReschedule(payload) {
  if (!requireOverlayTerm()) return;
  if (rescheduleModalState.customRecord) {
    upsertCustomCourse({
      ...rescheduleModalState.customRecord,
      day: payload.targetDay,
      timeMode: 'slot',
      slotType: viewMode.value === 'base' ? 'base' : 'combine',
      slotPeriod: viewMode.value === 'base' ? payload.targetBaseSection : payload.targetCombineSection,
      location: payload.location,
      teacher: payload.teacher,
      note: payload.note
    });
    rescheduleModalState.customRecord = null;
    rescheduleSource.value = null;
    showToast({ title: t('timetable.toastUpdatedLab'), type: 'success' });
    return;
  }

  upsertTimetableReschedule(payload);
  rescheduleSource.value = null;
  const destWeek = payload.targetWeek || payload.week;
  const weekPrefix = destWeek !== payload.week ? `${formatWeek(payload.week)}→${formatWeek(destWeek)}` : formatWeek(payload.week);
  showToast({
    title: destWeek !== payload.week ? t('timetable.toastCrossWeekSaved') : t('timetable.toastSingleWeekSaved'),
    message: `${weekPrefix} · ${formatDaySectionLabel(payload.targetDay, viewMode.value === 'base' ? payload.targetBaseSection : payload.targetCombineSection, viewMode.value)}`,
    type: 'success'
  });
}

function onRestoreReschedule(course) {
  const id = course?.rescheduleId || course?.rescheduleRecord?.id;
  onRestoreRescheduleById(id);
}

function onRestoreRescheduleById(id) {
  if (!requireOverlayTerm()) return;
  if (!id) return;
  removeTimetableReschedule(id);
  showRescheduleModal.value = false;
  rescheduleSource.value = null;
  showToast({ title: t('timetable.toastRestored'), type: 'success' });
}

function onHideCourseThisWeek(course) {
  if (!requireOverlayTerm()) return;
  if (!course) return;
  addTimetableCancelledCourse({
    week: selectedWeek.value,
    sourceMatch: buildRescheduleSourceMatch(course, viewMode.value),
    reason: t('timetable.cancelReasonThisWeek')
  });
  showToast({ title: t('timetable.toastCancelledCourse', { week: formatWeek(selectedWeek.value), name: course.courseName }), type: 'success' });
}

function onRestoreCancelledCourse(id) {
  if (!requireOverlayTerm()) return;
  if (!id) return;
  removeTimetableCancelledCourse(id);
  showToast({ title: t('timetable.toastRestoredCourse'), type: 'success' });
}

function onApplyNoticeImport(result) {
  if (!requireOverlayTerm()) return;
  if (!result) return;
  if (result.action === 'add' && result.entry) {
    upsertCustomCourse(result.entry);
    selectedWeek.value = result.entry.week;
  } else if (result.action === 'move' && result.record) {
    upsertTimetableReschedule(result.record);
    selectedWeek.value = result.record.targetWeek || result.record.week;
  } else if (result.action === 'cancel' && result.record) {
    addTimetableCancelledCourse(result.record);
    selectedWeek.value = result.record.week;
  }
  showToast({ title: t('timetable.toastNoticeImported'), message: result.summary || result.courseName, type: 'success' });
}

function openQuickAdd(day = null, period = null) {
  if (!requireOverlayTerm()) return;
  const targetDay = day || (mobileLayout.value === 'day' ? mobileSelectedDay.value : currentDayIndex.value);
  const targetPeriod = period || 1;
  editorInitialData.value = {
    category: 'lab',
    week: selectedWeek.value,
    day: targetDay,
    timeMode: 'slot',
    slotType: viewMode.value === 'base' ? 'base' : 'combine',
    slotPeriod: targetPeriod,
    slotSpan: 1
  };
  showEditorModal.value = true;
}

function openQuickAddFromUnarranged(item) {
  if (!requireOverlayTerm()) return;
  editorInitialData.value = {
    category: 'lab',
    courseName: item.courseName || '',
    teacher: item.teacher || '',
    location: item.location || '',
    week: selectedWeek.value,
    day: mobileLayout.value === 'day' ? mobileSelectedDay.value : currentDayIndex.value,
    timeMode: 'slot',
    slotType: viewMode.value === 'base' ? 'base' : 'combine',
    slotPeriod: 1,
    slotSpan: 1
  };
  showEditorModal.value = true;
}

function openEditCustomCourse(course) {
  if (!requireOverlayTerm()) return;
  const record = course?.customRecord;
  if (!record) return;
  editorInitialData.value = { ...record };
  showEditorModal.value = true;
}

function onSaveCustomCourse(record) {
  if (!requireOverlayTerm()) return;
  const isUpdate = timetableCustomCourses.value.some(item => item.id === record.id);
  upsertCustomCourse(record);
  if (record.week !== selectedWeek.value) {
    selectedWeek.value = record.week;
  }
  showToast({
    title: isUpdate ? t('timetable.toastCourseUpdated') : t('timetable.toastCourseAdded'),
    message: `${formatWeek(record.week)} · ${record.courseName}`,
    type: 'success'
  });
}

function onDeleteCustomCourse(course) {
  const id = course?.customRecord?.id || course?.id;
  onDeleteCustomCourseById(id);
}

function onDeleteCustomCourseById(id) {
  if (!requireOverlayTerm()) return;
  if (!id) return;
  removeCustomCourse(id);
  showEditorModal.value = false;
  showToast({ title: t('timetable.toastCourseRemoved'), type: 'success' });
}

function slotDate(week, day, hour, minute) {
  const now = new Date();
  const monday = new Date(now.getFullYear(), now.getMonth(), now.getDate() - ((now.getDay() + 6) % 7));
  const date = new Date(monday);
  date.setDate(date.getDate() + (week - currentWeek.value) * 7 + (day - 1));
  date.setHours(hour, minute, 0, 0);
  return date;
}

function parseSlotRange(range) {
  const m = String(range || '').match(/(\d{1,2}):(\d{2})\D+(\d{1,2}):(\d{2})/);
  return m ? [Number(m[1]), Number(m[2]), Number(m[3]), Number(m[4])] : null;
}

async function exportIcs() {
  const weekCourses = courses.value.filter(
    c => !c.isMovedOut && isCourseActiveInWeek(c, selectedWeek.value)
  );
  if (weekCourses.length === 0) {
    showToast({ title: t('timetable.toastNoExportableWeek'), type: 'warning' });
    return;
  }
  const events = [];
  for (const c of weekCourses) {
    const timeRange = getCourseTimeRange(c, viewMode.value);
    const range = timeRange ? parseSlotRange(timeRange.text) : null;
    if (!range) continue;
    const [sh, sm, eh, em] = range;
    events.push({
      summary: c.courseName,
      location: c.location || '',
      description: `${t('timetable.teacherLabel', { name: c.teacher || '' })} ${t('timetable.weeksLabel', { weeks: c.weeks || t('timetable.fullTerm') })}${c.note ? ` ${c.note}` : ''}`,
      start: slotDate(selectedWeek.value, c.day, sh, sm),
      end: slotDate(selectedWeek.value, c.day, eh, em)
    });
  }
  if (events.length === 0) {
    showToast({ title: t('timetable.toastNoExportableData'), type: 'warning' });
    return;
  }
  const ics = buildIcsCalendar(events, { prodId: '-//BetterHRBUST//Timetable//CN' });
  const result = await downloadIcs(`HRBUST_Timetable_W${selectedWeek.value}.ics`, ics);
  if (result === 'saved') {
    showToast({ title: t('exam.icsExported'), message: t('timetable.icsSavedMsg', { week: formatWeek(selectedWeek.value), count: events.length }), type: 'success' });
  } else if (result === 'fallback') {
    showToast({ title: t('exam.icsDownloaded'), message: t('timetable.icsDownloadedMsg', { week: formatWeek(selectedWeek.value), count: events.length }), type: 'success' });
  }
}

function updateWeekPickerFallback() {
  if (!supportsPopover || supportsAnchor || !weekTriggerRef.value) return;
  weekFallbackStyle.value = computeAnchoredFixedStyle(weekTriggerRef.value, weekPickerRef.value, 8);
}

async function onWeekPickerToggle(event) {
  const isOpen = event.newState === 'open';
  showWeekPicker.value = isOpen;
  if (isOpen && !supportsAnchor) {
    await nextTick();
    updateWeekPickerFallback();
  }
}

function onDocumentPointerDown(event) {
  if (supportsPopover || !showWeekPicker.value) return;
  if (weekPickerAnchorRef.value && !weekPickerAnchorRef.value.contains(event.target)) {
    showWeekPicker.value = false;
  }
}

function onDocumentKeydown(event) {
  if (supportsPopover) return;
  if (event.key === 'Escape' && showWeekPicker.value) {
    showWeekPicker.value = false;
  }
}

watch(showWeekPicker, (open) => {
  if (typeof document === 'undefined') return;
  if (supportsPopover) {
    if (!supportsAnchor) {
      if (open) {
        window.addEventListener('resize', updateWeekPickerFallback);
        window.addEventListener('scroll', updateWeekPickerFallback, true);
      } else {
        window.removeEventListener('resize', updateWeekPickerFallback);
        window.removeEventListener('scroll', updateWeekPickerFallback, true);
      }
    }
    return;
  }
  if (open) {
    document.addEventListener('pointerdown', onDocumentPointerDown, true);
    document.addEventListener('keydown', onDocumentKeydown);
  } else {
    document.removeEventListener('pointerdown', onDocumentPointerDown, true);
    document.removeEventListener('keydown', onDocumentKeydown);
  }
});

watch(localOverlayScope, (scope,oldScope) => {
  if (scope===oldScope) return;
  showRescheduleModal.value=false;
  showEditorModal.value=false;
  showNoticeImportModal.value=false;
  exitRescheduleMode();
  rescheduleSource.value=null;
});
let officialClockTimer;
onMounted(() => {
  refreshOfficialScheduleClock();
  officialClockTimer = window.setInterval(refreshOfficialScheduleClock, 60000);
  document.addEventListener('visibilitychange', refreshOfficialScheduleClock);
});
onBeforeUnmount(() => {
  window.clearInterval(officialClockTimer);
  document.removeEventListener('visibilitychange', refreshOfficialScheduleClock);
  if (typeof window !== 'undefined') {
    window.removeEventListener('resize', updateWeekPickerFallback);
    window.removeEventListener('scroll', updateWeekPickerFallback, true);
  }
  if (typeof document !== 'undefined') {
    document.removeEventListener('pointerdown', onDocumentPointerDown, true);
    document.removeEventListener('keydown', onDocumentKeydown);
  }
});
</script>

<style scoped>
.week-picker-panel[popover] {
  opacity: 0;
  transition-property: opacity, transform, display, overlay;
  transition-duration: 150ms;
  transition-timing-function: ease-out;
  transition-behavior: allow-discrete;
}

.week-picker-panel[popover]:popover-open {
  opacity: 1;
}

@starting-style {
  .week-picker-panel[popover]:popover-open {
    opacity: 0;
  }
}

@media (prefers-reduced-motion: no-preference) {
  .week-picker-panel[popover] {
    transform: translateY(-4px) scale(0.96);
  }

  .week-picker-panel[popover]:popover-open {
    transform: translateY(0) scale(1);
  }

  @starting-style {
    .week-picker-panel[popover]:popover-open {
      transform: translateY(-4px) scale(0.96);
    }
  }
}

@supports (position-area: block-end) {
  .week-picker-panel[popover] {
    inset: auto;
    margin-block: 8px;
    margin-inline: 0;
    position-area: block-end span-inline-end;
    position-try-fallbacks: flip-block, flip-inline, flip-block flip-inline;
  }
}

.tt-cell-add {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 4px;
  border-radius: var(--md-sys-shape-corner-medium);
  color: var(--app-color-on-surface-muted);
  cursor: pointer;
  opacity: 0;
  transition: opacity 150ms ease, background-color 150ms ease, color 150ms ease, border-color 150ms ease;
}

.tt-cell-add--empty {
  width: 100%;
  flex: 1 1 auto;
  min-height: 36px;
  border: 1px dashed transparent;
}

.tt-cell-add--corner {
  position: absolute;
  right: 6px;
  bottom: 6px;
  width: 24px;
  height: 24px;
  border-radius: 9999px;
  background-color: var(--md-sys-color-surface-container-highest);
  border: 1px solid var(--app-color-outline-hairline);
  box-shadow: 0 2px 6px rgb(0 0 0 / 0.08);
  z-index: 2;
}

.tt-grid-cell:hover .tt-cell-add,
.tt-grid-cell:focus-within .tt-cell-add,
.tt-cell-add:focus-visible {
  opacity: 1;
}

@media (hover: none) {
  .tt-cell-add {
    opacity: 1;
  }
}

.tt-cell-add:hover,
.tt-cell-add:focus-visible {
  color: var(--md-sys-color-primary);
  background-color: var(--md-sys-color-primary-container);
  border-color: var(--md-sys-color-primary);
}
</style>
