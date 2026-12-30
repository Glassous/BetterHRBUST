<template>
  <div
    ref="bubbleRef"
    class="mascot-speech-layout relative shrink-0"
    :class="mobile ? 'mascot-speech--mobile mx-4 mb-2' : 'mascot-speech--desktop mx-3'"
    role="region"
    :aria-label="t('mascot.hintTitle')"
    :style="{ '--tail-x': tailX, '--tail-height': tailHeight + 'px' }"
    @keydown.escape.stop.prevent="$emit('dismiss')"
  >
    <div class="mascot-speech bg-[var(--md-sys-color-secondary-container)] text-[var(--md-sys-color-on-secondary-container)]">
      <div class="flex items-start gap-1">
        <p class="min-w-0 flex-1 text-[13px] font-medium leading-relaxed" role="status">{{ hint.text }}</p>
        <UiIconButton variant="standard" size="xsmall" :aria-label="t('mascot.dismissHint')" customClass="!text-[var(--md-sys-color-on-secondary-container)] -mt-1 -mr-1" @click="$emit('dismiss')">
          <Icon name="x" customClass="w-4 h-4" />
        </UiIconButton>
      </div>
      <div class="flex justify-end mt-1">
        <UiButton variant="primary" size="xsmall" @click="$emit('action')">
          {{ hint.action }}
          <template #suffix><Icon name="chevron-right" customClass="w-3.5 h-3.5" /></template>
        </UiButton>
      </div>

      <!-- Tail is measured against the existing mascot button, not against screen edges. -->
      <svg class="mascot-speech__tail" viewBox="0 0 28 20" preserveAspectRatio="none" aria-hidden="true">
        <path d="M0 0H28C23 1 21 4 18 8L12 20C11 13 10 4 0 0Z" fill="var(--md-sys-color-secondary-container)" />
        <path d="M28 0C23 1 21 4 18 8L12 20C11 13 10 4 0 0" fill="none" stroke="var(--md-sys-color-outline-variant)" stroke-width="1" vector-effect="non-scaling-stroke" />
      </svg>
    </div>
  </div>
</template>

<script setup>
import { onMounted, onUnmounted, ref } from 'vue';
import UiButton from '@/components/ui/UiButton.vue';
import UiIconButton from '@/components/ui/UiIconButton.vue';
import Icon from '@/components/icons/Icon.vue';
import { useI18n } from '@/composables/useI18n.js';

const { t } = useI18n();

const props=defineProps({ hint: { type: Object, required: true }, mobile: Boolean });
defineEmits(['dismiss', 'action']);

const bubbleRef=ref(null);
const tailX=ref(props.mobile?'calc(100% - 69px)':'calc(100% - 24px)');
const tailHeight=ref(16);
let resizeObserver, anchor;

function alignTail() {
  const bubble=bubbleRef.value;
  if(!bubble)return;
  const actualAnchor=[...document.querySelectorAll('[data-bth-mascot-trigger]')]
    .find(element=>{const r=element.getBoundingClientRect();return r.width>0&&r.height>0;});
  if(!actualAnchor)return;
  if(actualAnchor!==anchor){
    if(anchor)resizeObserver?.unobserve(anchor);
    anchor=actualAnchor;
    resizeObserver?.observe(anchor);
    // Its parent can move the button when other header/sidebar actions change.
    if(anchor.parentElement)resizeObserver?.observe(anchor.parentElement);
  }
  // The layout wrapper remains untransformed. Measure it rather than the animated content.
  const outer=bubble.getBoundingClientRect();
  const bodyWidth=outer.width;
  const mascot=anchor.getBoundingClientRect();
  const x=mascot.left+mascot.width/2-outer.left;
  tailX.value=Math.max(18,Math.min(bodyWidth-18,x))+'px';
  const gap=props.mobile ? outer.top-mascot.bottom : mascot.top-outer.bottom;
  tailHeight.value=Math.max(12,Math.min(20,gap-3));
}

onMounted(()=>{
  resizeObserver=typeof ResizeObserver==='function'?new ResizeObserver(alignTail):null;
  resizeObserver?.observe(bubbleRef.value);
  alignTail();
  window.addEventListener('resize',alignTail);
});
onUnmounted(()=>{
  resizeObserver?.disconnect();
  window.removeEventListener('resize',alignTail);
});
</script>

<style scoped>
/* One conversational bubble projecting from the mascot. Layout stays in normal flow. */
.mascot-speech {
  border-radius: 22px;
  border: 1px solid var(--md-sys-color-outline-variant);
  padding: 12px 13px 10px;
  position: relative;
  transform-origin: var(--tail-x) calc(100% + var(--tail-height));
  --rise: 12px;
}
.mascot-speech--mobile { z-index: 21; }
.mascot-speech--mobile .mascot-speech {
  transform-origin: var(--tail-x) calc(0px - var(--tail-height));
  --rise: -12px;
}
.mascot-speech__tail {
  position:absolute;
  width:28px;
  height:var(--tail-height);
  left:calc(var(--tail-x) - 12px);
  top:calc(100% - 1px);
  pointer-events:none;
}
.mascot-speech--mobile .mascot-speech__tail {
  top:auto;
  bottom:calc(100% - 1px);
  transform:rotate(180deg);
  left:calc(var(--tail-x) - 16px);
}
.mascot-bubble-enter-active { transition:opacity 250ms ease; }
.mascot-bubble-enter-active .mascot-speech {
  transition:transform 250ms cubic-bezier(.2,.8,.2,1);
}
.mascot-bubble-leave-active {
  transition:opacity 140ms ease-in;
  pointer-events:none;
}
.mascot-bubble-leave-active .mascot-speech { transition:transform 140ms ease-in; }
.mascot-bubble-enter-from,.mascot-bubble-leave-to { opacity:0; }
.mascot-bubble-enter-from .mascot-speech,
.mascot-bubble-leave-to .mascot-speech {
  transform:translateY(var(--rise)) scale(.62);
}
@media(prefers-reduced-motion:reduce){
  .mascot-bubble-enter-active,.mascot-bubble-leave-active,
  .mascot-bubble-enter-active .mascot-speech,.mascot-bubble-leave-active .mascot-speech{transition:none;}
  .mascot-bubble-enter-from,.mascot-bubble-leave-to{opacity:1;}
  .mascot-bubble-enter-from .mascot-speech,.mascot-bubble-leave-to .mascot-speech{transform:none;}
}
</style>
