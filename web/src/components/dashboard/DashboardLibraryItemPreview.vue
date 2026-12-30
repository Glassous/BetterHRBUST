<template>
  <div v-if="item.type === 'card'" class="library-card-preview pointer-events-none select-none">
    <DashboardCardContent
      :card-id="item.id"
      v-bind="cardContext"
      :interactive="false"
    />
  </div>

  <div v-else class="library-header-preview pointer-events-none select-none">
    <div class="flex items-center justify-between gap-2">
      <span class="library-header-label">
        {{ item.id === 'greeting' ? t('dashLib.headerGreeting') : t('dashLib.headerCourses') }}
      </span>
      <span class="library-header-tag">{{ t('dashLib.dragBackTop') }}</span>
    </div>

    <template v-if="item.id === 'greeting'">
      <template v-if="headerPreview.festivalTitle">
        <p class="library-header-sub">{{ headerPreview.festivalSubtitle }}</p>
        <h4 class="library-header-title">{{ headerPreview.festivalTitle }}</h4>
      </template>
      <template v-else>
        <p class="library-header-sub">{{ headerPreview.greeting }}</p>
        <h4 class="library-header-title">{{ t('tab.dashboard') }}</h4>
      </template>
      <div class="library-header-meta">
        <span class="num-tabular">{{ headerPreview.dateText }}</span>
        <span class="library-header-pill">{{ headerPreview.weekText }}</span>
      </div>
    </template>

    <template v-else>
      <p class="library-header-sub">{{ headerPreview.coursePrefix }}</p>
      <h4 class="library-header-title line-clamp-2">{{ headerPreview.courseTitle }}</h4>
      <div class="library-header-meta">
        <span v-if="headerPreview.courseSubtitle" class="library-header-pill">
          {{ headerPreview.courseSubtitle }}
        </span>
        <span>{{ t('dashLib.tapOrDragHint') }}</span>
      </div>
    </template>
  </div>
</template>

<script setup>
import DashboardCardContent from './DashboardCardContent.vue';
import { useI18n } from '@/composables/useI18n.js';

const { t } = useI18n();

defineProps({
  item: {
    type: Object,
    required: true
  },
  cardContext: {
    type: Object,
    required: true
  },
  headerPreview: {
    type: Object,
    default: () => ({})
  }
});
</script>

<style scoped>
.library-card-preview {
  width: 100%;
  min-width: 0;
}

.library-card-preview :deep(.md-state-layer:hover) {
  box-shadow: none;
}

.library-header-preview {
  display: flex;
  flex-direction: column;
  gap: 4px;
  width: 100%;
  min-height: 128px;
  padding: 16px 18px;
  border-radius: var(--app-shape-bento);
  background:
    radial-gradient(circle at 85% 15%, color-mix(in srgb, var(--md-sys-color-primary) 34%, transparent), transparent 58%),
    linear-gradient(145deg, #1d2b4d 0%, #0c182b 100%);
  color: #ffffff;
  overflow: hidden;
}

.library-header-label {
  font-size: 11px;
  font-weight: 700;
  letter-spacing: 0.04em;
  color: rgba(255, 255, 255, 0.78);
}

.library-header-tag {
  font-size: 10.5px;
  font-weight: 500;
  color: rgba(255, 255, 255, 0.56);
}

.library-header-sub {
  margin-top: 6px;
  font-size: 12.5px;
  font-weight: 600;
  color: rgba(255, 255, 255, 0.86);
  line-height: 1.35;
}

.library-header-title {
  font-size: 21px;
  font-weight: 700;
  line-height: 1.2;
  letter-spacing: -0.01em;
  color: #ffffff;
}

.library-header-meta {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-top: auto;
  padding-top: 8px;
  font-size: 11.5px;
  color: rgba(255, 255, 255, 0.72);
}

.library-header-pill {
  display: inline-flex;
  align-items: center;
  padding: 2px 9px;
  border-radius: var(--md-sys-shape-corner-full);
  background: rgba(255, 255, 255, 0.16);
  color: #ffffff;
  font-weight: 600;
}
</style>
