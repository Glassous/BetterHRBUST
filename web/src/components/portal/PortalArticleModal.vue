<template>
  <UiModal
    :model-value="modelValue"
    :title="article?.title || t('portal.articleDetails')"
    max-width="xl"
    @update:model-value="$emit('update:modelValue', $event)"
  >
    <div v-if="loading" class="space-y-3 py-2" aria-hidden="true">
      <div class="portal-modal-skeleton w-2/3" />
      <div class="portal-modal-skeleton w-full" />
      <div class="portal-modal-skeleton w-11/12" />
      <div class="portal-modal-skeleton w-4/5" />
    </div>

    <div v-else-if="error" class="py-8 text-center space-y-3">
      <p class="text-[13px] text-[var(--app-color-on-surface-muted)]">{{ error }}</p>
      <UiButton variant="outline" size="sm" @click="$emit('retry')">{{ t('common.reload') }}</UiButton>
    </div>

    <template v-else-if="article">
      <div class="flex flex-wrap items-center gap-3 pb-3 mb-3 text-[12.5px] text-[var(--app-color-on-surface-muted)]">
        <span v-if="article.date" class="inline-flex items-center gap-1.5">
          <Icon name="calendar" customClass="w-3.5 h-3.5" />
          {{ article.date }}
        </span>
        <span v-if="article.views" class="inline-flex items-center gap-1.5">
          <Icon name="eye" customClass="w-3.5 h-3.5" />
          {{ t('portalArticle.viewsCount', { n: article.views }) }}
        </span>
        <UiBadge v-if="article.tag" variant="outline" size="sm">{{ article.tag }}</UiBadge>
        <UiBadge v-if="article.isExternal" variant="warning" size="sm">{{ t('portalArticle.externalBadge') }}</UiBadge>
      </div>

      <MajorsTable v-if="article.table === 'majors'" />
      <div v-else-if="article.html" class="portal-article" v-html="article.html" />
      <p v-else class="py-4 text-[13px] leading-6 text-[var(--app-color-on-surface-muted)]">
        {{ article.note || (article.isExternal ? t('portal.externalNewsNote') : t('portalArticle.unparseable')) }}
      </p>

      <div v-if="article.attachments?.length" class="mt-5 pt-4">
        <p class="text-[12.5px] font-medium text-[var(--md-sys-color-on-surface-variant)] mb-2">{{ t('resources.attachment') }}</p>
        <div class="flex flex-wrap gap-2">
          <a
            v-for="file in article.attachments"
            :key="file.href"
            :href="file.href"
            target="_blank"
            rel="noopener noreferrer"
            class="portal-attachment"
          >
            <Icon name="download" customClass="w-3.5 h-3.5" />
            {{ file.name }}
          </a>
        </div>
      </div>
    </template>

    <template #footer>
      <UiButton size="sm" @click="$emit('update:modelValue', false)">{{ t('common.close') }}</UiButton>
    </template>
  </UiModal>
</template>

<script setup>
import UiModal from '@/components/ui/UiModal.vue';
import UiButton from '@/components/ui/UiButton.vue';
import UiBadge from '@/components/ui/UiBadge.vue';
import Icon from '@/components/icons/Icon.vue';
import MajorsTable from '@/components/portal/MajorsTable.vue';
import { useI18n } from '@/composables/useI18n.js';

const { t } = useI18n();

defineProps({
  modelValue: { type: Boolean, default: false },
  article: { type: Object, default: null },
  loading: { type: Boolean, default: false },
  error: { type: String, default: '' }
});

defineEmits(['update:modelValue', 'retry']);
</script>

<style scoped>
.portal-modal-skeleton {
  height: 12px;
  border-radius: 9999px;
  background: color-mix(in srgb, var(--app-color-on-surface-muted) 14%, transparent);
}

.portal-attachment {
  display: inline-flex;
  align-items: center;
  gap: 0.4rem;
  padding: 0.45rem 0.75rem;
  border-radius: 9999px;
  border: 1px solid var(--app-color-outline-hairline);
  background: var(--md-sys-color-surface-container-high);
  color: var(--md-sys-color-on-surface-variant);
  font-size: 12.5px;
  transition: border-color 160ms ease, color 160ms ease;
}

.portal-attachment:hover {
  color: var(--md-sys-color-primary);
  border-color: color-mix(in srgb, var(--md-sys-color-primary) 45%, transparent);
}

.portal-article {
  font-size: 14px;
  line-height: 1.85;
  color: var(--md-sys-color-on-surface-variant);
  word-break: break-word;
}

.portal-article :deep(p) {
  margin: 0.7em 0;
}

.portal-article :deep(br) {
  line-height: 1.9;
}

.portal-article :deep(strong),
.portal-article :deep(b) {
  color: var(--md-sys-color-on-surface);
  font-weight: 600;
}

.portal-article :deep(img) {
  display: block;
  max-width: 100%;
  height: auto;
  border-radius: 10px;
  margin: 0.8em auto;
}


.portal-article :deep(table) {
  width: 100%;
  border-collapse: collapse;
  margin: 0.8em 0;
  font-size: 13px;
}

.portal-article :deep(td),
.portal-article :deep(th) {
  border: 1px solid var(--app-color-outline-hairline);
  padding: 6px 8px;
  text-align: left;
}

.portal-article :deep(a) {
  color: var(--md-sys-color-primary);
  text-decoration: underline;
  text-underline-offset: 2px;
}

.portal-article :deep(h1),
.portal-article :deep(h2),
.portal-article :deep(h3) {
  font-size: 15px;
  font-weight: 600;
  color: var(--md-sys-color-on-surface);
  margin: 0.8em 0 0.4em;
}
</style>
