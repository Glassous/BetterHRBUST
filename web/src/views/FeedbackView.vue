<template>
  <div class="space-y-6 max-w-3xl">
    <!-- 页头 -->
    <div
      class="rounded-[var(--md-sys-shape-corner-extra-large)] border border-[var(--app-color-outline-hairline)] bg-[var(--app-color-card-surface)] p-5 sm:p-6"
    >
      <div class="flex items-start gap-4">
        <div
          class="w-12 h-12 rounded-2xl bg-[var(--app-color-primary-soft)] text-[var(--md-sys-color-primary)] border border-[var(--app-color-primary-border)] flex items-center justify-center shrink-0"
        >
          <Icon name="message" customClass="w-5 h-5" />
        </div>
        <div class="min-w-0">
          <h1 class="text-xl font-semibold text-[var(--md-sys-color-on-surface)] tracking-tight">{{ t('feedback.title') }}</h1>
          <p class="text-[13px] text-[var(--md-sys-color-on-surface-variant)] mt-1.5 leading-relaxed">
            {{ t('feedback.headerDesc') }}
          </p>
        </div>
      </div>
    </div>

    <!-- 未登录：门控 -->
    <UiCard v-if="!isLoggedIn">
      <div class="flex items-start gap-4">
        <div
          class="w-11 h-11 rounded-xl bg-[var(--app-color-warning-container)] border border-[var(--app-color-warning-border)] text-[var(--app-color-warning)] flex items-center justify-center shrink-0"
        >
          <Icon name="lock" customClass="w-5 h-5" />
        </div>
        <div class="min-w-0 flex-1">
          <div class="text-[15px] font-semibold text-[var(--md-sys-color-on-surface)]">{{ t('feedback.loginGateTitle') }}</div>
          <p class="text-[13px] text-[var(--md-sys-color-on-surface-variant)] mt-1 leading-relaxed">
            {{ t('feedback.loginGateDesc') }}
          </p>
          <div class="mt-4">
            <UiButton variant="primary" size="sm" @click="openLoginModal()">{{ t('common.goLogin') }}</UiButton>
          </div>
        </div>
      </div>
    </UiCard>

    <!-- 提交成功 -->
    <UiCard v-else-if="submitted">
      <div class="flex items-start gap-4">
        <div
          class="w-11 h-11 rounded-xl bg-[var(--app-color-success-container)] border border-[var(--app-color-success-border)] text-[var(--app-color-success)] flex items-center justify-center shrink-0"
        >
          <Icon name="check-circle" customClass="w-5 h-5" />
        </div>
        <div class="min-w-0 flex-1">
          <h2 class="text-base font-semibold text-[var(--md-sys-color-on-surface)]" role="status">{{ t('feedback.receivedTitle') }}</h2>
          <p class="mt-1 text-xs text-[var(--app-color-on-surface-muted)] num-tabular">{{ submittedAt }}</p>
          <p class="mt-3 text-sm leading-relaxed text-[var(--md-sys-color-on-surface-variant)]">{{ submittedSummary }}</p>
          <div class="mt-4 flex items-center gap-2.5">
            <UiButton variant="primary" size="sm" @click="resetForm">{{ t('feedback.writeAnother') }}</UiButton>
            <UiButton variant="ghost" size="sm" @click="goBack">{{ t('feedback.backToDashboard') }}</UiButton>
          </div>
        </div>
      </div>
    </UiCard>

    <!-- 反馈表单 -->
    <UiCard v-else :title="t('feedback.formTitle')">
      <form class="space-y-5" novalidate @submit.prevent="handleSubmit">
        <div>
          <label :for="contentId" class="block text-[13px] font-medium text-[var(--md-sys-color-on-surface-variant)] mb-2">
            {{ t('feedback.contentLabel') }}
          </label>
          <UiTextarea
            :id="contentId"
            ref="contentRef"
            v-model="content"
            :disabled="submitting"
            name="content"
            required
            :rows="8"
            :placeholder="t('feedback.contentPlaceholder')"
            :custom-class="contentOverflow ? '!border-[var(--app-color-danger)]' : ''"
          >
            <template #hint>
              <span>{{ t('feedback.contentHint') }}</span>
              <span class="num-tabular" :class="contentOverflow ? 'text-[var(--app-color-danger)] font-medium' : ''">{{ contentLength }} / {{ limits.maxContent }}</span>
            </template>
          </UiTextarea>
        </div>

        <!-- 实名发布 -->
        <div
          class="rounded-[var(--md-sys-shape-corner-large)] border p-4.5 transition-colors duration-150"
          :class="realNameEnabled
            ? 'bg-[var(--md-sys-color-surface-container-low)] border-[var(--md-sys-color-outline-variant)]'
            : 'bg-[var(--md-sys-color-surface-container-low)]/50 border-[var(--app-color-outline-hairline)]'"
        >
          <div class="flex items-start justify-between gap-4">
            <div class="min-w-0">
              <div id="feedback-realname-label" class="text-[15px] font-semibold text-[var(--md-sys-color-on-surface)]">{{ t('feedback.realNameTitle') }}</div>
              <p class="text-[13px] text-[var(--app-color-on-surface-muted)] mt-1 leading-relaxed">
                {{ t('feedback.realNameDesc') }}
              </p>
            </div>
            <UiSwitch v-model="realNameEnabled" :disabled="submitting" aria-labelledby="feedback-realname-label" />
          </div>

          <div v-if="realNameEnabled" class="mt-4 pt-4 border-t border-[var(--app-color-outline-hairline)] panel-expand">
            <label :for="nameId" class="block text-[13px] font-medium text-[var(--md-sys-color-on-surface-variant)] mb-2">
              {{ t('feedback.nameLabel') }}
            </label>
            <UiInput
              v-if="loadedRealName"
              :id="nameId"
              name="signature"
              :model-value="loadedRealName"
              readonly
              custom-class="opacity-80"
            >
              <template #prefix>
                <Icon name="profile" customClass="w-4 h-4" />
              </template>
            </UiInput>
            <UiInput
              v-else
              :id="nameId"
              ref="manualNameRef"
              v-model="manualName"
              :disabled="submitting"
              name="signature"
              autocomplete="name"
              :placeholder="t('feedback.namePlaceholder')"
              :maxlength="limits.maxSignature"
            >
              <template #prefix>
                <Icon name="profile" customClass="w-4 h-4" />
              </template>
            </UiInput>
            <p class="text-[13px] text-[var(--app-color-on-surface-muted)] mt-2 leading-relaxed">
              {{ loadedRealName
                ? t('feedback.nameFromCacheHint')
                : t('feedback.nameManualHint') }}
            </p>
          </div>
        </div>

        <!-- 联系方式 -->
        <div>
          <label :for="contactId" class="block text-[13px] font-medium text-[var(--md-sys-color-on-surface-variant)] mb-2">
            {{ t('feedback.contactLabel') }} <span class="text-[var(--app-color-on-surface-muted)] font-normal">{{ t('feedback.optionalSuffix') }}</span>
          </label>
          <UiInput
            :id="contactId"
            v-model="contact"
            :disabled="submitting"
            name="contact"
            :placeholder="t('feedback.contactPlaceholder')"
            clearable
            :maxlength="limits.maxContact"
          >
            <template #prefix>
              <Icon name="mail" customClass="w-4 h-4" />
            </template>
          </UiInput>
        </div>

        <!-- 错误提示 -->
        <div
          v-if="errorMessage"
          role="alert"
          class="p-3.5 rounded-[var(--md-sys-shape-corner-large)] border border-[var(--app-color-danger-border)] bg-[var(--app-color-danger-container)] text-[var(--app-color-danger)] text-[13px] flex items-start gap-2.5"
        >
          <Icon name="alert-triangle" customClass="w-4 h-4 shrink-0 mt-0.5" />
          <span class="flex-1 leading-relaxed">{{ errorMessage }}</span>
        </div>

        <!-- 提交 -->
        <div class="flex flex-col sm:flex-row sm:items-center justify-between gap-3 pt-1">
          <p class="text-[13px] text-[var(--app-color-on-surface-muted)] leading-relaxed">
            {{ submissionLabel }}
          </p>
          <UiButton type="submit" variant="primary" :loading="submitting" :disabled="submitting">
            <template #prefix>
              <Icon v-if="!submitting" name="send" customClass="w-4 h-4" />
            </template>
            {{ submitting ? t('feedback.submitting') : t('feedback.submit') }}
          </UiButton>
        </div>
      </form>
    </UiCard>

    <UiCard v-if="!submitted" :title="t('feedback.whatIsSentTitle')">
      <p class="text-[13px] text-[var(--md-sys-color-on-surface-variant)] leading-relaxed">
        {{ t('feedback.whatIsSentBody') }}
      </p>
    </UiCard>
  </div>
</template>

<script setup>
import { computed, onMounted, ref, useId } from 'vue';
import UiCard from '@/components/ui/UiCard.vue';
import UiButton from '@/components/ui/UiButton.vue';
import UiInput from '@/components/ui/UiInput.vue';
import UiSwitch from '@/components/ui/UiSwitch.vue';
import UiTextarea from '@/components/ui/UiTextarea.vue';
import Icon from '@/components/icons/Icon.vue';
import { useSession } from '@/composables/useSession.js';
import { useToast } from '@/composables/useToast.js';
import { FEEDBACK_LIMITS, submitFeedback, textLength } from '@/services/feedback.js';
import { useI18n } from '@/composables/useI18n.js';

const { t, formatDateISO, formatTime24 } = useI18n();

const limits = FEEDBACK_LIMITS;
const { isLoggedIn, userProfile, openLoginModal, navigateTo } = useSession();
const { showToast } = useToast();

const contentId = useId();
const nameId = useId();
const contactId = useId();
const contentRef = ref(null);
const manualNameRef = ref(null);

const content = ref('');
const contact = ref('');
// 实名开关：每次进入页面都从关闭状态开始，必须手动开启
const realNameEnabled = ref(false);
const manualName = ref('');
const submitting = ref(false);
const errorMessage = ref('');
const submitted = ref(false);
const submittedAt = ref('');
const submittedSummary = ref('');

const loadedRealName = computed(() => String(userProfile.realName || '').trim());
const contentLength = computed(() => textLength(content.value.trim()));
const contentOverflow = computed(() => contentLength.value > limits.maxContent);
const contentReady = computed(() => {
  const length = contentLength.value;
  return length >= limits.minContent && length <= limits.maxContent;
});
const signatureReady = computed(() => {
  if (!realNameEnabled.value) return true;
  return Boolean((loadedRealName.value || manualName.value).trim());
});
const canSubmit = computed(() => contentReady.value && signatureReady.value && !submitting.value);

const formPayload = computed(() => ({
  content: content.value.trim(),
  contact: contact.value.trim(),
  signature: realNameEnabled.value ? (loadedRealName.value || manualName.value).trim() : '',
  anonymous: !realNameEnabled.value
}));

function describeSubmission(payload, sent = false) {
  const fields = [payload.signature && t('feedback.fieldSignature'), payload.contact && t('feedback.fieldContact')].filter(Boolean);
  if (!fields.length) return sent ? t('feedback.sentBodyOnly') : t('feedback.willSendBodyOnly');
  return sent ? t('feedback.sentWithFields', { fields: fields.join(t('feedback.fieldJoiner')) }) : t('feedback.willSendWithFields', { fields: fields.join(t('feedback.fieldJoiner')) });
}

const submissionLabel = computed(() => describeSubmission(formPayload.value));

function resetForm() {
  content.value = '';
  contact.value = '';
  realNameEnabled.value = false;
  manualName.value = '';
  errorMessage.value = '';
  submitted.value = false;
  submittedAt.value = '';
  submittedSummary.value = '';
}

function goBack() {
  navigateTo('dashboard');
}

function formatTime(value) {
  return `${formatDateISO(value)} ${formatTime24(value)}`;
}

async function handleSubmit() {
  if (submitting.value) return;
  if (!canSubmit.value) {
    if (!contentReady.value) {
      errorMessage.value = t('feedback.errContentLength', { min: limits.minContent, max: limits.maxContent });
      contentRef.value?.focus();
      return;
    }
    errorMessage.value = t('feedback.errRealNameRequired');
    manualNameRef.value?.focus();
    return;
  }

  submitting.value = true;
  errorMessage.value = '';
  try {
    const payload = formPayload.value;
    const result = await submitFeedback(payload);
    submittedAt.value = formatTime(result.createdAt);
    submittedSummary.value = describeSubmission(payload, true);
    submitted.value = true;
    // 表单已提交，重置内容，避免误重复提交
    content.value = '';
    contact.value = '';
    realNameEnabled.value = false;
    manualName.value = '';

    showToast({ title: t('feedback.toastSubmittedTitle'), message: t('feedback.toastSubmittedMsg'), type: 'success' });
  } catch (error) {
    errorMessage.value = error?.message || t('feedback.submitFailed');
  } finally {
    submitting.value = false;
  }
}

onMounted(() => {
  // 强制每次进入页面实名开关都处于关闭状态，不读取任何历史偏好
  realNameEnabled.value = false;
  manualName.value = '';
});
</script>
