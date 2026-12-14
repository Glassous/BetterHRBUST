<template>
  <button type="button" class="portal-tile group" @click="$emit('select')">
    <span class="portal-tile__icon">
      <Icon :name="icon" customClass="w-[18px] h-[18px]" />
    </span>
    <span class="min-w-0 flex-1 text-left">
      <span class="flex items-center gap-2">
        <span class="text-[13.5px] font-medium leading-5 text-[var(--md-sys-color-on-surface)] line-clamp-2">{{ title }}</span>
        <UiBadge v-if="tag" variant="outline" size="sm">{{ tag }}</UiBadge>
      </span>
      <span v-if="summary" class="mt-0.5 block text-[12px] leading-5 text-[var(--app-color-on-surface-muted)] line-clamp-2">
        {{ summary }}
      </span>
    </span>
    <Icon
      name="chevron-right"
      customClass="w-4 h-4 shrink-0 text-[var(--app-color-on-surface-muted)] opacity-0 group-hover:opacity-100 transition-opacity"
    />
  </button>
</template>

<script setup>
import UiBadge from '@/components/ui/UiBadge.vue';
import Icon from '@/components/icons/Icon.vue';

defineProps({
  title: { type: String, required: true },
  summary: { type: String, default: '' },
  icon: { type: String, default: 'file-text' },
  tag: { type: String, default: '' }
});

defineEmits(['select']);
</script>

<style scoped>
.portal-tile {
  display: flex;
  align-items: flex-start;
  gap: 0.75rem;
  width: 100%;
  padding: 0.8rem 0.85rem;
  border-radius: var(--md-sys-shape-corner-large);
  border: 1px solid var(--app-color-outline-hairline);
  background: var(--app-color-card-surface);
  cursor: pointer;
  transition: border-color 160ms ease, background 160ms ease, transform 160ms ease;
}

.portal-tile:hover {
  border-color: color-mix(in srgb, var(--md-sys-color-primary) 35%, var(--app-color-outline-hairline));
  background: color-mix(in srgb, var(--md-sys-color-primary-container) 32%, var(--app-color-card-surface));
  transform: translateY(-1px);
}

.portal-tile__icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 34px;
  height: 34px;
  border-radius: 10px;
  flex-shrink: 0;
  color: var(--md-sys-color-on-primary-container);
  background: color-mix(in srgb, var(--md-sys-color-primary) 16%, transparent);
}
</style>
