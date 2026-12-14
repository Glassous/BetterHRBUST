<template>
  <div
    :class="[
      'inline-flex max-w-full overflow-x-auto shrink-0',
      'h-10 rounded-[var(--md-sys-shape-corner-full)] border border-[var(--md-sys-color-outline-variant)]',
      customClass
    ]"
    role="group"
    :aria-label="ariaLabel || undefined"
    @keydown="onKeydown"
  >
    <button
      v-for="(tab, index) in items"
      :key="tab.value"
      :ref="el => (tabRefs[index] = el)"
      type="button"
      :tabindex="modelValue === tab.value ? 0 : -1"
      :aria-pressed="modelValue === tab.value"
      :class="[
        'md-state-layer relative inline-flex items-center justify-center gap-1.5 whitespace-nowrap shrink-0 flex-1 cursor-pointer select-none',
        'h-full px-4 text-[13px] font-medium transition-[background-color,color] duration-150',
        index > 0 ? 'border-l border-[var(--md-sys-color-outline-variant)]' : '',
        index === 0 ? 'rounded-l-[var(--md-sys-shape-corner-full)]' : '',
        index === items.length - 1 ? 'rounded-r-[var(--md-sys-shape-corner-full)]' : '',
        modelValue === tab.value
          ? 'bg-[var(--md-sys-color-secondary-container)] text-[var(--md-sys-color-on-secondary-container)]'
          : 'bg-transparent text-[var(--md-sys-color-on-surface)]'
      ]"
      @click="selectTab(tab, index)"
    >
      <svg
        v-if="checkIcon && modelValue === tab.value"
        viewBox="0 0 24 24"
        class="w-4 h-4 shrink-0"
        fill="none"
        stroke="currentColor"
        stroke-width="2.6"
        stroke-linecap="round"
        stroke-linejoin="round"
        aria-hidden="true"
      >
        <path d="M4.5 12.5 9.5 17.5 19.5 6.5" />
      </svg>
      <span>{{ tab.label }}</span>
      <span
        v-if="tab.badge"
        class="px-1.5 py-0.5 rounded-full text-[11px] leading-none bg-[var(--md-sys-color-surface-container-lowest)]/70 text-[var(--md-sys-color-on-surface-variant)]"
      >
        {{ tab.badge }}
      </span>
    </button>
  </div>
</template>

<script setup>
import { ref } from 'vue';

/**
 * M3E 分段按钮（Segmented Button）
 *
 * 视图里的 UiTabs 都是「单选过滤」，因此按规范落成 segmented button：
 * 40px 高、全圆角、段间 1px 描边分隔、选中段 secondary-container + 勾选图标。
 * 保留原 items / modelValue API 与方向键漫游。
 */
const props = defineProps({
  items: {
    type: Array,
    required: true // [{ label: '大节', value: 'combine', badge?: 2 }]
  },
  modelValue: {
    type: [String, Number],
    required: true
  },
  ariaLabel: {
    type: String,
    default: ''
  },
  checkIcon: {
    type: Boolean,
    default: true
  },
  customClass: {
    type: String,
    default: ''
  }
});

const emit = defineEmits(['update:modelValue']);

const tabRefs = ref([]);

function selectTab(tab, index) {
  if (!tab) return;
  emit('update:modelValue', tab.value);
  tabRefs.value[index]?.scrollIntoView?.({ block: 'nearest', inline: 'nearest' });
}

function onKeydown(event) {
  const count = props.items.length;
  if (count === 0) return;
  const currentIdx = Math.max(0, props.items.findIndex(item => item.value === props.modelValue));
  let nextIdx = null;
  if (event.key === 'ArrowRight') nextIdx = (currentIdx + 1) % count;
  else if (event.key === 'ArrowLeft') nextIdx = (currentIdx - 1 + count) % count;
  else if (event.key === 'Home') nextIdx = 0;
  else if (event.key === 'End') nextIdx = count - 1;
  if (nextIdx === null) return;

  event.preventDefault();
  selectTab(props.items[nextIdx], nextIdx);
  tabRefs.value[nextIdx]?.focus?.();
}
</script>
