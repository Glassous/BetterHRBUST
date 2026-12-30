<template>
  <UiModal :model-value="Boolean(course)" :title="t('courseResource.title')" @update:model-value="open => { if (!open) emit('close'); }">
    <div v-if="course" class="space-y-5 text-sm">
      <header>
        <p class="text-lg font-semibold leading-snug break-words">{{ course.name || t('courseResource.nameMissing') }}</p>
        <p class="text-xs text-[var(--md-sys-color-on-surface-variant)] mt-1">{{ t('courseResource.codePrefix', { id: course.id }) }}</p>
      </header>

      <section class="space-y-2">
        <h4 class="font-semibold">{{ t('courseResource.communityTitle') }} <span class="font-normal text-[var(--md-sys-color-on-surface-variant)]">· {{ t('courseResource.communitySubtitle') }}</span></h4>
        <template v-if="links.length">
          <p class="text-[var(--md-sys-color-on-surface-variant)]">
            {{ sameName ? t('courseResource.sameNameHint') : t('courseResource.openCommunityHint') }}
          </p>
          <div class="grid grid-cols-2 sm:grid-cols-4 gap-2">
            <a v-for="link in links" :key="link.label" :href="link.href" target="_blank"
              rel="noopener noreferrer" referrerpolicy="no-referrer"
              class="inline-flex items-center justify-center gap-1.5 min-h-11 px-2 rounded-[var(--md-sys-shape-corner-medium)] font-medium hover:underline focus-visible:outline-2 focus-visible:outline-offset-2"
              :class="link.label === '历年真题'
                ? 'bg-[var(--md-sys-color-primary-container)] text-[var(--md-sys-color-on-primary-container)]'
                : 'bg-[var(--md-sys-color-surface-container-low)] text-[var(--md-sys-color-primary)]'">
              {{ link.label }}<Icon name="external-link" customClass="w-3 h-3" />
            </a>
          </div>
        </template>
        <p v-else class="text-[var(--md-sys-color-on-surface-variant)]">{{ t('courseResource.missingNameForCommunity') }}</p>
      </section>

      <section class="pt-4 border-t border-[var(--app-color-outline-hairline)] space-y-2">
        <div class="flex flex-wrap items-baseline justify-between gap-x-3 gap-y-1">
          <h4 class="font-semibold">{{ t('courseResource.officialDirTitle') }}</h4>
          <p class="text-xs text-[var(--md-sys-color-on-surface-variant)]">{{ t('courseResource.localIndexDate', { date: catalog.updatedAt.slice(0, 10) }) }}</p>
        </div>
        <ul v-if="matches.length" class="space-y-2">
          <li v-for="item in matches" :key="item.category + item.id">
            <a :href="item.url" target="_blank" rel="noopener noreferrer" referrerpolicy="no-referrer"
              class="text-[var(--md-sys-color-primary)] hover:underline">{{ item.title }} ↗</a>
          </li>
        </ul>
        <p v-else class="text-[var(--md-sys-color-on-surface-variant)]">{{ t('courseResource.noIndexMatch') }}</p>
        <UiButton variant="text" size="sm" custom-class="-ml-4" @click="emit('directory')">{{ t('courseResource.browseAll') }}</UiButton>
      </section>
    </div>
  </UiModal>
</template>

<script setup>
import { computed } from 'vue';
import catalog from '../../../shared/resources.json';
import { communityLinks, matchSchoolMaterials } from '@/utils/courseResources.js';
import UiModal from '@/components/ui/UiModal.vue';
import UiButton from '@/components/ui/UiButton.vue';
import Icon from '@/components/icons/Icon.vue';
import { useI18n } from '@/composables/useI18n.js';

const { t } = useI18n();
const props = defineProps({ course: Object, sameName: Boolean });
const emit = defineEmits(['close', 'directory']);
const links = computed(() => communityLinks(props.course));
const matches = computed(() => props.course ? matchSchoolMaterials(props.course, catalog.items) : []);
</script>
