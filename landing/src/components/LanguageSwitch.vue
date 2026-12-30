<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useI18n } from '../composables/useI18n.js'

defineProps({
  /** 'release' (default) follows [data-theme], 'dark' matches dark legacy footer/hero */
  variant: {
    type: String,
    default: 'release'
  },
  /** Open menu upward (useful in footers) */
  dropUp: {
    type: Boolean,
    default: false
  }
})

const { preference, languageOptions, t, setLanguage } = useI18n()
const rootRef = ref(null)
const open = ref(false)

const currentLabel = computed(() => {
  const item = languageOptions.value.find((opt) => opt.value === preference.value)
  return item ? item.label : t('common.languageSystem')
})

function select(value) {
  setLanguage(value)
  open.value = false
}

function onKeydown(event) {
  if (event.key === 'Escape' && open.value) {
    event.preventDefault()
    open.value = false
  }
}

function onDocumentPointerDown(event) {
  if (!open.value) return
  if (rootRef.value && !rootRef.value.contains(event.target)) {
    open.value = false
  }
}

onMounted(() => document.addEventListener('pointerdown', onDocumentPointerDown, true))
onBeforeUnmount(() => document.removeEventListener('pointerdown', onDocumentPointerDown, true))
</script>

<template>
  <div
    ref="rootRef"
    class="lang-switch"
    :class="[`is-${variant}`, { 'is-up': dropUp, 'is-open': open }]"
    @keydown="onKeydown"
  >
    <button
      type="button"
      class="lang-trigger"
      :aria-label="t('common.language')"
      aria-haspopup="listbox"
      :aria-expanded="open"
      @click="open = !open"
    >
      <svg
        class="lang-globe"
        viewBox="0 0 24 24"
        fill="none"
        stroke="currentColor"
        stroke-width="1.9"
        stroke-linecap="round"
        stroke-linejoin="round"
        aria-hidden="true"
      >
        <circle cx="12" cy="12" r="9" />
        <path d="M3 12h18" />
        <path d="M12 3a14 14 0 0 1 0 18" />
        <path d="M12 3a14 14 0 0 0 0 18" />
      </svg>
      <span class="lang-current">{{ currentLabel }}</span>
      <svg
        class="lang-caret"
        viewBox="0 0 20 20"
        fill="none"
        stroke="currentColor"
        stroke-width="1.8"
        stroke-linecap="round"
        stroke-linejoin="round"
        aria-hidden="true"
      >
        <path d="M5.5 7.5 10 12l4.5-4.5" />
      </svg>
    </button>

    <div
      v-if="open"
      role="listbox"
      class="lang-menu"
      :aria-label="t('common.language')"
    >
      <button
        v-for="item in languageOptions"
        :key="item.value"
        type="button"
        role="option"
        class="lang-option"
        :class="{ 'is-selected': preference === item.value }"
        :aria-selected="preference === item.value"
        @click="select(item.value)"
      >
        <span>{{ item.label }}</span>
        <svg
          v-if="preference === item.value"
          class="lang-check"
          viewBox="0 0 20 20"
          fill="none"
          stroke="currentColor"
          stroke-width="2.2"
          stroke-linecap="round"
          stroke-linejoin="round"
          aria-hidden="true"
        >
          <path d="M4.5 10.5 8.5 14.5 15.5 6.5" />
        </svg>
      </button>
    </div>
  </div>
</template>

<style scoped>
.lang-switch {
  position: relative;
  display: inline-flex;
  align-items: center;
  z-index: 40;
}

.lang-trigger {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 34px;
  padding: 0 11px;
  border-radius: 999px;
  border: 1px solid var(--border, rgba(15, 23, 42, 0.14));
  background: var(--surface, rgba(255, 255, 255, 0.72));
  color: var(--ink, #0f172a);
  font-size: 13px;
  font-weight: 500;
  line-height: 1;
  white-space: nowrap;
  cursor: pointer;
  transition: border-color 0.15s ease, background-color 0.15s ease, color 0.15s ease;
}

.lang-trigger:hover {
  border-color: var(--accent, #2563eb);
}

.lang-globe {
  width: 15px;
  height: 15px;
  opacity: 0.78;
  flex-shrink: 0;
}

.lang-caret {
  width: 14px;
  height: 14px;
  opacity: 0.65;
  flex-shrink: 0;
  transition: transform 0.15s ease;
}

.lang-switch.is-open .lang-caret {
  transform: rotate(180deg);
}

.lang-menu {
  position: absolute;
  right: 0;
  top: calc(100% + 6px);
  min-width: 158px;
  padding: 5px;
  border-radius: 12px;
  border: 1px solid var(--border, rgba(15, 23, 42, 0.14));
  background: var(--surface-solid, var(--bg, #ffffff));
  box-shadow: 0 14px 36px rgba(0, 0, 0, 0.14);
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.lang-switch.is-up .lang-menu {
  top: auto;
  bottom: calc(100% + 6px);
}

.lang-option {
  width: 100%;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 8px 10px;
  border: 0;
  border-radius: 8px;
  background: transparent;
  color: var(--ink, #0f172a);
  font-size: 13px;
  text-align: left;
  white-space: nowrap;
  cursor: pointer;
  transition: background-color 0.12s ease;
}

.lang-option:hover {
  background: rgba(127, 127, 127, 0.12);
}

.lang-option.is-selected {
  font-weight: 600;
  background: rgba(127, 127, 127, 0.14);
}

.lang-check {
  width: 14px;
  height: 14px;
  flex-shrink: 0;
}

.lang-switch.is-dark .lang-trigger {
  border-color: rgba(255, 255, 255, 0.18);
  background: rgba(255, 255, 255, 0.06);
  color: rgba(255, 255, 255, 0.85);
}

.lang-switch.is-dark .lang-trigger:hover {
  border-color: rgba(255, 255, 255, 0.36);
  background: rgba(255, 255, 255, 0.11);
}

.lang-switch.is-dark .lang-menu {
  border-color: rgba(255, 255, 255, 0.14);
  background: #141722;
  box-shadow: 0 18px 40px rgba(0, 0, 0, 0.48);
}

.lang-switch.is-dark .lang-option {
  color: rgba(255, 255, 255, 0.86);
}

.lang-switch.is-dark .lang-option:hover {
  background: rgba(255, 255, 255, 0.08);
}

.lang-switch.is-dark .lang-option.is-selected {
  background: rgba(99, 102, 241, 0.28);
  color: #ffffff;
}
</style>
