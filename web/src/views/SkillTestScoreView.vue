<template>
  <div class="space-y-6">
    <UiCard
      title="等级考试成绩"
      subtitle="四六级、计算机等级等考试的校内成绩记录"
    >
      <div class="flex flex-wrap items-center justify-between gap-3">
        <p class="text-[12.5px] leading-5 text-[var(--app-color-on-surface-muted)]">
          成绩由教务处等级考试模块维护；未参加或未出分时为空属正常。
        </p>
        <div class="flex items-center gap-2">
          <UiButton variant="outline" size="sm" :loading="loading" @click="load">
            <template #prefix>
              <Icon name="refresh" customClass="w-3.5 h-3.5" />
            </template>
            刷新
          </UiButton>
          <a
            :href="officialUrl"
            target="_blank"
            rel="noopener noreferrer"
            class="inline-flex items-center gap-1 text-[12.5px] font-medium text-[var(--md-sys-color-primary)] hover:underline"
          >
            教务原站
            <Icon name="external-link" customClass="w-3.5 h-3.5" />
          </a>
        </div>
      </div>
    </UiCard>

    <UiCard v-if="!isLoggedIn" title="需要登录" subtitle="等级考试成绩属于登录后数据">
      <div class="py-6 text-center space-y-3">
        <p class="text-[13px] text-[var(--app-color-on-surface-muted)]">登录教务后即可查看等级考试成绩。</p>
        <UiButton size="sm" @click="$emit('navigate', 'login')">去登录</UiButton>
      </div>
    </UiCard>

    <UiCard v-else title="成绩记录" :subtitle="loading ? '正在加载' : `共 ${rows.length} 条`">
      <div v-if="loading" class="py-10 text-center text-[13px] text-[var(--app-color-on-surface-muted)]">
        <UiLoadingIndicator size="md" customClass="mx-auto mb-2.5 text-[var(--md-sys-color-primary)]" />
        正在读取等级考试成绩…
      </div>

      <div v-else-if="error" class="py-8 text-center space-y-3">
        <p class="text-[13px] text-[var(--app-color-on-surface-muted)]">{{ error }}</p>
        <UiButton variant="outline" size="sm" @click="load">重新加载</UiButton>
      </div>

      <div v-else-if="rows.length === 0" class="py-10 text-center text-[13px] text-[var(--app-color-on-surface-muted)]">
        暂无等级考试成绩记录。
      </div>

      <div v-else class="overflow-x-auto">
        <table class="w-full min-w-[640px] text-[13px]">
          <thead>
            <tr class="text-left text-[12px] text-[var(--app-color-on-surface-muted)] border-b border-[var(--app-color-outline-hairline)]">
              <th v-for="header in headers" :key="header" class="py-2.5 pr-4 font-medium whitespace-nowrap">
                {{ header }}
              </th>
            </tr>
          </thead>
          <tbody>
            <tr
              v-for="(row, index) in rows"
              :key="index"
              class="border-b border-[var(--app-color-outline-hairline)] last:border-0"
            >
              <td
                v-for="(cell, cellIndex) in row"
                :key="cellIndex"
                class="py-3 pr-4 text-[var(--md-sys-color-on-surface-variant)]"
                :class="cellIndex === 0 ? 'text-[var(--md-sys-color-on-surface)]' : ''"
              >
                {{ cell || '—' }}
              </td>
            </tr>
          </tbody>
        </table>
      </div>
    </UiCard>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue';
import UiLoadingIndicator from '@/components/ui/UiLoadingIndicator.vue';
import UiCard from '@/components/ui/UiCard.vue';
import UiButton from '@/components/ui/UiButton.vue';
import Icon from '@/components/icons/Icon.vue';
import { useSession } from '@/composables/useSession.js';
import { fetchSkillTestScores } from '@/services/academic/skillTest.js';

defineEmits(['navigate']);

const officialUrl = '/academic/student/queryscore/skilltestscore.jsdo';
const { isLoggedIn } = useSession();

const loading = ref(false);
const error = ref('');
const headers = ref([]);
const rows = ref([]);

async function load() {
  if (!isLoggedIn.value) return;
  loading.value = true;
  error.value = '';
  try {
    const result = await fetchSkillTestScores();
    headers.value = result.headers;
    rows.value = result.rows;
  } catch (err) {
    headers.value = [];
    rows.value = [];
    error.value = err.isSessionExpired ? '教务会话已失效，请重新登录' : err.message || '加载失败';
  } finally {
    loading.value = false;
  }
}

onMounted(load);
</script>
