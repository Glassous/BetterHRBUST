<template>
  <div :class="[embedded ? '' : 'p-7 sm:p-8 rounded-[var(--md-sys-shape-corner-extra-large)] bg-[var(--app-color-card-surface)] border border-[var(--app-color-outline-hairline)] shadow-[var(--md-sys-elevation-level3)]']">
    <div class="flex justify-end mb-3">
      <LanguageSwitch size="sm" :show-icon="true" min-width="min-w-[140px]" />
    </div>
    <div class="mb-6 text-center">
      <div class="inline-flex items-center justify-center w-14 h-14 rounded-2xl overflow-hidden border border-[var(--app-color-outline-hairline)] bg-[var(--md-sys-color-surface-container-low)] p-1 mb-3.5 mx-auto">
        <img :src="logoUrl" alt="HRBUST" class="w-full h-full object-cover rounded-xl" />
      </div>
      <h2 class="text-xl font-semibold text-[var(--md-sys-color-on-surface)] tracking-tight">{{ t('auth.cardTitle') }}</h2>
      <p class="text-[13px] text-[var(--app-color-on-surface-muted)] mt-1.5">{{ t('auth.cardSubtitle', { base: academicBase }) }}</p>
    </div>

    <!-- Current Session Notice if already logged in -->
    <div
      v-if="isLoggedIn"
      class="mb-5 p-3.5 rounded-[var(--md-sys-shape-corner-large)] border border-[var(--app-color-outline-hairline)] bg-[var(--md-sys-color-surface-container-low)] text-[13px] flex items-center justify-between gap-2"
    >
      <div class="flex items-center gap-2.5 min-w-0">
        <span class="w-2 h-2 rounded-full bg-[var(--app-color-success)] shrink-0" />
        <span class="truncate font-medium text-[var(--md-sys-color-on-surface)] num-tabular">
          {{ t('auth.currentUser', { name: userProfile.realName || studentNumber, id: studentNumber }) }}
        </span>
      </div>
      <span class="text-xs text-[var(--app-color-on-surface-muted)] shrink-0">{{ t('auth.reauthOrSwitch') }}</span>
    </div>

    <!-- Session Expired Notice -->
    <div
      v-if="showLoginPageExpiredHint && !isLoggedIn"
      class="mb-5 p-3.5 rounded-[var(--md-sys-shape-corner-large)] border border-[var(--app-color-warning-border)] bg-[var(--app-color-warning-container)] text-[var(--md-sys-color-on-surface)] text-[13px] flex items-start gap-2.5"
    >
      <span class="w-2 h-2 rounded-full bg-[var(--app-color-warning)] shrink-0 mt-1.5" />
      <div class="min-w-0">
        <div class="font-semibold">{{ t('auth.sessionExpiredTitle') }}</div>
        <div class="text-xs text-[var(--app-color-warning)] mt-0.5 leading-relaxed">
          {{ t('auth.sessionExpiredBody') }}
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
        <label :for="usernameId" class="block text-[13px] font-medium text-[var(--md-sys-color-on-surface-variant)] mb-1.5">{{ t('auth.studentId') }}</label>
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
        <label :for="passwordId" class="block text-[13px] font-medium text-[var(--md-sys-color-on-surface-variant)] mb-1.5">{{ t('auth.password') }}</label>
        <div class="relative">
          <UiInput
            :id="passwordId"
            ref="passwordInputRef"
            v-model="form.password"
            name="password"
            required
            enterkeyhint="next"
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
        <label :for="captchaId" class="block text-[13px] font-medium text-[var(--md-sys-color-on-surface-variant)] mb-1.5">{{ t('auth.captcha') }}</label>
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
              :placeholder="t('auth.captchaShortPlaceholder')"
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
            :aria-label="t('auth.refreshCaptcha')"
            class="relative h-[42px] w-30 bg-[var(--md-sys-color-surface-container-low)] rounded-[var(--md-sys-shape-corner-medium)] border border-[var(--app-color-outline-hairline)] hover:border-[var(--md-sys-color-outline-variant)] overflow-hidden flex items-center justify-center cursor-pointer select-none transition-colors p-0"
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
              {{ t('auth.captchaLoadFailedRetry') }}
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
          :title="t('auth.rememberHint')"
        >
          {{ t('auth.rememberPassword') }}
        </UiCheckbox>
        <span class="text-xs text-[var(--app-color-on-surface-muted)]">{{ t('auth.directEnvHint') }}</span>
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
          {{ isLoggingIn ? t('auth.verifyingIdentity') : (isLoggedIn ? t('auth.reauthLoginShort') : t('auth.login')) }}
        </UiButton>
      </div>
    </form>

    <!-- Footer Security Notice -->
    <div class="mt-6 pt-4 border-t border-[var(--app-color-outline-hairline)] text-xs text-[var(--app-color-on-surface-muted)] text-center leading-relaxed">
      {{ t('auth.footerNotice') }}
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
import LanguageSwitch from '@/components/common/LanguageSwitch.vue';
import logoUrl from '@/assets/HRBUST.png';
import { isUserscript } from '@/utils/platform.js';
import { useSession } from '@/composables/useSession.js';
import { useAcademicBase } from '@/composables/useAcademicBase.js';
import { useI18n } from '@/composables/useI18n.js';

const { t } = useI18n();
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
  if (isLoggingIn.value) return;
  if (!form.username.trim()) {
    errorMessage.value = t('auth.errUsername');
    usernameInputRef.value?.focus();
    return;
  }
  if (!form.password.trim()) {
    errorMessage.value = t('auth.errPassword');
    passwordInputRef.value?.focus();
    return;
  }
  if (form.captcha.trim().length !== 4) {
    errorMessage.value = t('auth.errCaptcha');
    captchaInputRef.value?.focus();
    return;
  }
  if (isPreparingAccount.value || captchaLoading.value || captchaError.value) {
    errorMessage.value = captchaError.value ? t('auth.errCaptchaFailed') : t('auth.errCaptchaLoading');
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
