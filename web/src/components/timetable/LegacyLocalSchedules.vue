<template>
  <details v-if="records.length" class="legacy-records">
    <summary><span>{{ t('ttLegacy.summary', { n: records.length }) }}</span><Icon name="chevron-down" customClass="w-4 h-4"/></summary>
    <p>{{ t('ttLegacy.intro') }}</p>
    <p v-if="!scope">{{ t('ttLegacy.needSync') }}</p>
    <ul>
      <li v-for="({kind,record}) in records" :key="kind+record.id">
        <div class="course"><strong>{{ record.courseName || record.sourceMatch?.courseName }}</strong>
          <p>{{ labels[kind] }} · {{ formatWeek(record.week) }} · {{ locationOf(kind,record) }}</p>
        </div>
        <button :disabled="!scope" type="button" @click="$emit('adopt',kind,record.id)">{{ t('ttLegacy.adoptBtn') }}</button>
      </li>
    </ul>
  </details>
</template>

<script setup>
import { computed } from 'vue';
import Icon from '@/components/icons/Icon.vue';
import { useI18n } from '@/composables/useI18n.js';

const { t, formatWeekday, formatWeek } = useI18n();
defineProps({records:{type:Array,required:true},scope:String});
defineEmits(['adopt']);
const labels = computed(() => ({ custom: t('ttLegacy.labelCustom'), move: t('ttLegacy.labelMove'), cancel: t('ttLegacy.labelCancel') }));
function locationOf(kind,r) {
  const s=r.sourceMatch || {};
  const day=kind==='move'?r.targetDay:kind==='custom'?r.day:s.originDay;
  const loc=kind==='cancel'?s.originLocation:r.location;
  const time=kind==='move'?(r.targetSectionMode==='base'?t('timetable.period',{n:r.targetBaseSection}):t('timetable.periodBlock',{n:r.targetCombineSection}))
    :kind==='cancel'?t('timetable.periodBlock',{n:s.originCombineSection})
    :r.timeMode==='custom'?r.startTime+'–'+r.endTime:(r.slotType==='base'?t('timetable.period',{n:r.slotPeriod}):t('timetable.periodBlock',{n:r.slotPeriod}));
  return [kind==='move' && r.targetWeek!==r.week?t('ttLegacy.movedToWeek',{week:formatWeek(r.targetWeek)}):'',formatWeekday(day),time,loc].filter(Boolean).join(' · ');
}
</script>
<style scoped>
.legacy-records { border-top: 1px solid var(--md-sys-color-outline-variant); margin-top:.75rem; }
summary { display:flex; align-items:center; justify-content:space-between; min-height:44px; list-style:none; cursor:pointer; color:var(--md-sys-color-primary); font-size:.875rem; }
summary::-webkit-details-marker {display:none;}
details[open] summary svg {transform:rotate(180deg);}
p { font-size:.8125rem; color:var(--md-sys-color-on-surface-variant); }
li { display:flex; align-items:center; justify-content:space-between; gap:.25rem 1rem; flex-wrap:wrap; padding:.6rem 0; border-bottom:1px solid var(--md-sys-color-outline-variant); }
li:last-child {border-bottom:0;}
.course { flex:1 1 180px; min-width:0; overflow-wrap:anywhere; font-size:.875rem; }
.course p {margin-top:.25rem;}
button { min-height:44px; color:var(--md-sys-color-primary); cursor:pointer; font-size:.8125rem; flex:none; }
button:disabled { opacity:.5; cursor:not-allowed; }
</style>
