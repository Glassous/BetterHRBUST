<template>
  <dialog
    ref="dialogRef"
    closedby="any"
    :aria-labelledby="title ? titleId : undefined"
    :aria-label="!title ? t('common.dialog') : undefined"
    :class="[
      'ui-native-dialog ui-native-modal m-auto p-0 border-0 w-[calc(100%-2rem)] max-h-[calc(100dvh-2rem)] rounded-[var(--md-sys-shape-corner-extra-large)] bg-[var(--md-sys-color-surface-container-high)] text-[var(--md-sys-color-on-surface)] shadow-[var(--md-sys-elevation-level3)] overflow-hidden',
      maxWidthClass
    ]"
    @cancel="onCancel"
    @close="onClose"
    @pointerdown="onPointerDown"
    @pointerup="onPointerUp"
  >
    <div
      v-if="rendered"
      :class="[
        'flex flex-col max-h-[calc(100dvh-2rem)]',
        maxWidth === 'full' ? 'h-[88dvh]' : ''
      ]"
    >
      <div class="px-6 pt-6 pb-4 flex items-center justify-between gap-3 shrink-0">
        <div class="min-w-0 flex items-center gap-2.5 flex-1">
          <h3 :id="titleId" class="m3-dialog-title truncate">{{ title }}</h3>
          <slot name="header-actions" />
        </div>
        <UiIconButton
          size="small"
          :aria-label="t('common.closeDialog')"
          customClass="shrink-0 -mr-2"
          @click="requestClose"
        >
          <Icon name="x" customClass="w-4 h-4" />
        </UiIconButton>
      </div>
      <div
        v-overlay-scroll="!flush"
        :class="flush
          ? 'flex-1 min-h-0 overflow-hidden text-[var(--md-sys-color-on-surface)]'
          : 'px-6 pb-6 max-h-[75vh] overflow-y-auto text-[var(--md-sys-color-on-surface)]'"
      >
        <slot />
      </div>
      <div
        v-if="$slots.footer"
        class="px-6 pb-6 pt-2 flex justify-end gap-2 shrink-0"
      >
        <slot name="footer" />
      </div>
    </div>
  </dialog>
</template>

<script setup>
import { computed, nextTick, onMounted, ref, useId, watch } from 'vue';
import Icon from '@/components/icons/Icon.vue';
import UiIconButton from './UiIconButton.vue';
import { closeModalDialog, isPointerOutsideElement } from '@/utils/topLayer.js';
import { useI18n } from '@/composables/useI18n.js';

const { t } = useI18n();

const props = defineProps({
  modelValue: {
    type: Boolean,
    default: false
  },
  title: {
    type: String,
    default: ''
  },
  maxWidth: {
    type: String,
    default: 'md' // 'sm' | 'md' | 'lg' | 'xl' | 'full'
  },
  flush: {
    type: Boolean,
    default: false
  }
});

const emit = defineEmits(['update:modelValue']);

const dialogRef = ref(null);
const rendered = ref(props.modelValue);
const titleId = useId();
let pressedOutside = false;

const maxWidthClass = computed(() => {
  switch (props.maxWidth) {
    case 'sm': return 'max-w-sm';
    case 'lg': return 'max-w-2xl';
    case 'xl': return 'max-w-4xl';
    case 'full': return 'max-w-[min(94vw,1240px)]';
    default: return 'max-w-lg';
  }
});

async function openDialog() {
  rendered.value = true;
  await nextTick();
  const dialog = dialogRef.value;
  if (!dialog) return;
  dialog.removeAttribute('data-closing');
  if (!dialog.open) {
    dialog.showModal();
  }
}

async function closeDialog() {
  const dialog = dialogRef.value;
  if (!dialog || !dialog.open) {
    rendered.value = false;
    return;
  }
  await closeModalDialog(dialog);
}

function requestClose() {
  emit('update:modelValue', false);
}

function onCancel(event) {
  if (!event.cancelable) return;
  event.preventDefault();
  requestClose();
}

function onClose() {
  rendered.value = false;
  if (props.modelValue) {
    emit('update:modelValue', false);
  }
}

// closedby="any" 尚未被 Safari 支持时的渐进回退（需按下与抬起均落在弹窗外）
function onPointerDown(event) {
  const dialog = dialogRef.value;
  if (!dialog || 'closedBy' in HTMLDialogElement.prototype) return;
  pressedOutside = isPointerOutsideElement(event, dialog);
}

function onPointerUp(event) {
  const dialog = dialogRef.value;
  if (!dialog || 'closedBy' in HTMLDialogElement.prototype) return;
  const outside = isPointerOutsideElement(event, dialog);
  if (pressedOutside && outside) {
    requestClose();
  }
  pressedOutside = false;
}

watch(
  () => props.modelValue,
  visible => {
    if (visible) openDialog();
    else closeDialog();
  }
);

onMounted(() => {
  if (props.modelValue) openDialog();
});
</script>

<style scoped>
.m3-dialog-title {
  font-size: var(--md-sys-typescale-headline-small-size);
  line-height: var(--md-sys-typescale-headline-small-line-height);
  font-weight: var(--md-sys-typescale-headline-small-weight);
  letter-spacing: var(--md-sys-typescale-headline-small-tracking);
  color: var(--md-sys-color-on-surface);
}

dialog.ui-native-modal {
  opacity: 0;
  transition-property: opacity, transform, display, overlay;
  transition-duration: 240ms;
  transition-timing-function: var(--md-sys-motion-easing-emphasized);
  transition-behavior: allow-discrete;
}

@media (prefers-reduced-motion: no-preference) {
  dialog.ui-native-modal {
    transform: translateY(10px) scale(0.96);
  }
}

dialog.ui-native-modal[open]:not([data-closing]) {
  opacity: 1;
}

@starting-style {
  dialog.ui-native-modal[open]:not([data-closing]) {
    opacity: 0;
  }
}

@media (prefers-reduced-motion: no-preference) {
  dialog.ui-native-modal[open]:not([data-closing]) {
    transform: translateY(0) scale(1);
  }

  @starting-style {
    dialog.ui-native-modal[open]:not([data-closing]) {
      transform: translateY(10px) scale(0.96);
    }
  }
}

dialog.ui-native-modal::backdrop {
  background-color: transparent;
  transition-property: background-color, display, overlay;
  transition-duration: 200ms;
  transition-timing-function: ease-out;
  transition-behavior: allow-discrete;
}

dialog.ui-native-modal[open]:not([data-closing])::backdrop {
  background-color: var(--md-sys-color-scrim);
}

@starting-style {
  dialog.ui-native-modal[open]:not([data-closing])::backdrop {
    background-color: transparent;
  }
}

@media (prefers-reduced-motion: reduce) {
  dialog.ui-native-modal,
  dialog.ui-native-modal::backdrop {
    transition-duration: 80ms;
  }
}
</style>
