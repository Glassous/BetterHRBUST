<template>
  <div class="max-w-5xl mx-auto space-y-5">
    <div class="flex flex-col sm:flex-row sm:items-start sm:justify-between gap-4">
      <div>
        <h1 class="text-xl font-bold text-zinc-900 dark:text-zinc-100">{{ t('release.title') }}</h1>
        <p class="text-sm text-zinc-500 dark:text-zinc-400 mt-1">
          {{ t('release.subtitle') }}
        </p>
      </div>
      <div class="flex flex-wrap items-center gap-2.5 shrink-0">
        <button
          type="button"
          :disabled="acting || status?.syncing"
          class="px-4 py-2.5 rounded-xl text-sm font-medium bg-zinc-900 text-white dark:bg-zinc-100 dark:text-zinc-900 hover:opacity-90 disabled:opacity-50 cursor-pointer"
          @click="triggerSync(false)"
        >
          {{ acting ? t('release.processing') : t('release.checkNow') }}
        </button>
        <button
          type="button"
          :disabled="acting || status?.syncing"
          class="px-4 py-2.5 rounded-xl text-sm font-medium border border-zinc-300 dark:border-zinc-700 text-zinc-800 dark:text-zinc-200 hover:bg-zinc-100 dark:hover:bg-zinc-800 disabled:opacity-50 cursor-pointer"
          @click="triggerSync(true)"
        >
          {{ t('release.forceSync') }}
        </button>
      </div>
    </div>

    <!-- 降级与配置提醒（只显示布尔能力，不显示密钥） -->
    <div v-if="status && !status.cosConfigured" class="rounded-2xl border border-amber-200 dark:border-amber-900/60 bg-amber-50 dark:bg-amber-950/20 px-4 py-3 text-sm text-amber-800 dark:text-amber-300">
      {{ t('release.cosMissing') }}
    </div>
    <div v-if="status && !status.webhookConfigured" class="rounded-2xl border border-zinc-200 dark:border-zinc-800 bg-zinc-50 dark:bg-zinc-900/40 px-4 py-3 text-sm text-zinc-600 dark:text-zinc-400">
      {{ t('release.webhookMissing', { minutes: status.pollIntervalMinutes }) }}
    </div>
    <div v-if="status?.stale" class="rounded-2xl border border-amber-200 dark:border-amber-900/60 bg-amber-50 dark:bg-amber-950/20 px-4 py-3 text-sm text-amber-800 dark:text-amber-300">
      {{ t('release.staleBanner', { error: status.lastError || t('release.networkError') }) }}
    </div>
    <div v-if="status?.cosCircuit?.small?.open || status?.cosCircuit?.large?.open" class="rounded-2xl border border-rose-200 dark:border-rose-900/60 bg-rose-50 dark:bg-rose-950/20 px-4 py-3 text-sm text-rose-800 dark:text-rose-300">
      {{ t('release.circuitBanner') }}
      <span v-if="status?.cosCircuit?.small?.open">{{ t('release.circuitSmall', { hourlyUsed: status.cosCircuit.small.hourlyUsedMB, hourlyLimit: status.cosCircuit.small.hourlyLimitMB || '∞', dailyUsed: status.cosCircuit.small.dailyUsedMB, dailyLimit: status.cosCircuit.small.dailyLimitMB || '∞' }) }}</span>
      <span v-if="status?.cosCircuit?.small?.open && status?.cosCircuit?.large?.open">；</span>
      <span v-if="status?.cosCircuit?.large?.open">{{ t('release.circuitLarge', { hourlyUsed: status.cosCircuit.large.hourlyUsedMB, hourlyLimit: status.cosCircuit.large.hourlyLimitMB || '∞', dailyUsed: status.cosCircuit.large.dailyUsedMB, dailyLimit: status.cosCircuit.large.dailyLimitMB || '∞' }) }}</span>
    </div>

    <!-- 概览卡片 -->
    <div class="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-3.5">
      <div class="rounded-2xl bg-white dark:bg-[#1b1e24] border border-zinc-200/80 dark:border-zinc-800/80 p-4">
        <div class="text-xs text-zinc-500 dark:text-zinc-400">{{ t('release.currentVersion') }}</div>
        <div class="mt-1.5 text-lg font-bold text-zinc-900 dark:text-zinc-100 font-mono">{{ status?.current?.tagName || t('release.notSynced') }}</div>
        <div class="mt-1 text-xs text-zinc-500">{{ t('release.publishedAt', { time: formatDateTime(status?.current?.publishedAt) }) }}</div>
      </div>
      <div class="rounded-2xl bg-white dark:bg-[#1b1e24] border border-zinc-200/80 dark:border-zinc-800/80 p-4">
        <div class="text-xs text-zinc-500 dark:text-zinc-400">{{ t('release.lastTrigger') }}</div>
        <div class="mt-1.5 text-lg font-bold text-zinc-900 dark:text-zinc-100">{{ triggerLabel(status?.lastTrigger) }}</div>
        <div class="mt-1 text-xs text-zinc-500">{{ t('release.checkedAt', { time: formatDateTime(status?.lastCheckAt) }) }}</div>
      </div>
      <div class="rounded-2xl bg-white dark:bg-[#1b1e24] border border-zinc-200/80 dark:border-zinc-800/80 p-4">
        <div class="text-xs text-zinc-500 dark:text-zinc-400">{{ t('release.runtimeStatus') }}</div>
        <div class="mt-1.5 flex items-center gap-2">
          <span
            class="inline-flex items-center px-2 py-0.5 rounded-full text-xs font-medium"
            :class="status?.syncing ? 'bg-sky-100 text-sky-700 dark:bg-sky-500/15 dark:text-sky-300' : 'bg-emerald-100 text-emerald-700 dark:bg-emerald-500/15 dark:text-emerald-300'"
          >
            {{ status?.syncing ? t('release.syncing') : t('release.idle') }}
          </span>
        </div>
        <div class="mt-1.5 text-xs text-zinc-500">{{ t('release.lastSuccessAt', { time: formatDateTime(status?.lastSuccessAt) }) }}</div>
      </div>
      <div class="rounded-2xl bg-white dark:bg-[#1b1e24] border border-zinc-200/80 dark:border-zinc-800/80 p-4">
        <div class="text-xs text-zinc-500 dark:text-zinc-400">{{ t('release.mirrorPolicy') }}</div>
        <div class="mt-1.5 text-sm font-medium text-zinc-800 dark:text-zinc-200">
          {{ t('release.mirroredSummary', { mirrored: mirroredCount, total: mirrorableCount }) }}
        </div>
        <div class="mt-1 text-xs text-zinc-500">{{ t('release.policyMeta', { minutes: status?.pollIntervalMinutes || '—', keep: status?.keepVersions || '—' }) }}</div>
        <div v-if="status?.cosCircuit" class="mt-1 text-[11px] text-zinc-500">
          {{ t('release.quotaMeta', { smallUsed: status.cosCircuit.small.dailyUsedMB, smallLimit: status.cosCircuit.small.dailyLimitMB || '∞', largeUsed: status.cosCircuit.large.dailyUsedMB, largeLimit: status.cosCircuit.large.dailyLimitMB || '∞' }) }}
        </div>
      </div>
    </div>

    <!-- 附件转存列表 -->
    <div class="rounded-2xl bg-white dark:bg-[#1b1e24] border border-zinc-200/80 dark:border-zinc-800/80 overflow-hidden">
      <div class="px-5 py-3.5 border-b border-zinc-100 dark:border-zinc-800 flex items-center justify-between">
        <h2 class="text-sm font-semibold text-zinc-800 dark:text-zinc-200">{{ t('release.assetsTitle') }}</h2>
        <button
          type="button"
          class="text-xs text-zinc-500 hover:text-zinc-900 dark:hover:text-zinc-200 cursor-pointer"
          @click="loadStatus(true)"
        >
          {{ t('release.refreshStatus') }}
        </button>
      </div>

      <div v-if="loading" class="px-5 py-10 text-center text-sm text-zinc-500">{{ t('release.loading') }}</div>
      <div v-else-if="!assets.length" class="px-5 py-10 text-center text-sm text-zinc-500">
        {{ t('release.emptyAssets') }}
      </div>
      <ul v-else class="divide-y divide-zinc-100 dark:divide-zinc-800">
        <li v-for="asset in assets" :key="asset.name" class="px-5 py-4 space-y-2">
          <div class="flex flex-col sm:flex-row sm:items-center justify-between gap-2">
            <div class="min-w-0">
              <div class="text-sm font-mono text-zinc-900 dark:text-zinc-100 break-all">{{ asset.name }}</div>
              <div class="text-xs text-zinc-500 mt-0.5 flex flex-wrap items-center gap-x-2 gap-y-0.5">
                <span>{{ formatBytes(asset.size) }}</span>
                <span class="font-medium text-zinc-700 dark:text-zinc-300">· {{ platformLabel(asset.platform) }}</span>
                <span class="font-medium text-sky-600 dark:text-sky-400">· {{ t('release.downloadCount', { count: formatNumber(asset.downloads) }) }}</span>
                <span v-if="asset.digest" class="font-mono">· {{ shortDigest(asset.digest) }}</span>
                <span v-if="asset.downloadMs > 0">· {{ t('release.fetchTime', { time: formatDuration(asset.downloadMs) }) }}</span>
                <span v-if="asset.uploadMs > 0">· {{ t('release.uploadTime', { time: formatDuration(asset.uploadMs) }) }}</span>
                <span v-if="asset.uploadSpeedKBps > 0">({{ formatSpeed(asset.uploadSpeedKBps) }})</span>
                <span v-if="asset.attempts > 0" class="text-amber-600 dark:text-amber-400">· {{ t('release.attempts', { count: asset.attempts }) }}</span>
              </div>
            </div>
            <div class="flex items-center gap-2 shrink-0">
              <span
                class="inline-flex items-center px-2.5 py-1 rounded-full text-xs font-medium"
                :class="badgeClass(asset.status)"
              >
                {{ statusLabel(asset.status, asset.phase) }}
              </span>
              <a
                :href="asset.downloadUrl"
                target="_blank"
                rel="noopener noreferrer"
                class="px-3 py-1 rounded-lg text-xs font-medium border border-zinc-200 dark:border-zinc-700 text-zinc-700 dark:text-zinc-300 hover:bg-zinc-50 dark:hover:bg-zinc-800"
              >
                {{ t('release.testDownload') }}
              </a>
            </div>
          </div>
          <div v-if="asset.lastError" class="text-xs text-rose-600 dark:text-rose-400">
            {{ asset.lastError }}
            <span v-if="asset.nextRetryAt" class="text-zinc-500 ml-2">{{ t('release.retryAfter', { time: formatDateTime(asset.nextRetryAt) }) }}</span>
          </div>
        </li>
      </ul>
    </div>

    <!-- 持久下载量统计 -->
    <div v-if="downloadStats" class="rounded-2xl bg-white dark:bg-[#1b1e24] border border-zinc-200/80 dark:border-zinc-800/80 overflow-hidden">
      <div class="px-5 py-3.5 border-b border-zinc-100 dark:border-zinc-800 flex flex-col sm:flex-row sm:items-center justify-between gap-2">
        <div>
          <h2 class="text-sm font-semibold text-zinc-800 dark:text-zinc-200">{{ t('release.statsTitle') }}</h2>
          <p class="text-xs text-zinc-500 mt-0.5">
            {{ t('release.statsSubtitle') }}
          </p>
        </div>
        <div class="text-right shrink-0">
          <div class="text-[11px] text-zinc-500">{{ t('release.totalDownloads') }}</div>
          <div class="text-xl font-bold text-zinc-900 dark:text-zinc-100 font-mono">{{ formatNumber(downloadStats.totalDownloads) }}</div>
        </div>
      </div>

      <div class="p-5 space-y-5">
        <!-- 分系统总计 -->
        <div>
          <div class="text-xs font-medium text-zinc-500 dark:text-zinc-400 mb-2.5">{{ t('release.byPlatform') }}</div>
          <div class="grid grid-cols-2 sm:grid-cols-3 lg:grid-cols-6 gap-2.5">
            <div
              v-for="item in platformStats"
              :key="item.key"
              class="rounded-xl border border-zinc-200/80 dark:border-zinc-800/80 bg-zinc-50/70 dark:bg-zinc-900/40 px-3.5 py-2.5"
            >
              <div class="text-xs text-zinc-500 dark:text-zinc-400">{{ platformLabel(item.key) }}</div>
              <div class="mt-1 text-base font-bold font-mono text-zinc-900 dark:text-zinc-100">{{ formatNumber(item.count) }}</div>
            </div>
          </div>
        </div>

        <!-- 分版本总计 -->
        <div v-if="versionStats.length">
          <div class="text-xs font-medium text-zinc-500 dark:text-zinc-400 mb-2.5">{{ t('release.byVersion') }}</div>
          <div class="flex flex-wrap gap-2">
            <button
              type="button"
              class="px-3 py-1.5 rounded-xl text-xs font-medium border cursor-pointer transition-colors"
              :class="selectedStatsTag === '' ? 'bg-zinc-900 text-white border-zinc-900 dark:bg-zinc-100 dark:text-zinc-900 dark:border-zinc-100' : 'border-zinc-200 dark:border-zinc-700 text-zinc-700 dark:text-zinc-300 hover:bg-zinc-50 dark:hover:bg-zinc-800'"
              @click="selectedStatsTag = ''"
            >
              {{ t('release.allVersions', { count: formatNumber(downloadStats.totalDownloads) }) }}
            </button>
            <button
              v-for="item in versionStats"
              :key="item.key"
              type="button"
              class="px-3 py-1.5 rounded-xl text-xs font-mono border cursor-pointer transition-colors"
              :class="selectedStatsTag === item.key ? 'bg-sky-600 text-white border-sky-600 dark:bg-sky-500 dark:border-sky-500' : 'border-zinc-200 dark:border-zinc-700 text-zinc-700 dark:text-zinc-300 hover:bg-zinc-50 dark:hover:bg-zinc-800'"
              @click="selectedStatsTag = item.key"
            >
              {{ item.key }} · {{ formatNumber(item.count) }}
            </button>
          </div>
        </div>

        <!-- 历史文件明细 -->
        <div v-if="filteredStatAssets.length">
          <div class="text-xs font-medium text-zinc-500 dark:text-zinc-400 mb-2">
            {{ t('release.assetBreakdown') }}
            <span v-if="selectedStatsTag" class="font-mono ml-1">({{ selectedStatsTag }})</span>
          </div>
          <div class="overflow-x-auto rounded-xl border border-zinc-200/80 dark:border-zinc-800/80">
            <table class="min-w-full text-xs">
              <thead class="bg-zinc-50 dark:bg-zinc-900/60 text-zinc-500 dark:text-zinc-400">
                <tr>
                  <th class="text-left font-medium px-3.5 py-2">{{ t('release.colVersion') }}</th>
                  <th class="text-left font-medium px-3.5 py-2">{{ t('release.colFile') }}</th>
                  <th class="text-left font-medium px-3.5 py-2">{{ t('release.colPlatform') }}</th>
                  <th class="text-right font-medium px-3.5 py-2">{{ t('release.colDownloads') }}</th>
                  <th class="text-right font-medium px-3.5 py-2">{{ t('release.colLastDownload') }}</th>
                </tr>
              </thead>
              <tbody class="divide-y divide-zinc-100 dark:divide-zinc-800">
                <tr v-for="row in filteredStatAssets" :key="`${row.tagName}-${row.assetName}`">
                  <td class="px-3.5 py-2 font-mono text-zinc-600 dark:text-zinc-400 whitespace-nowrap">{{ row.tagName }}</td>
                  <td class="px-3.5 py-2 font-mono text-zinc-900 dark:text-zinc-100 break-all">{{ row.assetName }}</td>
                  <td class="px-3.5 py-2 text-zinc-600 dark:text-zinc-400 whitespace-nowrap">{{ platformLabel(row.platform) }}</td>
                  <td class="px-3.5 py-2 font-mono font-semibold text-right text-zinc-900 dark:text-zinc-100 whitespace-nowrap">{{ formatNumber(row.count) }}</td>
                  <td class="px-3.5 py-2 text-right text-zinc-500 whitespace-nowrap">{{ row.lastDownloadedAt ? formatDateTime(row.lastDownloadedAt) : '—' }}</td>
                </tr>
              </tbody>
            </table>
          </div>
        </div>
        <div v-else class="text-xs text-zinc-500">
          {{ t('release.noStats') }}
        </div>
      </div>
    </div>

    <div v-if="status?.retainedTags?.length" class="rounded-2xl bg-white dark:bg-[#1b1e24] border border-zinc-200/80 dark:border-zinc-800/80 p-4">
      <div class="text-xs text-zinc-500 dark:text-zinc-400 mb-2">{{ t('release.retainedTags') }}</div>
      <div class="flex flex-wrap gap-2">
        <span
          v-for="tag in status.retainedTags"
          :key="tag"
          class="px-2.5 py-1 rounded-lg text-xs font-mono bg-zinc-100 dark:bg-zinc-800 text-zinc-700 dark:text-zinc-300"
        >
          {{ tag }}
        </span>
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, onUnmounted, ref } from 'vue';
import { adminApi } from '@/services/api.js';
import { useToast } from '@/composables/useToast.js';
import { useI18n } from '@/composables/useI18n.js';
import { formatDateTime } from '@/utils/format.js';

const { showToast } = useToast();
const { t, locale } = useI18n();

const status = ref(null);
const loading = ref(false);
const acting = ref(false);
const selectedStatsTag = ref('');

let pollTimer = null;
let pollTicks = 0;

const assets = computed(() => (Array.isArray(status.value?.currentAssets) ? status.value.currentAssets : []));
const mirrorableCount = computed(() => assets.value.filter(item => item.status !== 'github_only').length);
const mirroredCount = computed(() => assets.value.filter(item => item.mirrored).length);
const downloadStats = computed(() => status.value?.downloadStats || null);
const platformStats = computed(() => (Array.isArray(downloadStats.value?.byPlatform) ? downloadStats.value.byPlatform : []));
const versionStats = computed(() => (Array.isArray(downloadStats.value?.byVersion) ? downloadStats.value.byVersion : []));
const filteredStatAssets = computed(() => {
  const list = Array.isArray(downloadStats.value?.assets) ? downloadStats.value.assets : [];
  if (!selectedStatsTag.value) return list;
  return list.filter(item => item.tagName === selectedStatsTag.value);
});

function platformLabel(value) {
  return {
    android: 'Android',
    ios: 'iOS',
    windows: 'Windows',
    macos: 'macOS',
    linux: 'Linux',
    bundle: t('release.platformBundle'),
    other: t('release.platformOther')
  }[value] || value || t('release.platformOther');
}

function formatNumber(val) {
  const n = Number(val || 0);
  if (!Number.isFinite(n)) return '0';
  return n.toLocaleString(locale.value === 'en' ? 'en-US' : 'zh-CN');
}

function triggerLabel(value) {
  return {
    startup: t('release.triggerStartup'),
    webhook: t('release.triggerWebhook'),
    poll: t('release.triggerPoll'),
    manual: t('release.triggerManual')
  }[value] || '—';
}

function statusLabel(value, phase) {
  if (value === 'transferring' || (value === 'pending' && phase)) {
    const phaseText = {
      queued: t('release.phaseQueued'),
      downloading: t('release.phaseDownloading'),
      verifying: t('release.phaseVerifying'),
      uploading: t('release.phaseUploading'),
      checking: t('release.phaseChecking')
    }[phase];
    if (phaseText) return phaseText;
  }
  return {
    ready: t('release.statusReady'),
    transferring: t('release.statusTransferring'),
    failed: t('release.statusFailed'),
    pending: t('release.statusPending'),
    github_only: t('release.statusGithubOnly')
  }[value] || value || t('release.statusUnknown');
}

function badgeClass(value) {
  switch (value) {
    case 'ready':
      return 'bg-emerald-100 text-emerald-700 dark:bg-emerald-500/15 dark:text-emerald-300';
    case 'transferring':
      return 'bg-sky-100 text-sky-700 dark:bg-sky-500/15 dark:text-sky-300';
    case 'failed':
      return 'bg-rose-100 text-rose-700 dark:bg-rose-500/15 dark:text-rose-300';
    default:
      return 'bg-zinc-100 text-zinc-600 dark:bg-zinc-800 dark:text-zinc-400';
  }
}

function formatBytes(bytes) {
  const n = Number(bytes || 0);
  if (n <= 0) return '0 B';
  const units = ['B', 'KB', 'MB', 'GB'];
  const idx = Math.min(Math.floor(Math.log(n) / Math.log(1024)), units.length - 1);
  return `${(n / Math.pow(1024, idx)).toFixed(idx === 0 ? 0 : 1)} ${units[idx]}`;
}

function formatDuration(ms) {
  const n = Number(ms || 0);
  if (n <= 0) return '0s';
  if (n < 1000) return `${n}ms`;
  const sec = n / 1000;
  if (sec < 60) return `${sec.toFixed(1)}s`;
  const min = Math.floor(sec / 60);
  return `${min}m${Math.round(sec % 60)}s`;
}

function formatSpeed(kbps) {
  const n = Number(kbps || 0);
  if (n <= 0) return '';
  if (n >= 1024) return `${(n / 1024).toFixed(2)} MB/s`;
  return `${Math.round(n)} KB/s`;
}

function shortDigest(digest) {
  const text = String(digest).replace(/^sha256:/, '');
  return `sha256:${text.slice(0, 12)}…`;
}

async function loadStatus(silent = false) {
  if (!silent) loading.value = true;
  try {
    status.value = await adminApi.getReleaseSyncStatus();
  } catch (err) {
    if (!silent) showToast({ title: t('release.loadFailed'), message: err.message || '', type: 'danger' });
  } finally {
    if (!silent) loading.value = false;
  }
}

function scheduleAutoRefresh(rounds = 60) {
  if (pollTimer) clearInterval(pollTimer);
  pollTicks = 0;
  pollTimer = setInterval(async () => {
    pollTicks += 1;
    await loadStatus(true);
    if (pollTicks >= rounds || (!status.value?.syncing && pollTicks >= 2)) {
      clearInterval(pollTimer);
      pollTimer = null;
    }
  }, 3000);
}

async function triggerSync(force) {
  acting.value = true;
  try {
    const result = await adminApi.syncReleaseNow(force);
    if (result?.started === false) {
      showToast({ title: t('release.alreadySyncing'), type: 'info' });
    } else {
      showToast({ title: force ? t('release.forceSyncStarted') : t('release.checkStarted'), message: t('release.syncStartedMsg'), type: 'success' });
    }
    scheduleAutoRefresh(20);
  } catch (err) {
    showToast({ title: t('release.syncFailed'), message: err.message || '', type: 'danger' });
  } finally {
    acting.value = false;
  }
}

onMounted(async () => {
  await loadStatus();
  if (status.value?.syncing) scheduleAutoRefresh(20);
});

onUnmounted(() => {
  if (pollTimer) {
    clearInterval(pollTimer);
    pollTimer = null;
  }
});
</script>
