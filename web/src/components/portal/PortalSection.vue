<template>
  <UiCard :title="title" :subtitle="subtitle" body-class="p-0">
    <template v-if="$slots['header-action']" #header-action>
      <slot name="header-action" />
    </template>

    <div v-if="loading" class="px-5 sm:px-6 py-4 space-y-3" aria-hidden="true">
      <UiSkeleton
        v-for="i in 3"
        :key="i"
        height="12px"
        radius="var(--md-sys-shape-corner-full)"
        :width="`${88 - i * 9}%`"
      />
    </div>

    <div v-else-if="error" class="px-5 sm:px-6 py-6 text-center space-y-3">
      <p class="text-[13px] text-[var(--app-color-on-surface-muted)]">{{ error }}</p>
      <UiButton variant="outline" size="sm" @click="$emit('retry')">{{ t('common.reload') }}</UiButton>
    </div>

    <div v-else-if="!items || items.length === 0" class="px-5 sm:px-6 py-7 text-center text-[13px] text-[var(--app-color-on-surface-muted)]">
      {{ emptyText }}
    </div>

    <div v-else :class="dense ? 'divide-y divide-[var(--app-color-outline-hairline)]' : 'divide-y divide-[var(--app-color-outline-hairline)]'">
      <button
        v-for="(item, index) in items"
        :key="item.articleId || item.href || index"
        type="button"
        class="portal-row group w-full text-left px-5 sm:px-6 flex items-start gap-3 cursor-pointer"
        :class="dense ? 'py-2.5' : 'py-3.5'"
        @click="$emit('open', item)"
      >
        <span class="mt-[7px] h-1.5 w-1.5 rounded-full shrink-0 bg-[var(--md-sys-color-primary)]/55 group-hover:bg-[var(--md-sys-color-primary)] transition-colors" />
        <span class="min-w-0 flex-1">
          <span
            class="block text-[var(--md-sys-color-on-surface)] group-hover:text-[var(--md-sys-color-primary)] transition-colors"
            :class="dense ? 'text-[13px] leading-5 line-clamp-1' : 'text-[14px] leading-6 line-clamp-2'"
          >
            {{ item.title }}
          </span>
          <span v-if="!dense && item.summary" class="mt-0.5 block text-[12.5px] text-[var(--app-color-on-surface-muted)] line-clamp-1">
            {{ item.summary }}
          </span>
        </span>
        <span class="shrink-0 flex items-center gap-1.5 pt-0.5 text-[12px] text-[var(--app-color-on-surface-muted)] font-mono num-tabular">
          <span v-if="item.external" class="portal-external">{{ t('portalArticle.originalShort') }}</span>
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
import UiSkeleton from '@/components/ui/UiSkeleton.vue';
import UiButton from '@/components/ui/UiButton.vue';
import { useI18n } from '@/composables/useI18n.js';

const { t } = useI18n();

defineProps({
  title: { type: String, required: true },
  subtitle: { type: String, default: '' },
  items: { type: Array, default: () => [] },
  loading: { type: Boolean, default: false },
  error: { type: String, default: '' },
  emptyText: { type: String, default: '' },
  dense: { type: Boolean, default: false }
});

defineEmits(['open', 'retry']);
</script>

<style scoped>
.portal-external {
  padding: 1px 5px;
  border-radius: 5px;
  font-family: inherit;
  font-size: 10.5px;
  color: var(--md-sys-color-on-surface-variant);
  background: var(--md-sys-color-surface-container-high);
}
</style>
