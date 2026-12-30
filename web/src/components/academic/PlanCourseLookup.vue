<template>
  <section :aria-label="t('planLookup.aria')" class="space-y-3">
    <label class="flex items-center gap-3 rounded-2xl border px-4 min-h-12 border-[var(--app-color-outline-hairline)] bg-[var(--md-sys-color-surface-container-low)] text-[var(--md-sys-color-on-surface-variant)] focus-within:outline focus-within:outline-2 focus-within:outline-[var(--md-sys-color-primary)]">
      <svg aria-hidden="true" width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><circle cx="10" cy="10" r="6.5"/><path d="m15 15 5 5"/></svg>
      <input v-model="query" type="search" :aria-label="t('planLookup.searchPlaceholder')" :placeholder="t('planLookup.searchPlaceholder')" class="min-w-0 flex-1 bg-transparent py-3 outline-none text-[var(--md-sys-color-on-surface)]" @keydown.esc="query = ''"/>
    </label>
    <template v-if="active">
      <div class="flex items-center justify-between gap-3">
        <p role="status" class="text-sm text-[var(--md-sys-color-on-surface-variant)]">{{ hits.length ? t('planLookup.foundGroups', { n: hits.length }) : t('planLookup.noMatch') }}</p>
        <button type="button" @click="query = ''" class="min-h-11 px-2 font-medium text-sm text-[var(--md-sys-color-primary)]">{{ t('planLookup.clearSearch') }}</button>
      </div>
      <ul v-if="hits.length" class="grid gap-3 md:grid-cols-2 items-start">
        <li v-for="({group,courses},i) in hits" :key="i" class="rounded-2xl border border-[var(--app-color-outline-hairline)] bg-[var(--app-color-card-surface)] p-4">
          <h3 class="font-semibold break-words text-[var(--md-sys-color-on-surface)]">{{ group.name || t('planLookup.unnamedGroup') }}</h3>
          <ul v-if="courses.length" class="divide-y divide-[var(--app-color-outline-hairline)] mt-1">
            <li v-for="(course,j) in courses" :key="j" class="flex flex-wrap justify-between items-baseline gap-1 py-2">
              <span class="text-sm break-words">{{ course.name || t('planLookup.unnamedCourse') }}</span>
              <span class="text-xs font-mono break-all text-[var(--md-sys-color-on-surface-variant)]">{{ course.code || t('planLookup.noCode') }}</span>
            </li>
          </ul>
          <p v-else class="mt-2 text-sm text-[var(--md-sys-color-on-surface-variant)]">{{ t('planLookup.emptyGroup') }}</p>
        </li>
      </ul>
    </template>
  </section>
</template>
<script setup>
import { computed } from 'vue';
import { searchPlanCourses } from '@/utils/planCourseSearch.js';
import { useI18n } from '@/composables/useI18n.js';

const { t } = useI18n();
const props = defineProps({groups:{type:Array,default:() => []}});
const query = defineModel({type:String,default:''});
const active = computed(() => Boolean(query.value.trim()));
const hits = computed(() => active.value ? searchPlanCourses(props.groups,query.value) : []);
</script>
<style scoped>
/* The entire search box owns the visible focus ring, including its icon. */
input:focus-visible { outline: none; }
input::-webkit-search-cancel-button { display: none; }
</style>
