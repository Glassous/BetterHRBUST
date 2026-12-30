<template>
  <div class="space-y-6">
    <!-- 未登录提示 -->
    <UiCard v-if="showLoginPrompt" class="py-12 text-center max-w-lg mx-auto">
      <div class="w-13 h-13 rounded-2xl bg-[var(--app-color-primary-soft)] text-[var(--md-sys-color-primary)] flex items-center justify-center mx-auto mb-3.5">
        <Icon name="program" customClass="w-6 h-6" />
      </div>
      <h3 class="text-base font-semibold text-[var(--md-sys-color-on-surface)] mb-1.5">{{ t('common.notLoggedInTitle') }}</h3>
      <p class="text-[13px] text-[var(--md-sys-color-on-surface-variant)] mb-5">{{ t('program.loginPrompt') }}</p>
      <UiButton variant="primary" size="sm" @click="openLoginModal">{{ t('common.loginNow') }}</UiButton>
    </UiCard>

    <template v-else>
      <div class="flex flex-wrap items-center justify-between gap-2 text-[13px] text-[var(--md-sys-color-on-surface-variant)]">
        <span>{{ t('program.checkNote', { note: earnedCreditsNote }) }}</span>
        <span class="text-[var(--app-color-on-surface-muted)] num-tabular shrink-0">{{ t('dashboard.lastSync', { time: lastSyncText }) }}</span>
      </div>

      <!-- 总学分完成度概览 -->
      <UiCard>
        <div class="flex flex-wrap items-center justify-between gap-4">
          <div class="min-w-0">
            <div class="text-[13px] text-[var(--app-color-on-surface-muted)] font-medium">{{ t('program.totalProgress') }}</div>
            <div class="text-[32px] leading-tight font-bold text-[var(--md-sys-color-on-surface)] num-tabular mt-1.5">
              {{ creditsProgress.earnedTotal }} <span class="text-sm font-normal text-[var(--app-color-on-surface-muted)]">/ {{ creditsProgress.requiredTotal || t('program.pendingSync') }} {{ t('program.creditsUnit') }}</span>
            </div>
            <div v-if="userProfile.college || userProfile.major" class="text-[13px] text-[var(--md-sys-color-on-surface-variant)] mt-2 break-words">
              {{ t('program.studentMajor') }}<strong class="font-medium text-[var(--md-sys-color-on-surface)]">{{ userProfile.college || '—' }} · {{ userProfile.major || '—' }} ({{ gradeLabel }})</strong>
            </div>
          </div>

          <div class="text-left sm:text-right shrink-0">
            <div class="text-[28px] leading-tight font-bold text-[var(--md-sys-color-primary)] num-tabular">{{ creditsProgress.completionPercent }}%</div>
            <div class="text-[13px] text-[var(--app-color-on-surface-muted)] mt-1">{{ t('program.completionRate') }}</div>
          </div>
        </div>

        <!-- 总进度条 -->
        <div class="w-full h-3 rounded-full bg-[var(--md-sys-color-surface-container-low)] overflow-hidden mt-5">
          <div
            class="h-full rounded-full transition-[width] duration-500 ease-out"
            :class="creditsProgress.completionPercent >= 100 ? 'bg-[var(--app-color-success)]' : 'bg-[var(--md-sys-color-primary)]'"
            :style="{ width: `${creditsProgress.completionPercent}%` }"
          />
        </div>
      </UiCard>

      <PlanCourseLookup v-if="plan?.groups?.length" v-model="planQuery" :groups="plan.groups" />

      <!-- 加载或空态 -->
      <div v-if="syncing && categories.length === 0" class="p-14 rounded-[var(--md-sys-shape-corner-extra-large)] border border-[var(--app-color-outline-hairline)] bg-[var(--app-color-card-surface)] text-center text-[13px] text-[var(--app-color-on-surface-muted)]">
        <UiLoadingIndicator size="lg" customClass="mx-auto mb-2.5 text-[var(--md-sys-color-primary)]" />
        {{ t('program.loading') }}
      </div>

      <div v-else-if="categories.length === 0" class="p-14 rounded-[var(--md-sys-shape-corner-extra-large)] border border-[var(--app-color-outline-hairline)] bg-[var(--app-color-card-surface)] text-center text-[13px] text-[var(--app-color-on-surface-muted)]">
        {{ t('program.emptySyncHint') }}
      </div>

      <!-- 课组达标明细 + 可展开组内课程列表 -->
      <div v-else-if="!planQuery.trim()" class="grid grid-cols-1 md:grid-cols-2 gap-5 items-start">
        <UiCard
          v-for="cat in categories"
          :key="cat.key"
          :title="cat.name"
        >
          <template #header-action>
            <UiBadge size="sm" :variant="cat.gap?.state === 'met' ? 'success' : 'default'">
              {{ !cat.group ? t('program.badgeOverview') : !cat.gap ? t('program.badgePending') : (({met: t('program.badgeMet'), gap: t('program.badgeGap')})[cat.gap.state] || t('program.badgePending')) }}
            </UiBadge>
          </template>
          <div class="space-y-3.5">
            <template v-if="cat.group">
              <div
                v-if="cat.gap?.creditGap != null && cat.group.requiredCredits > 0"
                class="h-2.5 overflow-hidden rounded-full bg-[var(--md-sys-color-surface-container-low)]"
                aria-hidden="true"
              >
                <div
                  class="h-full rounded-full"
                  :class="cat.gap.state === 'met' ? 'bg-[var(--app-color-success)]' : 'bg-[var(--md-sys-color-primary)]'"
                  :style="{ width: `${Math.max(0, Math.min(100, (1 - cat.gap.creditGap / cat.group.requiredCredits) * 100))}%` }"
                />
              </div>
              <p class="text-base font-semibold leading-snug text-[var(--md-sys-color-on-surface)]">
                {{ cat.gap ? gapLabel(cat.gap) : t('program.noPublishedScores') }}
              </p>
              <p class="text-[13px] leading-relaxed text-[var(--md-sys-color-on-surface-variant)]">
                {{ requirement(cat.group) ? t('program.groupRequirement', { req: requirement(cat.group) }) : t('program.noGroupRequirement') }}
                <span v-if="cat.gap && ['met','gap'].includes(cat.gap.state)">{{ t('program.byCourseCodeNote') }}</span>
              </p>
            </template>
            <p v-else class="text-sm text-[var(--md-sys-color-on-surface-variant)]">{{ t('program.countedInOverview', { n: cat.earned }) }}</p>
            <!-- 利用已解析的组内课程数据提供展开核查 -->
            <div v-if="(cat.group?.courses || []).length > 0" class="pt-2.5 border-t border-[var(--app-color-outline-hairline)]">
              <button
                type="button"
                class="min-h-[44px] w-full flex items-center justify-between py-1 text-[13px] font-medium text-[var(--md-sys-color-primary)] hover:underline cursor-pointer select-none"
                :aria-expanded="expandedCategories.has(cat.key)"
                @click="toggleExpand(cat.key)"
              >
                <span>{{ expandedCategories.has(cat.key) ? t('program.collapseCourses') : t('program.expandCourses', { n: (cat.group?.courses || []).length }) }}</span>
                <Icon
                  name="chevron-down"
                  customClass="w-4 h-4 transition-transform duration-200"
                  :class="expandedCategories.has(cat.key) ? 'rotate-180' : ''"
                />
              </button>

              <div v-if="expandedCategories.has(cat.key)" class="panel-expand mt-2.5 divide-y divide-[var(--app-color-outline-hairline)] border-t border-[var(--app-color-outline-hairline)] max-h-64 overflow-y-auto">
                <div
                  v-for="course in (cat.group?.courses || [])"
                  :key="(course.code || '') + course.name"
                  class="py-2.5 flex items-center justify-between gap-2 text-[13px]"
                >
                  <div class="min-w-0 flex-1">
                    <div class="text-sm font-medium text-[var(--md-sys-color-on-surface)] truncate">{{ course.name }}</div>
                    <div class="text-xs text-[var(--app-color-on-surface-muted)] font-mono num-tabular truncate mt-0.5">
                      {{ course.code || t('program.noCode') }}<span v-if="course.property"> · {{ translateCourseType(course.property) }}</span>
                    </div>
                  </div>
                  <div class="shrink-0 flex items-center gap-2.5 num-tabular">
                    <span class="text-[var(--md-sys-color-on-surface-variant)]">{{ t('course.creditsCount', { n: course.credit }) }}</span>
                    <UiBadge
                      size="sm"
                      :variant="passedCodes.has(course.code?.trim()) ? 'success' : 'default'"
                    >
                      {{ passedCodes.has(course.code?.trim()) ? t('program.passed') : (course.code ? t('program.noPassRecord') : t('program.checkCode')) }}
                    </UiBadge>
                  </div>
                </div>
              </div>
            </div>
          </div>
        </UiCard>
      </div>
    </template>
  </div>
</template>

<script setup>
import { computed, ref, watch } from 'vue';
import PlanCourseLookup from '@/components/academic/PlanCourseLookup.vue';
import UiLoadingIndicator from '@/components/ui/UiLoadingIndicator.vue';
import { planGroupGaps, gapLabel, groupIdentity, isPlanSummary, publishedPlanScore } from '@/utils/planGroupGaps.js';
import UiCard from '@/components/ui/UiCard.vue';
import UiButton from '@/components/ui/UiButton.vue';
import UiBadge from '@/components/ui/UiBadge.vue';
import Icon from '@/components/icons/Icon.vue';
import { useSession } from '@/composables/useSession.js';
import { useAcademicData } from '@/composables/useAcademicData.js';
import {
  computeCreditsProgress,
  EARNED_CREDITS_NOTE
} from '@/services/academic/stats.js';
import { useI18n } from '@/composables/useI18n.js';

const { t, translateCourseType } = useI18n();

const { isLoggedIn, isSessionExpired, userProfile, openLoginModal } = useSession();
const { scores, plan, syncing, lastSyncText } = useAcademicData();

const showLoginPrompt = computed(() => !isLoggedIn.value && !isSessionExpired.value);
const earnedCreditsNote = EARNED_CREDITS_NOTE;

const planQuery = ref('');
watch(() => userProfile.studentNumber, () => { planQuery.value = ''; });
const gradeLabel = computed(() => {
  const g = userProfile.grade;
  return g ? t('program.gradeSuffix', { grade: String(g).trim().replace(/(?:\s*级)+$/, '') }) : '—';
});

const creditsProgress = computed(() =>
  computeCreditsProgress(scores.value, plan.value?.groups || [], { planTotalCredits: plan.value?.totalRequiredCredits })
);
const categories = computed(() => {
  const groups = plan.value?.groups || [];
  const ordered = [...new Map(groups.map(g => [groupIdentity(g), g])).values()];
  const checked = planGroupGaps(groups, scores.value || [], userProfile.major);
  return creditsProgress.value.categories.map((cat, i) => {
    const group = ordered[i]?.name === cat.name ? ordered[i] : null;
    return { ...cat, group, key:group ? groupIdentity(group) : 'extra:' + i, gap:group ? checked.get(groupIdentity(group)) : null };
  }).filter(row => !row.group || !isPlanSummary(row.group));
});
const passedCodes = computed(() => new Set((scores.value || [])
  .filter(s => publishedPlanScore(s) && s.passed && s.courseId?.trim()).map(s => s.courseId.trim())));
const requirement = g => g?.requirementsKnown === false ? '' : [g?.requiredCredits > 0 && t('course.creditsCount', { n: g.requiredCredits }),
  g?.requiredCourses > 0 && countLabel(g)].filter(Boolean).join(' · ');
function countLabel(group) {
  const codes=(group.courses || []).map(c=>c.code?.trim()).filter(Boolean);
  const count=new Set(codes).size;
  return /专业(?:方向)?(?:选修|限选)/.test(group.name) && codes.length===group.courses.length && count>group.requiredCourses
    ? t('program.chooseFromCourses', { total: count, required: group.requiredCourses }) : t('program.coursesCount', { n: group.requiredCourses });
}
const expandedCategories = ref(new Set());
function toggleExpand(name) {
  const next = new Set(expandedCategories.value);
  if (next.has(name)) next.delete(name);
  else next.add(name);
  expandedCategories.value = next;
}

</script>
