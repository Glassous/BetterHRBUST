<template>
  <div class="space-y-6">
    <UiCard
      title="课程库检索"
      subtitle="查询全校开设的课程：课程号、课程名、学分、学时与开课院系"
    >
      <div class="flex flex-col lg:flex-row gap-3 lg:items-center">
        <UiSelect
          v-model="keywordType"
          :items="typeItems"
          aria-label="检索字段"
          custom-class="lg:w-[150px] shrink-0"
        />
        <UiInput
          v-model="keyword"
          clearable
          placeholder="输入课程名或课程号，例如：高等数学 / A01"
          custom-class="flex-1"
          @enter="submit"
        >
          <template #prefix>
            <Icon name="search" customClass="w-4 h-4" />
          </template>
        </UiInput>
        <UiButton :loading="loading" custom-class="shrink-0" @click="submit">查询</UiButton>
      </div>

      <p class="mt-3 text-[12px] leading-5 text-[var(--app-color-on-surface-muted)]">
        检索结果来自教务课程库；任课教师与教学班信息请到教务原站查看。
        <a
          :href="officialUrl"
          target="_blank"
          rel="noopener noreferrer"
          class="text-[var(--md-sys-color-primary)] hover:underline"
        >打开教务课程查询</a>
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

      <div v-else class="overflow-x-auto">
        <table class="w-full min-w-[720px] text-[13px]">
          <thead>
            <tr class="text-left text-[12px] text-[var(--app-color-on-surface-muted)] border-b border-[var(--app-color-outline-hairline)]">
              <th class="py-2.5 pr-4 font-medium">课程号</th>
              <th class="py-2.5 pr-4 font-medium">课程名称</th>
              <th class="py-2.5 pr-4 font-medium">学分</th>
              <th class="py-2.5 pr-4 font-medium">学时</th>
              <th class="py-2.5 pr-4 font-medium">开课院系</th>
              <th class="py-2.5 font-medium">考核</th>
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
              <td class="py-3 pr-4 text-[var(--md-sys-color-on-surface)]">{{ course.name }}</td>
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
