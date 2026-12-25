<template>
  <div class="max-w-5xl mx-auto space-y-5">
    <div class="flex flex-col sm:flex-row sm:items-start sm:justify-between gap-4">
      <div>
        <h1 class="text-xl font-bold text-zinc-900 dark:text-zinc-100">版本同步与 COS 转存</h1>
        <p class="text-sm text-zinc-500 dark:text-zinc-400 mt-1">
          服务端自动接收 GitHub Release Webhook、定时轮询对账并转存附件到腾讯云 COS。页面只展示状态，不展示任何密钥。
        </p>
      </div>
      <div class="flex flex-wrap items-center gap-2.5 shrink-0">
        <button
          type="button"
          :disabled="acting || status?.syncing"
          class="px-4 py-2.5 rounded-xl text-sm font-medium bg-zinc-900 text-white dark:bg-zinc-100 dark:text-zinc-900 hover:opacity-90 disabled:opacity-50 cursor-pointer"
          @click="triggerSync(false)"
        >
          {{ acting ? '处理中…' : '立即检查' }}
        </button>
        <button
          type="button"
          :disabled="acting || status?.syncing"
          class="px-4 py-2.5 rounded-xl text-sm font-medium border border-zinc-300 dark:border-zinc-700 text-zinc-800 dark:text-zinc-200 hover:bg-zinc-100 dark:hover:bg-zinc-800 disabled:opacity-50 cursor-pointer"
          @click="triggerSync(true)"
        >
          强制重新同步
        </button>
      </div>
    </div>

    <!-- 降级与配置提醒（只显示布尔能力，不显示密钥） -->
    <div v-if="status && !status.cosConfigured" class="rounded-2xl border border-amber-200 dark:border-amber-900/60 bg-amber-50 dark:bg-amber-950/20 px-4 py-3 text-sm text-amber-800 dark:text-amber-300">
      服务端尚未完整配置腾讯云 COS（COS_REGION / COS_BUCKET / COS_SECRET_ID / COS_SECRET_KEY），版本中转接口仍可用，所有附件继续提供 GitHub 直链。
    </div>
    <div v-if="status && !status.webhookConfigured" class="rounded-2xl border border-zinc-200 dark:border-zinc-800 bg-zinc-50 dark:bg-zinc-900/40 px-4 py-3 text-sm text-zinc-600 dark:text-zinc-400">
      未配置 GITHUB_WEBHOOK_SECRET，Webhook 推送通道处于关闭状态；当前依靠每 {{ status.pollIntervalMinutes }} 分钟的定时轮询对账与手动检查。
    </div>
    <div v-if="status?.stale" class="rounded-2xl border border-amber-200 dark:border-amber-900/60 bg-amber-50 dark:bg-amber-950/20 px-4 py-3 text-sm text-amber-800 dark:text-amber-300">
      最近一次拉取 GitHub 失败，对外返回上次缓存并标记 stale：{{ status.lastError || '网络异常' }}
    </div>

    <!-- 概览卡片 -->
    <div class="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-3.5">
      <div class="rounded-2xl bg-white dark:bg-[#1b1e24] border border-zinc-200/80 dark:border-zinc-800/80 p-4">
        <div class="text-xs text-zinc-500 dark:text-zinc-400">当前对外版本</div>
        <div class="mt-1.5 text-lg font-bold text-zinc-900 dark:text-zinc-100 font-mono">{{ status?.current?.tagName || '尚未同步' }}</div>
        <div class="mt-1 text-xs text-zinc-500">发布时间：{{ formatDateTime(status?.current?.publishedAt) }}</div>
      </div>
      <div class="rounded-2xl bg-white dark:bg-[#1b1e24] border border-zinc-200/80 dark:border-zinc-800/80 p-4">
        <div class="text-xs text-zinc-500 dark:text-zinc-400">最近触发来源</div>
        <div class="mt-1.5 text-lg font-bold text-zinc-900 dark:text-zinc-100">{{ triggerLabel(status?.lastTrigger) }}</div>
        <div class="mt-1 text-xs text-zinc-500">检查时间：{{ formatDateTime(status?.lastCheckAt) }}</div>
      </div>
      <div class="rounded-2xl bg-white dark:bg-[#1b1e24] border border-zinc-200/80 dark:border-zinc-800/80 p-4">
        <div class="text-xs text-zinc-500 dark:text-zinc-400">运行状态</div>
        <div class="mt-1.5 flex items-center gap-2">
          <span
            class="inline-flex items-center px-2 py-0.5 rounded-full text-xs font-medium"
            :class="status?.syncing ? 'bg-sky-100 text-sky-700 dark:bg-sky-500/15 dark:text-sky-300' : 'bg-emerald-100 text-emerald-700 dark:bg-emerald-500/15 dark:text-emerald-300'"
          >
            {{ status?.syncing ? '同步 / 转存进行中' : '空闲就绪' }}
          </span>
        </div>
        <div class="mt-1.5 text-xs text-zinc-500">最近成功：{{ formatDateTime(status?.lastSuccessAt) }}</div>
      </div>
      <div class="rounded-2xl bg-white dark:bg-[#1b1e24] border border-zinc-200/80 dark:border-zinc-800/80 p-4">
        <div class="text-xs text-zinc-500 dark:text-zinc-400">转存与保留策略</div>
        <div class="mt-1.5 text-sm font-medium text-zinc-800 dark:text-zinc-200">
          {{ mirroredCount }}/{{ assets.length }} 个附件已走 COS
        </div>
        <div class="mt-1 text-xs text-zinc-500">轮询 {{ status?.pollIntervalMinutes || '—' }} 分钟 · 保留最近 {{ status?.keepVersions || '—' }} 版</div>
      </div>
    </div>

    <!-- 附件转存列表 -->
    <div class="rounded-2xl bg-white dark:bg-[#1b1e24] border border-zinc-200/80 dark:border-zinc-800/80 overflow-hidden">
      <div class="px-5 py-3.5 border-b border-zinc-100 dark:border-zinc-800 flex items-center justify-between">
        <h2 class="text-sm font-semibold text-zinc-800 dark:text-zinc-200">附件转存明细</h2>
        <button
          type="button"
          class="text-xs text-zinc-500 hover:text-zinc-900 dark:hover:text-zinc-200 cursor-pointer"
          @click="loadStatus(true)"
        >
          刷新状态
        </button>
      </div>

      <div v-if="loading" class="px-5 py-10 text-center text-sm text-zinc-500">正在加载同步状态…</div>
      <div v-else-if="!assets.length" class="px-5 py-10 text-center text-sm text-zinc-500">
        暂无附件记录。可点击右上角「立即检查」从 GitHub 拉取最新版本。
      </div>
      <ul v-else class="divide-y divide-zinc-100 dark:divide-zinc-800">
        <li v-for="asset in assets" :key="asset.name" class="px-5 py-4 space-y-2">
          <div class="flex flex-col sm:flex-row sm:items-center justify-between gap-2">
            <div class="min-w-0">
              <div class="text-sm font-mono text-zinc-900 dark:text-zinc-100 break-all">{{ asset.name }}</div>
              <div class="text-xs text-zinc-500 mt-0.5 flex flex-wrap items-center gap-x-2 gap-y-0.5">
                <span>{{ formatBytes(asset.size) }}</span>
                <span v-if="asset.digest" class="font-mono">· {{ shortDigest(asset.digest) }}</span>
                <span v-if="asset.downloadMs > 0">· 下载 {{ formatDuration(asset.downloadMs) }}</span>
                <span v-if="asset.uploadMs > 0">· 上传 {{ formatDuration(asset.uploadMs) }}</span>
                <span v-if="asset.uploadSpeedKBps > 0">({{ formatSpeed(asset.uploadSpeedKBps) }})</span>
                <span v-if="asset.attempts > 0" class="text-amber-600 dark:text-amber-400">· 已重试 {{ asset.attempts }} 次</span>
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
                测试下载 ↗
              </a>
            </div>
          </div>
          <div v-if="asset.lastError" class="text-xs text-rose-600 dark:text-rose-400">
            {{ asset.lastError }}
            <span v-if="asset.nextRetryAt" class="text-zinc-500 ml-2">（预计 {{ formatDateTime(asset.nextRetryAt) }} 后自动重试）</span>
          </div>
        </li>
      </ul>
    </div>

    <div v-if="status?.retainedTags?.length" class="rounded-2xl bg-white dark:bg-[#1b1e24] border border-zinc-200/80 dark:border-zinc-800/80 p-4">
      <div class="text-xs text-zinc-500 dark:text-zinc-400 mb-2">服务端当前保留的版本记录</div>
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
import { formatDateTime } from '@/utils/format.js';

const { showToast } = useToast();

const status = ref(null);
const loading = ref(false);
const acting = ref(false);

let pollTimer = null;
let pollTicks = 0;

const assets = computed(() => (Array.isArray(status.value?.currentAssets) ? status.value.currentAssets : []));
const mirroredCount = computed(() => assets.value.filter(item => item.mirrored).length);

function triggerLabel(value) {
  return {
    startup: '服务启动对账',
    webhook: 'GitHub Webhook',
    poll: '定时轮询',
    manual: '手动触发'
  }[value] || '—';
}

function statusLabel(value, phase) {
  if (value === 'transferring' || (value === 'pending' && phase)) {
    const phaseText = {
      queued: '排队中…',
      downloading: '下载中…',
      verifying: '校验中…',
      uploading: '上传中…',
      checking: '核对中…'
    }[phase];
    if (phaseText) return phaseText;
  }
  return {
    ready: '已转存 COS',
    transferring: '转存中…',
    failed: '转存失败（待重试）',
    pending: '待转存（GitHub 直链）'
  }[value] || value || '未知';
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
    if (!silent) showToast({ title: '加载版本同步状态失败', message: err.message || '', type: 'error' });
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
      showToast({ title: '已有同步任务正在执行', type: 'info' });
    } else {
      showToast({ title: force ? '已发起强制重新同步' : '已发起立即检查', message: '正在后台拉取版本信息并转存附件', type: 'success' });
    }
    scheduleAutoRefresh(20);
  } catch (err) {
    showToast({ title: '触发同步失败', message: err.message || '', type: 'error' });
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
