<template>
  <div
    v-if="!isUserscript"
    class="rounded-[var(--md-sys-shape-corner-large)] border border-[var(--app-color-outline-hairline)] bg-[var(--md-sys-color-surface-container-low)] p-3.5 space-y-3"
  >
    <!-- 接入方式切换条 -->
    <div class="flex flex-wrap items-center justify-between gap-2">
      <div class="text-[12.5px] font-medium text-[var(--md-sys-color-on-surface)]">{{ t('atrust.modeLabel') }}</div>
      <div class="flex flex-wrap items-center gap-1.5">
        <UiButton
          :variant="connectionMode === 'direct' ? 'primary' : 'outline'"
          size="sm"
          @click="switchMode('direct')"
        >
          {{ t('auth.direct') }}
        </UiButton>
        <UiButton
          :variant="connectionMode === 'atrust' ? 'primary' : 'outline'"
          size="sm"
          @click="switchMode('atrust')"
        >
          {{ t('auth.atrust') }}
        </UiButton>
      </div>
    </div>

    <!-- 静态部署缺少 /__atrust 代理提示（切换前探测失败时不写入 localStorage） -->
    <div
      v-if="unsupportedNotice && !isATrust"
      class="rounded-[var(--md-sys-shape-corner-medium)] border border-[var(--app-color-warning-border)] bg-[var(--app-color-warning-container)] p-2.5 text-[12px] text-[var(--md-sys-color-on-surface)] leading-relaxed"
    >
      {{ t('atrust.unsupportedNotice1') }} <code class="text-[11px]">/__atrust</code> {{ t('atrust.unsupportedNotice2') }}
      <code class="text-[11px]">npm run dev</code> / <code class="text-[11px]">npm run preview</code>{{ t('atrust.unsupportedNotice3') }}
      <code class="text-[11px]">ATRUST_PROXY_ENABLED=true</code>.
    </div>

    <!-- 校外 aTrust 免客户端认证区 -->
    <div v-if="isATrust" class="pt-2.5 border-t border-[var(--app-color-outline-hairline)] space-y-3">
      <div class="flex items-center justify-between gap-2">
        <div class="min-w-0">
          <div class="text-[13px] font-medium text-[var(--md-sys-color-on-surface)]">
            {{ t('atrust.channelTitle') }}
          </div>
          <div class="text-[11.5px] text-[var(--app-color-on-surface-muted)] mt-0.5">
            {{ t('atrust.channelSubtitle') }}
          </div>
        </div>
        <span
          class="text-[11.5px] px-2 py-0.5 rounded-[var(--app-shape-badge)] shrink-0"
          :class="
            status.connected && status.verified
              ? 'bg-[var(--app-color-success)]/12 text-[var(--app-color-success)]'
              : 'bg-[var(--md-sys-color-surface-container-high)] text-[var(--app-color-on-surface-muted)]'
          "
        >
          {{ status.connected ? (status.verified ? (status.username ? t('atrust.connectedUser', { user: status.username }) : t('atrust.connected')) : t('atrust.ticketSaved')) : (status.hasPortal ? t('atrust.portalPending') : t('atrust.disconnected')) }}
        </span>
      </div>

      <!-- 静态部署缺少 /__atrust 代理提示 -->
      <div
        v-if="statusLoaded && !status.supported"
        class="rounded-[var(--md-sys-shape-corner-medium)] border border-[var(--app-color-warning-border)] bg-[var(--app-color-warning-container)] p-2.5 text-[12px] text-[var(--md-sys-color-on-surface)] leading-relaxed"
      >
        {{ t('atrust.unsupportedNotice1') }} <code class="text-[11px]">/__atrust</code> {{ t('atrust.unsupportedNotice2Short') }}
        <code class="text-[11px]">npm run dev</code> / <code class="text-[11px]">npm run preview</code>{{ t('atrust.unsupportedNotice3') }}
        <code class="text-[11px]">ATRUST_PROXY_ENABLED=true</code>.
      </div>

      <!-- 已连接操作 -->
      <div v-else-if="status.connected" class="flex flex-wrap items-center gap-2">
        <UiButton variant="outline" size="sm" :disabled="busy || checking" @click="handleCheckOnline">
          {{ checking ? t('atrust.checking') : t('atrust.checkOnline') }}
        </UiButton>
        <UiButton variant="outline" size="sm" :disabled="busy || checking" @click="handleLogout">
          {{ t('atrust.disconnect') }}
        </UiButton>
      </div>

      <!-- 未连接：统一身份认证密码 / 短信二次验证表单 -->
      <div v-else-if="status.supported" class="space-y-2.5">
        <div v-if="status.hasPortal" class="flex flex-wrap items-center justify-between gap-2 rounded-[var(--md-sys-shape-corner-medium)] bg-[var(--md-sys-color-surface-container-high)] p-2.5">
          <span class="text-[12px] leading-relaxed">{{ t('atrust.portalSavedHint') }}</span>
          <UiButton variant="outline" size="sm" :disabled="busy || checking" :loading="checking" @click="handleCheckOnline">
            {{ t('atrust.restoreChannel') }}
          </UiButton>
        </div>
        <template v-if="!needMfa">
          <UiInput
            v-model="form.username"
            :placeholder="t('atrust.usernamePlaceholder')"
            autocomplete="username"
            :disabled="busy"
          />
          <UiInput
            v-model="form.password"
            type="password"
            :placeholder="t('atrust.passwordPlaceholder')"
            autocomplete="current-password"
            :disabled="busy"
            @enter="handlePasswordLogin"
          />
          <div v-if="needCaptcha" class="flex items-center gap-2">
            <UiInput
              v-model="form.captcha"
              :placeholder="t('atrust.captchaPlaceholder')"
              class="flex-1"
              :disabled="busy"
              @enter="handlePasswordLogin"
            />
            <button
              type="button"
              class="h-[38px] w-24 rounded-[var(--md-sys-shape-corner-medium)] border border-[var(--app-color-outline-hairline)] overflow-hidden bg-[var(--md-sys-color-surface)] flex items-center justify-center cursor-pointer"
              :title="t('atrust.refreshCaptchaTitle')"
              @click="handleRefreshCaptcha"
            >
              <img v-if="captchaDataUrl" :src="captchaDataUrl" :alt="t('atrust.casCaptchaAlt')" class="w-full h-full object-contain" />
              <span v-else class="text-[11px] text-[var(--app-color-on-surface-muted)]">{{ t('common.refresh') }}</span>
            </button>
          </div>
          <UiButton variant="primary" size="sm" :loading="busy" :disabled="busy" @click="handlePasswordLogin">
            {{ busy ? t('atrust.connecting') : t('atrust.connectBtn') }}
          </UiButton>
        </template>

        <template v-else>
          <div class="text-[12px] text-[var(--md-sys-color-on-surface)]">
            {{ maskedPhone ? t('atrust.mfaPhoneHint', { phone: maskedPhone }) : t('atrust.mfaGenericHint') }}
          </div>
          <div class="flex items-center gap-2">
            <UiInput
              v-model="form.smsCode"
              :placeholder="t('atrust.smsPlaceholder')"
              class="flex-1"
              :disabled="busy"
              @enter="handleVerifySms"
            />
            <UiButton
              variant="outline"
              size="sm"
              :disabled="sendingSms || busy || smsCooldown > 0"
              @click="handleSendSms"
            >
              {{ sendingSms ? t('atrust.sending') : (smsCooldown > 0 ? t('atrust.resendCooldown', { s: smsCooldown }) : (smsSent ? t('atrust.resend') : t('atrust.sendSms'))) }}
            </UiButton>
          </div>
          <UiCheckbox v-model="form.skipTmpReAuth">{{ t('atrust.skipTmpReAuth') }}</UiCheckbox>
          <div class="flex flex-wrap items-center gap-2">
            <UiButton variant="primary" size="sm" :loading="busy" :disabled="busy" @click="handleVerifySms">
              {{ t('atrust.verifyAndConnect') }}
            </UiButton>
            <UiButton variant="outline" size="sm" :disabled="busy" @click="resetMfa">
              {{ t('atrust.backToAccount') }}
            </UiButton>
          </div>
        </template>
      </div>

      <p v-if="errorMsg" class="text-[12px] text-[var(--app-color-danger)] leading-relaxed">{{ errorMsg }}</p>
      <p v-else-if="infoMsg" class="text-[12px] text-[var(--app-color-success)] leading-relaxed">{{ infoMsg }}</p>
    </div>
  </div>
</template>

<script setup>
import { onMounted, onUnmounted, reactive, ref, watch } from 'vue';
import UiButton from '@/components/ui/UiButton.vue';
import UiInput from '@/components/ui/UiInput.vue';
import UiCheckbox from '@/components/ui/UiCheckbox.vue';
import { useAcademicBase } from '@/composables/useAcademicBase.js';
import { useI18n } from '@/composables/useI18n.js';

const { t } = useI18n();
import { isUserscript } from '@/utils/platform.js';
import {
  checkATrustOnline,
  getATrustStatus,
  loginATrustPassword,
  logoutATrust,
  refreshATrustCaptcha,
  sendATrustSMS,
  verifyATrustSMS
} from '@/services/atrust/client.js';

const props = defineProps({
  defaultUsername: {
    type: String,
    default: ''
  }
});

const emit = defineEmits(['connected', 'mode-changed']);

const { isATrust, connectionMode, atrustBase, save, reset } = useAcademicBase();

const statusLoaded = ref(false);
const probing = ref(false);
const unsupportedNotice = ref(false);
const status = reactive({
  supported: false,
  connected: false,
  verified: false,
  hasPortal: false,
  hasWebProxy: false,
  username: ''
});

const form = reactive({
  username: props.defaultUsername || '',
  password: '',
  captcha: '',
  smsCode: '',
  skipTmpReAuth: true
});

const busy = ref(false);
const checking = ref(false);
const sendingSms = ref(false);
const needCaptcha = ref(false);
const captchaDataUrl = ref('');
const needMfa = ref(false);
const maskedPhone = ref('');
const smsSent = ref(false);
const smsCooldown = ref(0);
const errorMsg = ref('');
const infoMsg = ref('');
let cooldownTimer = null;

function startSmsCooldown(seconds) {
  if (cooldownTimer) {
    clearInterval(cooldownTimer);
    cooldownTimer = null;
  }
  const initial = Math.max(0, Math.min(300, Number(seconds) || 60));
  smsCooldown.value = initial;
  if (initial <= 0) return;
  cooldownTimer = setInterval(() => {
    if (smsCooldown.value <= 1) {
      smsCooldown.value = 0;
      clearInterval(cooldownTimer);
      cooldownTimer = null;
    } else {
      smsCooldown.value -= 1;
    }
  }, 1000);
}

function clearSmsCooldown() {
  if (cooldownTimer) {
    clearInterval(cooldownTimer);
    cooldownTimer = null;
  }
  smsCooldown.value = 0;
}

watch(
  () => props.defaultUsername,
  (val) => {
    if (val && !form.username) form.username = val;
  }
);

async function loadStatus() {
  if (isUserscript) return false;
  try {
    const res = await getATrustStatus();
    Object.assign(status, res, {verified: false});
    if (res.username && !form.username) form.username = res.username;
    return !!res.supported;
  } catch {
    status.supported = false;
    return false;
  } finally {
    statusLoaded.value = true;
  }
}

async function switchMode(mode) {
  errorMsg.value = '';
  infoMsg.value = '';
  if (mode === 'direct') {
    unsupportedNotice.value = false;
    reset();
    emit('mode-changed', 'direct');
  } else if (mode === 'atrust') {
    if (probing.value) return;
    probing.value = true;
    try {
      const supported = await loadStatus();
      if (!supported) {
        unsupportedNotice.value = true;
        return;
      }
      unsupportedNotice.value = false;
      save(atrustBase);
      emit('mode-changed', 'atrust');
    } finally {
      probing.value = false;
    }
  }
}

async function handlePasswordLogin() {
  if (busy.value) return;
  errorMsg.value = '';
  infoMsg.value = '';
  if (!form.username.trim() || !form.password) {
    errorMsg.value = t('atrust.errNeedCredentials');
    return;
  }
  busy.value = true;
  try {
    const res = await loginATrustPassword({
      username: form.username.trim(),
      password: form.password,
      captcha: form.captcha.trim()
    });
    await handleOutcome(res);
  } catch (err) {
    errorMsg.value = err?.message || t('atrust.errConnectFailed');
    await loadStatus();
  } finally {
    busy.value = false;
  }
}

async function handleRefreshCaptcha() {
  errorMsg.value = '';
  try {
    const res = await refreshATrustCaptcha();
    captchaDataUrl.value = res.captchaDataUrl || '';
    form.captcha = '';
  } catch (err) {
    errorMsg.value = err?.message || t('atrust.errCaptchaRefresh');
  }
}

async function handleSendSms() {
  if (sendingSms.value || smsCooldown.value > 0) return;
  errorMsg.value = '';
  infoMsg.value = '';
  sendingSms.value = true;
  try {
    const res = await sendATrustSMS();
    smsSent.value = true;
    startSmsCooldown(res.cooldownSeconds || 120);
    if (res.mobile) maskedPhone.value = res.mobile;
    infoMsg.value = res.mobile ? `${res.message}（${res.mobile}）` : res.message;
  } catch (err) {
    errorMsg.value = err?.message || t('atrust.errSendSms');
  } finally {
    sendingSms.value = false;
  }
}

async function handleVerifySms() {
  if (busy.value) return;
  errorMsg.value = '';
  infoMsg.value = '';
  if (!form.smsCode.trim()) {
    errorMsg.value = t('atrust.errNeedSms');
    return;
  }
  busy.value = true;
  try {
    const res = await verifyATrustSMS({
      code: form.smsCode.trim(),
      skipTmpReAuth: form.skipTmpReAuth
    });
    await handleOutcome(res);
  } catch (err) {
    errorMsg.value = err?.message || t('atrust.errVerifySms');
    await loadStatus();
  } finally {
    busy.value = false;
  }
}

async function handleOutcome(res) {
  if (!res) return;
  if (res.status === 'done') {
    if (res.connected !== true || res.hasWebProxy !== true) {
      await loadStatus();
      status.connected = false;
      errorMsg.value = t('atrust.errPortalNotReady');
      return;
    }
    status.connected = true;
    status.verified = true;
    status.hasPortal = true;
    status.hasWebProxy = !!res.hasWebProxy;
    status.username = res.username || form.username.trim();
    form.password = '';
    form.captcha = '';
    form.smsCode = '';
    needCaptcha.value = false;
    needMfa.value = false;
    smsSent.value = false;
    clearSmsCooldown();
    infoMsg.value = res.message || t('atrust.infoConnected');
    emit('connected');
  } else if (res.status === 'need_captcha') {
    needCaptcha.value = true;
    captchaDataUrl.value = res.captchaDataUrl || '';
    form.captcha = '';
    errorMsg.value = res.message || t('atrust.errNeedCaptcha');
  } else if (res.status === 'need_mfa') {
    needMfa.value = true;
    needCaptcha.value = false;
    maskedPhone.value = res.maskedPhone || '';
    smsSent.value = false;
    clearSmsCooldown();
    infoMsg.value = t('atrust.infoSendSms');
  } else if (res.status === 'fallback_browser') {
    errorMsg.value = res.message || t('atrust.errExtraAuth');
  }
}

function resetMfa() {
  needMfa.value = false;
  form.smsCode = '';
  clearSmsCooldown();
  errorMsg.value = '';
  infoMsg.value = '';
}

async function handleCheckOnline() {
  if (checking.value || busy.value) return;
  checking.value = true;
  errorMsg.value = '';
  infoMsg.value = '';
  try {
    const wasConnected = status.connected;
    const res = await checkATrustOnline();
    status.connected = res.online === true && res.hasWebProxy === true;
    status.verified = status.connected;
    status.hasPortal = res.hasPortal ?? status.hasPortal;
    status.hasWebProxy = status.connected;
    status.username = res.username || status.username;
    if (status.connected) {
      infoMsg.value = t('atrust.infoChannelReady');
      if (!wasConnected) {
        form.password = '';
        form.captcha = '';
        form.smsCode = '';
        needCaptcha.value = false;
        needMfa.value = false;
        smsSent.value = false;
        clearSmsCooldown();
        emit('connected');
      }
    } else {
      errorMsg.value = t('atrust.errChannelRetry');
    }
  } catch (err) {
    status.connected = false;
    status.verified = false;
    status.hasWebProxy = false;
    errorMsg.value = err?.message || t('atrust.errCheckLater');
  } finally {
    checking.value = false;
  }
}

async function handleLogout() {
  if (busy.value) return;
  busy.value = true;
  errorMsg.value = '';
  infoMsg.value = '';
  try {
    await logoutATrust();
    status.connected = false;
    status.verified = false;
    status.hasPortal = false;
    status.hasWebProxy = false;
    clearSmsCooldown();
    infoMsg.value = t('atrust.infoDisconnected');
  } catch (err) {
    errorMsg.value = err?.message || t('atrust.errDisconnect');
  } finally {
    busy.value = false;
  }
}

onMounted(() => {
  if (!isUserscript && isATrust.value) {
    loadStatus();
  }
});

onUnmounted(() => {
  clearSmsCooldown();
});
</script>
