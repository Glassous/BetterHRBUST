<template>
  <div
    class="m3-textarea w-full"
    :data-focused="focused ? 'true' : 'false'"
    :data-error="error ? 'true' : 'false'"
    :data-disabled="disabled ? 'true' : 'false'"
  >
    <div class="m3-textarea__box">
      <label v-if="label" class="m3-textarea__label" :for="id || undefined">{{ label }}</label>
      <textarea
        ref="textareaRef"
        v-bind="$attrs"
        :id="id || undefined"
        :value="modelValue"
        :placeholder="label ? undefined : placeholder"
        :disabled="disabled"
        :readonly="readonly"
        :rows="rows"
        :maxlength="maxlength > 0 ? maxlength : undefined"
        :aria-invalid="error || undefined"
        :class="['m3-textarea__input', size === 'sm' ? 'text-[13px]' : '', customClass]"
        @focus="focused = true"
        @blur="onBlur"
        @input="$emit('update:modelValue', $event.target.value)"
      />
    </div>
    <div
      v-if="$slots.hint || (maxlength > 0 && showCounter)"
      class="m3-textarea__support"
    >
      <slot name="hint" />
      <span v-if="maxlength > 0 && showCounter" class="num-tabular shrink-0">
        {{ String(modelValue ?? '').length }}/{{ maxlength }}
      </span>
    </div>
  </div>
</template>

<script setup>
import { ref } from 'vue';

/**
 * M3 填充式多行文本框
 *
 * 与 UiInput 共用容器语言：surface-container-highest、顶部 4px 圆角、
 * 1px 底部指示线（聚焦转 2px primary）。
 */
defineOptions({ inheritAttrs: false });

const props = defineProps({
  id: {
    type: String,
    default: ''
  },
  modelValue: {
    type: String,
    default: ''
  },
  placeholder: {
    type: String,
    default: ''
  },
  label: {
    type: String,
    default: ''
  },
  rows: {
    type: Number,
    default: 6
  },
  // 为 0 表示不限制输入长度（长度仍由页面自行校验）
  maxlength: {
    type: Number,
    default: 0
  },
  showCounter: {
    type: Boolean,
    default: true
  },
  size: {
    type: String,
    default: 'md'
  },
  error: {
    type: Boolean,
    default: false
  },
  disabled: {
    type: Boolean,
    default: false
  },
  readonly: {
    type: Boolean,
    default: false
  },
  customClass: {
    type: String,
    default: ''
  }
});

const emit = defineEmits(['update:modelValue', 'blur']);

const textareaRef = ref(null);
const focused = ref(false);

function onBlur(event) {
  focused.value = false;
  emit('blur', event);
}

defineExpose({
  focus: () => textareaRef.value?.focus()
});
</script>

<style scoped>
.m3-textarea {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.m3-textarea__box {
  position: relative;
  padding: 8px 16px 12px;
  border-radius: var(--md-sys-shape-corner-extra-small) var(--md-sys-shape-corner-extra-small) 0 0;
  background-color: var(--md-sys-color-surface-container-highest);
  transition: background-color var(--md-sys-motion-duration-short3) var(--md-sys-motion-easing-emphasized);
}

.m3-textarea__box::after {
  content: "";
  position: absolute;
  left: 0;
  right: 0;
  bottom: 0;
  height: 1px;
  background-color: var(--md-sys-color-on-surface-variant);
  transition:
    height var(--md-sys-motion-duration-short3) var(--md-sys-motion-easing-emphasized),
    background-color var(--md-sys-motion-duration-short3) var(--md-sys-motion-easing-emphasized);
}

.m3-textarea[data-focused="true"] .m3-textarea__box::after {
  height: 2px;
  background-color: var(--md-sys-color-primary);
}

.m3-textarea[data-error="true"] .m3-textarea__box::after {
  height: 2px;
  background-color: var(--md-sys-color-error);
}

.m3-textarea__label {
  display: block;
  padding-top: 8px;
  font-size: var(--md-sys-typescale-body-small-size);
  line-height: var(--md-sys-typescale-body-small-line-height);
  color: var(--md-sys-color-on-surface-variant);
}

.m3-textarea[data-error="true"] .m3-textarea__label {
  color: var(--md-sys-color-error);
}

.m3-textarea__input {
  display: block;
  width: 100%;
  min-height: 56px;
  border: 0;
  outline: none;
  resize: vertical;
  background: transparent;
  color: var(--md-sys-color-on-surface);
  font-size: var(--md-sys-typescale-body-large-size);
  line-height: var(--md-sys-typescale-body-large-line-height);
  padding: 4px 0;
}

.m3-textarea__input::placeholder {
  color: var(--md-sys-color-on-surface-variant);
  opacity: 1;
}

.m3-textarea__support {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 0 16px;
  font-size: var(--md-sys-typescale-body-small-size);
  line-height: var(--md-sys-typescale-body-small-line-height);
  color: var(--md-sys-color-on-surface-variant);
}

.m3-textarea[data-disabled="true"] .m3-textarea__input {
  opacity: var(--md-sys-state-disabled-content-opacity);
}
</style>
