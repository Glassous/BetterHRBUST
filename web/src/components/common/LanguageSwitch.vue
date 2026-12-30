<template>
  <div class="inline-flex items-center gap-2" :class="customClass">
    <Icon
      v-if="showIcon"
      name="globe"
      customClass="w-4 h-4 text-[var(--app-color-on-surface-muted)] shrink-0"
    />
    <UiSelect
      :model-value="preference"
      :items="languageOptions"
      :size="size"
      :plain="plain"
      :aria-label="ariaLabel || t('language.selectAria')"
      :custom-class="selectClass"
      @update:model-value="setPreference($event)"
    />
  </div>
</template>

<script setup>
import { computed } from 'vue';
import Icon from '@/components/icons/Icon.vue';
import UiSelect from '@/components/ui/UiSelect.vue';
import { useI18n } from '@/composables/useI18n.js';

const props = defineProps({
  size: {
    type: String,
    default: 'sm'
  },
  plain: {
    type: Boolean,
    default: true
  },
  showIcon: {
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
  },
  minWidth: {
    type: String,
    default: 'min-w-[140px]'
  }
});

const { t, preference, setPreference, languageOptions } = useI18n();
const selectClass = computed(() => props.minWidth);
</script>
