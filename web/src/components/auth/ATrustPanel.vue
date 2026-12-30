<template>
  <div
    v-if="!isUserscript"
    class="rounded-[var(--md-sys-shape-corner-large)] border border-[var(--app-color-outline-hairline)] bg-[var(--md-sys-color-surface-container-low)] p-3.5 space-y-3"
  >
    <!-- 接入方式切换条 -->
    <div class="flex flex-wrap items-center justify-between gap-2">
      <div class="text-[12.5px] font-medium text-[var(--md-sys-color-on-surface)]">接入方式</div>
      <div class="flex flex-wrap items-center gap-1.5">
        <UiButton
          :variant="connectionMode === 'direct' ? 'primary' : 'outline'"
          size="sm"
          @click="switchMode('direct')"
        >
          校园网直连
        </UiButton>
        <UiButton
          :variant="connectionMode === 'atrust' ? 'primary' : 'outline'"
          size="sm"
          @click="switchMode('atrust')"
        >
          校外 aTrust
        </UiButton>
      </div>
    </div>

    <!-- 静态部署缺少 /__atrust 代理提示（切换前探测失败时不写入 localStorage） -->
    <div
      v-if="unsupportedNotice && !isATrust"
      class="rounded-[var(--md-sys-shape-corner-medium)] border border-[var(--app-color-warning-border)] bg-[var(--app-color-warning-container)] p-2.5 text-[12px] text-[var(--md-sys-color-on-surface)] leading-relaxed"
    >
      当前静态部署未启用 <code class="text-[11px]">/__atrust</code> 代理接口，已保持校园网直连模式。本地请使用
      <code class="text-[11px]">npm run dev</code> / <code class="text-[11px]">npm run preview</code>，
      或自托管部署服务端并设置 <code class="text-[11px]">ATRUST_PROXY_ENABLED=true</code>。
    </div>

    <!-- 校外 aTrust 免客户端认证区 -->
    <div v-if="isATrust" class="pt-2.5 border-t border-[var(--app-color-outline-hairline)] space-y-3">
      <div class="flex items-center justify-between gap-2">
        <div class="min-w-0">
          <div class="text-[13px] font-medium text-[var(--md-sys-color-on-surface)]">
            哈理工 aTrust 免客户端通道
          </div>
          <div class="text-[11.5px] text-[var(--app-color-on-surface-muted)] mt-0.5">
            经同源代理直连 HTTPS 统一身份认证，仅在服务端会话保留网关通票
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
          {{ status.connected ? (status.verified ? (status.username ? `已连接 · ${status.username}` : '已连接') : '通票已保存') : (status.hasPortal ? '教务通道待连接' : '未连接') }}
        </span>
      </div>

      <!-- 静态部署缺少 /__atrust 代理提示 -->
      <div
        v-if="statusLoaded && !status.supported"
        class="rounded-[var(--md-sys-shape-corner-medium)] border border-[var(--app-color-warning-border)] bg-[var(--app-color-warning-container)] p-2.5 text-[12px] text-[var(--md-sys-color-on-surface)] leading-relaxed"
      >
        当前静态部署未启用 <code class="text-[11px]">/__atrust</code> 代理接口。本地请使用
        <code class="text-[11px]">npm run dev</code> / <code class="text-[11px]">npm run preview</code>，
        或自托管部署服务端并设置 <code class="text-[11px]">ATRUST_PROXY_ENABLED=true</code>。
      </div>

      <!-- 已连接操作 -->
      <div v-else-if="status.connected" class="flex flex-wrap items-center gap-2">
        <UiButton variant="outline" size="sm" :disabled="busy || checking" @click="handleCheckOnline">
          {{ checking ? '检测中...' : '检查在线状态' }}
        </UiButton>
        <UiButton variant="outline" size="sm" :disabled="busy || checking" @click="handleLogout">
          断开 aTrust
        </UiButton>
      </div>

      <!-- 未连接：统一身份认证密码 / 短信二次验证表单 -->
      <div v-else-if="status.supported" class="space-y-2.5">
        <div v-if="status.hasPortal" class="flex flex-wrap items-center justify-between gap-2 rounded-[var(--md-sys-shape-corner-medium)] bg-[var(--md-sys-color-surface-container-high)] p-2.5">
          <span class="text-[12px] leading-relaxed">已保存统一认证会话，可先尝试恢复教务通道。</span>
          <UiButton variant="outline" size="sm" :disabled="busy || checking" :loading="checking" @click="handleCheckOnline">
            恢复教务通道
          </UiButton>
        </div>
        <template v-if="!needMfa">
          <UiInput
            v-model="form.username"
            placeholder="统一身份认证学工号（与智慧理工相同）"
            autocomplete="username"
            :disabled="busy"
          />
          <UiInput
            v-model="form.password"
            type="password"
            placeholder="统一身份认证密码"
            autocomplete="current-password"
            :disabled="busy"
            @enter="handlePasswordLogin"
          />
          <div v-if="needCaptcha" class="flex items-center gap-2">
            <UiInput
              v-model="form.captcha"
              placeholder="认证图片验证码"
              class="flex-1"
              :disabled="busy"
              @enter="handlePasswordLogin"
            />
            <button
              type="button"
              class="h-[38px] w-24 rounded-[var(--md-sys-shape-corner-medium)] border border-[var(--app-color-outline-hairline)] overflow-hidden bg-[var(--md-sys-color-surface)] flex items-center justify-center cursor-pointer"
              title="点击刷新验证码"
              @click="handleRefreshCaptcha"
            >
              <img v-if="captchaDataUrl" :src="captchaDataUrl" alt="CAS 验证码" class="w-full h-full object-contain" />
              <span v-else class="text-[11px] text-[var(--app-color-on-surface-muted)]">刷新</span>
            </button>
          </div>
          <UiButton variant="primary" size="sm" :loading="busy" :disabled="busy" @click="handlePasswordLogin">
            {{ busy ? '正在连接 aTrust...' : '连接校园 VPN（aTrust）' }}
          </UiButton>
        </template>

        <template v-else>
          <div class="text-[12px] text-[var(--md-sys-color-on-surface)]">
            {{ maskedPhone ? `绑定手机 ${maskedPhone} 需短信二次验证` : '当前账号需短信验证码二次验证' }}
          </div>
          <div class="flex items-center gap-2">
            <UiInput
              v-model="form.smsCode"
              placeholder="6 位短信验证码"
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
              {{ sendingSms ? '发送中...' : (smsCooldown > 0 ? `${smsCooldown}s 后重发` : (smsSent ? '重新发送' : '发送短信码')) }}
            </UiButton>
          </div>
          <UiCheckbox v-model="form.skipTmpReAuth">短期内免重复二次验证</UiCheckbox>
          <div class="flex flex-wrap items-center gap-2">
            <UiButton variant="primary" size="sm" :loading="busy" :disabled="busy" @click="handleVerifySms">
              验证并连接 aTrust
            </UiButton>
            <UiButton variant="outline" size="sm" :disabled="busy" @click="resetMfa">
              返回修改账号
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
    errorMsg.value = '请填写统一身份认证学工号与密码';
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
    errorMsg.value = err?.message || '连接 aTrust 失败';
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
    errorMsg.value = err?.message || '刷新验证码失败';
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
    errorMsg.value = err?.message || '发送短信验证码失败';
  } finally {
    sendingSms.value = false;
  }
}

async function handleVerifySms() {
  if (busy.value) return;
  errorMsg.value = '';
  infoMsg.value = '';
  if (!form.smsCode.trim()) {
    errorMsg.value = '请输入短信验证码';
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
    errorMsg.value = err?.message || '短信验证码校验失败';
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
      errorMsg.value = '统一认证已完成，教务通道尚未连接';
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
    infoMsg.value = res.message || '校园 VPN（aTrust）已连接';
    emit('connected');
  } else if (res.status === 'need_captcha') {
    needCaptcha.value = true;
    captchaDataUrl.value = res.captchaDataUrl || '';
    form.captcha = '';
    errorMsg.value = res.message || '请输入图片验证码';
  } else if (res.status === 'need_mfa') {
    needMfa.value = true;
    needCaptcha.value = false;
    maskedPhone.value = res.maskedPhone || '';
    smsSent.value = false;
    clearSmsCooldown();
    infoMsg.value = '请点击「发送短信码」完成二次验证';
  } else if (res.status === 'fallback_browser') {
    errorMsg.value = res.message || '需要通过浏览器完成额外认证';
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
      infoMsg.value = '教务通道已连接';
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
      errorMsg.value = '教务通道尚未连接，请重试或重新认证';
    }
  } catch (err) {
    status.connected = false;
    status.verified = false;
    status.hasWebProxy = false;
    errorMsg.value = err?.message || '暂无法检测教务通道，请稍后重试';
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
    infoMsg.value = '已断开 aTrust 校园 VPN';
  } catch (err) {
    errorMsg.value = err?.message || '断开失败';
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
