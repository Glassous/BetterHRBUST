<template>
  <UiCard :title="t('settings.academicBase')" :subtitle="t('academicBase.subtitle')">
    <template #header-action>
      <span
        class="text-[12px] px-2 py-0.5 rounded-[var(--app-shape-badge)]"
        :class="
          isOfficial
            ? 'bg-[var(--md-sys-color-surface-container-high)] text-[var(--app-color-on-surface-muted)]'
            : 'bg-[var(--app-color-success)]/12 text-[var(--app-color-success)]'
        "
      >
        {{ isOfficial ? t('academicBase.badgeOfficial') : (isATrust ? t('auth.atrust') : t('academicBase.badgeCustom')) }}
      </span>
    </template>

    <div class="space-y-5">
      <!-- 校外 aTrust 免客户端通道（仅网页版展示，油猴跳过） -->
      <ATrustPanel v-if="!isUserscript" />

      <!-- 当前生效地址 -->
      <div class="rounded-[var(--md-sys-shape-corner-large)] border border-[var(--app-color-outline-hairline)] bg-[var(--md-sys-color-surface-container-low)] p-3.5">
        <div class="text-[12px] text-[var(--app-color-on-surface-muted)]">{{ t('academicBase.currentEffective') }}</div>
        <div class="mt-1 font-mono text-[13px] text-[var(--md-sys-color-on-surface)] break-all">{{ effective }}</div>
      </div>

      <!-- 地址输入 -->
      <div>
        <label :for="baseUrlId" class="block text-[13px] font-medium text-[var(--md-sys-color-on-surface)] mb-1.5">{{ t('academicBase.customLabel') }}</label>
        <UiInput
          :id="baseUrlId"
          v-model="form.baseUrl"
          spellcheck="false"
          autocorrect="off"
          autocapitalize="none"
          placeholder="https://jwzx.example.edu.cn"
          @enter="submit"
        />
        <p class="text-[12px] text-[var(--app-color-on-surface-muted)] mt-1.5 leading-relaxed">
          {{ t('academicBase.inputHint') }}
        </p>
      </div>

      <p v-if="errorMessage" class="text-[12.5px] text-[var(--app-color-danger)]">{{ errorMessage }}</p>
      <p v-else-if="successMessage" class="text-[12.5px] text-[var(--app-color-success)]">{{ successMessage }}</p>
      <p v-if="hasInvalidStored" class="text-[12.5px] text-[var(--app-color-warning)]">
        {{ t('academicBase.invalidStored', { reason: invalidReason }) }}
      </p>

      <!-- 操作 -->
      <div class="flex flex-wrap items-center gap-2">
        <UiButton variant="primary" size="sm" :disabled="!form.baseUrl.trim()" @click="submit">{{ t('academicBase.saveApply') }}</UiButton>
        <UiButton variant="outline" size="sm" @click="reset">{{ t('academicBase.restoreOfficial') }}</UiButton>
        <span class="text-[11.5px] text-[var(--app-color-on-surface-muted)]">{{ t('academicBase.noRestartHint') }}</span>
      </div>

      <!-- 生效方式说明 -->
      <div class="pt-1 border-t border-[var(--app-color-outline-hairline)] space-y-2">
        <p class="text-[12px] text-[var(--app-color-on-surface-muted)] leading-relaxed">
          <template v-if="mode === 'desktop'">
            {{ t('academicBase.modeDesktop') }}
          </template>
          <template v-else-if="mode === 'userscript'">
            {{ t('academicBase.modeUserscript') }}
          </template>
          <template v-else>
            {{ t('academicBase.modeWeb') }}
          </template>
        </p>
        <p class="text-[12px] text-[var(--app-color-on-surface-muted)] leading-relaxed">
          {{ t('academicBase.sessionNote') }}
        </p>
      </div>
    </div>
  </UiCard>
</template>

<script setup>
import { computed, reactive, ref, useId } from 'vue';
import UiCard from '@/components/ui/UiCard.vue';
import UiInput from '@/components/ui/UiInput.vue';
import UiButton from '@/components/ui/UiButton.vue';
import ATrustPanel from '@/components/auth/ATrustPanel.vue';
import { useAcademicBase } from '@/composables/useAcademicBase.js';
import { isUserscript } from '@/utils/platform.js';
import { useI18n } from '@/composables/useI18n.js';

const { t } = useI18n();

const baseUrlId = useId();
const { effective, isOfficial, isATrust, invalidReason, hasInvalidStored, save, reset: resetBase } = useAcademicBase();

const mode = computed(() => (isUserscript ? 'userscript' : 'web'));

const form = reactive({ baseUrl: '' });
const errorMessage = ref('');
const successMessage = ref('');

function submit() {
  errorMessage.value = '';
  successMessage.value = '';
  try {
    const state = save(form.baseUrl);
    form.baseUrl = '';
    successMessage.value = state.base ? t('academicBase.switchedCustom') : t('academicBase.restoredOfficial');
  } catch (err) {
    errorMessage.value = String(err?.message || err);
  }
}

function reset() {
  errorMessage.value = '';
  resetBase();
  form.baseUrl = '';
  successMessage.value = t('academicBase.restoredOfficial');
}
</script>
