<template>
  <UiModal
    :model-value="modelValue"
    :title="existingId ? t('ttMove.titleEdit') : t('ttMove.titleConfirm')"
    max-width="md"
    @update:model-value="$emit('update:modelValue', $event)"
  >
    <form v-if="sourceMatch" :id="formId" class="space-y-4" novalidate @submit.prevent="onSubmit">
      <!-- 原安排对照卡片 -->
      <div class="rounded-[var(--md-sys-shape-corner-large)] bg-[var(--md-sys-color-surface-container)] p-3.5 border border-[var(--app-color-outline-hairline)] space-y-1.5">
        <div class="flex items-center justify-between gap-2">
          <span class="text-sm font-semibold text-[var(--md-sys-color-on-surface)] truncate">{{ sourceMatch.courseName }}</span>
          <UiBadge size="sm" variant="accent">{{ t('ttMove.fromWeekBadge', { week: formatWeek(week) }) }}</UiBadge>
        </div>
        <div class="text-xs text-[var(--md-sys-color-on-surface-variant)] flex flex-wrap gap-x-3 gap-y-1">
          <span>{{ t('ttMove.originSlotLabel', { pos: originPositionLabel }) }}</span>
          <span>{{ t('ttMove.originRoomLabel', { room: sourceMatch.originLocation || t('exam.tbd') }) }}</span>
        </div>
      </div>

      <!-- 调整后位置（支持跨周） -->
      <div class="grid grid-cols-3 gap-3">
        <div class="space-y-1">
          <label :for="`${uid}-week`" class="block text-xs font-semibold text-[var(--md-sys-color-on-surface-variant)]">{{ t('ttMove.targetWeek') }}</label>
          <select
            :id="`${uid}-week`"
            v-model.number="form.targetWeek"
            name="targetWeek"
            :aria-invalid="positionError ? 'true' : 'false'"
            class="tt-form-input"
            @change="validatePosition"
          >
            <option v-for="w in maxWeeks" :key="w" :value="w">
              {{ formatWeek(w) }}{{ w === week ? t('ttMove.thisWeekSuffix') : '' }}
            </option>
          </select>
        </div>

        <div class="space-y-1">
          <label :for="`${uid}-day`" class="block text-xs font-semibold text-[var(--md-sys-color-on-surface-variant)]">{{ t('ttMove.targetDay') }}</label>
          <select
            :id="`${uid}-day`"
            ref="daySelectRef"
            v-model.number="form.targetDay"
            name="targetDay"
            :aria-invalid="positionError ? 'true' : 'false'"
            :aria-describedby="positionError ? `${uid}-pos-err` : undefined"
            class="tt-form-input"
            @change="validatePosition"
          >
            <option v-for="(label, idx) in TIMETABLE_DAY_NAMES" :key="label" :value="idx + 1">
              {{ label }}
            </option>
          </select>
        </div>

        <div class="space-y-1">
          <label :for="`${uid}-period`" class="block text-xs font-semibold text-[var(--md-sys-color-on-surface-variant)]">
            {{ viewMode === 'base' ? t('ttMove.targetPeriodBase') : t('ttMove.targetPeriodCombine') }}
          </label>
          <select
            :id="`${uid}-period`"
            v-model.number="form.targetPeriod"
            name="targetPeriod"
            :aria-invalid="positionError ? 'true' : 'false'"
            :aria-describedby="positionError ? `${uid}-pos-err` : undefined"
            class="tt-form-input"
            @change="validatePosition"
          >
            <option v-for="slot in activeSlots" :key="slot.period" :value="slot.period">
              {{ viewMode === 'base' ? t('timetable.period', { n: slot.period }) : t('timetable.periodBlock', { n: slot.period }) }} ({{ slot.time }})
            </option>
          </select>
        </div>
      </div>

      <p
        v-if="positionError"
        :id="`${uid}-pos-err`"
        role="alert"
        class="text-xs text-[var(--app-color-danger)] bg-[var(--app-color-danger-container)] px-3 py-2 rounded-[var(--md-sys-shape-corner-medium)]"
      >
        {{ positionError }}
      </p>

      <!-- 自定义教室与教师 -->
      <div class="space-y-1">
        <label :for="`${uid}-location`" class="block text-xs font-semibold text-[var(--md-sys-color-on-surface-variant)]">
          {{ t('ttMove.targetRoom') }}
        </label>
        <input
          :id="`${uid}-location`"
          ref="locationInputRef"
          v-model="form.location"
          type="text"
          name="location"
          maxlength="60"
          :placeholder="t('ttMove.targetRoomPlaceholder')"
          class="tt-form-input"
        />
      </div>

      <div class="grid grid-cols-1 sm:grid-cols-2 gap-3">
        <div class="space-y-1">
          <label :for="`${uid}-teacher`" class="block text-xs font-semibold text-[var(--md-sys-color-on-surface-variant)]">{{ t('courseInfo.instructor') }}</label>
          <input
            :id="`${uid}-teacher`"
            v-model="form.teacher"
            type="text"
            name="teacher"
            maxlength="40"
            :placeholder="t('ttMove.teacherPlaceholder')"
            class="tt-form-input"
          />
        </div>
        <div class="space-y-1">
          <label :for="`${uid}-note`" class="block text-xs font-semibold text-[var(--md-sys-color-on-surface-variant)]">{{ t('ttMove.noteLabel') }}</label>
          <input
            :id="`${uid}-note`"
            v-model="form.note"
            type="text"
            name="note"
            maxlength="80"
            :placeholder="t('ttMove.notePlaceholder')"
            class="tt-form-input"
          />
        </div>
      </div>
    </form>

    <template #footer>
      <div class="flex items-center justify-between gap-2 w-full">
        <UiButton
          v-if="existingId"
          type="button"
          variant="outline"
          size="sm"
          @click="$emit('restore', existingId)"
        >
          <template #prefix>
            <Icon name="refresh" customClass="w-3.5 h-3.5" />
          </template>
          {{ t('ttCard.restoreOrigin') }}
        </UiButton>
        <span v-else />

        <div class="flex items-center gap-2">
          <UiButton type="button" variant="outline" size="sm" @click="$emit('update:modelValue', false)">
            {{ t('common.cancel') }}
          </UiButton>
          <UiButton type="submit" :form="formId" variant="primary" size="sm">
            {{ t('ttMove.confirmBtn') }}
          </UiButton>
        </div>
      </div>
    </template>
  </UiModal>
</template>

<script setup>
import { computed, reactive, ref, useId, watch } from 'vue';
import UiModal from '@/components/ui/UiModal.vue';
import UiButton from '@/components/ui/UiButton.vue';
import UiBadge from '@/components/ui/UiBadge.vue';
import Icon from '@/components/icons/Icon.vue';
import { BASE_SLOT_TIMES, COMBINE_SLOT_TIMES } from '@/utils/periodTimes.js';
import {
  TIMETABLE_DAY_NAMES,
  formatDaySectionLabel,
  isDifferentRescheduleTarget,
  normalizeTimetableReschedule
} from '@/utils/timetableOverrides.js';
import { useI18n } from '@/composables/useI18n.js';

const { t, formatWeek } = useI18n();

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  week: { type: Number, default: 1 },
  maxWeeks: { type: Number, default: 26 },
  viewMode: { type: String, default: 'combine' },
  sourceMatch: { type: Object, default: null },
  existingId: { type: String, default: '' },
  initialTargetWeek: { type: Number, default: 0 },
  initialTargetDay: { type: Number, default: 1 },
  initialTargetPeriod: { type: Number, default: 1 },
  initialLocation: { type: String, default: '' },
  initialTeacher: { type: String, default: '' },
  initialNote: { type: String, default: '' }
});

const emit = defineEmits(['update:modelValue', 'save', 'restore']);

const uid = useId().replace(/[^a-zA-Z0-9_-]/g, '');
const formId = `tt-reschedule-${uid}`;
const daySelectRef = ref(null);
const locationInputRef = ref(null);

const form = reactive({
  targetWeek: 1,
  targetDay: 1,
  targetPeriod: 1,
  location: '',
  teacher: '',
  note: ''
});

const positionError = ref('');

const activeSlots = computed(() =>
  props.viewMode === 'base' ? BASE_SLOT_TIMES : COMBINE_SLOT_TIMES
);

const originPositionLabel = computed(() => {
  if (!props.sourceMatch) return '';
  const period = props.viewMode === 'base'
    ? (props.sourceMatch.originBaseSections?.[0] || (props.sourceMatch.originCombineSection - 1) * 2 + 1)
    : props.sourceMatch.originCombineSection;
  return formatDaySectionLabel(props.sourceMatch.originDay, period, props.viewMode);
});

watch(
  () => [props.modelValue, props.sourceMatch, props.initialTargetWeek, props.initialTargetDay, props.initialTargetPeriod],
  ([open]) => {
    if (!open || !props.sourceMatch) return;
    form.targetWeek = Number(props.initialTargetWeek) || Number(props.week) || 1;
    form.targetDay = Number(props.initialTargetDay) || props.sourceMatch.originDay || 1;
    form.targetPeriod = Number(props.initialTargetPeriod) || 1;
    form.location = String(props.initialLocation ?? props.sourceMatch.originLocation ?? '');
    form.teacher = String(props.initialTeacher ?? props.sourceMatch.originTeacher ?? '');
    form.note = String(props.initialNote || '');
    positionError.value = '';
  },
  { immediate: true }
);

function validatePosition() {
  if (!props.sourceMatch) return false;
  if (!isDifferentRescheduleTarget(props.sourceMatch, form.targetDay, form.targetPeriod, props.viewMode, props.week, form.targetWeek)) {
    positionError.value = t('ttMove.errSamePosition');
    return false;
  }
  positionError.value = '';
  return true;
}

function onSubmit() {
  if (!validatePosition()) {
    daySelectRef.value?.focus();
    return;
  }
  const payload = normalizeTimetableReschedule({
    id: props.existingId || undefined,
    week: props.week,
    targetWeek: form.targetWeek,
    sourceMatch: props.sourceMatch,
    targetDay: form.targetDay,
    targetSectionMode: props.viewMode === 'base' ? 'base' : 'combine',
    targetCombineSection: props.viewMode === 'base' ? Math.ceil(form.targetPeriod / 2) : form.targetPeriod,
    targetBaseSection: props.viewMode === 'base' ? form.targetPeriod : (form.targetPeriod - 1) * 2 + 1,
    location: form.location,
    teacher: form.teacher,
    note: form.note
  });
  emit('save', payload);
  emit('update:modelValue', false);
}
</script>

<style scoped>
.tt-form-input {
  width: 100%;
  min-height: 40px;
  padding: 8px 12px;
  font-size: 13px;
  border-radius: var(--md-sys-shape-corner-medium);
  background-color: var(--md-sys-color-surface-container-highest);
  border: 1px solid transparent;
  color: var(--md-sys-color-on-surface);
  outline: none;
  transition: border-color 150ms ease, background-color 150ms ease;
}

.tt-form-input:hover {
  background-color: var(--md-sys-color-surface-container-high);
}

.tt-form-input:focus {
  background-color: var(--app-color-card-surface);
  border-color: var(--md-sys-color-primary);
}

.tt-form-input[aria-invalid='true'] {
  border-color: var(--app-color-danger);
  background-color: var(--app-color-danger-container);
}
</style>
