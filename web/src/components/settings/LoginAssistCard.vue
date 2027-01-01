<template>
  <div class="space-y-3.5">
    <div>
      <div class="text-[13.5px] font-semibold text-[var(--md-sys-color-on-surface)]">{{ t('loginAssist.title') }}</div>
      <p class="text-[12px] text-[var(--app-color-on-surface-muted)] mt-0.5 leading-relaxed">
        {{ t('loginAssist.desc') }}
      </p>
    </div>

    <div class="flex items-center justify-between gap-4">
      <div class="min-w-0">
        <div id="login-assist-auto-captcha-label" class="text-[13.5px] font-medium text-[var(--md-sys-color-on-surface)]">{{ t('loginAssist.autoFillCaptcha') }}</div>
        <div class="text-[12px] text-[var(--app-color-on-surface-muted)] mt-0.5 leading-relaxed">
          {{ t('loginAssist.autoFillCaptchaDesc') }}
        </div>
      </div>
      <UiSwitch
        :modelValue="autoFillCaptcha"
        aria-labelledby="login-assist-auto-captcha-label"
        @update:modelValue="setAutoFill"
      />
    </div>

    <div class="flex items-center justify-between gap-4">
      <div class="min-w-0">
        <div id="login-assist-silent-login-label" class="text-[13.5px] font-medium text-[var(--md-sys-color-on-surface)]">{{ t('loginAssist.silentLogin') }}</div>
        <div class="text-[12px] text-[var(--app-color-on-surface-muted)] mt-0.5 leading-relaxed">
          {{ t('loginAssist.silentLoginDesc') }}
        </div>
      </div>
      <UiSwitch
        :modelValue="silentLogin"
        aria-labelledby="login-assist-silent-login-label"
        @update:modelValue="requestToggleSilentLogin"
      />
    </div>

    <div
      v-if="confirmOpen"
      class="rounded-[var(--md-sys-shape-corner-large)] border border-[var(--app-color-warning)]/45 bg-[var(--app-color-warning)]/8 p-3.5 space-y-2.5"
    >
      <p class="text-[13px] leading-relaxed text-[var(--md-sys-color-on-surface)]">
        <strong>{{ t('loginAssist.confirmTitle') }}</strong>{{ t('loginAssist.confirmBody') }}
      </p>
      <div class="flex items-center gap-2">
        <UiButton variant="primary" size="sm" @click="confirmEnable">{{ t('loginAssist.confirmEnable') }}</UiButton>
        <UiButton variant="ghost" size="sm" @click="confirmOpen = false">{{ t('common.cancel') }}</UiButton>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref } from 'vue';
import UiSwitch from '@/components/ui/UiSwitch.vue';
import UiButton from '@/components/ui/UiButton.vue';
import { useI18n } from '@/composables/useI18n.js';
import { loadLoginAssist, saveLoginAssist } from '@/services/loginAssist.js';

const { t } = useI18n();

const initial = loadLoginAssist();
const autoFillCaptcha = ref(initial.autoFillCaptcha);
const silentLogin = ref(initial.silentLogin);
const confirmOpen = ref(false);

function setAutoFill(value) {
  autoFillCaptcha.value = !!value;
  saveLoginAssist({ autoFillCaptcha: !!value });
}

function requestToggleSilentLogin(next) {
  if (!next) {
    confirmOpen.value = false;
    silentLogin.value = false;
    saveLoginAssist({ silentLogin: false });
    return;
  }
  confirmOpen.value = true;
}

function confirmEnable() {
  confirmOpen.value = false;
  silentLogin.value = true;
  saveLoginAssist({ silentLogin: true });
}
</script>
