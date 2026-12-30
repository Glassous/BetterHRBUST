<template>
  <UiModal :model-value="Boolean(course)" title="课程资料" @update:model-value="open => { if (!open) emit('close'); }">
    <div v-if="course" class="space-y-5 text-sm">
      <header>
        <p class="text-base font-semibold break-words">{{ course.name || '课程名称未提供' }}</p>
        <p class="text-xs text-[var(--app-color-on-surface-muted)] mt-1">教务课程编号：{{ course.id }}</p>
      </header>

      <section class="space-y-2">
        <h4 class="font-semibold">理工猫咖 · 同学分享</h4>
        <template v-if="links.length">
          <p class="text-[var(--md-sys-color-on-surface-variant)]">
            {{ sameName ? '你的名录中有同名的不同课程，猫咖会一起检索。' : '按课名打开猫咖，查看同学分享的资料。' }}
          </p>
          <div class="flex flex-wrap gap-2">
            <a v-for="link in links" :key="link.label" :href="link.href" target="_blank"
              rel="noopener noreferrer" referrerpolicy="no-referrer"
              class="inline-flex items-center gap-1 min-h-10 px-3 rounded-full border border-[var(--app-color-outline-hairline)] text-[var(--md-sys-color-primary)] hover:underline">
              {{ link.label }}<Icon name="external-link" customClass="w-3 h-3" />
            </a>
          </div>
        </template>
        <p v-else class="text-[var(--app-color-on-surface-muted)]">缺少课名，无法按课程搜索猫咖。</p>
      </section>

      <section class="pt-4 border-t border-[var(--app-color-outline-hairline)] space-y-2">
        <h4 class="font-semibold">教务处 · 公开目录</h4>
        <p class="text-xs text-[var(--app-color-on-surface-muted)]">本地索引 · {{ catalog.updatedAt.slice(0, 10) }}</p>
        <ul v-if="matches.length" class="space-y-2">
          <li v-for="item in matches" :key="item.category + item.id">
            <a :href="item.url" target="_blank" rel="noopener noreferrer" referrerpolicy="no-referrer"
              class="text-[var(--md-sys-color-primary)] hover:underline">{{ item.title }} ↗</a>
          </li>
        </ul>
        <p v-else class="text-[var(--md-sys-color-on-surface-variant)]">当前索引没有匹配完整课名或编号的条目。</p>
        <UiButton variant="text" size="sm" @click="emit('directory')">浏览教务处全部资料</UiButton>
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
