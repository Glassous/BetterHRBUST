<template>
  <details class="revision-plan">
    <summary class="plan-heading">
      <span class="plan-icon"><Icon name="calendar" customClass="w-5 h-5" /></span>
      <span class="plan-heading-text">
        <strong>期末复习计划</strong>
        <small v-if="cards.length">{{ cards.length }} 门待考 · 今日计划 {{ todayPlan?.total || 0 }} 分钟</small>
        <small v-else>根据考试日程安排考前任务</small>
      </span>
      <Icon name="chevron-down" customClass="w-5 h-5" class="plan-chevron" />
    </summary>

    <div v-if="!owner" class="plan-body"><p class="muted">同步学籍账号后，就可以建立自己的复习计划。</p></div>
    <div v-else class="plan-body">
      <div v-if="invalidStorage" class="notice">
        <span>此前的本地计划无法读取，当前修改先保留在本页。</span>
        <button type="button" @click="replaceInvalid">保存为新计划</button>
      </div>
      <div v-else-if="saveFailed" class="notice">
        <span>本地保存未成功，当前修改仍在本页。</span>
        <button type="button" @click="retrySave">重试保存</button>
      </div>

      <div v-if="!cards.length" class="empty-state">
        <Icon name="calendar" customClass="w-7 h-7" />
        <p>{{ loading ? '正在读取考试日程' : '目前没有可安排的近期考试' }}</p>
        <small class="muted">同步考试后，复习任务会跟随真实日程更新。</small>
      </div>

      <template v-else>
        <div class="plan-metrics">
          <div class="plan-total">
            <small>复习进度</small>
            <strong>{{ totals.done }} <span>/ {{ totals.total }} 分钟</span></strong>
            <div class="progress-track" role="progressbar" aria-label="复习任务进度" :aria-valuemin="0" :aria-valuemax="Math.max(1,totals.total)" :aria-valuenow="totals.done">
              <span :style="{width: totals.total ? 100 * totals.done / totals.total + '%' : '0%'}"></span>
            </div>
          </div>
          <label class="budget-field">每日复习预算
            <span><input type="number" min="15" max="480" step="15" inputmode="numeric" :value="state.budget" @change="setBudget"> 分钟</span>
            <small class="muted">按自己的空闲时间调整</small>
          </label>
        </div>

        <section class="plan-section" aria-label="今日复习">
          <div class="section-heading"><h4>今天</h4><span class="muted">{{ todayPlan?.total || 0 }} / {{ state.budget }} 分钟</span></div>
          <p v-if="!todayPlan" class="muted">今日暂无待安排任务，可以查看下方课程计划。</p>
          <div v-for="chunk in todayPlan?.chunks || []" :key="chunk.examKey + chunk.taskId" class="today-task">
            <div class="today-task-text"><strong>{{ chunk.title }}</strong><small>{{ chunk.course }} · {{ chunk.minutes }} 分钟</small></div>
            <button type="button" class="complete-button" :aria-label="'完成 ' + chunk.course + ' ' + chunk.title + ' ' + chunk.minutes + ' 分钟'" @click="completeChunk(chunk)">
              完成 {{ chunk.minutes }} 分钟
            </button>
          </div>
        </section>

        <details v-if="futureDays.length" class="future-section">
          <summary><strong>后续安排</strong><span>{{ futureDays.length }} 天 · {{ futureMinutes }} 分钟</span></summary>
          <section v-for="day in futureDays" :key="day.day" class="future-day">
            <h5>{{ day.day }} <small>{{ day.total }} 分钟</small></h5>
            <div v-for="chunk in day.chunks" :key="chunk.examKey+chunk.taskId" class="future-row">
              <span>{{ chunk.course }} · {{ chunk.title }}</span><strong>{{ chunk.minutes }} 分钟</strong>
            </div>
          </section>
        </details>

        <div v-if="allocation.unallocated.length" class="notice unallocated">
          <strong>尚未排入计划：{{ unallocatedMinutes }} 分钟</strong>
          <span v-for="item in allocation.unallocated" :key="item.examKey">
            {{ item.course }} · {{ item.minutes }} 分钟{{ item.reason === 'unknown-time' ? '（考试日期待定）' : '' }}
          </span>
          <small>可调整每日预算或任务时长；考试当天的自动安排会预留 30 分钟准备时间。</small>
        </div>

        <section class="plan-section" aria-label="各课程复习任务">
          <div class="section-heading"><h4>按考试安排</h4><span class="muted">默认按学分建议时长，可自由编辑</span></div>
          <details v-for="(card, index) in cards" :key="card.exam.key" class="exam-plan" :open="index === 0">
            <summary>
              <span class="exam-heading"><strong>{{ card.exam.name }}</strong>
                <small>{{ card.exam.timeLabel }}<template v-if="card.exam.credit !== null"> · {{ card.exam.credit }} 学分</template></small>
              </span>
              <span class="task-count">{{ card.tasks.filter(t=>t.done>=t.minutes).length }}/{{ card.tasks.length }}</span>
              <Icon name="chevron-down" customClass="w-4 h-4" class="plan-chevron" />
            </summary>
            <div class="exam-task-list">
              <p class="assessment-text" v-if="card.exam.assessment">考核方式：{{ card.exam.assessment }}</p>
              <p class="muted" v-else>教务未取得考核方式。</p>
              <div v-for="task in card.tasks" :key="task.id" class="edit-task">
                <div class="task-main">
                  <label class="task-checkbox"><input type="checkbox" :checked="task.done >= task.minutes" :aria-label="'整项完成 ' + task.title" @change="changeTask(card.exam,task,'checked',$event.target.checked)"></label>
                  <input type="text" maxlength="80" class="title-input" :aria-label="'任务名称 ' + task.title" :value="task.title" @change="editTitle(card.exam,task,$event)">
                </div>
                <div class="task-meta">
                  <small>{{ task.done }} / {{ task.minutes }} 分钟</small>
                  <label>计划
                    <input type="number" inputmode="numeric" min="5" max="720" step="5" :aria-label="'任务时长 ' + task.title" :value="task.minutes" @change="editDuration(card.exam,task,$event)"> 分</label>
                  <button type="button" class="quiet-button" :aria-label="'删除任务 ' + task.title" @click="changeTask(card.exam,task,'delete')">删除</button>
                </div>
              </div>
              <form class="add-task" @submit.prevent="addTask(card.exam)">
                <input type="text" maxlength="80" v-model="drafts[card.exam.key]" :aria-label="'新增任务 ' + card.exam.name" placeholder="写下要复习的具体内容">
                <button type="submit" class="add-button" :disabled="!String(drafts[card.exam.key]||'').trim() || card.tasks.length >= 30">添加</button>
              </form>
            </div>
          </details>
        </section>
      </template>

      <details v-if="archived.length" class="future-section archived-section">
        <summary><strong>其他已保存的复习计划</strong><span>{{ archived.length }} 门</span></summary>
        <div v-for="row in archived" :key="row.key" class="future-row">
          <span>{{ row.name || '已保存课程' }}</span><strong>{{ row.progress.done }} / {{ row.progress.total }} 分钟</strong>
        </div>
        <p class="muted">已不在近期考试列表中的任务仍保留在当前账号。</p>
      </details>
      <div class="plan-footer muted"><span>{{ saveFailed || invalidStorage ? '尚未保存' : '计划仅保存在当前账号的本机' }}</span><span>复习时长为计划量，不影响教务成绩</span></div>
    </div>
  </details>
</template>

<script setup>
import { ref, reactive, computed, watch, onMounted, onBeforeUnmount } from 'vue';
import Icon from '@/components/icons/Icon.vue';
import { blankRevisionPlan, readRevisionPlan, saveRevisionPlan, revisionStorageKey, revisionExams, tasksFor,
  updateRevisionPlan, revisionProgress, allocateRevision } from '@/services/academic/revisionPlanner.js';

const props=defineProps({ exams:{type:Array,required:true}, courses:{type:Array,required:true}, account:{type:String,default:''}, loading:Boolean });
const owner=computed(()=>String(props.account||'').trim()),ownerKey=computed(()=>revisionStorageKey(owner.value));
const state=ref(blankRevisionPlan()),drafts=reactive({}),saveFailed=ref(false),invalidStorage=ref(false),now=ref(Date.now());
function reload(){
  const result=readRevisionPlan(owner.value);
  state.value=result.plan;invalidStorage.value=result.invalid;saveFailed.value=false;
}
watch(ownerKey,()=>{for(const key of Object.keys(drafts))delete drafts[key];reload();},{immediate:true,flush:'sync'});
function store(){
  if(invalidStorage.value){saveFailed.value=true;return;}
  saveFailed.value=!saveRevisionPlan(owner.value,state.value);
}
function retrySave(){store();}
function replaceInvalid(){invalidStorage.value=false;store();}
function action(change){
  if(!ownerKey.value)return;
  // Read the latest state before editing one task. Another tab may have completed a different task.
  if(!saveFailed.value&&!invalidStorage.value) {
    const latest=readRevisionPlan(owner.value);
    if(latest.invalid)invalidStorage.value=true;
    else state.value=latest.plan;
  }
  state.value=updateRevisionPlan(state.value,change);
  store();
}
let timer;
function storageChanged(event){if(event.key===ownerKey.value&&!saveFailed.value&&!invalidStorage.value)reload();}
function updateTime(){now.value=Date.now();}
onMounted(()=>{timer=setInterval(updateTime,30000);window.addEventListener('storage',storageChanged);document.addEventListener('visibilitychange',updateTime);});
onBeforeUnmount(()=>{clearInterval(timer);window.removeEventListener('storage',storageChanged);document.removeEventListener('visibilitychange',updateTime);});
const entries=computed(()=>revisionExams(props.exams,props.courses,now.value));
const cards=computed(()=>entries.value.map(exam=>({exam,tasks:tasksFor(state.value,exam)})));
const totals=computed(()=>revisionProgress(cards.value.flatMap(card=>card.tasks)));
const allocation=computed(()=>allocateRevision(entries.value,state.value,now.value));
const todayPlan=computed(()=>allocation.value.days.find(day=>day.day===allocation.value.today));
const futureDays=computed(()=>allocation.value.days.filter(day=>day.day!==allocation.value.today));
const futureMinutes=computed(()=>futureDays.value.reduce((sum,day)=>sum+day.total,0));
const unallocatedMinutes=computed(()=>allocation.value.unallocated.reduce((sum,row)=>sum+row.minutes,0));
const archived=computed(()=>{
  const keys=new Set(entries.value.map(exam=>exam.key));
  return Object.entries(state.value.exams).filter(([key])=>!keys.has(key)).map(([key,row])=>({key,name:row.name,progress:revisionProgress(row.tasks)}));
});
function setBudget(event){if(event.target.value==='')event.target.value=state.value.budget;else action({type:'budget',value:event.target.value});}
function changeTask(exam,task,type,value){action({type,exam,taskId:task.id,value});}
function editTitle(exam,task,event){if(!event.target.value.trim())event.target.value=task.title;else changeTask(exam,task,'title',event.target.value);}
function editDuration(exam,task,event){if(!event.target.value)event.target.value=task.minutes;else changeTask(exam,task,'duration',event.target.value);}
function addTask(exam){action({type:'add',exam,title:drafts[exam.key]});drafts[exam.key]='';}
function completeChunk(chunk){
  const exam=entries.value.find(entry=>entry.key===chunk.examKey);
  if(exam)action({type:'progress',exam,taskId:chunk.taskId,minutes:chunk.minutes,expectedDone:chunk.expectedDone});
}
</script>

<style scoped>
.revision-plan { min-width:0; border:1px solid var(--md-sys-color-outline-variant); border-radius:var(--md-sys-shape-corner-extra-large); background:var(--md-sys-color-surface-container-low); }
.plan-heading,.exam-plan>summary { list-style:none; cursor:pointer; display:flex; align-items:center; gap:.75rem; }
summary::-webkit-details-marker { display:none; }
.plan-heading { min-height:4.5rem; padding:1rem; border-radius:inherit; }
.plan-icon { display:grid; place-items:center; flex:none; width:2.5rem;height:2.5rem;border-radius:var(--md-sys-shape-corner-large);background:var(--md-sys-color-secondary-container);color:var(--md-sys-color-on-secondary-container); }
.plan-heading-text,.exam-heading,.today-task-text { display:grid;gap:.2rem;flex:1;min-width:0;overflow-wrap:anywhere; }
.plan-heading-text strong { font-size:1rem; }
.plan-heading-text small,.exam-heading small,.today-task-text small,.muted,.task-meta small { font-size:.8125rem;line-height:1.5;color:var(--md-sys-color-on-surface-variant); }
.plan-chevron { flex:none;color:var(--md-sys-color-on-surface-variant);transition:transform .2s ease; }
details[open] > summary > .plan-chevron { transform:rotate(180deg); }
.plan-body { display:grid;grid-template-columns:minmax(0,1fr);gap:1rem;padding:0 1rem 1rem;min-width:0;font-size:.875rem; }
.plan-metrics { display:grid;grid-template-columns:repeat(auto-fit,minmax(min(100%,14rem),1fr));gap:.75rem; }
.plan-total,.budget-field { padding:.9rem;display:grid;align-content:start;gap:.45rem;border-radius:var(--md-sys-shape-corner-large);min-width:0; }
.plan-total { background:var(--md-sys-color-primary-container);color:var(--md-sys-color-on-primary-container); }
.plan-total>strong { font-size:1.9rem;line-height:1.15;font-variant-numeric:tabular-nums; }
.plan-total>strong span { font-size:.9rem;font-weight:500; }
.progress-track { height:.45rem;border-radius:999px;background:color-mix(in srgb,currentColor 20%,transparent);overflow:hidden; }
.progress-track>span { height:100%;background:currentColor;display:block; }
.budget-field { background:var(--md-sys-color-surface-container); }
.budget-field>span { display:flex;align-items:center;gap:.5rem; }
.budget-field input { max-width:8.5rem; }
.plan-section { display:grid;grid-template-columns:minmax(0,1fr);gap:.6rem;min-width:0; }
.section-heading { display:flex;align-items:baseline;justify-content:space-between;gap:.3rem 1rem;flex-wrap:wrap; }
.section-heading h4 { font-size:.95rem;font-weight:650; }
.today-task,.future-day { display:grid;gap:.5rem;padding:.75rem;border-radius:var(--md-sys-shape-corner-large);background:var(--md-sys-color-surface-container);min-width:0; }
.today-task { display:flex;align-items:center;flex-wrap:wrap; }
.today-task-text strong { font-size:.9rem; }
.revision-plan button,.revision-plan input:not([type=checkbox]) { min-height:2.75rem;border-radius:.65rem; }
.revision-plan input:not([type=checkbox]) { border:1px solid var(--md-sys-color-outline);background:var(--md-sys-color-surface);color:var(--md-sys-color-on-surface);font-size:1rem;min-width:0;padding:.45rem .65rem; }
.revision-plan button { cursor:pointer;font-size:.8125rem;padding:.45rem .75rem;font-weight:550; }
.revision-plan button:disabled { cursor:default;opacity:.55; }
.complete-button,.add-button { background:var(--md-sys-color-primary);color:var(--md-sys-color-on-primary);flex:none; }
.future-section { border:1px solid var(--md-sys-color-outline-variant);border-radius:var(--md-sys-shape-corner-large);padding:.65rem;overflow:hidden; }
.future-section>summary { cursor:pointer;display:flex;flex-wrap:wrap;justify-content:space-between;gap:.4rem;min-height:2.75rem;align-items:center;padding:0 .2rem; }
.future-section>summary span,.future-day h5 small { font-size:.8125rem;color:var(--md-sys-color-on-surface-variant); }
.future-day { margin-top:.6rem; }
.future-day h5 { display:flex;justify-content:space-between;gap:.5rem; }
.future-row { display:flex;justify-content:space-between;gap:.6rem;align-items:baseline;min-width:0;padding:.2rem 0; }
.future-row span { overflow-wrap:anywhere;min-width:0;color:var(--md-sys-color-on-surface-variant); }
.future-row strong { flex:none;font-size:.8125rem;font-variant-numeric:tabular-nums; }
.notice { background:var(--md-sys-color-secondary-container);color:var(--md-sys-color-on-secondary-container);border-radius:var(--md-sys-shape-corner-large);padding:.8rem;display:grid;gap:.3rem;line-height:1.45; }
.notice button { background:var(--md-sys-color-secondary);color:var(--md-sys-color-on-secondary);justify-self:start; }
.notice small { font-size:.8125rem; }
.exam-plan { border:1px solid var(--md-sys-color-outline-variant);background:var(--md-sys-color-surface-container);border-radius:var(--md-sys-shape-corner-large);min-width:0; }
.exam-plan>summary { min-height:3.4rem;padding:.75rem; }
.exam-heading strong { font-size:.95rem; }
.task-count { font-size:.8125rem;color:var(--md-sys-color-on-surface-variant);font-variant-numeric:tabular-nums; }
.exam-task-list { display:grid;grid-template-columns:minmax(0,1fr);min-width:0;gap:.45rem;padding:.1rem .75rem .75rem; }
.assessment-text { font-size:.8125rem;overflow-wrap:anywhere;color:var(--md-sys-color-on-surface-variant); }
.edit-task { display:grid;grid-template-columns:minmax(0,1fr);min-width:0;gap:.25rem;padding:.55rem 0;border-top:1px solid var(--md-sys-color-outline-variant); }
.task-main { display:flex;align-items:center;min-width:0;gap:.45rem; }
.task-checkbox { width:2.75rem;height:2.75rem;display:grid;place-items:center;flex:none;cursor:pointer; }
.task-checkbox input { width:1.25rem;height:1.25rem;accent-color:var(--md-sys-color-primary); }
.title-input { flex:1;min-width:0;width:0; }
.task-meta { display:flex;align-items:center;flex-wrap:wrap;gap:.3rem .65rem; }
.task-meta small { flex:1;white-space:nowrap; }
.task-meta label { display:inline-flex;align-items:center;gap:.25rem;white-space:nowrap;font-size:.8125rem;color:var(--md-sys-color-on-surface-variant); }
.task-meta input { width:4.75rem; }
.quiet-button { color:var(--md-sys-color-on-surface-variant);background:transparent; }
.add-task { display:flex;gap:.5rem;min-width:0; }
.add-task input { flex:1;min-width:0;width:0; }
.empty-state { text-align:center;display:grid;justify-items:center;gap:.5rem;padding:1.5rem .5rem;color:var(--md-sys-color-on-surface-variant); }
.plan-footer { display:flex;justify-content:space-between;flex-wrap:wrap;gap:.3rem; }
.revision-plan :focus-visible { outline:2px solid var(--md-sys-color-primary);outline-offset:2px; }
@media (prefers-reduced-motion:reduce){.plan-chevron{transition:none}}
</style>
