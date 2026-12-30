<template>
  <div class="space-y-6 pb-24">
    <!-- 顶部状态卡片 -->
    <UiCard
      title="选课中心"
      :subtitle="headerSubtitle"
    >
      <div class="flex flex-wrap items-center gap-2.5">
        <UiButton size="sm" variant="primary" :loading="loading" @click="loadAll">
          刷新选课状态
        </UiButton>
        <UiButton
          v-if="meta?.state === 'open'"
          size="sm"
          variant="outline"
          :loading="refreshingCap"
          :disabled="capCooldown > 0"
          @click="refreshCapacity"
        >
          {{ capCooldown > 0 ? `刷新余量 (${capCooldown}s)` : '刷新余量' }}
        </UiButton>
        <a
          :href="entryHref"
          target="_blank"
          rel="noopener noreferrer"
          class="inline-flex items-center gap-1.5 h-8 px-3 rounded-full text-[12.5px] font-medium border border-[var(--app-color-outline-hairline)] text-[var(--md-sys-color-on-surface-variant)] hover:bg-[var(--md-sys-color-surface-container-high)] transition-colors"
        >
          <Icon name="external-link" customClass="w-3.5 h-3.5" />
          教务原站打开
        </a>
        <span
          v-if="meta?.state === 'open' && remainingSec > 0"
          class="ml-auto text-[12px] num-tabular text-[var(--app-color-on-surface-muted)]"
        >
          原站会话参考：{{ formatCountdown(remainingSec) }}
        </span>
      </div>

      <!-- 状态提示条 -->
      <div
        v-if="meta?.state === 'timeout'"
        role="alert"
        class="mt-4 px-4 py-3.5 rounded-[var(--md-sys-shape-corner-medium)] border border-red-500/35 bg-red-500/10 text-[13px] text-red-800 dark:text-red-200 leading-relaxed"
      >
        <div class="font-semibold">选课通道暂不可用（超时或并发上限）</div>
        <div class="mt-0.5">{{ meta.message || '选课超时或者达到最大在线人数！' }}</div>
        <div class="mt-1 text-[12px] opacity-80">请点击「刷新选课状态」重新经教务模块入口进入，或直接打开教务原站。</div>
      </div>

      <div
        v-if="meta?.state === 'closed'"
        role="status"
        class="mt-4 px-4 py-3.5 rounded-[var(--md-sys-shape-corner-medium)] border border-amber-500/35 bg-amber-500/10 text-[13px] text-amber-800 dark:text-amber-200 leading-relaxed"
      >
        <div class="font-semibold">当前选课通道未开放</div>
        <div class="mt-0.5">{{ meta.message || '现在不能选课！' }}</div>
        <div class="mt-1 text-[12px] opacity-80">你仍可切换到「全校开课」查看开课目录，或点击「刷新选课状态」重新检查窗口。</div>
      </div>

      <div
        v-if="meta?.state === 'open' && messages"
        class="mt-4 flex flex-wrap gap-2 text-[12px]"
      >
        <UiBadge variant="success" size="sm">开放中</UiBadge>
        <UiBadge variant="outline" size="sm">{{ meta.crossCampusAllowed ? '允许跨校区' : '禁止跨校区' }}</UiBadge>
        <UiBadge v-for="(lim, i) in messages.limits" :key="i" variant="outline" size="sm">
          {{ lim.courseProperty }}
          <template v-if="lim.creditMax !== null"> ≤ {{ lim.creditMax }} 学分</template>
          <template v-if="lim.amountMax !== null"> / ≤ {{ lim.amountMax }} 门</template>
        </UiBadge>
        <UiBadge v-if="messages.ruleMemo" variant="outline" size="sm">{{ messages.ruleMemo }}</UiBadge>
      </div>

      <div
        v-if="banner"
        role="status"
        class="mt-3 px-4 py-2.5 rounded-[var(--md-sys-shape-corner-medium)] border border-[var(--app-color-primary-border)] bg-[var(--app-color-primary-soft)] text-[13px] text-[var(--md-sys-color-primary)]"
      >
        {{ banner }}
      </div>
      <div
        v-if="error"
        role="alert"
        class="mt-3 px-4 py-2.5 rounded-[var(--md-sys-shape-corner-medium)] border border-[var(--app-color-danger-border)] bg-[var(--app-color-danger-container)] text-[13px] text-[var(--app-color-danger)]"
      >
        {{ error }}
      </div>
    </UiCard>

    <!-- Tab 栏 -->
    <div class="flex flex-wrap gap-2">
      <button
        v-for="tab in tabs"
        :key="tab.id"
        type="button"
        @click="activeTab = tab.id"
        :class="[
          'h-9 px-4 rounded-full text-[13px] font-medium transition-colors cursor-pointer',
          activeTab === tab.id
            ? 'bg-[var(--md-sys-color-secondary-container)] text-[var(--md-sys-color-on-secondary-container)]'
            : 'bg-[var(--md-sys-color-surface-container-low)] text-[var(--md-sys-color-on-surface-variant)] hover:bg-[var(--md-sys-color-surface-container-high)]'
        ]"
      >
        {{ tab.label }}
      </button>
    </div>

    <!-- 待选课程 -->
    <template v-if="activeTab === 'available'">
      <UiCard v-if="meta?.state === 'open'" bodyClass="p-4 space-y-3">
        <div class="flex flex-wrap items-center gap-2">
          <input
            v-model="keyword"
            type="search"
            placeholder="搜索课程名、课程号、教师、别名..."
            class="h-9 flex-1 min-w-[200px] px-3 rounded-full border border-[var(--app-color-outline-hairline)] bg-[var(--md-sys-color-surface)] text-[13px] text-[var(--md-sys-color-on-surface)] outline-none focus:border-[var(--md-sys-color-primary)]"
          />
          <button
            v-for="grp in ['全部', 'A', 'B', 'C', 'D', 'E']"
            :key="grp"
            type="button"
            @click="groupFilter = grp"
            :class="[
              'h-8 px-3 rounded-full text-[12px] font-medium cursor-pointer transition-colors',
              groupFilter === grp
                ? 'bg-[var(--md-sys-color-primary)] text-[var(--md-sys-color-on-primary)]'
                : 'bg-[var(--md-sys-color-surface-container-high)] text-[var(--md-sys-color-on-surface-variant)]'
            ]"
          >
            {{ grp === '全部' ? '全部课组' : `${grp} 类` }}
          </button>
        </div>
        <div class="flex flex-wrap items-center gap-4 text-[12.5px] text-[var(--md-sys-color-on-surface-variant)]">
          <label class="inline-flex items-center gap-1.5 cursor-pointer">
            <input type="checkbox" v-model="openOnly" /> 仅看有余量
          </label>
          <label class="inline-flex items-center gap-1.5 cursor-pointer">
            <input type="checkbox" v-model="hideConflict" /> 隐藏时间冲突
          </label>
          <label class="inline-flex items-center gap-1.5 cursor-pointer">
            <input type="checkbox" v-model="includeTaken" /> 显示已修/已选
          </label>
          <span class="ml-auto num-tabular">共 {{ filteredCourses.length }} / {{ allCandidates.length }} 门</span>
        </div>
      </UiCard>

      <UiCard bodyClass="p-0">
        <p v-if="meta?.state !== 'open'" class="px-6 py-10 text-center text-[13px] text-[var(--app-color-on-surface-muted)]">
          当前选课未开放，请切换「全校开课」浏览课程目录。
        </p>
        <p v-else-if="!filteredCourses.length && !loading" class="px-6 py-10 text-center text-[13px] text-[var(--app-color-on-surface-muted)]">
          当前筛选条件下没有可选课程。
        </p>
        <div v-else class="divide-y divide-[var(--app-color-outline-hairline)]">
          <div
            v-for="course in filteredCourses"
            :key="course.epid"
            class="px-5 py-3.5 flex flex-col sm:flex-row sm:items-center gap-3 hover:bg-[var(--md-sys-color-surface-container-low)]/60 transition-colors"
          >
            <div class="min-w-0 flex-1 space-y-1">
              <div class="flex flex-wrap items-center gap-2">
                <span class="text-[14px] font-semibold text-[var(--md-sys-color-on-surface)]">{{ course.coursename }}</span>
                <UiBadge v-if="groupLetterOf(course.schedulegroupname)" size="sm" variant="outline">
                  {{ groupLetterOf(course.schedulegroupname) }} 类
                </UiBadge>
                <UiBadge size="sm" variant="outline">{{ course.credit }} 学分</UiBadge>
                <UiBadge v-if="course.isOnline" size="sm" variant="outline">网络</UiBadge>
                <UiBadge v-if="course.alreadyTaken" size="sm" variant="outline">已修</UiBadge>
                <UiBadge v-if="conflictMap.get(course.epid)?.length" size="sm" variant="warning">
                  冲突 {{ conflictMap.get(course.epid).length }} 处
                </UiBadge>
              </div>
              <div class="text-[12px] text-[var(--app-color-on-surface-muted)] flex flex-wrap gap-x-3 gap-y-0.5">
                <span class="num-tabular">{{ course.pcourseid }} · 序{{ course.cseq }}</span>
                <span>{{ course.teachers?.join('、') || course.teachernames || '教师待定' }}</span>
                <span>{{ course.aname }}</span>
                <span v-if="course.alias">{{ course.alias }}</span>
              </div>
              <div v-if="course.arrangements?.length" class="text-[12px] text-[var(--md-sys-color-on-surface-variant)]">
                {{ formatArrangements(course.arrangements) }}
              </div>
              <div v-if="conflictMap.get(course.epid)?.length" class="text-[11.5px] text-amber-700 dark:text-amber-300">
                冲突：{{ conflictMap.get(course.epid).map(c => `${c.otherName}(周${c.day}第${c.sectionIndex}节)`).join('、') }}
              </div>
            </div>
            <div class="flex items-center gap-3 shrink-0">
              <div class="text-right min-w-[72px]">
                <template v-if="capMap.has(String(course.epid))">
                  <div
                    :class="[
                      'text-[13px] font-semibold num-tabular',
                      capMap.get(String(course.epid)).remainCapability > 0
                        ? 'text-emerald-600 dark:text-emerald-400'
                        : 'text-[var(--app-color-on-surface-muted)]'
                    ]"
                  >
                    余 {{ capMap.get(String(course.epid)).remainCapability }}
                  </div>
                  <div class="text-[11px] num-tabular text-[var(--app-color-on-surface-muted)]">
                    {{ capMap.get(String(course.epid)).amount }} / {{ capMap.get(String(course.epid)).courseCapability }}
                  </div>
                </template>
                <div v-else class="text-[11.5px] text-[var(--app-color-on-surface-muted)]">未排课/未开</div>
              </div>
              <UiButton
                size="sm"
                :variant="isStaged(course.epid) ? 'secondary' : 'outline'"
                :disabled="!meta.canAdd || course.alreadyTaken"
                @click="toggleStage(course)"
              >
                {{ isStaged(course.epid) ? '已暂存' : '加入暂存' }}
              </UiButton>
            </div>
          </div>
        </div>
      </UiCard>
    </template>

    <!-- 已选课程 -->
    <UiCard v-else-if="activeTab === 'selected'" title="已选课程" bodyClass="p-0">
      <p v-if="!finished.courses?.length" class="px-6 py-10 text-center text-[13px] text-[var(--app-color-on-surface-muted)]">
        当前暂无已选课程记录。
      </p>
      <div v-else class="divide-y divide-[var(--app-color-outline-hairline)]">
        <div
          v-for="item in finished.courses"
          :key="item.epid"
          class="px-5 py-3.5 flex items-center gap-3"
        >
          <div class="min-w-0 flex-1">
            <div class="text-[14px] font-semibold text-[var(--md-sys-color-on-surface)]">{{ item.coursename }}</div>
            <div class="text-[12px] text-[var(--app-color-on-surface-muted)] mt-0.5">
              {{ item.pcourseid }} · {{ item.courseprop }} · {{ item.credit }} 学分
            </div>
          </div>
          <UiButton
            v-if="item.canDrop"
            size="sm"
            variant="danger"
            @click="confirmDrop(item)"
          >
            退课
          </UiButton>
          <UiBadge v-else size="sm" variant="outline">{{ item.dropLockReason || '不可退' }}</UiBadge>
        </div>
      </div>
    </UiCard>

    <!-- 课组与规则 -->
    <div v-else-if="activeTab === 'stats'" class="space-y-4">
      <UiCard title="通识任选修读情况" :subtitle="groupMemo">
        <p v-if="!courseStats.length && !groupStats.length" class="text-[13px] text-[var(--app-color-on-surface-muted)]">
          暂无课组统计数据。
        </p>
        <div v-else class="grid grid-cols-1 md:grid-cols-2 gap-3">
          <div
            v-for="stat in courseStats"
            :key="stat.courseGroupId"
            class="p-3.5 rounded-[var(--md-sys-shape-corner-medium)] border border-[var(--app-color-outline-hairline)] bg-[var(--md-sys-color-surface-container-low)]"
          >
            <div class="text-[13px] font-medium text-[var(--md-sys-color-on-surface)]">{{ stat.courseGroupName }}</div>
            <div class="mt-1.5 text-[12px] num-tabular text-[var(--app-color-on-surface-muted)]">
              已过 {{ stat.passedCredit }} 学分 / {{ stat.passedAmount }} 门 · 要求 {{ stat.reqCredit }} 学分 / {{ stat.reqAmount }} 门
            </div>
          </div>
        </div>
      </UiCard>
      <UiCard v-if="messages?.controlNotes?.length" title="选课控制说明">
        <ul class="space-y-1.5 text-[13px] text-[var(--md-sys-color-on-surface-variant)]">
          <li v-for="(note, i) in messages.controlNotes" :key="i">
            <span class="font-medium text-[var(--md-sys-color-on-surface)]">{{ note.courseProperty }}：</span>{{ note.remark }}
          </li>
        </ul>
      </UiCard>
    </div>

    <!-- 全校开课检索 -->
    <UiCard v-else-if="activeTab === 'catalog'" title="全校开课查询" :subtitle="catalog.title || '只读检索'">
      <div class="flex flex-wrap gap-2 mb-4">
        <select
          v-model="catalogDep"
          aria-label="开课院系"
          class="h-9 px-3 rounded-full border border-[var(--app-color-outline-hairline)] bg-[var(--md-sys-color-surface)] text-[13px]"
        >
          <option v-for="d in catalog.departments" :key="d.value" :value="d.value">{{ d.label }}</option>
        </select>
        <input
          v-model="catalogQuery"
          aria-label="课程号或课程名"
          type="search"
          placeholder="课程号或课程名"
          class="h-9 flex-1 min-w-[160px] px-3 rounded-full border border-[var(--app-color-outline-hairline)] bg-[var(--md-sys-color-surface)] text-[13px]"
          @keyup.enter="searchCatalog(1)"
        />
        <UiButton size="sm" variant="primary" :loading="sameCatalogSearchPending" @click="searchCatalog(1)">查询</UiButton>
      </div>
      <div aria-live="polite" class="mb-2 text-[13px] text-[var(--md-sys-color-on-surface-variant)]">
        <span v-if="pendingCatalog">正在查询…</span>
        <span v-else-if="catalogCriteria && catalog.items.length">{{ catalogResultLabel }}</span>
      </div>
      <p v-if="catalogError" role="alert" class="mb-3 text-[13px] text-[var(--md-sys-color-error)]">
        {{ catalogError }}<span v-if="catalog.items.length">。下方保留上一次查询的结果。</span>
      </p>
      <p v-else-if="catalogCriteria && !pendingCatalog && !catalog.items.length" class="py-6 text-center text-[13px] text-[var(--md-sys-color-on-surface-variant)]">没有符合条件的开课记录</p>
      <div v-if="catalog.items.length" class="divide-y divide-[var(--app-color-outline-hairline)]">
        <div v-for="(it, idx) in catalog.items" :key="idx" class="py-2.5 flex items-center justify-between gap-3 text-[13px]">
          <div class="min-w-0">
            <div class="font-medium text-[var(--md-sys-color-on-surface)]">{{ it.courseName }} <span class="text-[12px] text-[var(--app-color-on-surface-muted)]">({{ it.courseCode }}·{{ it.seq }})</span></div>
            <div class="text-[12px] text-[var(--app-color-on-surface-muted)]">{{ it.department }} · {{ it.campus }} · {{ it.property }} · {{ it.credit }}学分</div>
          </div>
          <div class="text-[12px] num-tabular shrink-0 text-[var(--md-sys-color-on-surface-variant)]">{{ it.amount }} / {{ it.capacity }}</div>
        </div>
      </div>
      <div v-if="catalog.totalPages > 1" class="mt-4 flex items-center justify-end gap-2 text-[12.5px]">
        <UiButton size="sm" variant="outline" :disabled="!!pendingCatalog || catalog.page <= 1" @click="searchCatalog(catalog.page - 1, catalogCriteria)">上一页</UiButton>
        <span class="num-tabular">{{ catalog.page }} / {{ catalog.totalPages }}（共 {{ catalog.total }} 条）</span>
        <UiButton size="sm" variant="outline" :disabled="!!pendingCatalog || catalog.page >= catalog.totalPages" @click="searchCatalog(catalog.page + 1, catalogCriteria)">下一页</UiButton>
      </div>
    </UiCard>

    <!-- 底部暂存栏 -->
    <div
      v-if="staged.length"
      class="fixed bottom-4 left-1/2 -translate-x-1/2 z-40 flex items-center gap-3 px-4 py-2.5 rounded-full bg-[var(--md-sys-color-inverse-surface)] text-[var(--md-sys-color-inverse-on-surface)] shadow-lg"
    >
      <span class="text-[13px] font-medium">已暂存 {{ staged.length }} / {{ meta?.batchMaxNum || 1 }} 门</span>
      <UiButton size="sm" variant="primary" @click="openSubmitModal">核对并提交</UiButton>
      <button type="button" class="text-[12px] opacity-80 hover:opacity-100 cursor-pointer" @click="staged = []">清空</button>
    </div>

    <!-- 提交确认 + 验证码弹窗 -->
    <div
      v-if="submitModalOpen"
      class="fixed inset-0 z-50 flex items-center justify-center bg-black/45 p-4"
      @click.self="submitModalOpen = false"
    >
      <div class="w-full max-w-md rounded-[var(--md-sys-shape-corner-extra-large)] bg-[var(--md-sys-color-surface)] p-6 space-y-4 shadow-xl">
        <h3 class="text-[16px] font-semibold text-[var(--md-sys-color-on-surface)]">确认提交选课</h3>
        <div class="space-y-1.5 text-[13px]">
          <div v-for="c in staged" :key="c.epid" class="flex justify-between gap-2">
            <span class="font-medium truncate">{{ c.coursename }}</span>
            <span class="text-[var(--app-color-on-surface-muted)] shrink-0">{{ c.credit }} 学分</span>
          </div>
        </div>
        <div v-if="meta?.captchaRequired" class="space-y-2">
          <div class="flex items-center gap-3">
            <img v-if="captchaUrl" :src="captchaUrl" alt="选课验证码" class="h-10 rounded cursor-pointer border" @click="reloadCaptcha" />
            <UiButton size="sm" variant="outline" @click="reloadCaptcha">换一张</UiButton>
          </div>
          <input
            v-model="captchaInput"
            maxlength="6"
            placeholder="请输入图中验证码"
            class="w-full h-9 px-3 rounded-lg border border-[var(--app-color-outline-hairline)] bg-[var(--md-sys-color-surface)] text-[13px]"
          />
        </div>
        <div class="flex justify-end gap-2">
          <UiButton size="sm" variant="outline" @click="submitModalOpen = false">取消</UiButton>
          <UiButton size="sm" variant="primary" :loading="submitting" @click="confirmSubmit">单次提交</UiButton>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, onUnmounted, ref } from 'vue';
import UiCard from '@/components/ui/UiCard.vue';
import UiButton from '@/components/ui/UiButton.vue';
import UiBadge from '@/components/ui/UiBadge.vue';
import Icon from '@/components/icons/Icon.vue';
import { useAcademicData } from '@/composables/useAcademicData.js';
import {
  detectCourseConflicts,
  electiveEntryUrl,
  fetchElectiveCapacities,
  fetchElectiveCaptchaDataUrl,
  fetchElectiveCatalog,
  fetchElectiveDataset,
  fetchElectiveOverview,
  filterElectiveCourses,
  groupLetterOf,
  submitElectiveAdd,
  submitElectiveDrop
} from '@/services/academic/elective.js';

const { timetable } = useAcademicData();
const entryHref = computed(() => electiveEntryUrl());

const loading = ref(false);
const refreshingCap = ref(false);
const capCooldown = ref(0);
const error = ref('');
const banner = ref('');
const activeTab = ref('available');

const meta = ref(null);
const messages = ref(null);
const finished = ref({ courses: [], visibleMap: {} });
const selectedCids = ref(new Set());
const groupStats = ref([]);
const groupMemo = ref('');
const courseStats = ref([]);
const dataset = ref(null);
const capMap = ref(new Map());

const keyword = ref('');
const groupFilter = ref('全部');
const openOnly = ref(false);
const hideConflict = ref(false);
const includeTaken = ref(false);

const staged = ref([]);
const submitModalOpen = ref(false);
const captchaUrl = ref('');
const captchaInput = ref('');
const submitting = ref(false);

const catalog = ref({ title: '', departments: [], items: [], total: 0, page: 1, totalPages: 1 });
const catalogDep = ref('1');
const catalogQuery = ref('');
// The draft inputs can change before the next search; pagination belongs to the visible result.
const catalogCriteria = ref(null);
const pendingCatalog = ref(null);
const catalogError = ref('');
let catalogRequestId = 0;
const sameCatalogSearchPending = computed(() => pendingCatalog.value?.page === 1
  && pendingCatalog.value.depId === catalogDep.value && pendingCatalog.value.keyword === catalogQuery.value.trim());
const catalogResultLabel = computed(() => {
  const { depId, keyword } = catalogCriteria.value;
  const department = catalog.value.departments.find(d => d.value === depId)?.label;
  return [department, keyword && '「' + keyword + '」', '共 ' + catalog.value.total + ' 条'].filter(Boolean).join(' · ');
});

const remainingSec = ref(0);
let timer = null;

const tabs = computed(() => [
  { id: 'available', label: '待选课程' },
  { id: 'selected', label: `已选课程 (${finished.value.courses?.length || 0})` },
  { id: 'stats', label: '课组与规则' },
  { id: 'catalog', label: '全校开课' }
]);

const headerSubtitle = computed(() => {
  if (!meta.value) return '支持开窗实时选课预检与闭窗态提示';
  if (meta.value.state === 'timeout') return '选课会话超时或并发已满';
  if (meta.value.state === 'closed') return '当前不在选课时间窗口内';
  if (messages.value?.startTime && messages.value?.endTime) {
    return `${messages.value.startTime} ~ ${messages.value.endTime}`;
  }
  return '选课窗口开放中';
});

const activeProp = computed(() => meta.value?.openTabs?.[0]?.prop ?? 2);
const activeSgid = computed(() => meta.value?.openTabs?.[0]?.sgid ?? '');

const allCandidates = computed(() => {
  if (!meta.value || meta.value.state !== 'open' || !dataset.value) return [];
  return filterElectiveCourses(dataset.value, meta.value, activeProp.value, activeSgid.value, selectedCids.value, includeTaken.value);
});

const timetableCells = computed(() => timetable?.value?.cells || []);

const conflictMap = computed(() => {
  const m = new Map();
  for (const c of allCandidates.value) {
    m.set(c.epid, detectCourseConflicts(c, timetableCells.value, staged.value));
  }
  return m;
});

const filteredCourses = computed(() => {
  const kw = keyword.value.trim().toLowerCase();
  return allCandidates.value.filter((c) => {
    if (groupFilter.value !== '全部' && groupLetterOf(c.schedulegroupname) !== groupFilter.value) return false;
    if (openOnly.value) {
      const cap = capMap.value.get(String(c.epid));
      if (!cap || cap.remainCapability <= 0) return false;
    }
    if (hideConflict.value && (conflictMap.value.get(c.epid)?.length || 0) > 0) return false;
    if (kw) {
      const hay = `${c.coursename} ${c.pcourseid} ${c.teachernames} ${c.alias} ${(c.teachers || []).join(' ')}`.toLowerCase();
      if (!hay.includes(kw)) return false;
    }
    return true;
  });
});

function formatArrangements(arrs) {
  return (arrs || [])
    .map((a) => [a.hname, a.weeks, a.sectionname, a.rname].filter(Boolean).join(' '))
    .filter(Boolean)
    .join(' / ');
}

function formatCountdown(sec) {
  const m = Math.floor(sec / 60);
  const s = sec % 60;
  return `${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`;
}

function isStaged(epid) {
  return staged.value.some((x) => String(x.epid) === String(epid));
}

function toggleStage(course) {
  error.value = '';
  if (isStaged(course.epid)) {
    staged.value = staged.value.filter((x) => String(x.epid) !== String(course.epid));
    return;
  }
  const maxN = meta.value?.batchMaxNum || 1;
  if (staged.value.length >= maxN) {
    error.value = `超过单次批量选课上限（最多 ${maxN} 门）`;
    return;
  }
  staged.value = [...staged.value, course];
}

async function loadAll() {
  loading.value = true;
  error.value = '';
  banner.value = '';
  try {
    const ov = await fetchElectiveOverview();
    meta.value = ov.meta;
    messages.value = ov.messages;
    finished.value = ov.finished;
    selectedCids.value = ov.selectedCids;
    groupStats.value = ov.groupStats;
    groupMemo.value = ov.groupMemo;
    courseStats.value = ov.courseStats;
    if (ov.meta.state === 'open') {
      remainingSec.value = Math.round((ov.meta.timeoutMinutes || 5) * 60);
      dataset.value = await fetchElectiveDataset(ov.meta);
      await refreshCapacity(true);
    } else if (ov.meta.state === 'closed') {
      activeTab.value = 'catalog';
      await searchCatalog(1);
    }
  } catch (err) {
    error.value = err?.message || '加载选课信息失败';
  } finally {
    loading.value = false;
  }
}

async function refreshCapacity(skipCooldown = false) {
  if (!skipCooldown && capCooldown.value > 0) return;
  const epids = allCandidates.value.map((c) => c.epid);
  if (!epids.length) return;
  refreshingCap.value = true;
  try {
    capMap.value = await fetchElectiveCapacities(epids);
    if (!skipCooldown) {
      capCooldown.value = 5;
      banner.value = `已刷新实时余量（返回 ${capMap.value.size} / ${epids.length} 门）`;
    }
  } catch (err) {
    error.value = err?.message || '刷新余量失败';
  } finally {
    refreshingCap.value = false;
  }
}

async function searchCatalog(page = 1, criteria = null) {
  const { depId, keyword } = criteria ?? { depId: catalogDep.value, keyword: catalogQuery.value.trim() };
  const current = pendingCatalog.value;
  if (current && current.page === page && current.depId === depId && current.keyword === keyword) return;
  const requestId = ++catalogRequestId;
  pendingCatalog.value = { depId, keyword, page };
  catalogError.value = '';
  try {
    const result = await fetchElectiveCatalog({ depId, keyword, page });
    if (requestId !== catalogRequestId) return;
    catalog.value = result;
    catalogCriteria.value = { depId, keyword };
    if (!catalogDep.value && result.departments.length) catalogDep.value = result.departments[0].value;
  } catch (err) {
    if (requestId === catalogRequestId) catalogError.value = err?.message || '查询全校开课失败';
  } finally {
    if (requestId === catalogRequestId) pendingCatalog.value = null;
  }
}

async function reloadCaptcha() {
  try {
    captchaUrl.value = await fetchElectiveCaptchaDataUrl();
  } catch (err) {
    error.value = err?.message || '验证码加载失败';
  }
}

async function openSubmitModal() {
  captchaInput.value = '';
  submitModalOpen.value = true;
  if (meta.value?.captchaRequired) await reloadCaptcha();
}

async function confirmSubmit() {
  if (meta.value?.captchaRequired && !captchaInput.value.trim()) {
    error.value = '请输入验证码';
    return;
  }
  submitting.value = true;
  error.value = '';
  try {
    const res = await submitElectiveAdd(
      staged.value.map((c) => c.epid),
      captchaInput.value,
      meta.value?.captchaRequired
    );
    submitModalOpen.value = false;
    if (res.items.length) {
      banner.value = res.items.map((it) => `${it.coursename || it.epid}：${it.message || (it.status === 0 ? '成功' : '失败')}`).join('；');
    } else {
      banner.value = res.message || (res.status === 0 ? '选课已提交' : '选课失败');
    }
    if (res.status === 0) {
      staged.value = [];
      await loadAll();
    }
  } catch (err) {
    error.value = err?.message || '选课提交失败';
  } finally {
    submitting.value = false;
  }
}

async function confirmDrop(item) {
  if (!window.confirm(`确定退选「${item.coursename}」吗？该操作会真实修改教务数据。`)) return;
  try {
    const res = await submitElectiveDrop(item.epid, item.scoreid);
    banner.value = res.message || (res.status === 0 ? '退课成功' : '退课失败');
    if (res.status === 0) await loadAll();
  } catch (err) {
    error.value = err?.message || '退课失败';
  }
}

onMounted(() => {
  loadAll();
  timer = window.setInterval(() => {
    if (remainingSec.value > 0) remainingSec.value -= 1;
    if (capCooldown.value > 0) capCooldown.value -= 1;
  }, 1000);
});

onUnmounted(() => {
  ++catalogRequestId;
  if (timer) window.clearInterval(timer);
});
</script>
