<template>
  <UiModal
    :model-value="modelValue"
    :title="t('courseInfo.title')"
    max-width="md"
    @update:model-value="$emit('update:modelValue', $event)"
  >
    <div v-if="course" class="space-y-4">
      <div>
        <p class="text-[12px] text-[var(--app-color-on-surface-muted)]">{{ t('courseSearch.colName') }}</p>
        <p class="mt-1 text-[16px] font-semibold text-[var(--md-sys-color-on-surface)] leading-6">{{ course.name || t('courseInfo.unknownCourse') }}</p>
        <p class="mt-1 text-[12.5px] font-mono text-[var(--app-color-on-surface-muted)]">{{ course.code || '—' }}</p>
      </div>

      <div class="grid grid-cols-2 gap-3">
        <div v-for="field in fields" :key="field.label" class="rounded-[var(--md-sys-shape-corner-medium)] bg-[var(--md-sys-color-surface-container-high)] px-3.5 py-2.5">
          <p class="text-[11.5px] text-[var(--app-color-on-surface-muted)]">{{ field.label }}</p>
          <p class="mt-0.5 text-[13.5px] text-[var(--md-sys-color-on-surface)] break-words">{{ field.value || '—' }}</p>
        </div>
      </div>

      <p class="text-[12px] leading-5 text-[var(--app-color-on-surface-muted)]">
        {{ t('courseInfo.disclaimer') }}
      </p>
    </div>

    <template #footer>
      <UiButton variant="outline" size="sm" @click="openOfficial">
        {{ t('courseInfo.viewOfficial') }}
        <template #suffix>
          <Icon name="external-link" customClass="w-3.5 h-3.5" />
        </template>
      </UiButton>
      <UiButton size="sm" @click="$emit('update:modelValue', false)">{{ t('common.close') }}</UiButton>
    </template>
  </UiModal>
</template>

<script setup>
import { computed } from 'vue';
import UiModal from '@/components/ui/UiModal.vue';
import UiButton from '@/components/ui/UiButton.vue';
import Icon from '@/components/icons/Icon.vue';
import { useI18n } from '@/composables/useI18n.js';

const { t } = useI18n();

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  course: { type: Object, default: null }
});

defineEmits(['update:modelValue']);

const fields = computed(() => [
  { label: t('course.credit'), value: props.course?.credit },
  { label: t('courseInfo.totalHours'), value: props.course?.hours },
  { label: t('courseSearch.colDept'), value: props.course?.department },
  { label: t('courseInfo.assessmentMethod'), value: props.course?.exam },
  { label: t('courseInfo.instructor'), value: props.course?.teacher }
]);

function openOfficial() {
  window.open('/academic/manager/querycourse/index.jsdo', '_blank', 'noopener,noreferrer');
}
</script>
