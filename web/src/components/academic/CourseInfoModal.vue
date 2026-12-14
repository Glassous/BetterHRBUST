<template>
  <UiModal
    :model-value="modelValue"
    title="课程信息"
    max-width="md"
    @update:model-value="$emit('update:modelValue', $event)"
  >
    <div v-if="course" class="space-y-4">
      <div>
        <p class="text-[12px] text-[var(--app-color-on-surface-muted)]">课程名称</p>
        <p class="mt-1 text-[16px] font-semibold text-[var(--md-sys-color-on-surface)] leading-6">{{ course.name || '未知课程' }}</p>
        <p class="mt-1 text-[12.5px] font-mono text-[var(--app-color-on-surface-muted)]">{{ course.code || '—' }}</p>
      </div>

      <div class="grid grid-cols-2 gap-3">
        <div v-for="field in fields" :key="field.label" class="rounded-[var(--md-sys-shape-corner-medium)] bg-[var(--md-sys-color-surface-container-high)] px-3.5 py-2.5">
          <p class="text-[11.5px] text-[var(--app-color-on-surface-muted)]">{{ field.label }}</p>
          <p class="mt-0.5 text-[13.5px] text-[var(--md-sys-color-on-surface)] break-words">{{ field.value || '—' }}</p>
        </div>
      </div>

      <p class="text-[12px] leading-5 text-[var(--app-color-on-surface-muted)]">
        课程库只提供基础信息；任课教师、教学班与教学记录以教务原站为准。
      </p>
    </div>

    <template #footer>
      <UiButton variant="outline" size="sm" @click="openOfficial">
        在教务查看
        <template #suffix>
          <Icon name="external-link" customClass="w-3.5 h-3.5" />
        </template>
      </UiButton>
      <UiButton size="sm" @click="$emit('update:modelValue', false)">关闭</UiButton>
    </template>
  </UiModal>
</template>

<script setup>
import { computed } from 'vue';
import UiModal from '@/components/ui/UiModal.vue';
import UiButton from '@/components/ui/UiButton.vue';
import Icon from '@/components/icons/Icon.vue';

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  course: { type: Object, default: null }
});

defineEmits(['update:modelValue']);

const fields = computed(() => [
  { label: '学分', value: props.course?.credit },
  { label: '总学时', value: props.course?.hours },
  { label: '开课院系', value: props.course?.department },
  { label: '考核方式', value: props.course?.exam },
  { label: '任课教师', value: props.course?.teacher }
]);

function openOfficial() {
  window.open('/academic/manager/querycourse/index.jsdo', '_blank', 'noopener,noreferrer');
}
</script>
