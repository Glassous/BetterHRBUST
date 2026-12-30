<template>
  <div ref="rootRef" class="relative inline-block" @keydown="onKeydown">
    <button
      type="button"
      :aria-label="t('common.language')"
      aria-haspopup="listbox"
      :aria-expanded="open"
      :class="[
        'inline-flex items-center gap-1.5 rounded-full border transition-all duration-150 outline-none cursor-pointer select-none',
        compact
          ? 'h-9 px-3 text-xs bg-zinc-50 dark:bg-[#1f2127] border-zinc-200 dark:border-zinc-700/80 text-zinc-700 dark:text-zinc-200 hover:bg-zinc-100 dark:hover:bg-zinc-800'
          : 'h-10 px-3.5 text-xs font-medium bg-[#f6f7f9] dark:bg-[#14161a] border-zinc-200 dark:border-zinc-800 text-zinc-700 dark:text-zinc-200 hover:bg-[#eceef2] dark:hover:bg-[#1e2127] shadow-md active:scale-95'
      ]"
      @click="open = !open"
    >
      <svg class="w-4 h-4 shrink-0 text-zinc-500 dark:text-zinc-400" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
        <circle cx="12" cy="12" r="9" />
        <path d="M3 12h18" />
        <path d="M12 3a14 14 0 0 1 0 18" />
        <path d="M12 3a14 14 0 0 0 0 18" />
      </svg>
      <span class="whitespace-nowrap">{{ currentLabel }}</span>
      <Icon
        name="chevron-down"
        customClass="w-3.5 h-3.5 text-zinc-400 transition-transform duration-150"
        :class="open ? 'rotate-180' : ''"
      />
    </button>

    <Transition
      enter-active-class="transition duration-100 ease-out"
      enter-from-class="opacity-0 -translate-y-1"
      enter-to-class="opacity-100 translate-y-0"
      leave-active-class="transition duration-75 ease-in"
      leave-from-class="opacity-100 translate-y-0"
      leave-to-class="opacity-0 -translate-y-1"
    >
      <div
        v-if="open"
        role="listbox"
        :aria-label="t('common.language')"
        class="absolute right-0 top-[calc(100%+6px)] z-40 min-w-[156px] rounded-xl border border-zinc-200/90 dark:border-zinc-800 bg-white dark:bg-[#1c1e24] p-1 shadow-lg shadow-zinc-900/10 dark:shadow-black/50"
      >
        <button
          v-for="item in languageOptions"
          :key="item.value"
          type="button"
          role="option"
          :aria-selected="preference === item.value"
          :class="[
            'w-full flex items-center justify-between gap-2 rounded-lg px-2.5 py-2 text-xs text-left cursor-pointer transition-colors duration-100',
            preference === item.value
              ? 'bg-zinc-100 dark:bg-zinc-800 text-zinc-900 dark:text-zinc-100 font-semibold'
              : 'text-zinc-600 dark:text-zinc-300 hover:bg-zinc-100/70 dark:hover:bg-zinc-800/60'
          ]"
          @click="select(item.value)"
        >
          <span class="whitespace-nowrap">{{ item.label }}</span>
          <Icon
            v-if="preference === item.value"
            name="check"
            customClass="w-3.5 h-3.5 text-zinc-500 dark:text-zinc-400 shrink-0"
          />
        </button>
      </div>
    </Transition>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue';
import Icon from '@/components/icons/Icon.vue';
import { useI18n } from '@/composables/useI18n.js';

defineProps({
  compact: {
    type: Boolean,
    default: false
  }
});

const { preference, languageOptions, t, setLanguage } = useI18n();
const rootRef = ref(null);
const open = ref(false);

const currentLabel = computed(() => {
  const item = languageOptions.value.find(opt => opt.value === preference.value);
  return item ? item.label : t('common.languageSystem');
});

function select(value) {
  setLanguage(value);
  open.value = false;
}

function onKeydown(event) {
  if (event.key === 'Escape' && open.value) {
    event.preventDefault();
    open.value = false;
  }
}

function onDocumentPointerDown(event) {
  if (!open.value) return;
  if (rootRef.value && !rootRef.value.contains(event.target)) {
    open.value = false;
  }
}

onMounted(() => document.addEventListener('pointerdown', onDocumentPointerDown, true));
onBeforeUnmount(() => document.removeEventListener('pointerdown', onDocumentPointerDown, true));
</script>
