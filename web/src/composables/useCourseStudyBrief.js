import { computed, onMounted, onUnmounted, ref } from 'vue';
import { useAcademicData } from './useAcademicData.js';
import { upcomingExamByCourse } from '@/utils/courseStudyBrief.js';

export function useCourseStudyBrief(courses) {
  const { exams } = useAcademicData();
  const now = ref(Date.now());
  const refreshClock = () => { now.value = Date.now(); };
  let clock;
  onMounted(() => {
    refreshClock();
    clock = window.setInterval(refreshClock, 30_000);
    document.addEventListener('visibilitychange', refreshClock);
  });
  onUnmounted(() => {
    window.clearInterval(clock);
    document.removeEventListener('visibilitychange', refreshClock);
  });
  return computed(() => upcomingExamByCourse(courses.value, exams.value || [], now.value));
}
