import assert from 'node:assert/strict';
import test from 'node:test';
import { termScope,getOverlayScope,recordForScope,visibleOverrides,replaceScopedOverride,removeScopedOverride,legacyOverrideOwner,pendingLegacyOverrides,adoptOneLegacyOverride } from '../src/utils/termScopedOverrides.js';
const a=termScope('sample-a','1','2026','1'), next=termScope('sample-a','1','2026','2');
const verified={scope:a,account:'sample-a',sid:'1',calendarLabel:'2026 秋',date:'2026-12-30'};
test('offline cold start stays within verified calendar period; different term/account never uses old schedule',()=>{
 const get=(owner='sample-a',sid='1',year='',term='',cal='2026 秋',day='2027-01-04')=>getOverlayScope(verified,owner,sid,year,term,cal,day);
 assert.equal(get(),a);assert.equal(get('sample-b'),'');
 assert.equal(get('sample-a','2'),'');assert.equal(get('sample-a','1','2026','2'),'');
 assert.equal(get('sample-a','1','2026','','2026 秋'),'');assert.equal(get('sample-a','1','','','2027 春'),'');
 assert.equal(get('sample-a','1','','','2026 秋','2027-01-11'),a);
 assert.equal(getOverlayScope({...verified,calendarLabel:''},'sample-a','1','','','','2027-01-01'),'');
});
test('legacy records retained without automatic assignment; term-specific editing/deletion does not affect old record with same id',()=>{
 let data=[recordForScope({id:'legacy'},x=>x),recordForScope({id:'same',academicScope:a,createdAt:1},x=>x)];
 data=replaceScopedOverride(data,{id:'same',createdAt:2},next);
 assert.equal(visibleOverrides(data,a)[0].createdAt,1);
 assert.equal(visibleOverrides(data,next)[0].createdAt,2);
 assert.deepEqual(visibleOverrides(data,''),[]);
 data=removeScopedOverride(data,'same',next);
 assert.deepEqual(data.map(r=>r.id),['legacy','same']);
 assert.equal(data[0].academicScope,'');
 assert.equal(data[1].academicScope,a);
});


test('legacy ownership is captured once; B and unknown accounts cannot adopt A records',()=>{
  const owner=legacyOverrideOwner('sample-a','1');
  const b=termScope('sample-b','2','2026','2');
  const original=[{id:'old',courseName:'旧实验',academicScope:''}];
  assert.equal(pendingLegacyOverrides(original,b,owner).length,0);
  assert.equal(adoptOneLegacyOverride(original,'old',b,owner),null);
  assert.equal(adoptOneLegacyOverride(original,'old',a,''),null);
  assert.deepEqual(adoptOneLegacyOverride(original,'old',a,owner),[{...original[0],academicScope:a}]);
  assert.equal(adoptOneLegacyOverride([...original,...original],'old',a,owner),null);
  assert.equal(adoptOneLegacyOverride(original,'missing',a,owner),null);
});
