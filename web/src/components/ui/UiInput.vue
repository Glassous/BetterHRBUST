<template>
  <div
    :class="['m3-field w-full', size === 'sm' ? 'm3-field--sm' : '', customClass]"
    :data-focused="focused ? 'true' : 'false'"
    :data-filled="hasValue ? 'true' : 'false'"
    :data-error="error ? 'true' : 'false'"
    :data-disabled="disabled ? 'true' : 'false'"
    :data-label="label ? 'true' : 'false'"
    :data-variant="variant"
  >
    <div class="m3-field__box">
      <span v-if="$slots.prefix" class="m3-field__leading">
        <slot name="prefix" />
      </span>

      <div class="m3-field__body">
        <label v-if="label" class="m3-field__label" :for="id || undefined">{{ label }}</label>
        <input
          ref="inputRef"
          v-bind="$attrs"
          :id="id || undefined"
          :type="type"
          :value="modelValue"
          :placeholder="label ? undefined : placeholder"
          :disabled="disabled"
          :readonly="readonly"
          :maxlength="maxlength > 0 ? maxlength : undefined"
          :autocomplete="autocomplete"
          :aria-invalid="error || undefined"
          :aria-describedby="supportId || undefined"
          class="m3-field__input"
          @focus="focused = true"
          @blur="onBlur"
          @input="$emit('update:modelValue', $event.target.value)"
          @keydown.enter="$emit('enter', $event)"
        />
      </div>

      <span v-if="$slots.suffix || (clearable && hasValue)" class="m3-field__trailing">
        <button
          v-if="clearable && hasValue"
          type="button"
          :aria-label="t('common.clearInput')"
          class="m3-field__clear md-state-layer rounded-[var(--md-sys-shape-corner-full)]"
          @click="$emit('update:modelValue', '')"
        >
          <Icon name="x" customClass="w-3.5 h-3.5" />
        </button>
        <slot name="suffix" />
      </span>
    </div>

    <div
      v-if="supportingText || errorText || (maxlength > 0 && showCounter)"
      :id="supportId"
      class="m3-field__support"
    >
      <span class="m3-field__support-text">{{ error ? (errorText || supportingText) : supportingText }}</span>
      <span v-if="maxlength > 0 && showCounter" class="num-tabular shrink-0">
        {{ String(modelValue ?? '').length }}/{{ maxlength }}
      </span>
    </div>
  </div>
</template>

<script setup>
import { computed, ref, useId } from 'vue';
import Icon from '@/components/icons/Icon.vue';
import { useI18n } from '@/composables/useI18n.js';

const { t } = useI18n();

/**
 * M3 填充式文本框（Filled Text Field）
 *
 * 56px 高、surface-container-highest 容器、顶部 4px 圆角、
 * 1px 底部指示线（聚焦转 2px primary）、浮动标签、支持文本 / 错误 / 字数统计。
 */
defineOptions({ inheritAttrs: false });

const props = defineProps({
  id: {
    type: String,
    default: ''
  },
  modelValue: {
    type: [String, Number],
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
  type: {
    type: String,
    default: 'text'
  },
  size: {
    type: String,
    default: 'md'
  },
  variant: {
    type: String,
    default: 'filled' // 'filled' | 'outlined'
  },
  clearable: {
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
  error: {
    type: Boolean,
    default: false
  },
  errorText: {
    type: String,
    default: ''
  },
  supportingText: {
    type: String,
    default: ''
  },
  showCounter: {
    type: Boolean,
    default: true
  },
  // 为 0 表示不限制长度
  maxlength: {
    type: Number,
    default: 0
  },
  // 账号类输入框建议显式声明，便于浏览器与密码管理器正确识别
  autocomplete: {
    type: String,
    default: 'off'
  },
  customClass: {
    type: String,
    default: ''
  }
});

const emit = defineEmits(['update:modelValue', 'enter', 'blur']);

const inputRef = ref(null);
const focused = ref(false);
const uid = useId();
const supportId = computed(() => (
  props.supportingText || props.errorText || props.maxlength > 0 ? `field-support-${uid}` : ''
));

const hasValue = computed(() => String(props.modelValue ?? '').length > 0);

function onBlur(event) {
  focused.value = false;
  emit('blur', event);
}

defineExpose({
  focus: () => inputRef.value?.focus()
});
</script>

<style scoped>
.m3-field {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.m3-field__box {
  position: relative;
  display: flex;
  align-items: center;
  gap: 8px;
  min-height: 56px;
  padding: 0 16px;
  border-radius: var(--md-sys-shape-corner-extra-small) var(--md-sys-shape-corner-extra-small) 0 0;
  background-color: var(--md-sys-color-surface-container-highest);
  transition: background-color var(--md-sys-motion-duration-short3) var(--md-sys-motion-easing-emphasized);
}

/* 底部指示线：默认 1px on-surface-variant，聚焦 2px primary */
.m3-field__box::after {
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

.m3-field[data-focused="true"] .m3-field__box::after {
  height: 2px;
  background-color: var(--md-sys-color-primary);
}

.m3-field[data-error="true"] .m3-field__box::after {
  background-color: var(--md-sys-color-error);
  height: 2px;
}

.m3-field__body {
  position: relative;
  flex: 1;
  min-width: 0;
  display: flex;
  align-items: center;
}

.m3-field__label {
  position: absolute;
  left: 0;
  top: 50%;
  translate: 0 -50%;
  font-size: var(--md-sys-typescale-body-large-size);
  line-height: var(--md-sys-typescale-body-large-line-height);
  color: var(--md-sys-color-on-surface-variant);
  pointer-events: none;
  transition:
    top var(--md-sys-motion-duration-short3) var(--md-sys-motion-easing-emphasized),
    translate var(--md-sys-motion-duration-short3) var(--md-sys-motion-easing-emphasized),
    font-size var(--md-sys-motion-duration-short3) var(--md-sys-motion-easing-emphasized);
}

.m3-field[data-focused="true"] .m3-field__label,
.m3-field[data-filled="true"] .m3-field__label {
  top: 8px;
  translate: 0 0;
  font-size: var(--md-sys-typescale-body-small-size);
  line-height: var(--md-sys-typescale-body-small-line-height);
}

.m3-field[data-error="true"] .m3-field__label {
  color: var(--md-sys-color-error);
}

.m3-field__input {
  width: 100%;
  min-width: 0;
  border: 0;
  outline: none;
  background: transparent;
  color: var(--md-sys-color-on-surface);
  font-size: var(--md-sys-typescale-body-large-size);
  line-height: var(--md-sys-typescale-body-large-line-height);
  padding: 20px 0 6px;
}

.m3-field[data-label="false"] .m3-field__input {
  padding: 16px 0;
}

.m3-field__input::placeholder {
  color: var(--md-sys-color-on-surface-variant);
  opacity: 1;
}

.m3-field__leading {
  display: inline-flex;
  align-items: center;
  color: var(--md-sys-color-on-surface-variant);
  flex-shrink: 0;
}

.m3-field__trailing {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  color: var(--md-sys-color-on-surface-variant);
  flex-shrink: 0;
}

.m3-field__clear {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  cursor: pointer;
  color: var(--md-sys-color-on-surface-variant);
}

.m3-field__support {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  padding: 0 16px;
  font-size: var(--md-sys-typescale-body-small-size);
  line-height: var(--md-sys-typescale-body-small-line-height);
  color: var(--md-sys-color-on-surface-variant);
}

.m3-field[data-error="true"] .m3-field__support {
  color: var(--md-sys-color-error);
}

.m3-field__support-text {
  min-width: 0;
}

.m3-field[data-disabled="true"] .m3-field__box {
  background-color: color-mix(in srgb, var(--md-sys-color-on-surface) 4%, transparent);
}

.m3-field[data-disabled="true"] .m3-field__input,
.m3-field[data-disabled="true"] .m3-field__label {
  opacity: var(--md-sys-state-disabled-content-opacity);
}

/* ---------------- 描边变体 ---------------- */
.m3-field[data-variant="outlined"] .m3-field__box {
  background-color: transparent;
  border: 1px solid var(--md-sys-color-outline-variant);
  border-radius: var(--md-sys-shape-corner-extra-small);
}

.m3-field[data-variant="outlined"] .m3-field__box::after {
  display: none;
}

.m3-field[data-variant="outlined"][data-focused="true"] .m3-field__box {
  border-color: var(--md-sys-color-primary);
  border-width: 2px;
}

.m3-field[data-variant="outlined"][data-error="true"] .m3-field__box {
  border-color: var(--md-sys-color-error);
  border-width: 2px;
}

.m3-field[data-variant="outlined"] .m3-field__label {
  padding: 0 4px;
  background-color: var(--md-sys-color-surface);
}

.m3-field[data-variant="outlined"][data-focused="true"] .m3-field__label,
.m3-field[data-variant="outlined"][data-filled="true"] .m3-field__label {
  top: 0;
  translate: 0 -50%;
}

/* ---------------- 小尺寸 ---------------- */
.m3-field--sm .m3-field__box {
  min-height: 44px;
  padding: 0 12px;
}

.m3-field--sm .m3-field__input {
  font-size: var(--md-sys-typescale-body-medium-size);
  padding: 16px 0 4px;
}

.m3-field--sm[data-label="false"] .m3-field__input {
  padding: 10px 0;
}

.m3-field--sm .m3-field__label {
  font-size: var(--md-sys-typescale-body-medium-size);
}

.m3-field--sm[data-focused="true"] .m3-field__label,
.m3-field--sm[data-filled="true"] .m3-field__label {
  font-size: var(--md-sys-typescale-label-small-size);
  top: 5px;
}

.m3-field--sm .m3-field__support {
  padding: 0 12px;
}
</style>
