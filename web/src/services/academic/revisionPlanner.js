import { semesterOn } from '../../utils/schoolCalendar.js';
import { storageGetItem, storageSetItem } from '../storage.js';

const DAY=86400000, HOUR=3600000, MINUTE=60000, SCHOOL_OFFSET=8*HOUR;
export const DEFAULT_BUDGET=180;
export const STORAGE_PREFIX='better_hrbust_revision_plan_v1:';
const MAX_TASKS=30, MAX_RECORDS=120, MAX_DAYS=45;
const asText=value=>String(value??'').trim();
const clamp=(value,min,max,fallback)=>Number.isFinite(Number(value)) && value!=='' && value!=null ?
  Math.max(min,Math.min(max,Math.round(Number(value)))) : fallback;
export const validBudget=value=>clamp(value,15,480,DEFAULT_BUDGET);
export const validDuration=value=>clamp(value,5,720,30);
export const schoolDay=(time=Date.now())=>new Date(time+SCHOOL_OFFSET).toISOString().slice(0,10);
const dayEpoch=day=>Date.parse(day+'T00:00:00Z')-SCHOOL_OFFSET;
const nextDay=day=>schoolDay(dayEpoch(day)+DAY);
const semesterKey=day=>{
  const [year,month,date]=day.split('-').map(Number);
  return semesterOn(new Date(year,month-1,date))?.label ?? day;
};

export function parseRevisionExamTime(raw) {
  const text=asText(raw).normalize('NFKC');
  const dm=/(\d{4})[-/.年](\d{1,2})[-/.月](\d{1,2})/.exec(text);
  if(!dm) return null;
  const [,y,m,d]=dm.map(Number);
  const iso=new Date(Date.UTC(y,m-1,d));
  if(iso.getUTCFullYear()!==y||iso.getUTCMonth()+1!==m||iso.getUTCDate()!==d) return null;
  const day=iso.toISOString().slice(0,10);
  const range=/(\d{1,2}):(\d{2})\s*(?:[-–—~～]+|至|to)\s*(\d{1,2}):(\d{2})/.exec(text);
  if(!range) return {day,start:null,end:null};
  const [,h1,m1,h2,m2]=range.map(Number);
  if(h1>23||h2>23||m1>59||m2>59||h2*60+m2<=h1*60+m1) return {day,start:null,end:null};
  return {day,start:dayEpoch(day)+(h1*60+m1)*MINUTE,end:dayEpoch(day)+(h2*60+m2)*MINUTE};
}

function matchCourse(exam,courses) {
  const code=asText(exam.courseId),name=asText(exam.courseName);
  let matches=code?courses.filter(row=>asText(row.courseId)===code):[];
  if(!matches.length&&name) {
    matches=courses.filter(row=>asText(row.courseName)===name&&(!code||!asText(row.courseId)));
  }
  if(!matches.length) return null;
  const identity=row=>JSON.stringify([row.credit,asText(row.property),asText(row.examWay)]);
  return matches.every(row=>identity(row)===identity(matches[0]))?matches[0]:null;
}

export function revisionExams(exams,courses,now=Date.now()) {
  const today=schoolDay(now),seen=new Set(),groups=new Map();
  for(const exam of exams||[]) {
    const id=asText(exam.courseId),name=asText(exam.courseName)||id;
    if(!name) continue;
    const time=parseRevisionExamTime(exam.time),course=matchCourse(exam,courses||[]);
    // 日期缺失的历史考试不能冒充当期考试。已开考的场次也不再安排考前任务。
    if(time ? time.day<today||(time.start!==null&&time.start<=now) : !course) continue;
    const session=asText(exam.property)||'考试';
    const base='exam:'+JSON.stringify([semesterKey(time?.day??today),id||name,session]);
    const signature=JSON.stringify([base,asText(exam.time),asText(exam.location)]);
    if(seen.has(signature)) continue;
    seen.add(signature);
    const numericCredit=course?.credit;
    const credit=numericCredit==null||numericCredit===''||!Number.isFinite(Number(numericCredit))||Number(numericCredit)<0?null:Number(numericCredit);
    const entry={key:base,signature,name,courseId:id,session,day:time?.day??null,start:time?.start??null,
      timeLabel:time?.start!=null?asText(exam.time):time?.day?time.day+' · 时间待定':'考试时间待定',
      credit,assessment:asText(course?.examWay)};
    if(!groups.has(base)) groups.set(base,[]);
    groups.get(base).push(entry);
  }
  return [...groups.values()].flatMap(group=>group.map(entry=>group.length===1?entry:{...entry,key:entry.signature}))
    .sort((a,b)=>(a.day??'9999').localeCompare(b.day??'9999')||
      (a.start??Infinity)-(b.start??Infinity)||a.name.localeCompare(b.name)||a.key.localeCompare(b.key));
}

function roundedQuarter(value){return Math.max(15,Math.round(value/15)*15);}
export function suggestedTasks(entry) {
  // 建议复习时长为可编辑的计划量，不是学校的考试或成绩规则。
  const total=entry.credit>0?Math.max(60,Math.min(720,roundedQuarter(Math.min(entry.credit,8)*90))):120;
  const outline=roundedQuarter(total*.30),practice=roundedQuarter(total*.50);
  return [
    {id:'outline',title:'梳理考点与复习资料',minutes:outline,done:0},
    {id:'practice',title:'练习题或往年试卷',minutes:practice,done:0},
    {id:'review',title:'整理错题与易错点',minutes:Math.max(15,total-outline-practice),done:0}
  ];
}

export function blankRevisionPlan(){return {version:1,budget:DEFAULT_BUDGET,exams:{}};}
export function normalizeRevisionPlan(raw) {
  if(raw?.version!==1||!raw.exams||typeof raw.exams!=='object'||Array.isArray(raw.exams)||Object.keys(raw.exams).length>MAX_RECORDS) return null;
  const exams={};
  for(const [key,row] of Object.entries(raw.exams).slice(0,MAX_RECORDS)) {
    if((!key.startsWith('exam:')&&!key.startsWith('["exam:'))||key.length>1024||!Array.isArray(row?.tasks)||row.tasks.length>MAX_TASKS) return null;
    const ids=new Set(),tasks=[];
    for(const t of row.tasks.slice(0,MAX_TASKS)) {
      const id=asText(t?.id).slice(0,80),title=asText(t?.title).slice(0,80);
      if(!id||!title||ids.has(id)) return null;
      ids.add(id);
      const minutes=validDuration(t.minutes);
      tasks.push({id,title,minutes,done:clamp(t.done,0,minutes,0)});
    }
    exams[key]={name:asText(row.name).slice(0,120),tasks};
  }
  return {version:1,budget:validBudget(raw.budget),exams};
}

export function revisionStorageKey(owner) {
  const account=asText(owner);
  return account?STORAGE_PREFIX+encodeURIComponent(account):null;
}
export function readRevisionPlan(owner) {
  const key=revisionStorageKey(owner);
  if(!key) return {plan:blankRevisionPlan(),invalid:false};
  try {
    const raw=storageGetItem(key);
    if(raw===null||raw==='') return {plan:blankRevisionPlan(),invalid:false};
    const plan=normalizeRevisionPlan(JSON.parse(raw));
    return plan?{plan,invalid:false}:{plan:blankRevisionPlan(),invalid:true};
  }catch{return {plan:blankRevisionPlan(),invalid:true};}
}
export function saveRevisionPlan(owner,plan) {
  const key=revisionStorageKey(owner),normalized=normalizeRevisionPlan(plan);
  if(!key||!normalized) return false;
  // 若记录上限已达，拒绝丢弃旧记录；仍可在当前页面使用并提示没有保存。
  if(Object.keys(normalized.exams).length!==Object.keys(plan.exams).length) return false;
  const raw=JSON.stringify(normalized);
  try{storageSetItem(key,raw);return storageGetItem(key)===raw;}catch{return false;}
}
export function tasksFor(plan,exam) {
  return plan.exams[exam.key]?.tasks??suggestedTasks(exam);
}

// 每条操作只改对应记录。默认建议在第一次编辑时才保存；删除所有任务也是有效的用户选择。
export function updateRevisionPlan(plan,action) {
  if(action.type==='budget') return {...plan,budget:validBudget(action.value)};
  const {exam}=action;
  if(!exam?.key) return plan;
  const original=tasksFor(plan,exam),tasks=original.map(t=>({...t}));
  if(action.type==='add') {
    const title=asText(action.title).slice(0,80);
    if(!title||tasks.length>=MAX_TASKS) return plan;
    let n=1;while(tasks.some(t=>t.id==='custom-'+n))n++;
    tasks.push({id:'custom-'+n,title,minutes:30,done:0});
  }else {
    const i=tasks.findIndex(t=>t.id===action.taskId);
    if(i<0) return plan;
    const t=tasks[i];
    if(action.type==='delete') tasks.splice(i,1);
    else if(action.type==='title') { const title=asText(action.value).slice(0,80);if(!title)return plan;t.title=title; }
    else if(action.type==='duration') {t.minutes=validDuration(action.value);t.done=Math.min(t.done,t.minutes);}
    else if(action.type==='checked') t.done=action.value?t.minutes:0;
    else if(action.type==='progress') { if(action.expectedDone!==undefined&&t.done!==action.expectedDone)return plan;t.done=clamp(t.done+Number(action.minutes),0,t.minutes,t.done); }
    else return plan;
  }
  return {...plan,exams:{...plan.exams,[exam.key]:{name:exam.name,tasks}}};
}

export function revisionProgress(tasks) {
  let total=0,done=0;
  for(const task of tasks){total+=task.minutes;done+=task.done;}
  return {total,done,remaining:total-done};
}

// 逐日按真实开考先后安排任务，允许一个任务跨天。计划是每日复习分钟数，而非占用课表的钟点。
export function allocateRevision(entries,plan,now=Date.now()) {
  const today=schoolDay(now),budget=validBudget(plan.budget),days=[];
  const pending=entries.map(exam=>({exam,tasks:tasksFor(plan,exam).map(t=>({...t,left:t.minutes-t.done}))}));
  const ordered=pending.filter(row=>row.exam.day).toSorted((a,b)=>a.exam.day.localeCompare(b.exam.day)||
    (a.exam.start??Infinity)-(b.exam.start??Infinity));
  for(let day=today,n=0;n<MAX_DAYS&&ordered.some(row=>row.exam.day>=day&&row.tasks.some(t=>t.left>0));n++,day=nextDay(day)) {
    const dayBudget=n===0?Math.max(0,Math.min(budget,Math.floor((dayEpoch(today)+DAY-now)/MINUTE))):budget;
    let used=0;const chunks=[];
    for(const {exam,tasks} of ordered) {
      if(exam.day<day) continue;
      const cutoff=exam.day===day?(exam.start===null?0:Math.floor((exam.start-Math.max(dayEpoch(day),now))/MINUTE)-30):dayBudget;
      let room=Math.max(0,Math.min(dayBudget,cutoff)-used);
      for(const task of tasks) {
        if(room<=0)break;
        const minutes=Math.min(task.left,room);
        if(minutes<=0)continue;
        chunks.push({examKey:exam.key,course:exam.name,taskId:task.id,title:task.title,minutes,expectedDone:task.done});
        task.left-=minutes;room-=minutes;used+=minutes;
      }
      if(used>=dayBudget)break;
    }
    if(chunks.length)days.push({day,total:used,chunks});
  }
  const unallocated=pending.map(({exam,tasks})=>({examKey:exam.key,course:exam.name,reason:exam.day?'deadline':'unknown-time',minutes:tasks.reduce((sum,t)=>sum+t.left,0)}))
    .filter(row=>row.minutes>0);
  return {today,days,unallocated};
}
