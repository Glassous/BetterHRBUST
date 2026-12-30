<template>
  <div class="space-y-6">
    <UiCard>
      <div class="grid grid-cols-[minmax(0,1fr)_auto] sm:grid-cols-[minmax(0,1fr)_9rem_auto] items-center gap-2.5">
        <UiInput
          v-model="keyword"
          clearable
          :aria-label="t('courseSearch.keywordAria')"
          :placeholder="keywordType === 'pcourseid' ? t('courseSearch.placeholderCode') : t('courseSearch.placeholderName')"
          custom-class="col-span-2 sm:col-span-1"
          @enter="submit"
        >
          <template #prefix>
            <Icon name="search" customClass="w-4 h-4" />
          </template>
        </UiInput>
        <UiSelect v-model="keywordType" :items="typeItems" :aria-label="t('courseSearch.fieldAria')" />
        <UiButton :loading="loading" custom-class="shrink-0" @click="submit">{{ t('courseSearch.query') }}</UiButton>
      </div>

      <p class="mt-3 text-[12px] leading-5 text-[var(--app-color-on-surface-muted)]">
        <a
          :href="officialUrl"
          target="_blank"
          rel="noopener noreferrer"
          class="text-[var(--md-sys-color-primary)] hover:underline"
        >{{ t('courseSearch.officialTeacherLink') }} ↗</a>
      </p>
    </UiCard>

    <UiCard v-if="needLogin" :title="t('common.loginRequired')" :subtitle="t('courseSearch.loginSubtitle')">
      <div class="py-6 text-center space-y-3">
        <p class="text-[13px] text-[var(--app-color-on-surface-muted)]">{{ t('courseSearch.loginDesc') }}</p>
        <UiButton size="sm" @click="$emit('navigate', 'login')">{{ t('common.goLogin') }}</UiButton>
      </div>
    </UiCard>

    <UiCard v-else-if="searched" :title="t('courseSearch.resultsTitle')" :subtitle="resultSubtitle">
      <div v-if="loading" class="py-10 text-center text-[13px] text-[var(--app-color-on-surface-muted)]">
        <UiLoadingIndicator size="md" customClass="mx-auto mb-2.5 text-[var(--md-sys-color-primary)]" />
        {{ t('courseSearch.loading') }}
      </div>

      <div v-else-if="error" class="py-8 text-center space-y-3">
        <p class="text-[13px] text-[var(--app-color-on-surface-muted)]">{{ error }}</p>
        <UiButton variant="outline" size="sm" @click="submit">{{ t('common.retry') }}</UiButton>
      </div>

      <div v-else-if="items.length === 0" class="py-10 text-center text-[13px] text-[var(--app-color-on-surface-muted)]">
        {{ notice || t('courseSearch.empty') }}
      </div>

      <div v-else class="catalog-results">
        <ul class="catalog-compact divide-y divide-[var(--app-color-outline-hairline)]">
          <li v-for="course in items" :key="`${course.code}-${course.name}`">
            <button
              type="button"
              :aria-label="detailLabel(course)"
              class="flex w-full items-center gap-3 py-3.5 text-left rounded-[var(--md-sys-shape-corner-small)] focus-visible:outline-2 focus-visible:outline-[var(--md-sys-color-primary)]"
              @click="openCourse(course)"
            >
              <span class="flex min-w-0 flex-1 flex-col gap-1">
                <span class="font-mono text-xs text-[var(--md-sys-color-on-surface-variant)] break-all">{{ course.code }}</span>
                <span class="font-semibold leading-snug text-[var(--md-sys-color-on-surface)] [overflow-wrap:anywhere]">{{ course.name || course.code }}</span>
                <span v-if="course.department" class="text-[13px] text-[var(--md-sys-color-on-surface-variant)] [overflow-wrap:anywhere]">{{ course.department }}</span>
                <span v-if="course.credit || course.hours || course.exam" class="text-xs num-tabular text-[var(--md-sys-color-on-surface-variant)]">{{ courseFacts(course) }}</span>
              </span>
              <Icon name="chevron-right" customClass="w-4 h-4 text-[var(--md-sys-color-primary)]" />
            </button>
          </li>
        </ul>
        <table class="catalog-wide w-full text-[13px]">
          <caption class="sr-only">{{ t('courseSearch.tableCaption') }}</caption>
          <thead>
            <tr class="text-left text-[12px] text-[var(--app-color-on-surface-muted)] border-b border-[var(--app-color-outline-hairline)]">
              <th scope="col" class="py-2.5 pr-4 font-medium">{{ t('courseSearch.colCode') }}</th>
              <th scope="col" class="py-2.5 pr-4 font-medium">{{ t('courseSearch.colName') }}</th>
              <th scope="col" class="py-2.5 pr-4 font-medium">{{ t('course.credit') }}</th>
              <th scope="col" class="py-2.5 pr-4 font-medium">{{ t('course.hours') }}</th>
              <th scope="col" class="py-2.5 pr-4 font-medium">{{ t('courseSearch.colDept') }}</th>
              <th scope="col" class="py-2.5 font-medium">{{ t('courseSearch.colExam') }}</th>
            </tr>
          </thead>
          <tbody>
            <tr
              v-for="course in items"
              :key="`${course.code}-${course.name}`"
              class="border-b border-[var(--app-color-outline-hairline)] last:border-0 hover:bg-[var(--md-sys-color-surface-container-low)]/55 cursor-pointer transition-colors"
              @click="openCourse(course)"
            >
              <td class="py-3 pr-4 font-mono text-[12.5px] text-[var(--md-sys-color-on-surface-variant)]">{{ course.code }}</td>
              <td class="pr-4">
                <button type="button" :aria-label="detailLabel(course)" @click.stop="openCourse(course)"
                  class="min-h-11 text-left font-medium text-[var(--md-sys-color-primary)] hover:underline focus-visible:outline-2 focus-visible:outline-offset-2">
                  {{ course.name || course.code }}
                </button>
              </td>
              <td class="py-3 pr-4 num-tabular">{{ course.credit }}</td>
              <td class="py-3 pr-4 num-tabular">{{ course.hours }}</td>
              <td class="py-3 pr-4 text-[var(--md-sys-color-on-surface-variant)]">{{ course.department }}</td>
              <td class="py-3 text-[var(--md-sys-color-on-surface-variant)]">{{ course.exam }}</td>
            </tr>
          </tbody>
        </table>
      </div>
    </UiCard>

    <CourseInfoModal v-model="modalVisible" :course="selectedCourse" />
  </div>
</template>

<script setup>
import { computed, ref } from 'vue';
import UiLoadingIndicator from '@/components/ui/UiLoadingIndicator.vue';
import UiCard from '@/components/ui/UiCard.vue';
import UiInput from '@/components/ui/UiInput.vue';
import UiSelect from '@/components/ui/UiSelect.vue';
import UiButton from '@/components/ui/UiButton.vue';
import Icon from '@/components/icons/Icon.vue';
import CourseInfoModal from '@/components/academic/CourseInfoModal.vue';
import { searchCourses } from '@/services/academic/courseSearch.js';
import { useI18n } from '@/composables/useI18n.js';

const { t } = useI18n();

defineEmits(['navigate']);

const officialUrl = '/academic/manager/querycourse/index.jsdo';
const typeItems = computed(() => [
  { value: 'coursename', label: t('courseSearch.byName') },
  { value: 'pcourseid', label: t('courseSearch.byCode') }
]);

const keyword = ref('');
const keywordType = ref('coursename');
const loading = ref(false);
const error = ref('');
const notice = ref('');
const needLogin = ref(false);
const searched = ref(false);
const items = ref([]);
const modalVisible = ref(false);
const selectedCourse = ref(null);

const detailLabel = course => t('courseSearch.detailAria', { name: course.name || course.code });
const courseFacts = course => [
  course.credit && t('course.creditsCount', { n: course.credit }), course.hours && t('course.hoursCount', { n: course.hours }), course.exam
].filter(Boolean).join(' · ');

const resultSubtitle = computed(() => {
  if (loading.value) return t('courseSearch.searching');
  return t('courseSearch.countCourses', { n: items.value.length });
});

async function submit() {
  const text = keyword.value.trim();
  if (!text) {
    error.value = t('courseSearch.emptyKeyword');
    searched.value = true;
    return;
  }

  loading.value = true;
  error.value = '';
  notice.value = '';
  needLogin.value = false;
  searched.value = true;

  try {
    const result = await searchCourses({ keyword: text, keywordType: keywordType.value });
    items.value = result.items;
    notice.value = result.notice;
  } catch (err) {
    items.value = [];
    if (err.isSessionExpired) needLogin.value = true;
    else error.value = err.message || t('courseSearch.queryFailed');
  } finally {
    loading.value = false;
  }
}

function openCourse(course) {
  selectedCourse.value = course;
  modalVisible.value = true;
}
</script>

<style scoped>
/* The sidebar can leave a tablet-sized window with a phone-width results pane. */
.catalog-results { container-type: inline-size; }
.catalog-wide { display: none; }
@container (min-width: 44rem) {
  .catalog-compact { display: none; }
  .catalog-wide { display: table; }
}
</style>
