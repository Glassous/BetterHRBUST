<template>
  <div class="space-y-5 max-w-4xl">
    <UiCard body-class="p-4">
      <div class="flex flex-col gap-3.5 sm:flex-row sm:items-center sm:justify-between">
        <div class="flex items-center gap-3 min-w-0">
          <div class="w-10 h-10 rounded-xl bg-zinc-800 text-white dark:bg-zinc-200 dark:text-zinc-900 flex items-center justify-center shrink-0">
            <Icon name="users" customClass="w-5 h-5" />
          </div>
          <div class="min-w-0">
            <h1 class="text-base font-bold text-zinc-900 dark:text-zinc-100 tracking-tight">{{ t('admins.title') }}</h1>
            <p class="text-[11px] text-zinc-500 dark:text-zinc-400 mt-0.5">
              {{ t('admins.subtitle') }}
            </p>
          </div>
        </div>
        <UiButton variant="primary" @click="openCreateModal">
          <template #prefix>
            <Icon name="plus" customClass="w-4 h-4" />
          </template>
          {{ t('admins.createBtn') }}
        </UiButton>
      </div>
    </UiCard>

    <div v-if="loading" class="p-8 rounded-xl border border-zinc-200/80 dark:border-zinc-800 bg-white dark:bg-[#1c1e24] flex items-center justify-center gap-2.5 text-xs text-zinc-500">
      <Icon name="refresh" customClass="w-4 h-4 animate-spin" />
      {{ t('admins.loading') }}
    </div>

    <div v-else class="space-y-3">
      <div
        v-for="admin in admins"
        :key="admin.id"
        class="p-4 rounded-xl border border-zinc-200/80 dark:border-zinc-800 bg-white dark:bg-[#1c1e24] flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between"
      >
        <div class="flex items-center gap-3 min-w-0">
          <div class="w-10 h-10 rounded-full bg-zinc-200 dark:bg-zinc-700 text-zinc-800 dark:text-zinc-200 font-bold text-sm flex items-center justify-center shrink-0">
            {{ (admin.nickname || admin.username).slice(0, 1).toUpperCase() }}
          </div>
          <div class="min-w-0">
            <div class="flex items-center gap-2 flex-wrap">
              <span class="text-sm font-semibold text-zinc-900 dark:text-zinc-100 truncate">
                {{ admin.nickname || admin.username }}
              </span>
              <UiBadge :variant="admin.role === 'super' ? 'info' : 'default'" size="sm">
                {{ admin.role === 'super' ? t('common.superAdmin') : t('common.admin') }}
              </UiBadge>
              <UiBadge
                :variant="admin.status === 'active' ? 'success' : 'danger'"
                size="sm"
                :dot="admin.status !== 'active'"
              >
                {{ admin.status === 'active' ? t('admins.statusActive') : t('admins.statusSuspended') }}
              </UiBadge>
              <UiBadge v-if="admin.mustChangePassword" variant="warning" size="sm">{{ t('admins.mustChangePassword') }}</UiBadge>
            </div>
            <div class="text-[11px] text-zinc-400 mt-1 truncate">
              {{ t('admins.metaCreatedAt', { username: admin.username, time: formatDateTime(admin.createdAt) }) }}
              <span v-if="admin.createdBy">{{ t('admins.metaCreatedBy', { creator: admin.createdBy }) }}</span>
            </div>
          </div>
        </div>

        <div class="flex items-center gap-2 shrink-0">
          <UiButton
            v-if="admin.role !== 'super' && admin.status === 'active'"
            variant="outline"
            size="sm"
            @click="askSuspend(admin)"
          >
            <template #prefix>
              <Icon name="ban" customClass="w-3.5 h-3.5" />
            </template>
            {{ t('admins.suspendBtn') }}
          </UiButton>
          <UiButton
            v-else-if="admin.role !== 'super'"
            variant="secondary"
            size="sm"
            :loading="actionLoading"
            @click="setStatus(admin, 'active')"
          >
            <template #prefix>
              <Icon name="check" customClass="w-3.5 h-3.5" />
            </template>
            {{ t('admins.restoreBtn') }}
          </UiButton>
          <span v-else class="text-[11px] text-zinc-400">{{ t('admins.cannotSuspend') }}</span>
        </div>
      </div>
    </div>

    <!-- 新建管理员 -->
    <UiModal v-model="showCreateModal" :title="t('admins.createModalTitle')" max-width="md">
      <form class="space-y-4" @submit.prevent="submitCreate">
        <div>
          <label class="block text-xs font-medium text-zinc-700 dark:text-zinc-300 mb-1.5">{{ t('admins.nickname') }}</label>
          <UiInput v-model="form.nickname" :placeholder="t('admins.nicknamePlaceholder')" :maxlength="32">
            <template #prefix>
              <Icon name="profile" customClass="w-4 h-4" />
            </template>
          </UiInput>
        </div>

        <div>
          <label class="block text-xs font-medium text-zinc-700 dark:text-zinc-300 mb-1.5">{{ t('admins.username') }}</label>
          <UiInput v-model="form.username" :placeholder="t('admins.usernamePlaceholder')">
            <template #prefix>
              <Icon name="users" customClass="w-4 h-4" />
            </template>
          </UiInput>
        </div>

        <div>
          <label class="block text-xs font-medium text-zinc-700 dark:text-zinc-300 mb-1.5">
            {{ t('admins.initialPassword') }} <span class="text-zinc-400 dark:text-zinc-500 font-normal">{{ t('admins.initialPasswordHint') }}</span>
          </label>
          <UiInput v-model="form.password" :placeholder="t('admins.initialPasswordPlaceholder')">
            <template #prefix>
              <Icon name="key" customClass="w-4 h-4" />
            </template>
          </UiInput>
        </div>

        <div class="p-3 rounded-xl border border-zinc-200/80 dark:border-zinc-800 bg-zinc-50/60 dark:bg-zinc-800/30 text-[11px] text-zinc-500 leading-relaxed">
          {{ t('admins.createNote') }}
        </div>

        <div
          v-if="createError"
          class="p-3 rounded-xl border border-rose-500/20 bg-rose-500/10 text-rose-600 dark:text-rose-400 text-xs flex items-start gap-2"
        >
          <Icon name="alert-triangle" customClass="w-4 h-4 shrink-0 mt-0.5" />
          <span class="flex-1 leading-relaxed">{{ createError }}</span>
        </div>
      </form>

      <template #footer>
        <UiButton variant="ghost" size="sm" @click="showCreateModal = false">{{ t('common.cancel') }}</UiButton>
        <UiButton variant="primary" size="sm" :loading="actionLoading" @click="submitCreate">
          {{ t('admins.createConfirm') }}
        </UiButton>
      </template>
    </UiModal>

    <!-- 初始密码一次性展示 -->
    <UiModal v-model="showCredentialModal" :title="t('admins.credentialTitle')" max-width="md">
      <p class="text-xs text-zinc-600 dark:text-zinc-400 leading-relaxed">
        {{ t('admins.credentialDesc') }}
      </p>
      <div class="mt-4 rounded-xl border border-zinc-200/80 dark:border-zinc-800 divide-y divide-zinc-100 dark:divide-zinc-800/80">
        <div class="flex items-center justify-between gap-3 p-3.5">
          <span class="text-[11px] text-zinc-400 shrink-0">{{ t('admins.username') }}</span>
          <span class="text-xs font-mono text-zinc-800 dark:text-zinc-200">{{ createdAccount.username }}</span>
        </div>
        <div class="flex items-center justify-between gap-3 p-3.5">
          <span class="text-[11px] text-zinc-400 shrink-0">{{ t('admins.initialPassword') }}</span>
          <div class="flex items-center gap-2 min-w-0">
            <span class="text-xs font-mono font-semibold text-zinc-900 dark:text-zinc-100 break-all">
              {{ createdAccount.initialPassword }}
            </span>
            <button
              type="button"
              class="p-1.5 rounded-lg text-zinc-400 hover:text-zinc-700 dark:hover:text-zinc-200 hover:bg-zinc-100 dark:hover:bg-zinc-800 cursor-pointer shrink-0"
              :title="t('admins.copyPassword')"
              @click="copyPassword"
            >
              <Icon name="check-circle" customClass="w-4 h-4" />
            </button>
          </div>
        </div>
      </div>
      <template #footer>
        <UiButton variant="primary" size="sm" @click="showCredentialModal = false">{{ t('admins.savedBtn') }}</UiButton>
      </template>
    </UiModal>

    <!-- 暂停确认 -->
    <UiModal v-model="showSuspendModal" :title="t('admins.suspendModalTitle')" max-width="sm">
      <p class="text-xs text-zinc-600 dark:text-zinc-400 leading-relaxed">
        {{ t('admins.suspendModalDesc', { name: suspending?.nickname || suspending?.username }) }}
      </p>
      <template #footer>
        <UiButton variant="ghost" size="sm" @click="showSuspendModal = false">{{ t('common.cancel') }}</UiButton>
        <UiButton variant="danger" size="sm" :loading="actionLoading" @click="confirmSuspend">{{ t('admins.suspendConfirm') }}</UiButton>
      </template>
    </UiModal>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue';
import UiCard from '@/components/ui/UiCard.vue';
import UiBadge from '@/components/ui/UiBadge.vue';
import UiButton from '@/components/ui/UiButton.vue';
import UiInput from '@/components/ui/UiInput.vue';
import UiModal from '@/components/ui/UiModal.vue';
import Icon from '@/components/icons/Icon.vue';
import { adminApi } from '@/services/api.js';
import { useToast } from '@/composables/useToast.js';
import { useI18n } from '@/composables/useI18n.js';
import { formatDateTime } from '@/utils/format.js';

const { showToast } = useToast();
const { t } = useI18n();

const admins = ref([]);
const loading = ref(true);
const actionLoading = ref(false);
const showCreateModal = ref(false);
const showCredentialModal = ref(false);
const showSuspendModal = ref(false);
const createError = ref('');
const suspending = ref(null);
const createdAccount = reactive({ username: '', initialPassword: '' });

const form = reactive({ nickname: '', username: '', password: '' });

async function load() {
  loading.value = true;
  try {
    const data = await adminApi.listUsers();
    admins.value = data.items || [];
  } catch (error) {
    showToast({ title: t('admins.loadFailed'), message: error?.message, type: 'danger' });
  } finally {
    loading.value = false;
  }
}

function openCreateModal() {
  form.nickname = '';
  form.username = '';
  form.password = '';
  createError.value = '';
  showCreateModal.value = true;
}

async function submitCreate() {
  if (!form.nickname.trim() || !form.username.trim()) {
    createError.value = t('admins.missingFields');
    return;
  }
  actionLoading.value = true;
  createError.value = '';
  try {
    const data = await adminApi.createUser({
      nickname: form.nickname.trim(),
      username: form.username.trim(),
      password: form.password.trim()
    });
    createdAccount.username = data.user.username;
    createdAccount.initialPassword = data.initialPassword;
    showCreateModal.value = false;
    showCredentialModal.value = true;
    await load();
  } catch (error) {
    createError.value = error?.message || t('admins.createFailed');
  } finally {
    actionLoading.value = false;
  }
}

function askSuspend(admin) {
  suspending.value = admin;
  showSuspendModal.value = true;
}

async function confirmSuspend() {
  if (!suspending.value) return;
  actionLoading.value = true;
  try {
    await setStatus(suspending.value, 'suspended');
    showSuspendModal.value = false;
  } finally {
    actionLoading.value = false;
    suspending.value = null;
  }
}

async function setStatus(admin, status) {
  actionLoading.value = true;
  try {
    await adminApi.setUserStatus(admin.id, status);
    await load();
    showToast({
      title: status === 'suspended' ? t('admins.suspendedToast') : t('admins.restoredToast'),
      type: 'success'
    });
  } catch (error) {
    showToast({ title: t('admins.actionFailed'), message: error?.message, type: 'danger' });
  } finally {
    actionLoading.value = false;
  }
}

async function copyPassword() {
  try {
    await navigator.clipboard.writeText(createdAccount.initialPassword);
    showToast({ title: t('admins.copiedToast'), type: 'success' });
  } catch {
    showToast({ title: t('admins.copyFailedTitle'), message: t('admins.copyFailedMsg'), type: 'warning' });
  }
}

onMounted(load);
</script>
