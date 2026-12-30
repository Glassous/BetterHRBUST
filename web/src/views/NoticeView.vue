<template>
  <div class="space-y-6">
    <div class="grid grid-cols-1 lg:grid-cols-3 gap-5 sm:gap-6 items-start">
      <!-- 教学运行公告列表 -->
      <div class="lg:col-span-2">
        <UiCard :title="t('notice.cardTitle')" bodyClass="p-0">
          <template #header-action>
            <div class="flex items-center gap-2.5">
              <span class="text-[13px] text-[var(--app-color-on-surface-muted)] hidden sm:inline">{{ t('notice.weekFilterLabel') }}</span>
              <UiSelect
                v-model="selectedWeek"
                :items="weekItems"
                :aria-label="t('notice.weekFilterAria')"
                size="sm"
                custom-class="min-w-[9rem]"
                @change="fetchNotices"
              />
            </div>
          </template>

          <p v-if="cacheDate" class="px-5 py-2 text-xs text-[var(--md-sys-color-on-surface-variant)]">{{ t('notice.cacheBanner', { date: cacheDate }) }}</p>
          <div v-if="loading" class="py-12 text-center text-[13px] text-[var(--app-color-on-surface-muted)]">
            <UiLoadingIndicator size="md" customClass="mx-auto mb-2.5 text-[var(--md-sys-color-primary)]" />
            {{ t('notice.loading') }}
          </div>

          <div v-else-if="loadFailed" class="py-10 px-6 text-center text-[13px] text-[var(--app-color-on-surface-muted)] space-y-3">
            <p>{{ t('notice.loadFailed') }}</p>
            <UiButton variant="outline" size="sm" @click="fetchNotices">{{ t('common.reload') }}</UiButton>
          </div>

          <div v-else-if="notices.length === 0" class="py-12 px-6 text-center text-[13px] text-[var(--app-color-on-surface-muted)]">
            {{ t('notice.empty') }}
          </div>

          <div v-else class="divide-y divide-[var(--app-color-outline-hairline)]">
            <button
              v-for="(n, idx) in notices"
              :key="idx"
              type="button"
              class="w-full text-left px-5 sm:px-6 py-4 flex items-start justify-between gap-4 hover:bg-[var(--md-sys-color-surface-container-low)]/55 cursor-pointer transition-colors group"
              @click="readNotice(n)"
            >
              <div class="min-w-0 flex-1">
                <div class="flex items-center gap-2.5 mb-1.5">
                  <UiBadge size="sm" variant="default">{{ t('notice.badge') }}</UiBadge>
                  <span v-if="n.date" class="text-[13px] text-[var(--app-color-on-surface-muted)] font-mono num-tabular">{{ n.date }}</span>
                </div>
                <h4 class="text-[15px] font-medium text-[var(--md-sys-color-on-surface)] group-hover:text-[var(--md-sys-color-primary)] transition-colors line-clamp-2 leading-relaxed">
                  {{ n.title }}
                </h4>
              </div>
              <span class="inline-flex items-center gap-1 text-[13px] font-medium text-[var(--md-sys-color-primary)] shrink-0 pt-0.5">
                <span>{{ t('common.details') }}</span>
                <Icon name="chevron-right" customClass="w-3.5 h-3.5 group-hover:translate-x-0.5 transition-transform" />
              </span>
            </button>
          </div>
        </UiCard>
      </div>

      <!-- 校历关键周次节点 -->
      <div>
        <UiCard :title="t('notice.calendarTitle')">
          <div class="space-y-4 text-[13px]">
            <a
              :href="calendarSource"
              target="_blank"
              rel="noopener noreferrer"
              class="inline-flex items-center gap-1.5 text-[var(--md-sys-color-primary)] hover:underline font-medium"
            >
              <span>{{ t('notice.officialCalendar') }}</span>
              <Icon name="external-link" customClass="w-3.5 h-3.5" />
            </a>

            <div class="space-y-5 pt-1.5">
              <div
                v-for="m in milestones"
                :key="m.title"
                class="relative pl-5 border-l-2"
                :class="m.isPassed ? 'border-[var(--md-sys-color-primary)]' : 'border-[var(--md-sys-color-outline-variant)]'"
              >
                <div
                  class="absolute -left-[6px] top-1.5 w-2.5 h-2.5 rounded-full transition-colors"
                  :class="m.isPassed ? 'bg-[var(--md-sys-color-primary)]' : 'bg-[var(--md-sys-color-outline-variant)]'"
                />
                <div class="font-semibold text-[var(--md-sys-color-on-surface)] text-[14px]">{{ m.title }}</div>
                <div class="text-[13px] text-[var(--app-color-on-surface-muted)] font-mono num-tabular mt-0.5">{{ m.time }}</div>
                <div class="text-[13px] text-[var(--md-sys-color-on-surface-variant)] mt-1 leading-relaxed">{{ m.desc }}</div>
              </div>
            </div>
          </div>
        </UiCard>
      </div>
    </div>

    <!-- 公告正文弹窗 -->
    <UiModal
      v-model="showModal"
      :title="activeNotice ? activeNotice.title : t('notice.detailTitle')"
    >
      <div v-if="activeNotice" class="space-y-4.5 text-[14px] text-[var(--md-sys-color-on-surface-variant)] leading-relaxed">
        <div class="px-4 py-3 rounded-[var(--md-sys-shape-corner-medium)] bg-[var(--md-sys-color-surface-container-low)] border border-[var(--app-color-outline-hairline)] flex flex-wrap justify-between gap-2 text-[13px] text-[var(--app-color-on-surface-muted)]">
          <span>{{ t('notice.source') }}</span>
          <span v-if="activeNotice.date" class="num-tabular font-mono">{{ t('notice.datePrefix', { date: activeNotice.date }) }}</span>
        </div>
        <div class="whitespace-pre-wrap leading-relaxed text-[var(--md-sys-color-on-surface)]">
          {{ activeNotice.content || activeNotice.title }}
        </div>
      </div>
    </UiModal>
  </div>
</template>

<script setup>
import { ref, computed, watch, onMounted } from 'vue';
import UiLoadingIndicator from '@/components/ui/UiLoadingIndicator.vue';
import { semesterOn, calendarSource } from '@/utils/schoolCalendar.js';
import UiCard from '@/components/ui/UiCard.vue';
import UiBadge from '@/components/ui/UiBadge.vue';
import UiButton from '@/components/ui/UiButton.vue';
import UiModal from '@/components/ui/UiModal.vue';
import UiSelect from '@/components/ui/UiSelect.vue';
import Icon from '@/components/icons/Icon.vue';
import { useSession } from '@/composables/useSession.js';
import { useAcademicData } from '@/composables/useAcademicData.js';
import { useI18n } from '@/composables/useI18n.js';

const { t, formatWeek } = useI18n();

const { currentWeek, semesterTeachingWeeks } = useSession();
const { noticeContextToken, loadNoticeWeekResult } = useAcademicData();

const loading = ref(false);
const loadFailed = ref(false);
const weekNotices = ref([]);
const cacheDate = ref(null);
const selectedWeek = ref(0);
const showModal = ref(false);
const activeNotice = ref(null);

const notices = computed(() => weekNotices.value);

const weekItems = computed(() => [
  { label: t('notice.currentWeekOption', { week: formatWeek(currentWeek.value) }), value: 0 },
  ...Array.from({ length: semesterTeachingWeeks.value }, (_, i) => ({ label: formatWeek(i + 1), value: i + 1 }))
]);

let fetchSeq = 0;

async function fetchNotices() {
  const seq = ++fetchSeq;
  weekNotices.value=[];
  cacheDate.value=null;
  loading.value = true;
  loadFailed.value = false;
  const requestedWeek = selectedWeek.value || currentWeek.value;
  const selection=selectedWeek.value;
  try {
    const result = await loadNoticeWeekResult(requestedWeek);
    if (seq !== fetchSeq || selectedWeek.value !== selection) return;
    weekNotices.value = result.items;
    cacheDate.value=result.cachedDate;
  } catch {
    if (seq !== fetchSeq || selectedWeek.value !== selection) return;
    weekNotices.value = [];
    loadFailed.value = true;
  } finally {
    if (seq === fetchSeq) loading.value = false;
  }
}

onMounted(fetchNotices);
watch([noticeContextToken,currentWeek],()=>{
  showModal.value=false;
  fetchNotices();
});

function readNotice(n) {
  activeNotice.value = n;
  showModal.value = true;
}

const milestones = computed(() => {
  const semester = semesterOn();
  if (!semester) return [];
  const today = new Date().toLocaleDateString('en-CA');
  return [
    { title: t('notice.termStartTitle'), time: semester.startDate, desc: t('notice.termStartDesc', { label: semester.label }), isPassed: today >= semester.startDate },
    { title: t('notice.termEndTitle'), time: semester.teachingEndDate, desc: t('notice.termEndDesc', { weeks: semester.teachingWeeks }), isPassed: today > semester.teachingEndDate }
  ];
});
</script>
