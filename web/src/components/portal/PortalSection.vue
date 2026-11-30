<template>
  <UiCard :title="title" :subtitle="subtitle" body-class="p-0">
    <template v-if="$slots['header-action']" #header-action>
      <slot name="header-action" />
    </template>

    <div v-if="loading" class="px-5 sm:px-6 py-4 space-y-3" aria-hidden="true">
      <div v-for="i in 3" :key="i" class="portal-skeleton" :style="{ width: `${88 - i * 9}%` }" />
    </div>

    <div v-else-if="error" class="px-5 sm:px-6 py-6 text-center space-y-3">
      <p class="text-[13px] text-[var(--ink-muted)]">{{ error }}</p>
      <UiButton variant="outline" size="sm" @click="$emit('retry')">重新加载</UiButton>
    </div>

    <div v-else-if="!items || items.length === 0" class="px-5 sm:px-6 py-7 text-center text-[13px] text-[var(--ink-muted)]">
      {{ emptyText }}
    </div>

    <div v-else :class="dense ? 'divide-y divide-[var(--border-hairline)]' : 'divide-y divide-[var(--border-hairline)]'">
      <button
        v-for="(item, index) in items"
        :key="item.articleId || item.href || index"
        type="button"
        class="portal-row group w-full text-left px-5 sm:px-6 flex items-start gap-3 cursor-pointer"
        :class="dense ? 'py-2.5' : 'py-3.5'"
        @click="$emit('open', item)"
      >
        <span class="mt-[7px] h-1.5 w-1.5 rounded-full shrink-0 bg-[var(--md-primary)]/55 group-hover:bg-[var(--accent)] transition-colors" />
        <span class="min-w-0 flex-1">
          <span
            class="block text-[var(--ink-primary)] group-hover:text-[var(--accent)] transition-colors"
            :class="dense ? 'text-[13px] leading-5 line-clamp-1' : 'text-[14px] leading-6 line-clamp-2'"
          >
            {{ item.title }}
          </span>
          <span v-if="!dense && item.summary" class="mt-0.5 block text-[12.5px] text-[var(--ink-muted)] line-clamp-1">
            {{ item.summary }}
          </span>
        </span>
        <span class="shrink-0 flex items-center gap-1.5 pt-0.5 text-[12px] text-[var(--ink-muted)] font-mono num-tabular">
          <span v-if="item.external" class="portal-external">原文</span>
          {{ item.date }}
        </span>
      </button>
    </div>

    <template v-if="$slots.footer" #footer>
      <slot name="footer" />
    </template>
  </UiCard>
</template>

<script setup>
import UiCard from '@/components/ui/UiCard.vue';
import UiButton from '@/components/ui/UiButton.vue';

defineProps({
  title: { type: String, required: true },
  subtitle: { type: String, default: '' },
  items: { type: Array, default: () => [] },
  loading: { type: Boolean, default: false },
  error: { type: String, default: '' },
  emptyText: { type: String, default: '暂无内容' },
  dense: { type: Boolean, default: false }
});

defineEmits(['open', 'retry']);
</script>

<style scoped>
.portal-skeleton {
  height: 12px;
  border-radius: 9999px;
  background: linear-gradient(
    90deg,
    color-mix(in srgb, var(--ink-muted) 14%, transparent) 25%,
    color-mix(in srgb, var(--ink-muted) 6%, transparent) 37%,
    color-mix(in srgb, var(--ink-muted) 14%, transparent) 63%
  );
  background-size: 400% 100%;
  animation: portal-shimmer 1.4s ease infinite;
}

.portal-external {
  padding: 1px 5px;
  border-radius: 5px;
  font-family: var(--font-sans, inherit);
  font-size: 10.5px;
  color: var(--ink-secondary);
  background: var(--md-surface-container-high);
}

@keyframes portal-shimmer {
  0% { background-position: 100% 50%; }
  100% { background-position: 0 50%; }
}

@media (prefers-reduced-motion: reduce) {
  .portal-skeleton { animation: none; }
}
</style>
