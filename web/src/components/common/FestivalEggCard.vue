<template>
  <UiBentoCard
    v-if="festival"
    tone="surface"
    shape="hero"
    padding="lg"
  >
    <div class="flex items-center gap-4 min-w-0">
      <img
        v-if="festivalImage"
        :src="festivalImage"
        :alt="festival.title"
        class="w-24 sm:w-28 h-auto shrink-0 rounded-2xl object-contain"
      />
      <div class="min-w-0">
        <div class="flex items-center gap-2 flex-wrap">
          <span class="text-[17px] font-bold text-[var(--md-sys-color-on-surface)] tracking-tight">
            {{ festival.title }}
          </span>
          <span class="inline-flex items-center px-2 py-0.5 rounded-full text-[11px] font-medium bg-[var(--md-sys-color-tertiary-container)] text-[var(--md-sys-color-on-tertiary-container)]">
            {{ festival.badge }}
          </span>
        </div>
        <p class="text-[13px] text-[var(--md-sys-color-on-surface-variant)] mt-1 leading-relaxed">
          {{ festival.subtitle }}
        </p>
      </div>
    </div>
  </UiBentoCard>
</template>

<script setup>
import { computed } from 'vue';
import UiBentoCard from '@/components/ui/UiBentoCard.vue';
import holidayChristmasImg from '@/assets/holiday-christmas.webp';

const FESTIVAL_IMAGES = {
  christmas: holidayChristmasImg
};

const props = defineProps({
  festival: {
    type: Object,
    default: null
  }
});

const festivalImage = computed(() =>
  props.festival ? FESTIVAL_IMAGES[props.festival.id] || '' : ''
);
</script>
