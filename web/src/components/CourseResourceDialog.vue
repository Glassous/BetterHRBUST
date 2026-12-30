<template>
  <UiModal :model-value="Boolean(course)" title="课程资料" @update:model-value="open => { if (!open) emit('close'); }">
    <div v-if="course" class="space-y-5 text-sm">
      <header>
        <p class="text-lg font-semibold leading-snug break-words">{{ course.name || '课程名称未提供' }}</p>
        <p class="text-xs text-[var(--md-sys-color-on-surface-variant)] mt-1">教务课程编号：{{ course.id }}</p>
      </header>

      <section class="space-y-2">
        <h4 class="font-semibold">理工猫咖 <span class="font-normal text-[var(--md-sys-color-on-surface-variant)]">· 同学分享</span></h4>
        <template v-if="links.length">
          <p class="text-[var(--md-sys-color-on-surface-variant)]">
            {{ sameName ? '你的名录中有同名的不同课程，请在猫咖核对资料适用的班级。' : '按课名去猫咖找资料，在新标签页打开。' }}
          </p>
          <div class="grid grid-cols-2 sm:grid-cols-4 gap-2">
            <a v-for="link in links" :key="link.label" :href="link.href" target="_blank"
              rel="noopener noreferrer" referrerpolicy="no-referrer"
              class="inline-flex items-center justify-center gap-1.5 min-h-11 px-2 rounded-[var(--md-sys-shape-corner-medium)] font-medium hover:underline focus-visible:outline-2 focus-visible:outline-offset-2"
              :class="link.label === '历年真题'
                ? 'bg-[var(--md-sys-color-primary-container)] text-[var(--md-sys-color-on-primary-container)]'
                : 'bg-[var(--md-sys-color-surface-container-low)] text-[var(--md-sys-color-primary)]'">
              {{ link.label }}<Icon name="external-link" customClass="w-3 h-3" />
            </a>
          </div>
        </template>
        <p v-else class="text-[var(--md-sys-color-on-surface-variant)]">缺少课名，无法按课程搜索猫咖。</p>
      </section>

      <section class="pt-4 border-t border-[var(--app-color-outline-hairline)] space-y-2">
        <div class="flex flex-wrap items-baseline justify-between gap-x-3 gap-y-1">
          <h4 class="font-semibold">教务处 · 公开目录</h4>
          <p class="text-xs text-[var(--md-sys-color-on-surface-variant)]">本地索引 · {{ catalog.updatedAt.slice(0, 10) }}</p>
        </div>
        <ul v-if="matches.length" class="space-y-2">
          <li v-for="item in matches" :key="item.category + item.id">
            <a :href="item.url" target="_blank" rel="noopener noreferrer" referrerpolicy="no-referrer"
              class="text-[var(--md-sys-color-primary)] hover:underline">{{ item.title }} ↗</a>
          </li>
        </ul>
        <p v-else class="text-[var(--md-sys-color-on-surface-variant)]">当前索引没有匹配完整课名或编号的条目。</p>
        <UiButton variant="text" size="sm" custom-class="-ml-4" @click="emit('directory')">浏览教务处全部资料</UiButton>
      </section>
    </div>
  </UiModal>
</template>

<script setup>
import { computed } from 'vue';
import catalog from '../../../shared/resources.json';
import { communityLinks, matchSchoolMaterials } from '@/utils/courseResources.js';
import UiModal from '@/components/ui/UiModal.vue';
import UiButton from '@/components/ui/UiButton.vue';
import Icon from '@/components/icons/Icon.vue';
const props = defineProps({ course: Object, sameName: Boolean });
const emit = defineEmits(['close', 'directory']);
const links = computed(() => communityLinks(props.course));
const matches = computed(() => props.course ? matchSchoolMaterials(props.course, catalog.items) : []);
</script>
