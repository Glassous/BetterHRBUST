<template>
  <div class="max-w-3xl mx-auto space-y-6">
    <div>
      <h1 class="text-xl font-bold text-zinc-900 dark:text-zinc-100">OAuth 可信来源域名</h1>
      <p class="text-sm text-zinc-500 dark:text-zinc-400 mt-1">
        管理允许接收 BetterHRBUST 桌面端学生身份认证回调的 Web 来源（Origin）。桌面端在同意授权并回跳前会校验回调地址是否属于此处配置的域名。
      </p>
    </div>

    <div class="rounded-2xl bg-white dark:bg-[#1b1e24] border border-zinc-200/80 dark:border-zinc-800/80 p-5 space-y-4">
      <form class="flex flex-col sm:flex-row gap-2.5" @submit.prevent="addOrigin">
        <input
          v-model="newOrigin"
          type="url"
          placeholder="例如 https://hrbustnekohub.vodyanitsa.top"
          class="flex-1 px-3.5 py-2.5 rounded-xl text-sm bg-zinc-50 dark:bg-zinc-900/60 border border-zinc-200 dark:border-zinc-700 text-zinc-900 dark:text-zinc-100 focus:outline-none focus:ring-2 focus:ring-zinc-400"
        />
        <button
          type="submit"
          :disabled="saving || !newOrigin.trim()"
          class="px-4 py-2.5 rounded-xl text-sm font-medium bg-zinc-900 text-white dark:bg-zinc-100 dark:text-zinc-900 hover:opacity-90 disabled:opacity-50 cursor-pointer shrink-0"
        >
          {{ saving ? '保存中…' : '添加来源' }}
        </button>
      </form>

      <div v-if="loading" class="text-sm text-zinc-500 py-4">正在加载可信来源列表…</div>

      <div v-else-if="origins.length === 0" class="text-sm text-zinc-500 py-4">
        暂未配置管理端覆盖项，桌面端将使用内置默认来源 https://hrbustnekohub.vodyanitsa.top。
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
            移除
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

const { showToast } = useToast();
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
    showToast(err.message || '加载可信来源失败', 'error');
  } finally {
    loading.value = false;
  }
}

async function saveList(next) {
  saving.value = true;
  try {
    const data = await adminApi.updateTrustedOrigins(next);
    origins.value = Array.isArray(data?.origins) ? data.origins : [];
    showToast('已更新可信来源配置', 'success');
  } catch (err) {
    showToast(err.message || '保存失败', 'error');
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
