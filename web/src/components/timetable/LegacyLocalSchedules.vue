<template>
  <details v-if="records.length" class="legacy-records">
    <summary><span>旧版本的本地课程 · {{ records.length }} 项</span><Icon name="chevron-down" customClass="w-4 h-4"/></summary>
    <p>旧版没有记录学期。请核对后再恢复需要的课程。</p>
    <p v-if="!scope">请先刷新教务数据，确认当前学期。</p>
    <ul>
      <li v-for="({kind,record}) in records" :key="kind+record.id">
        <div class="course"><strong>{{ record.courseName || record.sourceMatch?.courseName }}</strong>
          <p>{{ labels[kind] }} · 第 {{ record.week }} 周 · {{ locationOf(kind,record) }}</p>
        </div>
        <button :disabled="!scope" type="button" @click="$emit('adopt',kind,record.id)">恢复到本学期</button>
      </li>
    </ul>
  </details>
</template>

<script setup>
import Icon from '@/components/icons/Icon.vue';
import { TIMETABLE_DAY_NAMES } from '@/utils/timetableOverrides.js';
defineProps({records:{type:Array,required:true},scope:String});
defineEmits(['adopt']);
const labels={custom:'手动课程',move:'调课',cancel:'停课'};
function locationOf(kind,r) {
  const s=r.sourceMatch || {};
  const day=kind==='move'?r.targetDay:kind==='custom'?r.day:s.originDay;
  const loc=kind==='cancel'?s.originLocation:r.location;
  const time=kind==='move'?(r.targetSectionMode==='base'?r.targetBaseSection+' 小节':r.targetCombineSection+' 大节')
    :kind==='cancel'?s.originCombineSection+' 大节'
    :r.timeMode==='custom'?r.startTime+'–'+r.endTime:r.slotPeriod+(r.slotType==='base'?' 小节':' 大节');
  return [kind==='move' && r.targetWeek!==r.week?'调至第 '+r.targetWeek+' 周':'',TIMETABLE_DAY_NAMES[day-1],time,loc].filter(Boolean).join(' · ');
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
