<template>
  <Teleport to="body">
    <div class="dashboard-edit-actions" :aria-label="t('dashEdit.actionsAria')" data-bth-hints-block>
      <button
        type="button"
        class="edit-action edit-action-primary"
        :aria-label="t('dashEdit.saveAria')"
        :title="t('common.save')"
        @click="$emit('save')"
      >
        <Icon name="check" customClass="w-5 h-5" />
      </button>
      <button
        type="button"
        class="edit-action edit-action-text"
        :title="t('dashboard.restoreDefault')"
        @click="$emit('reset')"
      >
        {{ t('dashEdit.resetPreset') }}
      </button>
      <button
        type="button"
        class="edit-action edit-action-text"
        :title="t('dashEdit.exitTitle')"
        @click="$emit('cancel')"
      >
        {{ t('common.cancel') }}
      </button>
    </div>
  </Teleport>
</template>

<script setup>
import Icon from '@/components/icons/Icon.vue';
import { useI18n } from '@/composables/useI18n.js';

const { t } = useI18n();

defineEmits(['save', 'reset', 'cancel']);
</script>

<style scoped>
.dashboard-edit-actions {
  position: fixed;
  top: 76px;
  right: 16px;
  z-index: 88;
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 10px;
  pointer-events: none;
}

@media (min-width: 640px) {
  .dashboard-edit-actions {
    right: 24px;
  }
}

.edit-action {
  pointer-events: auto;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  height: 44px;
  min-width: 44px;
  padding: 0 18px;
  border-radius: var(--md-sys-shape-corner-full);
  border: 1px solid color-mix(in srgb, var(--md-sys-color-on-surface) 14%, transparent);
  background: color-mix(in srgb, var(--md-sys-color-surface-container-high) 78%, transparent);
  color: var(--md-sys-color-on-surface);
  font-size: 13px;
  font-weight: 600;
  letter-spacing: 0.01em;
  white-space: nowrap;
  cursor: pointer;
  box-shadow: var(--md-sys-elevation-level2), inset 0 1px 0 color-mix(in srgb, white 30%, transparent);
  -webkit-backdrop-filter: blur(20px) saturate(1.5);
  backdrop-filter: blur(20px) saturate(1.5);
  transition: transform 160ms var(--md-sys-motion-spring-spatial-fast),
    background-color 160ms var(--md-sys-motion-easing-emphasized);
}

.edit-action:hover {
  transform: translateY(-1px);
}

.edit-action:active {
  transform: scale(0.95);
}

.edit-action-primary {
  width: 48px;
  height: 48px;
  padding: 0;
  border-color: color-mix(in srgb, var(--md-sys-color-on-primary) 20%, transparent);
  background: color-mix(in srgb, var(--md-sys-color-primary) 86%, transparent);
  color: var(--md-sys-color-on-primary);
}

@media (prefers-reduced-transparency: reduce) {
  .edit-action {
    -webkit-backdrop-filter: none;
    backdrop-filter: none;
    background: var(--md-sys-color-surface-container-high);
  }

  .edit-action-primary {
    background: var(--md-sys-color-primary);
  }
}
</style>
