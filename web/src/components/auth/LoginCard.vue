<template>
  <div :class="[embedded ? '' : 'p-7 sm:p-8 rounded-[var(--md-sys-shape-corner-extra-large)] bg-[var(--app-color-card-surface)] border border-[var(--app-color-outline-hairline)] shadow-[var(--md-sys-elevation-level3)]']">
    <div class="mb-6 text-center">
      <div class="inline-flex items-center justify-center w-14 h-14 rounded-2xl overflow-hidden border border-[var(--app-color-outline-hairline)] bg-[var(--md-sys-color-surface-container-low)] p-1 mb-3.5 mx-auto">
        <img :src="logoUrl" alt="HRBUST" class="w-full h-full object-cover rounded-xl" />
      </div>
      <h2 class="text-xl font-semibold text-[var(--md-sys-color-on-surface)] tracking-tight">哈理工教务在线登录</h2>
      <p class="text-[13px] text-[var(--app-color-on-surface-muted)] mt-1.5">连接 {{ academicBase }} · 真实账号数据直达</p>
    </div>

    <!-- Current Session Notice if already logged in -->
    <div
      v-if="isLoggedIn"
      class="mb-5 p-3.5 rounded-[var(--md-sys-shape-corner-large)] border border-[var(--app-color-outline-hairline)] bg-[var(--md-sys-color-surface-container-low)] text-[13px] flex items-center justify-between gap-2"
    >
      <div class="flex items-center gap-2.5 min-w-0">
        <span class="w-2 h-2 rounded-full bg-[var(--app-color-success)] shrink-0" />
        <span class="truncate font-medium text-[var(--md-sys-color-on-surface)] num-tabular">
          当前用户：{{ userProfile.realName || studentNumber }} ({{ studentNumber }})
        </span>
      </div>
      <span class="text-xs text-[var(--app-color-on-surface-muted)] shrink-0">重新认证或换号</span>
    </div>

    <!-- Session Expired Notice -->
    <div
      v-if="showLoginPageExpiredHint && !isLoggedIn"
      class="mb-5 p-3.5 rounded-[var(--md-sys-shape-corner-large)] border border-[var(--app-color-warning-border)] bg-[var(--app-color-warning-container)] text-[var(--md-sys-color-on-surface)] text-[13px] flex items-start gap-2.5"
    >
      <span class="w-2 h-2 rounded-full bg-[var(--app-color-warning)] shrink-0 mt-1.5" />
      <div class="min-w-0">
        <div class="font-semibold">登录状态已失效</div>
        <div class="text-xs text-[var(--app-color-warning)] mt-0.5 leading-relaxed">
          本地缓存数据仍可离线查看，重新登录后即可手动刷新。
        </div>
      </div>
    </div>

    <!-- Error Alert -->
    <div
      v-if="errorMessage"
      role="alert"
      class="mb-5 p-3.5 rounded-[var(--md-sys-shape-corner-large)] border border-[var(--app-color-danger-border)] bg-[var(--app-color-danger-container)] text-[var(--app-color-danger)] text-[13px] flex items-center gap-2 animate-shake"
    >
      <Icon name="warning" customClass="w-4 h-4 shrink-0" />
      <span class="flex-1">{{ errorMessage }}</span>
    </div>

    <!-- Web-only off-campus aTrust panel (excluded from userscript) -->
    <div v-if="!isUserscript" class="mb-5">
      <ATrustPanel
        :default-username="form.username"
        @connected="refreshCaptcha"
        @mode-changed="refreshCaptcha"
      />
    </div>

    <!-- Form -->
    <form @submit.prevent="handleLoginSubmit" novalidate class="space-y-4.5">
      <!-- Username -->
      <div>
        <label :for="usernameId" class="block text-[13px] font-medium text-[var(--md-sys-color-on-surface-variant)] mb-1.5">学号</label>
        <UiInput
          :id="usernameId"
          ref="usernameInputRef"
          v-model="form.username"
          name="username"
          required
          spellcheck="false"
          autocorrect="off"
          autocapitalize="none"
          inputmode="numeric"
          enterkeyhint="next"
          @blur="prepareAccount"
          placeholder="请输入教务学号 (如 2401234567)"
          autocomplete="username"
          clearable
          :disabled="isLoggingIn"
        >
          <template #prefix>
            <Icon name="profile" customClass="w-4 h-4" />
          </template>
        </UiInput>
      </div>

      <!-- Password -->
      <div>
        <label :for="passwordId" class="block text-[13px] font-medium text-[var(--md-sys-color-on-surface-variant)] mb-1.5">密码</label>
        <div class="relative">
          <UiInput
            :id="passwordId"
            ref="passwordInputRef"
            v-model="form.password"
            name="password"
            required
            enterkeyhint="next"
            :type="showPassword ? 'text' : 'password'"
            placeholder="请输入教务在线密码"
            autocomplete="current-password"
            :disabled="isLoggingIn"
          >
            <template #prefix>
              <Icon name="lock" customClass="w-4 h-4" />
            </template>
            <template #suffix>
              <button
                type="button"
                class="p-1 text-[var(--app-color-on-surface-muted)] hover:text-[var(--md-sys-color-on-surface)] cursor-pointer transition-colors"
                :aria-label="showPassword ? '隐藏密码' : '显示密码'"
                :aria-pressed="showPassword"
                @click="showPassword = !showPassword"
              >
                <Icon :name="showPassword ? 'eye-off' : 'eye'" customClass="w-4 h-4" />
              </button>
            </template>
          </UiInput>
        </div>
      </div>

      <!-- Captcha -->
      <div>
        <label :for="captchaId" class="block text-[13px] font-medium text-[var(--md-sys-color-on-surface-variant)] mb-1.5">验证码</label>
        <div class="flex items-center gap-3">
          <div class="flex-1">
            <UiInput
              :id="captchaId"
              ref="captchaInputRef"
              v-model="form.captcha"
              name="captcha"
              required
              spellcheck="false"
              autocorrect="off"
              autocapitalize="none"
              enterkeyhint="done"
              placeholder="4 位验证码"
              maxlength="4"
              :disabled="isLoggingIn"
            >
              <template #prefix>
                <Icon name="shield" customClass="w-4 h-4" />
              </template>
            </UiInput>
          </div>

          <!-- Captcha image container -->
          <button
            type="button"
            aria-label="刷新验证码"
            class="relative h-[42px] w-30 bg-[var(--md-sys-color-surface-container-low)] rounded-[var(--md-sys-shape-corner-medium)] border border-[var(--app-color-outline-hairline)] hover:border-[var(--md-sys-color-outline-variant)] overflow-hidden flex items-center justify-center cursor-pointer select-none transition-colors p-0"
            title="点击更换验证码"
            @click="refreshCaptcha"
          >
            <img
              v-if="captchaImgUrl"
              :src="captchaImgUrl"
              alt="登录验证码"
              class="w-full h-full object-cover transition-opacity"
              :class="{ 'opacity-40': captchaLoading }"
              @load="captchaLoading = false"
              @error="onCaptchaLoadError"
            />
            <div
              v-if="captchaLoading"
              class="absolute inset-0 flex items-center justify-center bg-[var(--md-sys-color-scrim)]"
            >
              <UiLoadingIndicator size="sm" customClass="text-[var(--md-sys-color-on-surface)]" />
            </div>
            <div
              v-if="captchaError"
              class="text-xs text-[var(--app-color-danger)] font-medium px-1 text-center"
            >
              加载失败点击重试
            </div>
          </button>
        </div>
        <p v-if="autoFillHint" class="text-[12px] text-[var(--app-color-on-surface-muted)] mt-1.5">
          {{ autoFillHint }}
        </p>
      </div>

      <!-- Remember & Network info -->
      <div class="flex items-center justify-between text-[13px] pt-1">
        <UiCheckbox
          v-model="rememberMe"
          title="密码混淆后仅保存在本机，下次登录自动填入"
        >
          记住密码
        </UiCheckbox>
        <span class="text-xs text-[var(--app-color-on-surface-muted)]">校园网 / VPN 环境直连</span>
      </div>

      <!-- Submit button -->
      <div class="pt-2">
        <UiButton
          type="submit"
          variant="primary"
          block
          size="lg"
          :loading="isLoggingIn"
          :disabled="isLoggingIn"
        >
          {{ isLoggingIn ? '正在验证身份...' : (isLoggedIn ? '重新认证 / 切换登录' : '登录教务在线') }}
        </UiButton>
      </div>
    </form>

    <!-- Footer Security Notice -->
    <div class="mt-6 pt-4 border-t border-[var(--app-color-outline-hairline)] text-xs text-[var(--app-color-on-surface-muted)] text-center leading-relaxed">
      登录信息仅发送至上方的教务站点（经本地代理或扩展通道），会话 Cookie 仅存储于本机，无模拟假数据，无云端中转。
    </div>
  </div>
</template>

<script setup>
import { ref, reactive, computed, onMounted, onUnmounted, useId, watch } from 'vue';
import UiLoadingIndicator from '@/components/ui/UiLoadingIndicator.vue';
import UiInput from '@/components/ui/UiInput.vue';
import UiButton from '@/components/ui/UiButton.vue';
import UiCheckbox from '@/components/ui/UiCheckbox.vue';
import Icon from '@/components/icons/Icon.vue';
import ATrustPanel from '@/components/auth/ATrustPanel.vue';
import logoUrl from '@/assets/HRBUST.png';
import { isUserscript } from '@/utils/platform.js';
import { useSession } from '@/composables/useSession.js';
import { useAcademicBase } from '@/composables/useAcademicBase.js';
import { academicApi } from '@/services/academic/api.js';
import { readSavedCredential, clearCredential } from '@/services/savedCredential.js';
import { useCaptchaAutoFill } from '@/composables/useCaptchaAutoFill.js';

// 教务地址可配置：标题下方展示当前实际连接的站点，避免"文案写官方、请求打镜像"的误解
const { effective: academicBase } = useAcademicBase();

const props = defineProps({
  embedded: {
    type: Boolean,
    default: false
  }
});

const emit = defineEmits(['success']);

const usernameId = useId();
const passwordId = useId();
const captchaId = useId();
const usernameInputRef = ref(null);
const passwordInputRef = ref(null);
const captchaInputRef = ref(null);

const { isLoggingIn, isPreparingAccount, loginError, login, prepareLoginAccount, studentNumber, isLoggedIn, userProfile, showLoginPageExpiredHint } =
  useSession();

// 上次登录成功后保存的账号密码（"记住密码"），用于重新登录时自动填入
const savedCredential = readSavedCredential();

const showPassword = ref(false);
const rememberMe = ref(true);
const captchaImgUrl = ref('');
const captchaLoading = ref(false);
const captchaError = ref(false);
const errorMessage = ref('');
// 自定义教务地址下验证码是 Blob URL，替换/卸载时必须回收，否则内存随刷新次数增长
let captchaObjectUrl = '';

function releaseCaptchaImage() {
  if (captchaObjectUrl) {
    try { URL.revokeObjectURL(captchaObjectUrl); } catch { /* 忽略 */ }
    captchaObjectUrl = '';
  }
  captchaImgUrl.value = '';
}

const form = reactive({
  username: savedCredential?.username || studentNumber.value || '',
  password: savedCredential?.password || '',
  captcha: ''
});

// 取消勾选立即清除本地保存的密码，避免下次打开仍然自动填入
watch(rememberMe, (value) => {
  if (!value) clearCredential();
});

const canSubmit = computed(() => {
  return !isPreparingAccount.value && !captchaLoading.value && !captchaError.value && form.username.trim() && form.password.trim() && form.captcha.trim().length === 4;
});

async function prepareAccount() {
  try { if (await prepareLoginAccount(form.username)) await refreshCaptcha(); }
  catch (error) { errorMessage.value = error.message; releaseCaptchaImage(); captchaError.value = true; captchaLoading.value = false; }
}

async function refreshCaptcha() {
  cancelAutoFill();
  captchaLoading.value = true;
  captchaError.value = false;
  releaseCaptchaImage();
  form.captcha = '';
  try {
    await prepareLoginAccount(form.username);
    if (academicApi.captchaUsesProxy()) {
      captchaImgUrl.value = academicApi.getCaptchaUrl();
    } else {
      // 自定义教务地址：图片必须与登录走同一通道，否则 SameSite Cookie 不随 <img> 发送，
      // 表现为"验证码永远错误"
      captchaImgUrl.value = await academicApi.loadCaptchaImage();
      if (captchaImgUrl.value.startsWith('blob:')) captchaObjectUrl = captchaImgUrl.value;
    }
  } catch (error) {
    errorMessage.value = error.message || '无法准备新账号的验证码，请重试';
    captchaLoading.value = false;
    captchaError.value = true;
  }
}

function onCaptchaLoadError() {
  captchaLoading.value = false;
  captchaError.value = true;
}

async function handleLoginSubmit() {
  cancelAutoFill();
  if (isLoggingIn.value) return;
  if (!form.username.trim()) {
    errorMessage.value = '请输入教务学号';
    usernameInputRef.value?.focus();
    return;
  }
  if (!form.password.trim()) {
    errorMessage.value = '请输入教务在线密码';
    passwordInputRef.value?.focus();
    return;
  }
  if (form.captcha.trim().length !== 4) {
    errorMessage.value = '请输入 4 位验证码';
    captchaInputRef.value?.focus();
    return;
  }
  if (isPreparingAccount.value || captchaLoading.value || captchaError.value) {
    errorMessage.value = captchaError.value ? '验证码加载失败，请点击刷新后重试' : '验证码正在加载，请稍候再试';
    return;
  }
  errorMessage.value = '';

  const res = await login({
    username: form.username,
    password: form.password,
    captcha: form.captcha,
    remember: rememberMe.value
  });

  if (res.success) {
    emit('success');
  } else {
    errorMessage.value = res.message || '登录失败，请检查账号密码及验证码';
    refreshCaptcha();
  }
}

const { autoFillHint, cancelAutoFill, initCaptchaWithAutoFill } = useCaptchaAutoFill({
  form,
  prepareAccount: () => prepareLoginAccount(form.username),
  onCaptchaImage: (objectUrl) => {
    releaseCaptchaImage();
    captchaError.value = false;
    captchaImgUrl.value = objectUrl;
    if (String(objectUrl).startsWith('blob:')) captchaObjectUrl = objectUrl;
  },
  onLoadingChange: (loading) => {
    captchaLoading.value = loading;
  },
  onError: (err) => {
    errorMessage.value = err?.message || '无法准备新账号的验证码，请重试';
    captchaError.value = true;
  }
});

onMounted(() => {
  initCaptchaWithAutoFill(refreshCaptcha);
});

onUnmounted(() => {
  cancelAutoFill();
  releaseCaptchaImage();
});
</script>

<style scoped>
@keyframes shake {
  0%, 100% { transform: translateX(0); }
  20%, 60% { transform: translateX(-4px); }
  40%, 80% { transform: translateX(4px); }
}
.animate-shake {
  animation: shake 0.3s ease-in-out;
}
</style>
