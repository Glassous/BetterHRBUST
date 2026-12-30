<template>
  <AppLayout
    :activeTab="activeTab"
    @update:activeTab="navigateTo($event)"
  >
    <div :key="activeTab" class="view-enter">
      <component
        :is="currentViewComponent"
        @navigate="navigateTo($event)"
      />
    </div>
  </AppLayout>
</template>

<script setup>
import { computed, onMounted, watch } from 'vue';
import AppLayout from '@/components/layout/AppLayout.vue';
import { useSession } from '@/composables/useSession.js';
import { useAcademicData } from '@/composables/useAcademicData.js';
import { useI18n } from '@/composables/useI18n.js';
import { loadAiConfig } from '@/services/ai/config.js';
import { getTabTitle } from '@/utils/tabTitles.js';
import PortalView from '@/views/PortalView.vue';
import CourseSearchView from '@/views/CourseSearchView.vue';
import SkillTestScoreView from '@/views/SkillTestScoreView.vue';
import NativeEntriesView from '@/views/NativeEntriesView.vue';
import DashboardView from '@/views/DashboardView.vue';
import TimetableView from '@/views/TimetableView.vue';
import ScoreView from '@/views/ScoreView.vue';
import ExamView from '@/views/ExamView.vue';
import ProgramView from '@/views/ProgramView.vue';
import TeachingProcessView from '@/views/TeachingProcessView.vue';
import ClassroomView from '@/views/ClassroomView.vue';
import ProfileView from '@/views/ProfileView.vue';
import NoticeView from '@/views/NoticeView.vue';
import CourseView from '@/views/CourseView.vue';
import SettingsView from '@/views/SettingsView.vue';
import LanguageSettingsView from '@/views/LanguageSettingsView.vue';
import LoginView from '@/views/LoginView.vue';
import EvaluationView from '@/views/EvaluationView.vue';
import ElectiveView from '@/views/ElectiveView.vue';
import ResourcesView from '@/views/ResourcesView.vue';
import FeedbackView from '@/views/FeedbackView.vue';

const { activeTab, navigateTo, isLoggedIn, authChecked, checkAuth, trySilentLogin } = useSession();
const { ensureDailySync, needsDailySync, syncAll } = useAcademicData();
const { locale } = useI18n();

// 启动阶段标记：避免启动时的自动同步与"登录成功后同步"重复触发
let bootstrapped = false;

onMounted(async () => {
  try {
    let silentLoginEnabled = false;
    try {
      const aiView = await loadAiConfig();
      silentLoginEnabled = !!aiView?.config?.silent_login;
    } catch {
      silentLoginEnabled = false;
    }

    // 首次安装/未标记登录态，或开启了静默登录时：先轻量校验服务端会话是否仍有效
    if (!isLoggedIn.value || silentLoginEnabled) {
      const valid = await checkAuth({ light: true });
      if (!valid && silentLoginEnabled) {
        await trySilentLogin();
      }
    } else {
      authChecked.value = true;
    }
    // 数据策略：登录后数据已全量持久化，日常打开一律只读本地缓存；
    // 仅在"每天首次打开"时才自动向教务获取一次全量数据
    if (isLoggedIn.value && needsDailySync.value) {
      await ensureDailySync();
    }
  } catch {
    // 启动异常不阻塞界面渲染，离线缓存仍可正常展示
  } finally {
    bootstrapped = true;
  }
});

// 用户主动登录成功后立即执行一次全量同步
watch(isLoggedIn, val => {
  if (val && bootstrapped) {
    syncAll({ markManual: false });
  }
});

const views = {
  portal: PortalView,
  'course-search': CourseSearchView,
  'skill-test': SkillTestScoreView,
  native: NativeEntriesView,
  resources: ResourcesView,
  evaluation: EvaluationView,
  elective: ElectiveView,
  dashboard: DashboardView,
  timetable: TimetableView,
  score: ScoreView,
  exam: ExamView,
  program: ProgramView,
  process: TeachingProcessView,
  classroom: ClassroomView,
  profile: ProfileView,
  notice: NoticeView,
  course: CourseView,
  settings: SettingsView,
  language: LanguageSettingsView,
  feedback: FeedbackView,
  login: LoginView
};

const currentViewComponent = computed(() => views[activeTab.value] || DashboardView);

watch(
  [activeTab, locale],
  ([tab, lang]) => {
    if (typeof document === 'undefined') return;
    const title = getTabTitle(tab, lang);
    document.title = title ? `${title} · BetterHRBUST` : 'BetterHRBUST';
  },
  { immediate: true }
);
</script>
