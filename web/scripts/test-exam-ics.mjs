import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';
import { buildExamIcsEvent } from '../src/utils/examIcs.js';
import { buildIcsCalendar } from '../src/utils/ics.js';

const cases = JSON.parse(readFileSync(new URL('../../shared/testdata/exam-ics.json', import.meta.url), 'utf8'));
for (const c of cases) {
  test(c.text || '(empty)', () => {
    const ev = buildExamIcsEvent({ courseName: '示例', time: c.text });
    if (!c.start) return assert.equal(ev, null);
    const lines = buildIcsCalendar([ev]).split('\r\n');
    assert.deepEqual(lines.filter(l => /^DTSTART[:;]/.test(l)), [c.start]);
    assert.deepEqual(lines.filter(l => l.startsWith('DTEND')), c.end ? [c.end] : []);
    const timed = c.start.startsWith('DTSTART:');
    assert.equal(lines.includes('TRIGGER:-PT30M'), timed);
    assert.equal(lines.includes('TRANSP:TRANSPARENT'), !timed);
    if (!timed) assert.ok(lines.includes('SUMMARY:考试: 示例（时间待定）'));
    assert.ok(lines.some(l => /^DTSTAMP:\d{8}T\d{6}Z$/.test(l)));
    if (timed) assert.ok(lines.indexOf(c.start) < lines.indexOf('BEGIN:VALARM'));
  });
}

const uidVectors=JSON.parse(readFileSync(new URL('../../shared/testdata/exam-ics-uid.json',import.meta.url),'utf8'));
test('UID is stable and interoperable between clients',()=>{
  for(const c of uidVectors) {
    const event=buildExamIcsEvent(c);
    for(let i=0;i<2;i++)assert.ok(buildIcsCalendar([event]).split('\r\n').includes('UID:'+c.uid),c.courseName+' '+c.time);
  }
});
