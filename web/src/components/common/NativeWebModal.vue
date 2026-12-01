<template>
  <UiModal
    :modelValue="modelValue"
    :title="title || '教务原站'"
    maxWidth="full"
    flush
    @update:modelValue="$emit('update:modelValue', $event)"
  >
    <template #header-actions>
      <div class="flex items-center gap-1 ml-auto">
        <button
          type="button"
          title="刷新页面"
          aria-label="刷新页面"
          class="md-icon-btn w-8 h-8 cursor-pointer"
          @click="reloadFrame"
        >
          <Icon name="refresh" :customClass="loading ? 'w-4 h-4 animate-spin' : 'w-4 h-4'" />
        </button>
        <a
          v-if="url"
          :href="externalUrl"
          target="_blank"
          rel="noopener noreferrer"
          title="在浏览器中打开"
          aria-label="在浏览器中打开"
          class="md-icon-btn w-8 h-8"
        >
          <Icon name="external-link" customClass="w-4 h-4" />
        </a>
      </div>
    </template>

    <div class="relative w-full h-full flex flex-col bg-[var(--md-surface)]">
      <div
        v-if="loading"
        class="h-0.5 w-full bg-[var(--md-surface-container-highest)] overflow-hidden shrink-0"
      >
        <div class="h-full w-1/3 bg-[var(--md-primary)] animate-pulse rounded-full" />
      </div>

      <iframe
        v-if="modelValue && url"
        :key="frameKey"
        ref="frameRef"
        :src="url"
        class="w-full flex-1 border-0 bg-white"
        referrerpolicy="same-origin"
        @load="loading = false"
      />
    </div>
  </UiModal>
</template>

<script setup>
import { computed, ref, watch } from 'vue';
import UiModal from '@/components/ui/UiModal.vue';
import Icon from '@/components/icons/Icon.vue';

const props = defineProps({
  modelValue: {
    type: Boolean,
    default: false
  },
  url: {
    type: String,
    default: ''
  },
  title: {
    type: String,
    default: '教务原站'
  }
});

defineEmits(['update:modelValue']);

const frameRef = ref(null);
const loading = ref(false);
const frameKey = ref(0);

const externalUrl = computed(() => {
  if (!props.url) return '';
  if (props.url.startsWith('/')) {
    return `http://jwzx.hrbust.edu.cn${props.url}`;
  }
  return props.url;
});

watch(
  () => [props.modelValue, props.url],
  ([open, nextUrl]) => {
    if (open && nextUrl) {
      loading.value = true;
      frameKey.value += 1;
    }
  },
  { immediate: true }
);

function reloadFrame() {
  if (!props.url) return;
  loading.value = true;
  frameKey.value += 1;
}
</script>
