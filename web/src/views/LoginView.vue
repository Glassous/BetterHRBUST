<template>
  <div class="max-w-lg mx-auto py-5 sm:py-10">
    <UiCard customClass="p-6 sm:p-9">
      <div class="space-y-6">
        <!-- Language Switcher -->
        <div class="flex justify-end">
          <LanguageSwitch size="sm" :show-icon="true" min-width="min-w-[144px]" />
        </div>

        <!-- Brand Header -->
        <div class="text-center space-y-3.5">
          <div class="inline-flex items-center justify-center w-18 h-18 rounded-2xl overflow-hidden border border-[var(--app-color-outline-hairline)] bg-[var(--md-sys-color-surface-container-low)] p-1.5 mx-auto">
            <img
              :src="logoUrl"
              alt="HRBUST"
              class="w-full h-full object-cover rounded-xl"
            />
          </div>
          <h1 class="text-2xl font-semibold text-[var(--md-sys-color-on-surface)] tracking-tight">
            {{ t('auth.pageTitle') }}
          </h1>
        </div>

        <!-- Current Logged In Notice (Direct enter button removed, area preserved) -->
        <div
          v-if="isLoggedIn"
          class="p-4 rounded-[var(--md-sys-shape-corner-large)] border border-[var(--app-color-success-border)] bg-[var(--app-color-success-container)] text-[var(--md-sys-color-on-surface)] text-[13px] flex items-center gap-3"
        >
          <span class="w-2.5 h-2.5 rounded-full bg-[var(--app-color-success)] shrink-0" />
          <div class="min-w-0">
            <div class="font-semibold text-sm">
              {{ userProfile.realName || studentNumber }}
              <span class="text-[var(--md-sys-color-on-surface-variant)] text-[13px] font-normal font-mono num-tabular ml-1">({{ studentNumber }})</span>
            </div>
            <div class="text-xs text-[var(--app-color-success)] mt-0.5">
              {{ t('auth.loggedInNotice') }}
            </div>
          </div>
        </div>

        <!-- Session Expired Notice -->
        <div
          v-if="showLoginPageExpiredHint && !isLoggedIn"
          class="p-4 rounded-[var(--md-sys-shape-corner-large)] border border-[var(--app-color-warning-border)] bg-[var(--app-color-warning-container)] text-[var(--md-sys-color-on-surface)] text-[13px] flex items-start gap-3"
        >
          <span class="w-2.5 h-2.5 rounded-full bg-[var(--app-color-warning)] shrink-0 mt-1" />
          <div class="min-w-0">
            <div class="font-semibold text-sm">{{ t('auth.sessionExpiredTitle') }}</div>
            <div class="text-xs text-[var(--app-color-warning)] mt-0.5 leading-relaxed">
              {{ t('auth.sessionExpiredDetail') }}
            </div>
          </div>
        </div>

        <!-- Error Alert -->
        <div
          v-if="errorMessage"
          class="p-3.5 rounded-[var(--md-sys-shape-corner-large)] border border-[var(--app-color-danger-border)] bg-[var(--app-color-danger-container)] text-[var(--app-color-danger)] text-[13px] flex items-center gap-2.5 animate-shake"
        >
          <Icon name="warning" customClass="w-4 h-4 shrink-0" />
          <span class="flex-1">{{ errorMessage }}</span>
        </div>

        <ATrustPanel
          v-if="!isUserscript"
          :default-username="form.username"
          @connected="refreshCaptcha"
          @mode-changed="refreshCaptcha"
        />

        <!-- Login Form -->
        <form @submit.prevent="handleLoginSubmit" class="space-y-4.5">
          <!-- Student Number -->
          <div>
            <label class="block text-[13px] font-semibold text-[var(--md-sys-color-on-surface-variant)] mb-1.5">
              {{ t('auth.studentIdLabel') }}
            </label>
            <UiInput
              v-model="form.username"
              @blur="prepareAccount"
              :placeholder="t('auth.studentIdPlaceholder')"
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
            <label class="block text-[13px] font-semibold text-[var(--md-sys-color-on-surface-variant)] mb-1.5">
              {{ t('auth.passwordLabel') }}
            </label>
            <div class="relative">
              <UiInput
                v-model="form.password"
                :type="showPassword ? 'text' : 'password'"
                :placeholder="t('auth.passwordPlaceholder')"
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
                    :aria-label="showPassword ? t('auth.hidePassword') : t('auth.showPassword')"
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
            <label class="block text-[13px] font-semibold text-[var(--md-sys-color-on-surface-variant)] mb-1.5">
              {{ t('auth.captchaLabel') }}
            </label>
            <div class="flex items-center gap-3">
              <div class="flex-1">
                <UiInput
                  v-model="form.captcha"
                  :placeholder="t('auth.captchaPlaceholder')"
                  maxlength="4"
                  :disabled="isLoggingIn"
                >
                  <template #prefix>
                    <Icon name="shield" customClass="w-4 h-4" />
                  </template>
                </UiInput>
              </div>

              <!-- Captcha Image Button -->
              <div
                class="relative h-[42px] w-30 bg-[var(--md-sys-color-surface-container-low)] rounded-[var(--md-sys-shape-corner-medium)] border border-[var(--app-color-outline-hairline)] hover:border-[var(--md-sys-color-outline-variant)] overflow-hidden flex items-center justify-center cursor-pointer select-none transition-colors"
                :title="t('auth.refreshCaptchaHint')"
                @click="refreshCaptcha"
              >
                <img
                  v-if="captchaImgUrl"
                  :src="captchaImgUrl"
                  :alt="t('auth.captchaAlt')"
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
                  {{ t('auth.captchaRetry') }}
                </div>
              </div>
            </div>
            <p v-if="autoFillHint" class="text-[12px] text-[var(--app-color-on-surface-muted)] mt-1.5">
              {{ autoFillHint }}
            </p>
          </div>

          <!-- Remember Password -->
          <div class="flex items-center text-[13px] pt-1">
            <UiCheckbox
              v-model="rememberMe"
              :title="t('auth.rememberHint')"
            >
              {{ t('auth.rememberPassword') }}
            </UiCheckbox>
          </div>

          <!-- Submit Button -->
          <div class="pt-2">
            <UiButton
              type="submit"
              variant="primary"
              block
              size="lg"
              :loading="isLoggingIn"
              :disabled="!canSubmit"
            >
              {{ isLoggingIn ? t('auth.loggingIn') : (isLoggedIn ? t('auth.reauthLogin') : t('auth.login')) }}
            </UiButton>
          </div>
        </form>
      </div>
    </UiCard>

    <!-- 登录辅助：验证码本机自动识别 / 静默登录（折叠，避免拉长登录页） -->
    <details class="mt-4 group">
      <summary class="cursor-pointer select-none list-none text-[13px] text-[var(--app-color-on-surface-muted)] hover:text-[var(--md-sys-color-on-surface)] transition-colors flex items-center justify-center gap-1.5 py-1">
        <Icon name="chevron-right" customClass="w-3.5 h-3.5 transition-transform group-open:rotate-90" />
        {{ t('loginAssist.title') }}
      </summary>
      <UiCard customClass="p-5 mt-2">
        <LoginAssistCard />
      </UiCard>
    </details>
  </div>
</template>

<script setup>
import { ref, reactive, computed, onMounted, onUnmounted, watch } from 'vue';
import UiLoadingIndicator from '@/components/ui/UiLoadingIndicator.vue';
import UiCard from '@/components/ui/UiCard.vue';
import UiInput from '@/components/ui/UiInput.vue';
import UiButton from '@/components/ui/UiButton.vue';
import UiCheckbox from '@/components/ui/UiCheckbox.vue';
import Icon from '@/components/icons/Icon.vue';
import logoUrl from '@/assets/HRBUST.png';
import ATrustPanel from '@/components/auth/ATrustPanel.vue';
import LanguageSwitch from '@/components/common/LanguageSwitch.vue';
import LoginAssistCard from '@/components/settings/LoginAssistCard.vue';
import { isUserscript } from '@/utils/platform.js';
import { useSession } from '@/composables/useSession.js';
import { useToast } from '@/composables/useToast.js';
import { useI18n } from '@/composables/useI18n.js';

const { t } = useI18n();
import { academicApi } from '@/services/academic/api.js';
import { readSavedCredential, clearCredential } from '@/services/savedCredential.js';
import { useCaptchaAutoFill } from '@/composables/useCaptchaAutoFill.js';

const {
  isLoggedIn,
  userProfile,
  studentNumber,
  isLoggingIn,
  isPreparingAccount,
  showLoginPageExpiredHint,
  login,
  prepareLoginAccount,
  navigateTo
} = useSession();

const { showToast } = useToast();

// 上次登录成功后保存的账号密码（"记住密码"），用于重新登录时自动填入
const savedCredential = readSavedCredential();

const showPassword = ref(false);
const rememberMe = ref(true);
const captchaImgUrl = ref('');
const captchaLoading = ref(false);
const captchaError = ref(false);
const errorMessage = ref('');
// 自定义教务地址下验证码是 Blob URL，替换/卸载时必须回收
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
      // 自定义教务地址：图片与登录走同一通道，避免 SameSite Cookie 不随 <img> 发送
      captchaImgUrl.value = await academicApi.loadCaptchaImage();
      if (captchaImgUrl.value.startsWith('blob:')) captchaObjectUrl = captchaImgUrl.value;
    }
  } catch (error) {
    errorMessage.value = error.message || t('auth.errPrepareCaptcha');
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
  if (!canSubmit.value || isLoggingIn.value) return;
  errorMessage.value = '';

  const res = await login({
    username: form.username,
    password: form.password,
    captcha: form.captcha,
    remember: rememberMe.value
  });

  if (res.success) {
    showToast({
      title: t('auth.loginSuccessTitle'),
      message: t('auth.loginSuccessMsg', { name: userProfile.realName || form.username }),
      type: 'success'
    });
    // 登录成功后直接跳回概览页面
    navigateTo('dashboard');
  } else {
    errorMessage.value = res.message || t('auth.errLoginFailed');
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
    errorMessage.value = err?.message || t('auth.errPrepareCaptcha');
    captchaError.value = true;
  }
});

onMounted(() => {
  if (studentNumber.value && !form.username) {
    form.username = studentNumber.value;
  }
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
