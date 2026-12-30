<template>
  <div class="space-y-6">
    <UiCard>
      <div class="grid grid-cols-[minmax(0,1fr)_auto] sm:grid-cols-[minmax(0,1fr)_9rem_auto] items-center gap-2.5">
        <UiInput
          v-model="keyword"
          clearable
          aria-label="课程关键词"
          :placeholder="keywordType === 'pcourseid' ? '课程号，如 A01' : '课程名称，如高等数学'"
          custom-class="col-span-2 sm:col-span-1"
          @enter="submit"
        >
          <template #prefix>
            <Icon name="search" customClass="w-4 h-4" />
          </template>
        </UiInput>
        <UiSelect v-model="keywordType" :items="typeItems" aria-label="检索字段" />
        <UiButton :loading="loading" custom-class="shrink-0" @click="submit">查询</UiButton>
      </div>

      <p class="mt-3 text-[12px] leading-5 text-[var(--app-color-on-surface-muted)]">
        <a
          :href="officialUrl"
          target="_blank"
          rel="noopener noreferrer"
          class="text-[var(--md-sys-color-primary)] hover:underline"
        >查看教务原站的教师与教学班信息 ↗</a>
      </p>
    </UiCard>

    <UiCard v-if="needLogin" title="需要登录" subtitle="课程库属于登录后功能">
      <div class="py-6 text-center space-y-3">
        <p class="text-[13px] text-[var(--app-color-on-surface-muted)]">当前教务会话已失效，登录后即可检索课程库。</p>
        <UiButton size="sm" @click="$emit('navigate', 'login')">去登录</UiButton>
      </div>
    </UiCard>

    <UiCard v-else-if="searched" title="检索结果" :subtitle="resultSubtitle">
      <div v-if="loading" class="py-10 text-center text-[13px] text-[var(--app-color-on-surface-muted)]">
        <UiLoadingIndicator size="md" customClass="mx-auto mb-2.5 text-[var(--md-sys-color-primary)]" />
        正在查询课程库…
      </div>

      <div v-else-if="error" class="py-8 text-center space-y-3">
        <p class="text-[13px] text-[var(--app-color-on-surface-muted)]">{{ error }}</p>
        <UiButton variant="outline" size="sm" @click="submit">重试</UiButton>
      </div>

      <div v-else-if="items.length === 0" class="py-10 text-center text-[13px] text-[var(--app-color-on-surface-muted)]">
        {{ notice || '没有匹配的课程，试试课程号或更短的关键词。' }}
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
          <caption class="sr-only">全校课程检索结果</caption>
          <thead>
            <tr class="text-left text-[12px] text-[var(--app-color-on-surface-muted)] border-b border-[var(--app-color-outline-hairline)]">
              <th scope="col" class="py-2.5 pr-4 font-medium">课程号</th>
              <th scope="col" class="py-2.5 pr-4 font-medium">课程名称</th>
              <th scope="col" class="py-2.5 pr-4 font-medium">学分</th>
              <th scope="col" class="py-2.5 pr-4 font-medium">学时</th>
              <th scope="col" class="py-2.5 pr-4 font-medium">开课院系</th>
              <th scope="col" class="py-2.5 font-medium">考核</th>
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

defineEmits(['navigate']);

const officialUrl = '/academic/manager/querycourse/index.jsdo';
const typeItems = [
  { value: 'coursename', label: '按课程名' },
  { value: 'pcourseid', label: '按课程号' }
];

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

const detailLabel = course => '查看课程详情：' + (course.name || course.code);
const courseFacts = course => [
  course.credit && course.credit + ' 学分', course.hours && course.hours + ' 学时', course.exam
].filter(Boolean).join(' · ');

const resultSubtitle = computed(() => {
  if (loading.value) return '正在检索';
  return `共 ${items.value.length} 门课程`;
});

async function submit() {
  const text = keyword.value.trim();
  if (!text) {
    error.value = '请输入课程名或课程号';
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
    else error.value = err.message || '课程库查询失败';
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
