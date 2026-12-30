/** Offline concurrency regression for the classroom query state machine. */
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import vm from 'node:vm';
import { ref, reactive, computed } from 'vue';
import * as helpers from '../src/services/academic/classroomSchedule.js';

const source = readFileSync(new URL('../src/composables/useClassroomQuery.js', import.meta.url), 'utf8')
  .replace(/^import[\s\S]*?;\r?\n/gm, '').replace(/^export /gm, '');

function fixture() {
  const calls = [], storage = new Map();
  let expired = 0;
  const response = ({buildingId, week, day}) => ({
    week, day, buildingName: buildingId,
    rooms: [{id: buildingId, name: buildingId, occupancy: []}]
  });
  const academicApi = {
    getClassroomQueryOptions: async () => ({
      areas: [{id:'A'}], weeks: [{id:6},{id:7}], days: []
    }),
    getClassroomBuildings: async () => ({buildings:[{id:'B1',name:'B1'},{id:'B2',name:'B2'}]}),
    getClassroomDaySchedule: async params => { calls.push(params); return response(params); }
  };
  const context = vm.createContext({
    ref, reactive, computed, ...helpers, Date, academicApi,
    useSession:()=>({currentWeek:ref(6),markSessionExpired:()=>{expired++;}}),
    registerDataCacheCleaner:()=>{},
    storageGetItem:key=>storage.get(key),
    storageSetItem:(key,value)=>storage.set(key,value),
    storageRemoveItem:key=>storage.delete(key)
  });
  vm.runInContext(source, context);
  return {api:academicApi, calls, response, getExpired:()=>expired, clear:context.clearClassroomOptionsCache, query:context.useClassroomQuery()};
}

// An in-flight whole-week operation must stop scheduling work after the building changes.
{
  const f=fixture();
  await f.query.init();
  const old1=Promise.withResolvers(),old2=Promise.withResolvers(),newDay=Promise.withResolvers();
  f.api.getClassroomDaySchedule=params=>{
    f.calls.push(params);
    if(params.buildingId==='B1'&&params.day===1) return old1.promise;
    if(params.buildingId==='B1'&&params.day===2) return old2.promise;
    if(params.buildingId==='B2'&&params.day===3&&f.calls.length===3) return newDay.promise;
    return Promise.resolve(f.response(params));
  };
  const oldWeek=f.query.loadWeek();
  assert.equal(f.calls.length,2,'整周最多两个首批请求');
  f.query.selectBuilding('B2');
  f.query.selectDay(3);
  const currentDay=f.query.queryDay(3);
  old1.resolve(f.response(f.calls[0]));old2.resolve(f.response(f.calls[1]));
  await oldWeek;
  assert.equal(f.calls.length,3,'旧整周队列切换楼栋后必须停止，不能把剩余五天偷偷查到新楼');
  assert.equal(f.query.scheduleLoading.value,true,'旧整周请求结束时新楼的单日查询仍在加载');
  assert.equal(f.query.weekProgress.done,0,'旧整周进度不得污染新楼');
  newDay.resolve(f.response(f.calls[2]));await currentDay;
  assert.equal(f.query.currentSchedule.value.buildingName,'B2');
  assert.equal(f.query.scheduleLoading.value,false);
  assert.equal(f.query.weekLoaded.value,false);
}

// Switching accounts while a day request is pending must ignore the old failure.
{
  const f=fixture();await f.query.init();
  const old=Promise.withResolvers(),next=Promise.withResolvers();
  f.api.getClassroomDaySchedule=params=>{f.calls.push(params);return f.calls.length===1?old.promise:next.promise;};
  const oldDay=f.query.queryDay(1);
  f.clear();
  await f.query.init();
  const currentDay=f.query.queryDay(1);
  old.reject(Object.assign(new Error('旧账号会话已失效'),{isSessionExpired:true}));
  await oldDay;
  assert.equal(f.getExpired(),0,'已切换账号的旧查询错误不能注销新会话');
  assert.equal(f.query.scheduleLoading.value,true,'旧查询收尾不得解除新查询的加载态');
  next.resolve(f.response(f.calls[1]));await currentDay;
  assert.equal(f.query.error.value,'');
  assert.equal(f.query.scheduleLoading.value,false);
}

// An old initialization must not rehydrate state after logout/cache clear.
{
  const f=fixture(), old=Promise.withResolvers(), next=Promise.withResolvers();
  f.api.getClassroomQueryOptions=()=>old.promise;
  const initial=f.query.init();f.clear();
  f.api.getClassroomQueryOptions=()=>next.promise;
  const current=f.query.init();
  old.resolve({areas:[{id:'OLD'}],weeks:[{id:6}],days:[]});
  await initial;
  assert.equal(f.query.initialized.value,false,'登出后旧初始化不得重建查询状态');
  assert.equal(f.query.areas.value.length,0);
  assert.equal(f.query.optionsLoading.value,true,'旧初始化不得解除新初始化的加载态');
  next.resolve({areas:[{id:'NEW'}],weeks:[{id:6}],days:[]});
  await current;
  assert.equal(f.query.initialized.value,true);
  assert.equal(f.query.areas.value[0].id,'NEW');
  assert.equal(f.query.optionsLoading.value,false);
}

// Single-day interaction should reuse the matching in-flight week request.
{
  const f=fixture();await f.query.init();
  const day1=Promise.withResolvers();
  f.api.getClassroomDaySchedule=params=>{
    f.calls.push(params);return params.day===1&&f.calls.length===1?day1.promise:Promise.resolve(f.response(params));
  };
  const week=f.query.loadWeek();
  const single=f.query.queryDay(1);
  day1.resolve(f.response(f.calls[0]));
  await Promise.all([week,single]);
  assert.equal(f.calls.length,7,'整周中切换某日只需要复用正在进行的同一天请求（共7次）');
  assert.equal(f.query.weekLoaded.value,true);
}

console.log('通过：切换楼栋取消旧整周队列、跨账号延迟错误隔离、登出后旧初始化失效、整周/单日并发去重');
