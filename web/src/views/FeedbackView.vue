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
          <h1 class="text-xl font-semibold text-[var(--md-sys-color-on-surface)] tracking-tight">意见反馈</h1>
          <p class="text-[13px] text-[var(--md-sys-color-on-surface-variant)] mt-1.5 leading-relaxed">
            描述遇到的问题或建议。默认不署名；如果希望收到回复，可以留下联系方式。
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
          <div class="text-[15px] font-semibold text-[var(--md-sys-color-on-surface)]">请先登录教务在线</div>
          <p class="text-[13px] text-[var(--md-sys-color-on-surface-variant)] mt-1 leading-relaxed">
            为了确认反馈来自校内使用者，提交前需要先登录教务在线。登录信息仅保存在你自己的浏览器中，
            不会随反馈上传到服务器。
          </p>
          <div class="mt-4">
            <UiButton variant="primary" size="sm" @click="openLoginModal()">前往登录</UiButton>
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
          <h2 class="text-base font-semibold text-[var(--md-sys-color-on-surface)]" role="status">反馈已收到</h2>
          <p class="mt-1 text-xs text-[var(--app-color-on-surface-muted)] num-tabular">{{ submittedAt }}</p>
          <p class="mt-3 text-sm leading-relaxed text-[var(--md-sys-color-on-surface-variant)]">{{ submittedSummary }}。</p>
          <div class="mt-4 flex items-center gap-2.5">
            <UiButton variant="primary" size="sm" @click="resetForm">再写一条</UiButton>
            <UiButton variant="ghost" size="sm" @click="goBack">返回概览</UiButton>
          </div>
        </div>
      </div>
    </UiCard>

    <!-- 反馈表单 -->
    <UiCard v-else title="写下你的反馈">
      <form class="space-y-5" novalidate @submit.prevent="handleSubmit">
        <div>
          <label :for="contentId" class="block text-[13px] font-medium text-[var(--md-sys-color-on-surface-variant)] mb-2">
            反馈内容
          </label>
          <UiTextarea
            :id="contentId"
            ref="contentRef"
            v-model="content"
            :disabled="submitting"
            name="content"
            required
            :rows="8"
            placeholder="例如：成绩页在筛选「限选」后，切换学期会保留上一次的筛选条件，希望可以自动重置。"
            :custom-class="contentOverflow ? '!border-[var(--app-color-danger)]' : ''"
          >
            <template #hint>
              <span>无需标题，直接描述问题或建议即可</span>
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
              <div id="feedback-realname-label" class="text-[15px] font-semibold text-[var(--md-sys-color-on-surface)]">实名发布</div>
              <p class="text-[13px] text-[var(--app-color-on-surface-muted)] mt-1 leading-relaxed">
                默认关闭。开启后本条反馈会带上你的姓名，便于必要时与你核对问题；
                每次进入本页都需要重新手动开启。
              </p>
            </div>
            <UiSwitch v-model="realNameEnabled" :disabled="submitting" aria-labelledby="feedback-realname-label" />
          </div>

          <div v-if="realNameEnabled" class="mt-4 pt-4 border-t border-[var(--app-color-outline-hairline)] panel-expand">
            <label :for="nameId" class="block text-[13px] font-medium text-[var(--md-sys-color-on-surface-variant)] mb-2">
              姓名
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
              placeholder="请输入姓名"
              :maxlength="limits.maxSignature"
            >
              <template #prefix>
                <Icon name="profile" customClass="w-4 h-4" />
              </template>
            </UiInput>
            <p class="text-[13px] text-[var(--app-color-on-surface-muted)] mt-2 leading-relaxed">
              {{ loadedRealName
                ? '姓名取自当前教务登录缓存，仅随本条反馈一并提交，不会写入任何账号档案。'
                : '可以手动填写姓名。要不署名提交，请关闭上方开关。' }}
            </p>
          </div>
        </div>

        <!-- 联系方式 -->
        <div>
          <label :for="contactId" class="block text-[13px] font-medium text-[var(--md-sys-color-on-surface-variant)] mb-2">
            联系方式 <span class="text-[var(--app-color-on-surface-muted)] font-normal">（选填）</span>
          </label>
          <UiInput
            :id="contactId"
            v-model="contact"
            :disabled="submitting"
            name="contact"
            placeholder="邮箱、手机号或 QQ / 微信，便于我们回复你"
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
            {{ submissionLabel }}。
          </p>
          <UiButton type="submit" variant="primary" :loading="submitting" :disabled="submitting">
            <template #prefix>
              <Icon v-if="!submitting" name="send" customClass="w-4 h-4" />
            </template>
            {{ submitting ? '正在提交…' : '提交反馈' }}
          </UiButton>
        </div>
      </form>
    </UiCard>

    <UiCard v-if="!submitted" title="反馈会发送什么？">
      <p class="text-[13px] text-[var(--md-sys-color-on-surface-variant)] leading-relaxed">
        正文会发送给反馈管理员；署名和联系方式由你决定是否提供。不会自动附上教务学号、成绩或课表。
        正文中请勿粘贴账号密码等私人信息。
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
  const fields = [payload.signature && '署名', payload.contact && '联系方式'].filter(Boolean);
  if (!fields.length) return sent ? '本条只提交了反馈正文，未附署名和联系方式' : '仅提交反馈正文，不附署名和联系方式';
  return (sent ? '本条反馈已附上' : '本条反馈将附上') + fields.join('和');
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
  const date = new Date(value);
  return date.toLocaleString('zh-CN', { hour12: false });
}

async function handleSubmit() {
  if (submitting.value) return;
  if (!canSubmit.value) {
    if (!contentReady.value) {
      errorMessage.value = `反馈内容需在 ${limits.minContent} - ${limits.maxContent} 字之间`;
      contentRef.value?.focus();
      return;
    }
    errorMessage.value = '已开启实名发布，请先填写姓名或关闭该开关';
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

    showToast({ title: '反馈已提交', message: '感谢你的反馈，我们会尽快阅读。', type: 'success' });
  } catch (error) {
    errorMessage.value = error?.message || '提交失败，请稍后重试';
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
