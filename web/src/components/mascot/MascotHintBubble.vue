<template>
  <div
    class="mascot-hint relative shrink-0 rounded-[var(--md-sys-shape-corner-large)] bg-[var(--md-sys-color-surface-container-high)] text-[var(--md-sys-color-on-surface)] border border-[var(--md-sys-color-outline-variant)] px-3 py-2.5"
    :class="mobile ? 'mascot-hint--mobile mx-4 mb-2' : 'mascot-hint--desktop m-3 mb-0'"
    aria-label="理工娘小提示"
    role="region"
    @keydown.escape.stop.prevent="$emit('dismiss')"
  >
    <div class="flex gap-2 items-center justify-between">
      <div class="text-[11px] font-semibold text-[var(--md-sys-color-primary)]">理工娘 · 小提示</div>
      <UiIconButton variant="standard" size="xsmall" aria-label="关闭本条提示" @click="$emit('dismiss')">
        <Icon name="x" customClass="w-4 h-4" />
      </UiIconButton>
    </div>
    <div class="flex items-center gap-1.5">
      <p class="min-w-0 flex-1 text-[13px] leading-snug break-words" role="status">{{ hint.text }}</p>
      <UiButton variant="text" size="small" customClass="!px-2 shrink-0" @click="$emit('action')">{{ hint.action }}</UiButton>
    </div>
  </div>
</template>

<script setup>
import UiButton from '@/components/ui/UiButton.vue';
import UiIconButton from '@/components/ui/UiIconButton.vue';
import Icon from '@/components/icons/Icon.vue';
defineProps({ hint: { type: Object, required: true }, mobile: Boolean });
defineEmits(['dismiss', 'action']);
</script>

<style scoped>
/* One quiet, stationary balloon in normal layout. No toast/modal/animation. */
.mascot-hint::after {
  content: '';
  position: absolute;
  height: 10px;
  width: 10px;
  background: var(--md-sys-color-surface-container-high);
  border: 1px solid var(--md-sys-color-outline-variant);
  transform: rotate(45deg);
  z-index: 0;
  pointer-events: none;
}
.mascot-hint--desktop::after { bottom: -6px; right: 14px; border-top: 0; border-left: 0; }
.mascot-hint--mobile::after { top: -6px; right: 58px; border-right: 0; border-bottom: 0; }
</style>
