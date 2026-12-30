<template>
  <div class="space-y-6">
    <!-- 顶部搜索与分类栏 -->
    <UiCard>
      <p class="mb-3 font-medium text-sm text-[var(--md-sys-color-on-surface)]">{{ t('resources.publicTitle') }}</p>
      <div class="flex flex-wrap items-center gap-3.5">
        <div class="flex-1 min-w-0 basis-56">
          <UiInput
            v-model="query"
            :aria-label="t('resources.searchAria')"
            :placeholder="t('resources.searchPlaceholder')"
            clearable
          >
            <template #prefix>
              <Icon name="search" customClass="w-4 h-4" />
            </template>
          </UiInput>
        </div>
        <UiSelect
          v-model="category"
          :items="categoryItems"
          :aria-label="t('resources.categoryAria')"
          size="md"
          plain
          custom-class="min-w-[11rem]"
        />
      </div>

      <div class="flex flex-wrap items-center justify-between gap-2 text-[13px] text-[var(--app-color-on-surface-muted)] mt-4 pt-3.5 border-t border-[var(--app-color-outline-hairline)] num-tabular">
        <span>{{ t('resources.resultSummary', { count: filtered.length, date: catalog.updatedAt.slice(0, 10) }) }}</span>
        <a
          :href="catalog.source"
          target="_blank"
          rel="noopener noreferrer"
          class="inline-flex items-center gap-1.5 text-[var(--md-sys-color-primary)] hover:underline font-medium"
        >
          <span>{{ t('resources.officialSite') }}</span>
          <Icon name="external-link" customClass="w-3.5 h-3.5" />
        </a>
      </div>
    </UiCard>

    <!-- 结构化行式目录（单卡片容器替代 20 个高卡片堆叠） -->
    <UiCard bodyClass="p-0">
      <div v-if="!filtered.length" class="px-4 py-8 text-center">
        <p role="status" class="font-medium text-[var(--md-sys-color-on-surface)]">{{ t('resources.noResources') }}</p>
        <p class="mt-1 text-sm text-[var(--app-color-on-surface-muted)]">{{ category && query.trim() ? t('resources.hintAllCategories') : t('resources.hintShorterQuery') }}</p>
        <UiButton v-if="category || query" variant="outline" class="mt-4" @click="recoverSearch">{{ category && query.trim() ? t('resources.searchAllCategories') : t('resources.viewAll') }}</UiButton>
      </div>

      <div v-else class="divide-y divide-[var(--app-color-outline-hairline)]">
        <article
          v-for="item in visible"
          :key="item.category + item.id"
          class="px-1 sm:px-6 py-4.5 flex flex-col sm:flex-row sm:items-start justify-between gap-4 hover:bg-[var(--md-sys-color-surface-container-low)]/45 transition-colors"
        >
          <div class="min-w-0 flex-1 space-y-2.5">
            <div class="flex flex-wrap items-center gap-2.5">
              <UiBadge size="sm" variant="default">{{ item.category }}</UiBadge>
              <span class="text-xs text-[var(--app-color-on-surface-muted)] num-tabular font-mono">{{ item.date || t('resources.dateUnknown') }}</span>
            </div>

            <h4 class="text-[15px] font-semibold text-[var(--md-sys-color-on-surface)] leading-snug">
              {{ item.title }}
            </h4>

            <ul v-if="item.attachments.length" class="flex flex-wrap gap-2 pt-0.5">
              <li v-for="file in item.attachments" :key="file.url" class="max-w-full">
                <a
                  :href="file.url"
                  target="_blank"
                  rel="noopener noreferrer"
                  class="inline-flex max-w-full min-h-11 items-center gap-1.5 px-3 py-1.5 rounded-[var(--md-sys-shape-corner-medium)] border border-[var(--app-color-outline-hairline)] bg-[var(--md-sys-color-surface-container-low)] hover:bg-[var(--app-color-primary-soft)] hover:border-[var(--app-color-primary-border)] text-[13px] font-medium text-[var(--md-sys-color-primary)] transition-colors"
                >
                  <Icon name="download" customClass="w-3.5 h-3.5 shrink-0" />
                  <span class="break-all">{{ file.title || t('resources.attachment') }}</span>
                </a>
              </li>
            </ul>
            <p v-else class="text-[13px] text-[var(--app-color-on-surface-muted)]">
              {{ t('resources.noAttachment') }}
            </p>
          </div>

          <div class="shrink-0 pt-0.5">
            <a
              :href="item.url"
              target="_blank"
              rel="noopener noreferrer"
              class="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-[var(--md-sys-shape-corner-medium)] border border-[var(--md-sys-color-outline-variant)] bg-[var(--app-color-card-surface)] hover:bg-[var(--md-sys-color-surface-container-low)] text-[13px] font-medium text-[var(--md-sys-color-on-surface)] transition-all duration-150 active:scale-[0.98] whitespace-nowrap min-h-11"
            >
              <span>{{ t('resources.viewOriginal') }}</span>
              <Icon name="external-link" customClass="w-3.5 h-3.5 text-[var(--app-color-on-surface-muted)]" />
            </a>
          </div>
        </article>
      </div>

      <template v-if="filtered.length > 20" #footer>
        <div class="flex items-center justify-between gap-4">
          <UiButton size="sm" variant="outline" :disabled="page === 1" @click="page--">{{ t('common.prevPage') }}</UiButton>
          <span class="text-xs sm:text-sm font-medium text-[var(--md-sys-color-on-surface-variant)] num-tabular">{{ page }} / {{ Math.ceil(filtered.length / 20) }}</span>
          <UiButton size="sm" variant="outline" :disabled="page * 20 >= filtered.length" @click="page++">{{ t('common.nextPage') }}</UiButton>
        </div>
      </template>
    </UiCard>
  </div>
</template>

<script setup>
import { computed, ref, watch } from 'vue';
import UiCard from '@/components/ui/UiCard.vue';
import UiButton from '@/components/ui/UiButton.vue';
import UiInput from '@/components/ui/UiInput.vue';
import UiSelect from '@/components/ui/UiSelect.vue';
import UiBadge from '@/components/ui/UiBadge.vue';
import Icon from '@/components/icons/Icon.vue';
import catalog from '../../../shared/resources.json';
import { searchPublicCatalog } from '@/utils/searchPublicCatalog.js';
import { useI18n } from '@/composables/useI18n.js';

const { t } = useI18n();

const query = ref('');
const category = ref('');
const page = ref(1);

const categoryItems = computed(() => [
  { label: t('resources.allCategories'), value: '' },
  ...catalog.categories.map(item => ({ label: item.name, value: item.name }))
]);

const filtered = computed(() => searchPublicCatalog(catalog.items, query.value, category.value));

const visible = computed(() => filtered.value.slice((page.value - 1) * 20, page.value * 20));

function recoverSearch() {
  if (category.value && query.value.trim()) {
    category.value = '';
  } else {
    category.value = '';
    query.value = '';
  }
}

watch([query, category], () => {
  page.value = 1;
});
</script>
