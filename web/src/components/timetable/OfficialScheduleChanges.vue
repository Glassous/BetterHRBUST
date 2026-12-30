<template>
  <details v-if="changes.length" class="changes">
    <summary>教务课表变更 · {{ changes.length }} 项<span>{{ read ? '已读' : '未读' }}</span></summary>
    <p>对比本学期两次同步的已排大节课。你的调课和停课记录保留原样。</p>
    <ul>
      <li v-for="(item, i) in changes" :key="i">
        <strong>{{ (item.after || item.before).courseName }}</strong> · {{ item.label }}
        <div v-if="item.before">原：{{ describe(item.before) }}</div>
        <div v-if="item.after">现：{{ describe(item.after) }}</div>
        <div v-for="(note, n) in item.notes" :key="n" class="local">本地安排：{{ note }}</div>
      </li>
    </ul>
    <button type="button" @click="$emit('set-read', !read)">{{ read ? '撤销已读' : '标为已读' }}</button>
  </details>
</template>

<script setup>
import { TIMETABLE_DAY_NAMES } from '@/utils/timetableOverrides.js';
defineProps({ changes: { type: Array, required: true }, read: Boolean });
defineEmits(['set-read']);
function describe(row) {
  return [TIMETABLE_DAY_NAMES[row.day - 1] + '第' + row.sectionIndex + '大节', row.weeks,
    row.location || '教室待定', row.teacher, row.courseSeq ? '课序 ' + row.courseSeq : ''].filter(Boolean).join(' · ');
}
</script>

<style scoped>
.changes { border-radius: 1rem; background: var(--md-sys-color-surface-container); padding: .25rem 1rem; color: var(--md-sys-color-on-surface); }
summary { cursor: pointer; padding: .75rem 0; font-weight: 650; }
summary span { margin-inline-start: .6rem; color: var(--md-sys-color-primary); font-size: .8rem; }
p,li div { font-size: .875rem; color: var(--md-sys-color-on-surface-variant); overflow-wrap: anywhere; }
li { padding: .65rem 0; border-bottom: 1px solid var(--md-sys-color-outline-variant); }
.local { color: var(--md-sys-color-tertiary); }
button { cursor: pointer; min-height: 44px; color: var(--md-sys-color-primary); }
</style>
