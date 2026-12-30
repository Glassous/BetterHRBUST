<template>
  <details v-if="changes.length" class="changes">
    <summary>
      <span class="summary-title">{{ t('ttChanges.summaryTitle') }} <span class="count">{{ t('ttChanges.count', { n: changes.length }) }}</span></span>
      <span class="summary-end"><span :class="['status', { unread: !read }]">{{ read ? t('ttChanges.read') : t('ttChanges.unread') }}</span><Icon name="chevron-down" customClass="w-4 h-4" /></span>
    </summary>
    <p>{{ t('ttChanges.intro') }}</p>
    <ul>
      <li v-for="(item, i) in changes" :key="i">
        <div class="row-heading"><strong>{{ (item.after || item.before).courseName }}</strong><span class="kind">{{ item.label }}</span></div>
        <div v-if="identity(item.after || item.before)" class="identity">{{ identity(item.after || item.before) }}</div>
        <dl>
          <div v-if="item.before">
            <dt>{{ t('ttChanges.before') }}</dt><dd>{{ describe(item.before) }}</dd>
          </div>
          <div v-if="item.after">
            <dt>{{ t('ttChanges.after') }}</dt><dd>{{ describe(item.after) }}</dd>
          </div>
        </dl>
        <div v-for="(note, n) in item.notes" :key="n" class="local">{{ t('ttChanges.localNotePrefix') }}{{ note }}</div>
      </li>
    </ul>
    <button type="button" @click="$emit('set-read', !read, revision)">{{ read ? t('ttChanges.markUnread') : t('ttChanges.markRead') }}</button>
    <p v-if="readError" role="status">{{ readError }}</p>
  </details>
</template>

<script setup>
import Icon from '@/components/icons/Icon.vue';
import { useI18n } from '@/composables/useI18n.js';

const { t, formatWeekday } = useI18n();
defineProps({ changes: { type: Array, required: true }, read: Boolean, revision: String, readError: String });
defineEmits(['set-read']);
function describe(row) {
  return [`${formatWeekday(row.day)} ${t('timetable.periodBlock', { n: row.sectionIndex })}`, row.weeks,
    row.location || t('exam.roomTbd')].filter(Boolean).join(' · ');
}
function identity(row) {
  return [row.teacher,row.courseSeq ? t('elective.seqPrefix', { seq: row.courseSeq }) : ''].filter(Boolean).join(' · ');
}
</script>

<style scoped>
.changes { border-radius: var(--md-sys-shape-corner-large); background: var(--md-sys-color-surface-container-low);padding: 0 1rem; color: var(--md-sys-color-on-surface); }
summary { list-style:none; display:flex; align-items:center; justify-content:space-between; gap:.6rem; min-height:48px; cursor:pointer; font-weight:600; }
summary::-webkit-details-marker { display:none; }
.summary-title, .summary-end, .row-heading { display:flex; align-items:center; gap:.5rem; }
.summary-end { flex:none; color:var(--md-sys-color-on-surface-variant); }
details[open] .summary-end svg { transform:rotate(180deg); }
.count,.status,.kind { font-size:.75rem; font-weight:500; }
.status.unread { background:var(--md-sys-color-primary-container); color:var(--md-sys-color-on-primary-container); border-radius:999px; padding:.2rem .55rem; }
p,dt,dd,.local { font-size:.8125rem; overflow-wrap:anywhere; }
p,dt,.identity { color:var(--md-sys-color-on-surface-variant); }
p { padding-bottom:.5rem; }
li { padding:.75rem 0; border-top:1px solid var(--md-sys-color-outline-variant); }
.row-heading { flex-wrap:wrap; font-size:.9rem; }
.identity { font-size:.75rem; margin-top:.2rem; }
.kind { color:var(--md-sys-color-primary); }
dl { display:grid; gap:.5rem 1rem; margin-top:.4rem; }
dl > div:only-child { grid-column:1/-1; }
dl > div { display:grid; grid-template-columns:3em minmax(0,1fr); align-items:baseline; gap:.5rem; }
@media(min-width:640px) { dl { grid-template-columns:repeat(2,minmax(0,1fr)); } }
.local { color:var(--md-sys-color-tertiary); margin-top:.5rem; }
button { cursor:pointer; min-height:44px; min-width:88px; color:var(--md-sys-color-primary); border-radius:999px; }
</style>
