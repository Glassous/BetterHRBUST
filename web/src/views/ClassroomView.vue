<template>
  <div class="space-y-6">
    <!-- 未登录提示 -->
    <UiCard v-if="!isLoggedIn" class="py-12 text-center max-w-lg mx-auto">
      <div class="w-14 h-14 rounded-full bg-[var(--md-sys-color-primary-container)] text-[var(--md-sys-color-on-primary-container)] flex items-center justify-center mx-auto mb-4">
        <Icon name="classroom" customClass="w-6 h-6" />
      </div>
      <h3 class="text-base font-semibold text-[var(--md-sys-color-on-surface)] mb-1">未登录教务系统</h3>
      <p class="text-[13px] text-[var(--md-sys-color-on-surface-variant)] mb-5">请登录哈理工教务在线以查询教学楼与教室的真实排课占用</p>
      <UiButton variant="primary" size="sm" @click="openLoginModal">立即登录</UiButton>
    </UiCard>

    <!-- 会话校验中：校验通过前不开放查询 -->
    <UiCard v-else-if="!authChecked" class="py-12 text-center max-w-lg mx-auto">
      <UiLoadingIndicator size="md" customClass="mx-auto mb-2.5 text-[var(--md-sys-color-primary)]" />
      <p class="text-[13px] text-[var(--app-color-on-surface-muted)]">正在校验登录状态，请稍候…</p>
    </UiCard>

    <template v-else>
      <!-- 筛选条 -->
      <UiCard>
        <div class="flex flex-col gap-4.5">
          <div class="flex flex-wrap items-end gap-x-4 gap-y-3.5">
            <label class="flex flex-col gap-1.5">
              <span class="text-xs font-medium text-[var(--md-sys-color-on-surface-variant)]">教学区</span>
              <UiSelect
                :model-value="selectedArea"
                :items="areaItems"
                :disabled="optionsLoading"
                size="sm"
                aria-label="教学区"
                custom-class="min-w-[8rem]"
                @update:model-value="onAreaChange"
              />
            </label>

            <label class="flex flex-col gap-1.5">
              <span class="flex items-center gap-1.5 text-xs font-medium text-[var(--md-sys-color-on-surface-variant)]">
                教学楼
                <span
                  v-if="isCurrentDefaultBuilding"
                  class="rounded-full bg-[var(--app-color-warning-container)] border border-[var(--app-color-warning-border)] px-1.5 py-px text-[11px] font-semibold text-[var(--app-color-warning)]"
                >默认</span>
              </span>
              <div class="flex items-center gap-1.5">
                <UiSelect
                  :model-value="selectedBuilding"
                  :items="buildingItems"
                  :disabled="optionsLoading || !buildingItems.length"
                  size="sm"
                  aria-label="教学楼"
                  custom-class="min-w-[9.5rem]"
                  @update:model-value="onBuildingChange"
                />
                <button
                  type="button"
                  :disabled="!selectedBuilding"
                  :title="isCurrentDefaultBuilding ? '取消默认教学楼' : '设为默认教学楼'"
                  :aria-label="isCurrentDefaultBuilding ? '取消默认教学楼' : '设为默认教学楼'"
                  :aria-pressed="isCurrentDefaultBuilding"
                  :class="[
                    'flex h-9 w-9 items-center justify-center rounded-full transition-all duration-200 active:scale-95 cursor-pointer disabled:opacity-40 disabled:cursor-not-allowed',
                    isCurrentDefaultBuilding
                      ? 'bg-[var(--app-color-warning-container)] text-[var(--app-color-warning)]'
                      : 'bg-[var(--md-sys-color-surface-container-high)] text-[var(--app-color-on-surface-muted)] hover:bg-[var(--md-sys-color-surface-container-highest)] hover:text-[var(--app-color-warning)]'
                  ]"
                  @click="toggleDefaultBuilding"
                >
                  <Icon
                    :name="isCurrentDefaultBuilding ? 'star-filled' : 'star'"
                    customClass="w-4 h-4"
                  />
                </button>
              </div>
            </label>

            <label class="flex flex-col gap-1.5">
              <span class="text-xs font-medium text-[var(--md-sys-color-on-surface-variant)]">教学周</span>
              <UiSelect
                :model-value="selectedWeek"
                :items="weekItems"
                :disabled="optionsLoading"
                size="sm"
                aria-label="教学周"
                custom-class="min-w-[7rem]"
                @update:model-value="onWeekChange"
              />
            </label>

            <label class="flex flex-col gap-1.5">
              <span class="text-xs font-medium text-[var(--md-sys-color-on-surface-variant)]">星期</span>
              <UiSelect
                :model-value="selectedDay"
                :items="dayItems"
                :disabled="optionsLoading"
                size="sm"
                aria-label="星期"
                custom-class="min-w-[6rem]"
                @update:model-value="onDayChange"
              />
            </label>

            <div class="flex items-center gap-2">
              <UiButton
                variant="primary"
                size="sm"
                :loading="scheduleLoading"
                :disabled="!selectedBuilding || optionsLoading"
                @click="ensureDaySchedule(true)"
              >
                <template #prefix><Icon name="search" customClass="w-3.5 h-3.5" /></template>
                查询
              </UiButton>
              <UiButton variant="ghost" size="sm" :disabled="optionsLoading" @click="backToNow">
                <template #prefix><Icon name="clock" customClass="w-3.5 h-3.5" /></template>
                今天
              </UiButton>
            </div>

            <div class="ml-auto">
              <UiButton
                variant="secondary"
                size="sm"
                :loading="weekLoading"
                :disabled="!selectedBuilding || weekLoaded || scheduleLoading"
                @click="loadWeekChecked"
              >
                <template #prefix><Icon name="calendar" customClass="w-3.5 h-3.5" /></template>
                {{ weekLoaded ? '整周已加载' : weekLoading ? `加载中 ${weekProgress.done}/${weekProgress.total}` : '加载整周空闲' }}
              </UiButton>
            </div>
          </div>

          <div class="flex flex-wrap items-center gap-2 text-xs text-[var(--app-color-on-surface-muted)]">
            <UiBadge v-if="selectedBuildingName" variant="outline" size="sm">{{ selectedBuildingName }}</UiBadge>
            <UiBadge variant="outline" size="sm">第 {{ selectedWeek }} 周</UiBadge>
            <UiBadge v-if="dayLabel" variant="outline" size="sm">{{ dayLabel }}{{ currentSchedule?.date ? `（${currentSchedule.date}）` : '' }}</UiBadge>
            <span v-if="currentSchedule" class="num-tabular text-[var(--md-sys-color-on-surface-variant)]">
              共 {{ summaryRooms.length }} 间 · {{ weekLoaded ? '整周无课' : '整日无课' }} {{ allDayFreeCount }} 间 · 可连续自习至少 2 节 {{ freeRoomCount }} 间
            </span>
            <span v-if="lastLoadedText" class="num-tabular">· 更新于 {{ lastLoadedText }}</span>
            <span>· 数据来自教务「教室时间占用」实时排课</span>
          </div>
        </div>
      </UiCard>

      <!-- 错误态 -->
      <UiCard v-if="error" :custom-class="errorKind === 'session' ? '!border-[var(--app-color-danger-border)]' : ''">
        <div class="flex items-start gap-3.5">
          <div class="w-10 h-10 rounded-full bg-[var(--app-color-danger-container)] text-[var(--app-color-danger)] flex items-center justify-center shrink-0">
            <Icon name="alert-triangle" customClass="w-4.5 h-4.5" />
          </div>
          <div class="min-w-0 flex-1">
            <div class="text-[15px] font-semibold text-[var(--md-sys-color-on-surface)]">
              {{ errorKind === 'session' ? '会话已失效' : '查询未返回数据' }}
            </div>
            <p class="text-[13px] text-[var(--md-sys-color-on-surface-variant)] mt-1 leading-relaxed">{{ error }}</p>
          </div>
          <UiButton v-if="errorKind === 'session'" variant="primary" size="sm" @click="openLoginModal">重新登录</UiButton>
          <UiButton v-else variant="secondary" size="sm" @click="ensureDaySchedule(true)">重试</UiButton>
        </div>
      </UiCard>

      <!-- 周课表矩阵 -->
      <UiCard title="教室占用矩阵" body-class="p-0">
        <template #header-action>
          <div class="flex items-center gap-3 text-xs text-[var(--md-sys-color-on-surface-variant)]">
            <span class="inline-flex items-center gap-1.5"><span class="w-2 h-2 rounded-full bg-rose-500"></span>课程</span>
            <span class="inline-flex items-center gap-1.5"><span class="w-2 h-2 rounded-full bg-amber-500"></span>考试</span>
            <span class="inline-flex items-center gap-1.5"><span class="w-2 h-2 rounded-full bg-sky-500"></span>其它</span>
            <span class="inline-flex items-center gap-1.5"><span class="w-2 h-2 rounded-[3px] bg-emerald-400/75"></span>空闲</span>
          </div>
        </template>

        <!-- 骨架 -->
        <div v-if="optionsLoading || (scheduleLoading && !currentSchedule)" class="p-6">
          <div class="space-y-2.5">
            <UiSkeleton height="1.5rem" radius="var(--md-sys-shape-corner-extra-small)" />
            <UiSkeleton
              v-for="i in 8"
              :key="i"
              height="2rem"
              radius="var(--md-sys-shape-corner-extra-small)"
            />
          </div>
        </div>

        <!-- 空结果 -->
        <div v-else-if="!currentSchedule" class="py-16 text-center">
          <Icon name="classroom" customClass="w-8 h-8 mx-auto mb-2.5 text-[var(--app-color-on-surface-muted)]/60" />
          <p class="text-[13px] text-[var(--app-color-on-surface-muted)]">选择教学区与教学楼后点击「查询」</p>
        </div>

        <div v-else>
          <!-- 桌面：教室 × 12 小节矩阵（固定首列宽度，窄屏横向滚动） -->
          <UiScrollArea
            axis="both"
            region-label="教室占用时间表"
            class="hidden max-h-[68vh] rounded-b-[var(--md-sys-shape-corner-extra-large)] md:block"
            viewport-class="max-h-[68vh]"
          >
            <table class="w-full table-fixed border-collapse text-xs min-w-[620px]">
              <caption class="sr-only">
                {{ selectedBuildingName }} 第 {{ selectedWeek }} 周 {{ dayLabel }} 教室小节占用情况
              </caption>
              <colgroup>
                <col class="w-[9rem]" />
                <col v-for="slot in sectionColumns" :key="slot.period" />
              </colgroup>
              <thead>
                <tr>
                  <th
                    scope="col"
                    class="sticky left-0 top-0 z-30 bg-[var(--md-sys-color-surface-container-low)] px-3 py-2.5 text-left font-semibold text-[var(--md-sys-color-on-surface-variant)] border-b border-[var(--app-color-outline-hairline)] whitespace-nowrap"
                  >
                    教室
                  </th>
                  <th
                    v-for="slot in sectionColumns"
                    :key="slot.period"
                    scope="col"
                    :class="[
                      'sticky top-0 z-20 bg-[var(--md-sys-color-surface-container-low)] px-1 py-2 text-center font-medium text-[var(--md-sys-color-on-surface-variant)] border-b border-[var(--app-color-outline-hairline)] whitespace-nowrap',
                      groupSeparatorClass(slot.period)
                    ]"
                  >
                    <div class="text-xs font-semibold tabular-nums">第{{ slot.period }}节</div>
                    <div class="text-[10px] font-normal text-[var(--app-color-on-surface-muted)] tabular-nums">{{ slot.time.slice(0, 5) }}</div>
                  </th>
                </tr>
              </thead>
              <tbody>
                <tr
                  v-for="room in visibleRooms"
                  :key="room.id || room.name"
                  :class="[
                    'transition-colors duration-150',
                    highlightRoomId === (room.id || room.name)
                      ? 'bg-[var(--app-color-primary-soft)]'
                      : 'hover:bg-[var(--md-sys-color-surface-container-low)]/70'
                  ]"
                  @click="focusRoom(room)"
                >
                  <th
                    scope="row"
                    class="sticky left-0 z-10 bg-[var(--md-sys-color-surface-container-low)] text-left px-3 py-1.5 border-b border-[var(--app-color-outline-hairline)] cursor-pointer"
                  >
                    <div class="truncate text-[13px] font-semibold text-[var(--md-sys-color-on-surface)]">{{ room.name }}</div>
                    <div class="truncate text-[11px] font-normal text-[var(--app-color-on-surface-muted)]">
                      {{ room.roomType || '类型未知' }}<template v-if="room.seats"> · {{ room.seats }} 座</template>
                    </div>
                  </th>
                  <td
                    v-for="slot in sectionColumns"
                    :key="slot.period"
                    tabindex="0"
                    :aria-label="cellLabel(room, slot.period)"
                    :title="cellLabel(room, slot.period)"
                    :class="[
                      'border-b border-l border-[var(--app-color-outline-hairline)] text-center h-8 outline-none focus-visible:ring-2 focus-visible:ring-[var(--md-sys-color-primary)]',
                      groupSeparatorClass(slot.period),
                      cellClass(room, slot.period)
                    ]"
                  >
                    <span
                      v-if="occupancyAt(room, slot.period)"
                      :class="['inline-block w-2 h-2 rounded-full', typeDotClass(occupancyAt(room, slot.period).type)]"
                    ></span>
                  </td>
                </tr>
              </tbody>
            </table>
          </UiScrollArea>

          <!-- 移动端：每间教室一张卡片，12 小节铺满一行，无需横向滚动 -->
          <div class="divide-y divide-[var(--app-color-outline-hairline)] md:hidden">
            <div
              v-for="room in visibleRooms"
              :key="room.id || room.name"
              :class="[
                'px-4 py-3 transition-colors duration-150 cursor-pointer',
                highlightRoomId === (room.id || room.name)
                  ? 'bg-[var(--app-color-primary-soft)]'
                  : 'active:bg-[var(--md-sys-color-surface-container-low)]'
              ]"
              @click="focusRoom(room)"
            >
              <div class="flex items-baseline justify-between gap-2">
                <span class="min-w-0 truncate text-[14px] font-semibold text-[var(--md-sys-color-on-surface)]">
                  {{ room.name }}
                </span>
                <span class="shrink-0 text-xs text-[var(--app-color-on-surface-muted)]">
                  {{ room.roomType || '类型未知' }}<template v-if="room.seats"> · {{ room.seats }} 座</template>
                </span>
              </div>
              <div class="mt-2 flex gap-[2px]">
                <div
                  v-for="slot in sectionColumns"
                  :key="slot.period"
                  :aria-label="cellLabel(room, slot.period)"
                  :class="[
                    'h-5 flex-1 rounded-[4px]',
                    mobileGroupClass(slot.period),
                    cellClass(room, slot.period)
                  ]"
                >
                  <span
                    v-if="occupancyAt(room, slot.period)"
                    :class="[
                      'mx-auto mt-[5px] block w-1.5 h-1.5 rounded-full',
                      typeDotClass(occupancyAt(room, slot.period).type)
                    ]"
                  ></span>
                </div>
              </div>
              <div class="mt-1 flex justify-between text-[10px] tabular-nums text-[var(--app-color-on-surface-muted)]">
                <span>第1节</span>
                <span>第6节</span>
                <span>第12节</span>
              </div>
            </div>
          </div>
        </div>

        <template #footer>
          <div class="flex flex-col items-center gap-2.5 py-0.5">
            <button
              v-if="hasMoreRooms"
              type="button"
              class="group inline-flex items-center gap-2 rounded-full bg-[var(--md-sys-color-secondary-container)] text-[var(--md-sys-color-on-secondary-container)] px-6 py-2.5 text-[13px] font-medium hover:brightness-[0.97] active:scale-[0.98] transition-all duration-200 cursor-pointer"
              @click="showMoreRooms"
            >
              <Icon
                name="chevron-down"
                customClass="w-4 h-4 text-[var(--app-color-on-surface-muted)] transition-transform duration-200 group-hover:translate-y-0.5"
              />
              <span>再显示 {{ Math.min(60, summaryRooms.length - visibleLimit) }} 间</span>
              <span class="text-xs font-normal text-[var(--app-color-on-surface-muted)]">共 {{ summaryRooms.length }} 间</span>
            </button>
            <p class="text-center text-xs leading-relaxed text-[var(--app-color-on-surface-muted)]">
              占用标记由教务「教室时间占用」页面给出（课程 / 课程考试 / 其它），教务不返回具体课程名。
            </p>
          </div>
        </template>
      </UiCard>

      <!-- 空闲时段 -->
      <UiCard title="空闲时段">
        <div class="mb-4 flex flex-wrap items-center gap-2" role="group" aria-label="空闲时段筛选">
            <div class="relative min-w-0 basis-full sm:basis-44">
              <Icon name="search" customClass="w-3.5 h-3.5 absolute left-3 top-1/2 -translate-y-1/2 text-[var(--app-color-on-surface-muted)]" />
              <input
                v-model="summaryQuery"
                type="search"
                aria-label="筛选教室"
                placeholder="输入教室名或类型"
                class="w-full min-h-11 text-[13px] pl-8 pr-2.5 py-1.5 rounded-full bg-[var(--md-sys-color-surface-container-high)] text-[var(--md-sys-color-on-surface)] placeholder:text-[var(--app-color-on-surface-muted)] border border-transparent focus:bg-[var(--app-color-card-surface)] focus:border-[var(--md-sys-color-primary)] focus:outline-none transition-all duration-150"
              />
            </div>
            <UiSelect
              v-model="minSpan"
              :items="minSpanItems"
              size="sm"
              aria-label="最小连续节次"
              custom-class="min-w-[7.5rem]"
            />
            <button
              type="button"
              :class="[
                'text-[13px] min-h-11 px-4 py-1.5 rounded-full font-medium transition-all duration-200 active:scale-[0.97] cursor-pointer select-none',
                onlyWithFree
                  ? 'bg-[var(--md-sys-color-secondary-container)] text-[var(--md-sys-color-on-secondary-container)]'
                  : 'bg-transparent text-[var(--md-sys-color-on-surface-variant)] hover:text-[var(--md-sys-color-on-surface)] hover:bg-[var(--md-sys-color-surface-container-high)]'
              ]"
              :aria-pressed="onlyWithFree"
              @click="onlyWithFree = !onlyWithFree"
            >
              只看符合条件
            </button>
        </div>

        <div v-if="scheduleLoading && !currentSchedule" class="py-10 text-center text-[13px] text-[var(--app-color-on-surface-muted)]">
          <UiLoadingIndicator size="md" customClass="mx-auto mb-2.5 text-[var(--md-sys-color-primary)]" />
          正在读取教务排课…
        </div>

        <div v-else-if="!filteredSummary.length" class="py-12 text-center">
          <Icon name="inbox" customClass="w-7 h-7 mx-auto mb-2.5 text-[var(--app-color-on-surface-muted)]/60" />
          <p class="text-[13px] text-[var(--app-color-on-surface-muted)]">
            {{ summaryRooms.length ? '当前筛选条件下没有匹配的教室' : '暂无可展示的教室数据' }}
          </p>
          <UiButton v-if="summaryRooms.length && (onlyWithFree || summaryQuery)" variant="text" size="sm"
            class="mt-2" @click="summaryQuery = ''; onlyWithFree = false">查看所有教室</UiButton>
        </div>

        <ul v-else class="divide-y divide-[var(--app-color-outline-hairline)] -my-1">
          <li
            v-for="room in filteredSummary"
            :key="room.id || room.name"
            :class="[
              'py-3 flex flex-col items-start gap-2 sm:flex-row sm:justify-between sm:gap-4 px-2.5 -mx-2.5 rounded-[var(--md-sys-shape-corner-medium)] transition-colors duration-150 cursor-pointer',
              highlightRoomId === (room.id || room.name)
                ? 'bg-[var(--app-color-primary-soft)]'
                : 'hover:bg-[var(--md-sys-color-surface-container-low)]/70'
            ]"
            @click="focusRoom(room)"
          >
            <div class="min-w-0">
              <div class="text-[14px] font-semibold text-[var(--md-sys-color-on-surface)] truncate">{{ room.name }}</div>
              <div class="text-xs text-[var(--app-color-on-surface-muted)] mt-0.5 truncate">
                {{ room.roomType || '类型未知' }}
                <template v-if="room.seats"> · {{ room.seats }} 座</template>
                <template v-if="room.occupancy.length"> · 已排 {{ room.occupiedCount }} 节</template>
              </div>
            </div>

            <div class="flex min-w-0 flex-wrap items-center gap-1.5 sm:max-w-[62%] sm:justify-end">
              <template v-if="room.visibleSlotLabels.length">
                <UiBadge
                  v-for="(label, index) in (expandedRoom === (room.id || room.name) ? room.visibleSlotLabels : room.visibleSlotLabels.slice(0, 5))"
                  :key="label + index"
                  variant="success"
                  size="sm"
                >
                  {{ label }}
                </UiBadge>
                <button v-if="room.visibleSlotLabels.length > 5" type="button"
                  class="min-h-11 rounded-[var(--md-sys-shape-corner-medium)] px-3 text-[13px] font-medium text-[var(--md-sys-color-primary)] hover:bg-[var(--app-color-primary-soft)]"
                  :aria-expanded="expandedRoom === (room.id || room.name)"
                  @click.stop="toggleSlots(room)">
                  {{ expandedRoom === (room.id || room.name) ? '收起时段' : '展开剩余 ' + (room.visibleSlotLabels.length - 5) + ' 段' }}
                </button>
              </template>
              <span v-else class="text-[13px] text-[var(--md-sys-color-on-surface-variant)]">
                {{ room.freeSlots.length ? '有空档，最长 ' + room.longestSlot + ' 节' : '已排满' }}
              </span>
            </div>
          </li>
        </ul>

        <template #footer>
          <div class="text-xs text-[var(--app-color-on-surface-muted)] leading-relaxed">
            <template v-if="weekLoaded">
              已加载整周（周一至周日），空闲时段为连续合并后的结果，最少 {{ minSpan }} 节。
            </template>
            <template v-else>
              当前为单日结果（{{ dayLabel }}）。点击「加载整周空闲」可补齐周一至周日，用于规划整周自习。
            </template>
            座位数取自教务登记值，未登记时留空。
          </div>
        </template>
      </UiCard>
    </template>
  </div>
</template>

<script setup>
import { computed, onMounted, ref, watch } from 'vue';
import UiLoadingIndicator from '@/components/ui/UiLoadingIndicator.vue';
import UiSkeleton from '@/components/ui/UiSkeleton.vue';
import UiCard from '@/components/ui/UiCard.vue';
import UiButton from '@/components/ui/UiButton.vue';
import UiBadge from '@/components/ui/UiBadge.vue';
import UiSelect from '@/components/ui/UiSelect.vue';
import UiScrollArea from '@/components/ui/UiScrollArea.vue';
import Icon from '@/components/icons/Icon.vue';
import { useSession } from '@/composables/useSession.js';
import { useToast } from '@/composables/useToast.js';
import { useClassroomQuery, todayWeekday } from '@/composables/useClassroomQuery.js';
import { OCCUPANCY_TYPE_LABELS } from '@/services/academic/parser.js';
import { formatSlot } from '@/services/academic/classroomSchedule.js';
import { BASE_SLOT_TIMES } from '@/utils/periodTimes.js';

const {
  isLoggedIn,
  isSessionExpired,
  authChecked,
  isCheckingAuth,
  checkAuth,
  openLoginModal,
  currentWeek
} = useSession();
const { showToast } = useToast();
const {
  areas,
  buildings,
  weeks,
  days,
  selectedArea,
  selectedBuilding,
  selectedWeek,
  selectedDay,
  currentSchedule,
  summaryRooms,
  freeRoomCount,
  allDayFreeCount,
  weekLoaded,
  selectedBuildingName,
  isCurrentDefaultBuilding,
  setDefaultBuilding,
  clearDefaultBuilding,
  lastLoadedAt,
  optionsLoading,
  scheduleLoading,
  weekLoading,
  weekProgress,
  error,
  errorKind,
  init,
  selectArea,
  selectBuilding,
  selectWeek,
  selectDay,
  queryDay,
  loadWeek,
  refreshDay
} = useClassroomQuery();

const sectionColumns = BASE_SLOT_TIMES;

const areaItems = computed(() => areas.value.map(item => ({ label: item.name, value: item.id })));
const buildingItems = computed(() => buildings.value.map(item => ({ label: item.name, value: item.id })));
const weekItems = computed(() => {
  const source = weeks.value.length
    ? weeks.value
    : Array.from({ length: 26 }, (_, index) => ({ id: index + 1, name: `第 ${index + 1} 周` }));
  return source.map(item => ({ label: `第 ${item.id} 周`, value: item.id }));
});
const dayItems = computed(() => {
  const source = days.value.length
    ? days.value
    : Array.from({ length: 7 }, (_, index) => ({ id: index + 1, name: `周${'一二三四五六日'[index]}` }));
  return source.map(item => ({ label: item.name, value: item.id }));
});

const minSpanItems = [
  { label: '连续≥1节', value: 1 },
  { label: '连续≥2节', value: 2 },
  { label: '连续≥3节', value: 3 }
];

const dayLabel = computed(() => days.value.find(item => item.id === selectedDay.value)?.name || `周${'一二三四五六日'[selectedDay.value - 1] || ''}`);
const lastLoadedText = computed(() => {
  if (!lastLoadedAt.value) return '';
  const date = new Date(lastLoadedAt.value);
  return `${String(date.getHours()).padStart(2, '0')}:${String(date.getMinutes()).padStart(2, '0')}`;
});

/* ---------------------- 登录校验 ---------------------- */

/**
 * 所有查询的前置闸门：先确认登录状态，再放行请求。
 * 会话已失效 / 未登录 → 直接跳登录；尚未做过启动校验 → 先轻量校验一次。
 */
async function ensureSession() {
  if (!isLoggedIn.value || isSessionExpired.value) {
    openLoginModal();
    return false;
  }
  if (!authChecked.value) {
    if (isCheckingAuth.value) {
      // 启动校验已在进行：等它结束，避免重复请求与「未校验先查询」
      await new Promise(resolve => {
        const stop = watch(authChecked, value => {
          if (value) {
            stop();
            resolve();
          }
        });
        setTimeout(() => {
          stop();
          resolve();
        }, 8000);
      });
    } else {
      await checkAuth({ light: true });
    }
    if (!isLoggedIn.value) {
      openLoginModal();
      return false;
    }
  }
  return true;
}

/* ---------------------- 交互 ---------------------- */

async function onAreaChange(value) {
  if (!(await ensureSession())) return;
  await selectArea(value);
  await queryDay(selectedDay.value);
}

async function onBuildingChange(value) {
  if (!(await ensureSession())) return;
  selectBuilding(value);
  await queryDay(selectedDay.value);
}

async function onWeekChange(value) {
  if (!(await ensureSession())) return;
  selectWeek(value);
  await queryDay(selectedDay.value);
}

async function onDayChange(value) {
  if (!(await ensureSession())) return;
  selectDay(value);
  await queryDay(value);
}

async function ensureDaySchedule(force = false) {
  if (!selectedBuilding.value || !selectedWeek.value) return;
  if (!(await ensureSession())) return;
  if (force) await refreshDay();
  else await queryDay(selectedDay.value);
}

async function backToNow() {
  if (!(await ensureSession())) return;
  const week = Number(currentWeek?.value) || selectedWeek.value;
  // 当前教学周不在教务可选范围内时不改周次，只回到今天
  if (!weeks.value.length || weeks.value.some(item => item.id === week)) {
    if (week !== selectedWeek.value) selectWeek(week);
  }
  const day = todayWeekday();
  if (day !== selectedDay.value) selectDay(day);
  await ensureDaySchedule(false);
}

async function loadWeekChecked() {
  if (!(await ensureSession())) return;
  await loadWeek();
}

/** 设置 / 取消默认教学楼 */
function toggleDefaultBuilding() {
  if (!selectedArea.value || !selectedBuilding.value) return;
  if (isCurrentDefaultBuilding.value) {
    clearDefaultBuilding();
    showToast({ title: '已取消默认教学楼', type: 'info' });
    return;
  }
  setDefaultBuilding({
    areaId: selectedArea.value,
    buildingId: selectedBuilding.value,
    name: selectedBuildingName.value
  });
  showToast({
    title: '已设为默认教学楼',
    message: `${selectedBuildingName.value} · 下次进入自动选中`,
    type: 'success'
  });
}

/* ---------------------- 矩阵渲染 ---------------------- */

const visibleLimit = ref(60);
watch([selectedBuilding, selectedWeek, selectedDay], () => {
  visibleLimit.value = 60;
});

const visibleRooms = computed(() => summaryRooms.value.slice(0, visibleLimit.value));
const hasMoreRooms = computed(() => summaryRooms.value.length > visibleLimit.value);

function showMoreRooms() {
  visibleLimit.value += 60;
}

const TYPE_DOT_CLASS = {
  course: 'bg-rose-500',
  exam: 'bg-amber-500',
  other: 'bg-sky-500',
  occupied: 'bg-[var(--app-color-on-surface-muted)]'
};

function typeDotClass(type) {
  return TYPE_DOT_CLASS[type] || TYPE_DOT_CLASS.occupied;
}

function occupancyAt(room, period) {
  return (room.occupancy || []).find(
    item => item.day === selectedDay.value && item.start === period
  ) || null;
}

function cellClass(room, period) {
  return occupancyAt(room, period)
    ? 'bg-[var(--md-sys-color-surface-container-high)] hover:bg-[var(--app-color-on-surface-muted)]/25'
    : 'bg-[var(--app-color-success-container)] hover:bg-[var(--app-color-success-border)]';
}

/** 上午(1-4) / 下午(5-8) / 晚上(9-12) 的分组竖线 */
function groupSeparatorClass(period) {
  return period === 5 || period === 9
    ? 'border-l-2 border-l-[var(--md-sys-color-outline-variant)]'
    : '';
}

/** 移动端卡片内的分组留白（替代边框竖线） */
function mobileGroupClass(period) {
  return period === 5 || period === 9 ? 'ml-1' : '';
}

function cellLabel(room, period) {
  const item = occupancyAt(room, period);
  const base = `${room.name} 第${period}节`;
  if (!item) return `${base} 空闲`;
  const type = OCCUPANCY_TYPE_LABELS[item.type] || '占用';
  return item.reason ? `${base} ${type}（${item.reason}）` : `${base} ${type}`;
}

/* ---------------------- 空闲列表 ---------------------- */

const summaryQuery = ref('');
const onlyWithFree = ref(false);
const minSpan = ref(2);
const expandedRoom = ref('');
function toggleSlots(room) {
  const key = room.id || room.name;
  expandedRoom.value = expandedRoom.value === key ? '' : key;
}
watch([summaryQuery, minSpan, onlyWithFree, selectedBuilding, selectedWeek, selectedDay, weekLoaded], () => { expandedRoom.value = ''; });
const highlightRoomId = ref('');
let highlightTimer = null;

const filteredSummary = computed(() => {
  const keyword = summaryQuery.value.trim();
  return summaryRooms.value
    .filter(room => {
      if (!keyword) return true;
      return room.name.includes(keyword) || (room.roomType || '').includes(keyword);
    })
    .map(room => {
      const slots = room.freeSlots.filter(slot => slot.span >= minSpan.value);
      return {
        ...room,
        longestSlot: room.freeSlots.reduce((longest, slot) => Math.max(longest, slot.span), 0),
        visibleSlotLabels: slots.map(formatSlot)
      };
    })
    .filter(room => !onlyWithFree.value || room.visibleSlotLabels.length > 0);
});

function focusRoom(room) {
  const key = room.id || room.name;
  highlightRoomId.value = key;
  if (highlightTimer) clearTimeout(highlightTimer);
  highlightTimer = setTimeout(() => {
    highlightRoomId.value = '';
  }, 1600);
}

/* ---------------------- 生命周期 ---------------------- */

async function boot() {
  if (!isLoggedIn.value) return;
  if (!(await ensureSession())) return;
  await init();
  if (!error.value && selectedBuilding.value) {
    await queryDay(selectedDay.value);
  }
}

onMounted(boot);

watch(isLoggedIn, value => {
  if (value) boot();
});
</script>
