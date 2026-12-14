<template>
  <component
    :is="bare ? 'span' : 'label'"
    :for="bare ? undefined : (id || undefined)"
    :class="['inline-flex items-start gap-3 cursor-pointer select-none', disabled ? 'opacity-[var(--md-sys-state-disabled-content-opacity)] cursor-not-allowed' : '', customClass]"
  >
    <span class="relative inline-flex shrink-0 items-center justify-center w-10 h-10 -m-2">
      <input
        :id="id || undefined"
        type="checkbox"
        class="peer sr-only"
        :checked="checked"
        :disabled="disabled"
        :value="value"
        :aria-label="ariaLabel || undefined"
        @change="onChange"
      />
      <span
        aria-hidden="true"
        class="md-state-layer absolute inset-0 rounded-[var(--md-sys-shape-corner-full)] text-[var(--md-sys-color-on-surface)] peer-focus-visible:ring-2 peer-focus-visible:ring-[var(--md-sys-color-primary)]"
      />
      <span
        aria-hidden="true"
        class="relative flex items-center justify-center w-[18px] h-[18px] rounded-[2px] border-2 transition-colors duration-150"
        :class="boxClasses"
      >
        <svg
          v-if="checked"
          viewBox="0 0 24 24"
          class="w-3.5 h-3.5 m3-check-draw"
          fill="none"
          :stroke="checkColor"
          stroke-width="3.4"
          stroke-linecap="round"
          stroke-linejoin="round"
        >
          <path v-if="indeterminate" d="M6 12h12" />
          <path v-else d="M4.5 12.5 9.5 17.5 19.5 6.5" />
        </svg>
      </span>
    </span>
    <span v-if="$slots.default" class="text-sm leading-5 text-[var(--md-sys-color-on-surface)]">
      <slot />
    </span>
  </component>
</template>

<script setup>
import { computed } from 'vue';

/**
 * M3 Checkbox
 *
 * 18×18 方框、2dp 描边、2px 圆角，选中走 primary / on-primary；
 * 支持布尔与数组两种 v-model（数组用于多选组）。
 */
const props = defineProps({
  id: {
    type: String,
    default: ''
  },
  modelValue: {
    type: [Boolean, Array],
    default: false
  },
  value: {
    type: [String, Number],
    default: undefined
  },
  indeterminate: {
    type: Boolean,
    default: false
  },
  disabled: {
    type: Boolean,
    default: false
  },
  error: {
    type: Boolean,
    default: false
  },
  // 嵌入已有 <label> 时置为 true，避免标签嵌套
  bare: {
    type: Boolean,
    default: false
  },
  ariaLabel: {
    type: String,
    default: ''
  },
  customClass: {
    type: String,
    default: ''
  }
});

const emit = defineEmits(['update:modelValue', 'change']);

const checked = computed(() => {
  if (Array.isArray(props.modelValue)) {
    return props.value !== undefined && props.modelValue.includes(props.value);
  }
  return props.modelValue === true;
});

const boxClasses = computed(() => {
  if (checked.value || props.indeterminate) {
    return props.error
      ? 'bg-[var(--md-sys-color-error)] border-transparent'
      : 'bg-[var(--md-sys-color-primary)] border-transparent';
  }
  return props.error
    ? 'bg-transparent border-[var(--md-sys-color-error)]'
    : 'bg-transparent border-[var(--md-sys-color-outline)]';
});

const checkColor = computed(() =>
  props.error ? 'var(--md-sys-color-on-error)' : 'var(--md-sys-color-on-primary)'
);

function onChange() {
  if (Array.isArray(props.modelValue)) {
    const next = props.modelValue.filter(item => item !== props.value);
    if (!checked.value) next.push(props.value);
    emit('update:modelValue', next);
    emit('change', next);
    return;
  }
  const next = !checked.value;
  emit('update:modelValue', next);
  emit('change', next);
}
</script>
