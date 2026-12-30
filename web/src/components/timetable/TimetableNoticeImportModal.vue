<template>
  <UiModal
    :model-value="modelValue"
    :title="t('ttImport.title')"
    max-width="md"
    @update:model-value="$emit('update:modelValue', $event)"
  >
    <div class="space-y-4">
      <p class="text-xs text-[var(--md-sys-color-on-surface-variant)] leading-relaxed">
        {{ t('ttImport.intro') }}
      </p>

      <div class="grid grid-cols-1 sm:grid-cols-2 gap-3">
        <div class="space-y-1">
          <label :for="`${uid}-date`" class="block text-xs font-semibold text-[var(--md-sys-color-on-surface-variant)]">{{ t('ttImport.publishDate') }}</label>
          <input
            :id="`${uid}-date`"
            v-model="publishDate"
            type="date"
            class="tt-form-input"
          />
        </div>
        <div class="space-y-1">
          <span class="block text-xs font-semibold text-[var(--md-sys-color-on-surface-variant)]">{{ t('ttImport.screenshotLabel') }}</span>
          <div class="flex items-center gap-2">
            <input ref="fileInputRef" type="file" accept="image/*" class="hidden" @change="onFileChange" />
            <UiButton type="button" size="sm" variant="outline" @click="fileInputRef?.click()">
              {{ imageDataUrl ? t('ttImport.replaceImage') : t('ttImport.chooseImage') }}
            </UiButton>
            <UiButton v-if="imageDataUrl" type="button" size="sm" variant="ghost" @click="imageDataUrl = ''">
              {{ t('common.clear') }}
            </UiButton>
          </div>
        </div>
      </div>

      <div v-if="imageDataUrl" class="rounded-[var(--md-sys-shape-corner-medium)] bg-[var(--md-sys-color-surface-container)] p-2 flex justify-center">
        <img :src="imageDataUrl" :alt="t('ttImport.previewAlt')" class="max-h-44 rounded-[var(--md-sys-shape-corner-small)] object-contain" />
      </div>

      <div class="space-y-1">
        <label :for="`${uid}-text`" class="block text-xs font-semibold text-[var(--md-sys-color-on-surface-variant)]">{{ t('ttImport.bodyLabel') }}</label>
        <textarea
          :id="`${uid}-text`"
          v-model="noticeText"
          rows="4"
          :placeholder="t('ttImport.bodyPlaceholder')"
          class="tt-form-input min-h-[100px] resize-y"
          @paste="onPaste"
        />
      </div>

      <div v-if="errorMsg" class="text-xs text-[var(--app-color-danger)] bg-[var(--app-color-danger-container)] px-3 py-2 rounded-[var(--md-sys-shape-corner-medium)]">
        {{ errorMsg }}
      </div>

      <div
        v-if="parsedResult"
        class="rounded-[var(--md-sys-shape-corner-large)] bg-[var(--md-sys-color-surface-container)] border border-[var(--app-color-outline-hairline)] p-3.5 space-y-1.5"
      >
        <div class="flex items-center justify-between gap-2">
          <span class="text-sm font-semibold text-[var(--md-sys-color-on-surface)]">{{ parsedResult.courseName }}</span>
          <UiBadge size="sm" variant="accent">
            {{ parsedResult.action === 'add' ? t('ttImport.actionAdd') : (parsedResult.action === 'cancel' ? t('ttImport.actionCancel') : t('ttImport.actionMove')) }}
          </UiBadge>
        </div>
        <div class="text-xs text-[var(--md-sys-color-on-surface-variant)]">{{ parsedResult.summary }}</div>
        <div v-if="parsedResult.classes?.length" class="text-[11px] text-[var(--app-color-on-surface-muted)]">
          {{ t('ttImport.classesPrefix') }}{{ parsedResult.classes.join(', ') }}
        </div>
      </div>
    </div>

    <template #footer>
      <div class="flex items-center justify-end gap-2 w-full">
        <UiButton type="button" variant="outline" size="sm" @click="$emit('update:modelValue', false)">
          {{ t('common.close') }}
        </UiButton>
        <UiButton
          type="button"
          variant="secondary"
          size="sm"
          :disabled="parsing || (!noticeText.trim() && !imageDataUrl)"
          @click="analyze"
        >
          {{ parsing ? t('ttImport.parsing') : (parsedResult ? t('ttImport.reparse') : t('ttImport.parseBtn')) }}
        </UiButton>
        <UiButton
          v-if="parsedResult"
          type="button"
          variant="primary"
          size="sm"
          @click="confirmImport"
        >
          {{ t('ai.proposalApply') }}
        </UiButton>
      </div>
    </template>
  </UiModal>
</template>

<script setup>
import { ref, useId, watch } from 'vue';
import UiModal from '@/components/ui/UiModal.vue';
import UiButton from '@/components/ui/UiButton.vue';
import UiBadge from '@/components/ui/UiBadge.vue';
import { parseNoticeWithAi } from '@/services/ai/noticeImport.js';
import { useI18n } from '@/composables/useI18n.js';

const { t } = useI18n();

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  currentWeek: { type: Number, default: 1 },
  rawCells: { type: Array, default: () => [] }
});

const emit = defineEmits(['update:modelValue', 'apply']);

const uid = useId().replace(/[^a-zA-Z0-9_-]/g, '');
const fileInputRef = ref(null);
const publishDate = ref(new Date().toISOString().slice(0, 10));
const noticeText = ref('');
const imageDataUrl = ref('');
const parsing = ref(false);
const errorMsg = ref('');
const parsedResult = ref(null);

watch(
  () => props.modelValue,
  open => {
    if (open) {
      errorMsg.value = '';
      parsedResult.value = null;
    }
  }
);

function readFile(file) {
  if (!file || !file.type.startsWith('image/')) return;
  const reader = new FileReader();
  reader.onload = () => {
    if (typeof reader.result === 'string') {
      imageDataUrl.value = reader.result;
    }
  };
  reader.readAsDataURL(file);
}

function onFileChange(event) {
  const file = event.target?.files?.[0];
  if (file) readFile(file);
  if (event.target) event.target.value = '';
}

function onPaste(event) {
  const items = event.clipboardData?.items;
  if (!items) return;
  for (const item of items) {
    if (item.type.startsWith('image/')) {
      const file = item.getAsFile();
      if (file) {
        readFile(file);
        event.preventDefault();
        break;
      }
    }
  }
}

async function analyze() {
  parsing.value = true;
  errorMsg.value = '';
  parsedResult.value = null;
  try {
    parsedResult.value = await parseNoticeWithAi({
      noticeText: noticeText.value,
      imageDataUrl: imageDataUrl.value,
      publishDate: publishDate.value,
      currentWeek: props.currentWeek,
      rawCells: props.rawCells
    });
  } catch (err) {
    errorMsg.value = String(err?.message || err);
  } finally {
    parsing.value = false;
  }
}

function confirmImport() {
  if (!parsedResult.value) return;
  emit('apply', parsedResult.value);
  noticeText.value = '';
  imageDataUrl.value = '';
  parsedResult.value = null;
  emit('update:modelValue', false);
}
</script>

<style scoped>
.tt-form-input {
  width: 100%;
  min-height: 40px;
  padding: 8px 12px;
  font-size: 13px;
  border-radius: var(--md-sys-shape-corner-medium);
  background-color: var(--md-sys-color-surface-container-highest);
  border: 1px solid transparent;
  color: var(--md-sys-color-on-surface);
  outline: none;
}

.tt-form-input:focus {
  background-color: var(--app-color-card-surface);
  border-color: var(--md-sys-color-primary);
}
</style>
