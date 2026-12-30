<template>
  <div class="space-y-6">
    <!-- 未登录提示 -->
    <UiCard v-if="showLoginPrompt" class="py-12 text-center max-w-lg mx-auto">
      <div class="w-13 h-13 rounded-2xl bg-[var(--app-color-primary-soft)] text-[var(--md-sys-color-primary)] flex items-center justify-center mx-auto mb-3.5">
        <Icon name="course" customClass="w-6 h-6" />
      </div>
      <h3 class="text-base font-semibold text-[var(--md-sys-color-on-surface)] mb-1">{{ t('common.notLoggedInTitle') }}</h3>
      <p class="text-[13px] text-[var(--md-sys-color-on-surface-variant)] mb-5">{{ t('course.loginPrompt') }}</p>
      <UiButton variant="primary" size="sm" @click="openLoginModal">{{ t('common.loginNow') }}</UiButton>
    </UiCard>

    <template v-else>
      <!-- 课程检索与筛选栏 -->
      <UiCard bodyClass="p-4 sm:p-5">
        <div class="flex flex-wrap items-center justify-between gap-3.5">
          <div class="w-full sm:w-80">
            <UiInput
              v-model="searchKey"
              :placeholder="t('course.searchPlaceholder')"
              size="sm"
              clearable
            >
              <template #prefix>
                <Icon name="search" customClass="w-4 h-4" />
              </template>
            </UiInput>
          </div>

          <UiTabs
            :items="[
              { label: t('course.filterAll'), value: 'all' },
              { label: t('course.filterCurrent'), value: 'current' },
              { label: t('course.filterRequired'), value: '必修' },
              { label: t('course.filterElective'), value: '选' }
            ]"
            v-model="categoryFilter"
          />
        </div>
      </UiCard>

      <div v-if="syncing && courses.length === 0" class="py-14 text-center text-[13px] text-[var(--app-color-on-surface-muted)]">
        <UiLoadingIndicator size="md" customClass="mx-auto mb-2.5 text-[var(--md-sys-color-primary)]" />
        {{ t('course.loadingList') }}
      </div>

      <div v-else-if="filteredCourses.length === 0" class="py-12 rounded-[var(--md-sys-shape-corner-extra-large)] border border-[var(--app-color-outline-hairline)] bg-[var(--app-color-card-surface)] text-center text-[14px] text-[var(--app-color-on-surface-muted)]">
        {{ t('course.noMatch') }}
      </div>

      <!-- 课程网格 -->
      <div v-else class="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-5">
        <UiCard
          v-for="c in filteredCourses"
          :key="c.id + c.name"
          hoverable
        >
          <div class="space-y-3.5">
            <div class="flex items-center justify-between gap-2">
              <span class="text-[13px] font-mono text-[var(--app-color-on-surface-muted)] num-tabular">{{ c.id }}</span>
              <div class="flex items-center gap-1.5">
                <UiBadge v-if="c.isCurrent" size="sm" variant="accent">{{ t('course.thisTerm') }}</UiBadge>
                <UiBadge size="sm" :variant="c.property === '必修' ? 'default' : 'outline'">{{ translateCourseType(c.property) }}</UiBadge>
              </div>
            </div>

            <div>
              <h4 class="text-[15px] font-semibold text-[var(--md-sys-color-on-surface)] leading-snug">{{ c.name }}</h4>
              <div class="text-[13px] text-[var(--md-sys-color-on-surface-variant)] mt-1.5 num-tabular">
                {{ c.group || t('course.courseLabel') }} · {{ t('course.creditsCount', { n: c.credits }) }}<span v-if="c.hours"> ({{ t('course.hoursCount', { n: c.hours }) }})</span>
              </div>
            </div>

            <CourseStudyBrief v-if="c.isCurrent" :assessment="c.assessment" :upcoming="courseExams.get(c.id)" />

            <div class="pt-3.5 border-t border-[var(--app-color-outline-hairline)] flex items-center justify-between text-[13px]">
              <span class="text-[var(--app-color-on-surface-muted)]">
                {{ t('course.teacherPrefix') }}<span class="font-medium text-[var(--md-sys-color-on-surface)]">{{ c.teacher || t('course.noTeacherInfo') }}</span>
              </span>
              <UiButton variant="text" size="sm" :aria-label="t('course.findResourcesAria', { name: c.name || c.id })" @click="selectedId = c.id">{{ t('course.findResources') }}</UiButton>
            </div>
          </div>
        </UiCard>
      </div>
      <CourseResourceDialog :course="selectedCourse" :same-name="sameName"
        @close="selectedId = null" @directory="openDirectory" />
    </template>
  </div>
</template>

<script setup>
import { ref, computed, watch } from 'vue';
import CourseResourceDialog from '@/components/CourseResourceDialog.vue';
import UiLoadingIndicator from '@/components/ui/UiLoadingIndicator.vue';
import UiCard from '@/components/ui/UiCard.vue';
import UiInput from '@/components/ui/UiInput.vue';
import UiButton from '@/components/ui/UiButton.vue';
import CourseStudyBrief from '@/components/academic/CourseStudyBrief.vue';
import { useCourseStudyBrief } from '@/composables/useCourseStudyBrief.js';
import UiBadge from '@/components/ui/UiBadge.vue';
import UiTabs from '@/components/ui/UiTabs.vue';
import Icon from '@/components/icons/Icon.vue';
import { useSession } from '@/composables/useSession.js';
import { useAcademicData } from '@/composables/useAcademicData.js';
import { useI18n } from '@/composables/useI18n.js';

const { t, translateCourseType } = useI18n();

const { isLoggedIn, isSessionExpired, openLoginModal, navigateTo, studentNumber } = useSession();
const { currentCourses, scores, syncing } = useAcademicData();

const showLoginPrompt = computed(() => !isLoggedIn.value && !isSessionExpired.value);

const searchKey = ref('');
const categoryFilter = ref('all');

const courses = computed(() => {
  const list = [];
  const seen = new Set();

  (currentCourses.value || []).forEach(c => {
    if (!c.courseId) return;
    seen.add(c.courseId);
    list.push({
      id: c.courseId,
      name: c.courseName,
      property: c.property || '必修',
      group: t('course.currentTermGroup'),
      credits: c.credit || 0,
      hours: 0,
      teacher: c.teacher || '',
      assessment: c.examWay || '',
      isCurrent: true
    });
  });

  (scores.value || []).forEach(s => {
    if (s.courseId && !seen.has(s.courseId)) {
      seen.add(s.courseId);
      list.push({
        id: s.courseId,
        name: s.courseName,
        property: s.property || '必修',
        group: s.courseGroup || '',
        credits: s.credit || 0,
        hours: s.hours || 0,
        teacher: s.teacher || '',
        isCurrent: false
      });
    }
  });

  return list;
});

const selectedId = ref(null);
const selectedCourse = computed(() => courses.value.find(c => c.id === selectedId.value));
const sameName = computed(() => {
  const course = selectedCourse.value;
  return Boolean(course?.name?.trim() && courses.value.some(c =>
    c.id !== course.id && c.name?.trim().toLowerCase() === course.name.trim().toLowerCase()
  ));
});
watch([studentNumber, showLoginPrompt], () => { selectedId.value = null; });
function openDirectory() {
  selectedId.value = null;
  navigateTo('resources');
}

const filteredCourses = computed(() => {
  return courses.value.filter(c => {
    if (categoryFilter.value === 'current' && !c.isCurrent) return false;
    if (categoryFilter.value === '必修' && !c.property.includes('必修')) return false;
    if (categoryFilter.value === '选' && !c.property.includes('选')) return false;

    if (searchKey.value) {
      const q = searchKey.value.toLowerCase();
      if (!c.name.toLowerCase().includes(q) && !c.id.toLowerCase().includes(q) && !c.teacher.toLowerCase().includes(q)) {
        return false;
      }
    }
    return true;
  });
});

const courseExams = useCourseStudyBrief(courses);
</script>
