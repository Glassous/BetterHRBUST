<template>
  <div class="space-y-6">
    <!-- 操作控制头 -->
    <UiCard :title="t('evaluation.title')" :subtitle="t('evaluation.subtitle')">
      <div class="flex flex-wrap items-center gap-2.5">
        <UiButton size="sm" variant="outline" :loading="loading" :disabled="running" @click="loadTasks">
          {{ t('evaluation.refreshList') }}
        </UiButton>
        <UiButton size="sm" variant="primary" :disabled="!selected.length || loading || running" @click="loadTemplate(true)">
          {{ t('evaluation.quickEval') }}
        </UiButton>
        <UiButton size="sm" variant="secondary" :disabled="!selected.length || loading || running" @click="loadTemplate()">
          {{ t('evaluation.loadAndConfig') }}
        </UiButton>
        <UiButton size="sm" variant="secondary" :disabled="!template || !selected.length || running || loading" @click="review">
          {{ t('evaluation.reviewAndSubmit') }}
        </UiButton>
        <UiButton v-if="running" size="sm" variant="danger" @click="stopRequested = true">
          {{ t('evaluation.stopAfterCurrent') }}
        </UiButton>
      </div>

      <div
        v-if="message"
        role="status"
        class="mt-4 px-4 py-3 rounded-[var(--md-sys-shape-corner-medium)] border border-[var(--app-color-primary-border)] bg-[var(--app-color-primary-soft)] text-[13px] text-[var(--md-sys-color-primary)] font-medium leading-relaxed"
      >
        {{ message }}
      </div>
      <div
        v-if="error"
        role="alert"
        class="mt-3.5 px-4 py-3 rounded-[var(--md-sys-shape-corner-medium)] border border-[var(--app-color-danger-border)] bg-[var(--app-color-danger-container)] text-[13px] text-[var(--app-color-danger)] font-medium leading-relaxed"
      >
        {{ error }}
      </div>
    </UiCard>

    <!-- 待评课程队列 -->
    <UiCard :title="t('evaluation.courseListTitle')" :subtitle="tasks.length ? t('evaluation.courseListSummary', { total: tasks.length, selected: selected.length }) : ''" bodyClass="p-0">
      <p v-if="!tasks.length && !loading" class="px-6 py-10 text-center text-[13px] text-[var(--app-color-on-surface-muted)]">
        {{ t('evaluation.emptyOpenWindow') }}
      </p>

      <div v-else class="divide-y divide-[var(--app-color-outline-hairline)]">
        <label
          v-for="task in tasks"
          :key="task.key"
          :class="[
            'px-5 sm:px-6 py-4 flex items-center gap-3.5 text-[14px] transition-colors',
            running || !task.pending || !task.url
              ? 'opacity-70 cursor-not-allowed'
              : 'hover:bg-[var(--md-sys-color-surface-container-low)]/55 cursor-pointer'
          ]"
        >
          <UiCheckbox
            v-model="chosen"
            :value="task.key"
            bare
            :disabled="loading || running || !task.pending || !task.url"
            :aria-label="t('evaluation.selectCourseAria', { name: task.course })"
            customClass="shrink-0"
          />
          <span class="flex-1 font-medium text-[var(--md-sys-color-on-surface)] min-w-0">
            {{ task.course }} · {{ task.teacher }}
          </span>
          <UiButton
            v-if="task.completed && task.resultUrl"
            variant="outline"
            size="xsmall"
            customClass="shrink-0"
            @click.stop.prevent="openResult(task)"
          >
            {{ t('evaluation.viewResult') }}
          </UiButton>
          <UiBadge
            size="sm"
            :variant="task.pending ? 'warning' : 'success'"
          >
            {{ progress[task.key] || task.status }}
          </UiBadge>
        </label>
      </div>
    </UiCard>

    <!-- 统一评价配置表单（保留原生 select 以保障无障碍与自动测试兼容性） -->
    <UiCard v-if="template" :title="t('evaluation.configTitle')" :subtitle="t('evaluation.configSubtitle')">
      <div class="space-y-5">
        <label
          v-for="(group, index) in template.groups"
          :key="group.name"
          class="block space-y-2"
        >
          <span class="block text-[14px] font-semibold text-[var(--md-sys-color-on-surface)]">{{ group.question }}</span>
          <select
            v-model="ratings[index]"
            :disabled="running"
            :aria-label="t('evaluation.itemAria', { n: index + 1 })"
            class="w-full min-h-[42px] px-4 py-2.5 rounded-[var(--md-sys-shape-corner-medium)] border border-[var(--app-color-outline-hairline)] hover:border-[var(--md-sys-color-outline-variant)] bg-[var(--md-sys-color-surface-container-low)] focus:bg-[var(--app-color-card-surface)] focus:border-[var(--md-sys-color-primary)] focus:outline-none focus:ring-2 focus:ring-[var(--app-color-primary-soft)] text-[14px] text-[var(--md-sys-color-on-surface)] disabled:opacity-50 transition-all duration-150"
          >
            <option value="">{{ t('common.selectPlaceholder') }}</option>
            <option
              v-for="(option, optionIndex) in group.options"
              :key="optionIndex"
              :value="String(optionIndex)"
              class="bg-[var(--app-color-card-surface)] text-[var(--md-sys-color-on-surface)]"
            >
              {{ option.label }}
            </option>
          </select>
        </label>

        <label
          v-for="(comment, index) in template.comments"
          :key="comment.name"
          class="block space-y-2"
        >
          <span class="block text-[14px] font-semibold text-[var(--md-sys-color-on-surface)]">{{ comment.question }}</span>
          <UiTextarea
            v-model="comments[index]"
            :disabled="running"
            :aria-label="t('evaluation.commentAria', { n: index + 1 })"
            :rows="3"
          />
        </label>
      </div>
    </UiCard>

    <!-- 批量确认弹窗 -->
    <UiModal v-model="confirming" :title="t('evaluation.confirmModalTitle')">
      <div class="space-y-5 text-[14px]">
        <p class="text-[var(--md-sys-color-on-surface-variant)] leading-relaxed">
          {{ t('evaluation.confirmDescBefore') }} <strong class="font-semibold text-[var(--md-sys-color-on-surface)] num-tabular">{{ selected.length }}</strong> {{ t('evaluation.confirmDescAfter') }}
        </p>

        <ul class="divide-y divide-[var(--app-color-outline-hairline)] border-y border-[var(--app-color-outline-hairline)]">
          <li
            v-for="(group, index) in template?.groups || []"
            :key="group.name"
            class="py-3 flex items-center justify-between gap-3 text-[13px] sm:text-[14px]"
          >
            <span class="text-[var(--md-sys-color-on-surface-variant)]">{{ group.question }}</span>
            <span class="font-medium text-[var(--md-sys-color-on-surface)] shrink-0">{{ group.options[Number(ratings[index])]?.label }}</span>
          </li>
        </ul>

        <div
          v-for="(comment, index) in template?.comments || []"
          :key="comment.name"
          class="p-4 rounded-[var(--md-sys-shape-corner-large)] bg-[var(--md-sys-color-surface-container-low)] border border-[var(--app-color-outline-hairline)] space-y-1.5"
        >
          <p class="text-[13px] font-medium text-[var(--md-sys-color-on-surface-variant)]">{{ comment.question }}</p>
          <p class="text-[14px] whitespace-pre-wrap text-[var(--md-sys-color-on-surface)] leading-relaxed">{{ comments[index] }}</p>
        </div>

        <div class="flex flex-wrap gap-3 pt-2">
          <UiButton variant="primary" :disabled="running || loading" @click="startBatch">{{ t('evaluation.confirmSubmit') }}</UiButton>
          <UiButton variant="outline" @click="confirming = false">{{ t('evaluation.backToEdit') }}</UiButton>
        </div>
      </div>
    </UiModal>

    <!-- 评教结果（已评估课程） -->
    <UiModal v-model="resultVisible" :title="t('evaluation.resultModalTitle')" max-width="md">
      <div v-if="resultLoading" class="py-8 text-center text-[13px] text-[var(--app-color-on-surface-muted)]">
        {{ t('evaluation.loadingResult') }}
      </div>
      <div v-else-if="resultError" class="py-6 text-center space-y-3">
        <p class="text-[13px] text-[var(--app-color-on-surface-muted)]">{{ resultError }}</p>
        <UiButton variant="outline" size="sm" @click="openResult(resultTask)">{{ t('common.retry') }}</UiButton>
      </div>
      <div v-else class="space-y-4">
        <div>
          <p class="text-[12px] text-[var(--app-color-on-surface-muted)]">{{ t('evaluation.courseTeacherLabel') }}</p>
          <p class="mt-1 text-[15px] font-medium text-[var(--md-sys-color-on-surface)]">
            {{ resultTask?.course }} · {{ resultTask?.teacher }}
          </p>
        </div>
        <div class="grid grid-cols-2 gap-2.5">
          <div
            v-for="pair in resultPairs"
            :key="pair.label"
            class="rounded-[var(--md-sys-shape-corner-medium)] bg-[var(--md-sys-color-surface-container-high)] px-3 py-2.5"
          >
            <p class="text-[11.5px] text-[var(--app-color-on-surface-muted)]">{{ pair.label }}</p>
            <p class="mt-0.5 text-[14px] font-semibold text-[var(--md-sys-color-on-surface)] num-tabular">{{ pair.value }}</p>
          </div>
        </div>
      </div>
    </UiModal>
  </div>
</template>

<script setup>
import { ref, computed, onMounted, onBeforeUnmount } from 'vue';
import UiCard from '@/components/ui/UiCard.vue';
import UiButton from '@/components/ui/UiButton.vue';
import UiBadge from '@/components/ui/UiBadge.vue';
import UiModal from '@/components/ui/UiModal.vue';
import UiTextarea from '@/components/ui/UiTextarea.vue';
import UiCheckbox from '@/components/ui/UiCheckbox.vue';
import { useSession } from '@/composables/useSession.js';
import { useI18n } from '@/composables/useI18n.js';

const { t } = useI18n();
import {
  getEvaluationTasks,
  getEvaluationForm,
  evaluationBody,
  quickEvaluationSettings,
  runEvaluationBatch,
  getEvaluationResult
} from '@/services/academic/evaluation.js';

const { isLoggedIn } = useSession();
const tasks = ref([]);
const chosen = ref([]);
const template = ref(null);
const ratings = ref([]);
const comments = ref([]);
const loading = ref(false);
const running = ref(false);
const confirming = ref(false);
const stopRequested = ref(false);
const message = ref('');
const error = ref('');
const progress = ref({});

const selected = computed(() => tasks.value.filter(task => task.pending && task.url && chosen.value.includes(task.key)));

async function loadTasks() {
  if (!isLoggedIn.value) { error.value = t('evaluation.pleaseLogin'); return; }
  loading.value = true; error.value = '';
  try { tasks.value = await getEvaluationTasks(); chosen.value = tasks.value.filter(task => task.pending && task.url).map(task => task.key); }
  catch (err) { error.value = err.message; }
  finally { loading.value = false; if (!running.value) progress.value = {}; }
}

async function loadTemplate(quick = false) {
  if (!selected.value.length || loading.value || running.value) return;
  loading.value = true; error.value = '';
  try {
    const form = await getEvaluationForm(selected.value[0]);
    template.value = form;
    ratings.value = form.groups.map(() => '');
    comments.value = form.comments.map(() => '');
    if (quick) {
      const settings = quickEvaluationSettings(form);
      ratings.value = settings.ratings;
      comments.value = settings.comments;
      confirming.value = true;
    }
  } catch (err) { error.value = err.message; }
  finally { loading.value = false; }
}

function review() {
  if (loading.value || running.value) return;
  try { evaluationBody(template.value, { ratings: ratings.value, comments: comments.value }); error.value = ''; confirming.value = true; }
  catch (err) { error.value = err.message; }
}

async function startBatch() {
  if (running.value || loading.value) return;
  confirming.value = false; running.value = true; stopRequested.value = false; error.value = '';
  const batch = [...selected.value];
  const settings = { ratings: [...ratings.value], comments: [...comments.value] };
  try {
    const count = await runEvaluationBatch(batch, template.value, settings, {
      stopped: () => stopRequested.value,
      progress: (task, status) => { progress.value[task.key] = status; message.value = task.course + '：' + status; }
    });
    message.value = t('evaluation.batchDone', { count, suffix: stopRequested.value ? t('evaluation.batchStoppedSuffix') : t('evaluation.batchResyncSuffix') });
  } catch (err) { error.value = err.message; message.value = t('evaluation.batchFailed'); }
  finally {
    running.value = false;
    const failure = error.value;
    await loadTasks();
    if (failure) error.value = failure;
  }
}

const resultVisible = ref(false);
const resultLoading = ref(false);
const resultError = ref('');
const resultTask = ref(null);
const resultPairs = ref([]);

async function openResult(task) {
  resultTask.value = task;
  resultVisible.value = true;
  resultLoading.value = true;
  resultError.value = '';
  resultPairs.value = [];
  try {
    const { headers, rows } = await getEvaluationResult(task.resultUrl);
    const row = rows[0] || [];
    resultPairs.value = headers.map((label, index) => ({ label, value: row[index] || '—' }));
  } catch (err) {
    resultError.value = err.isSessionExpired ? t('common.sessionExpiredRelogin') : err.message || t('evaluation.resultLoadFailed');
  } finally {
    resultLoading.value = false;
  }
}

onMounted(loadTasks);
onBeforeUnmount(() => { stopRequested.value = true; });
</script>
