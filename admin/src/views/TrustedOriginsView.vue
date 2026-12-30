<template>
  <div class="max-w-3xl mx-auto space-y-6">
    <div>
      <h1 class="text-xl font-bold text-zinc-900 dark:text-zinc-100">{{ t('oauth.title') }}</h1>
      <p class="text-sm text-zinc-500 dark:text-zinc-400 mt-1">
        {{ t('oauth.subtitle') }}
      </p>
    </div>

    <div class="rounded-2xl bg-white dark:bg-[#1b1e24] border border-zinc-200/80 dark:border-zinc-800/80 p-5 space-y-4">
      <form class="flex flex-col sm:flex-row gap-2.5" @submit.prevent="addOrigin">
        <input
          v-model="newOrigin"
          type="url"
          :placeholder="t('oauth.placeholder')"
          class="flex-1 px-3.5 py-2.5 rounded-xl text-sm bg-zinc-50 dark:bg-zinc-900/60 border border-zinc-200 dark:border-zinc-700 text-zinc-900 dark:text-zinc-100 focus:outline-none focus:ring-2 focus:ring-zinc-400"
        />
        <button
          type="submit"
          :disabled="saving || !newOrigin.trim()"
          class="px-4 py-2.5 rounded-xl text-sm font-medium bg-zinc-900 text-white dark:bg-zinc-100 dark:text-zinc-900 hover:opacity-90 disabled:opacity-50 cursor-pointer shrink-0"
        >
          {{ saving ? t('common.saving') : t('oauth.addBtn') }}
        </button>
      </form>

      <div v-if="loading" class="text-sm text-zinc-500 py-4">{{ t('oauth.loading') }}</div>

      <div v-else-if="origins.length === 0" class="text-sm text-zinc-500 py-4">
        {{ t('oauth.empty') }}
      </div>

      <ul v-else class="divide-y divide-zinc-100 dark:divide-zinc-800">
        <li
          v-for="origin in origins"
          :key="origin"
          class="py-3 flex items-center justify-between gap-3"
        >
          <span class="text-sm font-mono text-zinc-800 dark:text-zinc-200 break-all">{{ origin }}</span>
          <button
            type="button"
            :disabled="saving"
            class="px-3 py-1.5 rounded-lg text-xs font-medium text-rose-600 hover:bg-rose-50 dark:text-rose-400 dark:hover:bg-rose-500/10 cursor-pointer shrink-0 disabled:opacity-50"
            @click="removeOrigin(origin)"
          >
            {{ t('oauth.removeBtn') }}
          </button>
        </li>
      </ul>
    </div>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue';
import { adminApi } from '@/services/api.js';
import { useToast } from '@/composables/useToast.js';
import { useI18n } from '@/composables/useI18n.js';

const { showToast } = useToast();
const { t } = useI18n();
const origins = ref([]);
const newOrigin = ref('');
const loading = ref(false);
const saving = ref(false);

async function loadOrigins() {
  loading.value = true;
  try {
    const data = await adminApi.getTrustedOrigins();
    origins.value = Array.isArray(data?.origins) ? data.origins : [];
  } catch (err) {
    showToast({ title: t('oauth.loadFailed'), message: err?.message || '', type: 'danger' });
  } finally {
    loading.value = false;
  }
}

async function saveList(next) {
  saving.value = true;
  try {
    const data = await adminApi.updateTrustedOrigins(next);
    origins.value = Array.isArray(data?.origins) ? data.origins : [];
    showToast({ title: t('oauth.updatedToast'), type: 'success' });
  } catch (err) {
    showToast({ title: t('oauth.saveFailed'), message: err?.message || '', type: 'danger' });
  } finally {
    saving.value = false;
  }
}

async function addOrigin() {
  const val = newOrigin.value.trim();
  if (!val) return;
  await saveList([...origins.value, val]);
  newOrigin.value = '';
}

async function removeOrigin(target) {
  await saveList(origins.value.filter(item => item !== target));
}

onMounted(loadOrigins);
</script>
