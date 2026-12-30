import assert from 'node:assert/strict';
import { test } from 'node:test';
import { communityLinks, matchSchoolMaterials } from '../src/utils/courseResources.js';

const course = { id: 'CX201', name: '数据结构' };
const item = (id, title, ...files) => ({ id, title, attachments: files.map(title => ({ title })) });

test('community filters use the public hash route and only course name + supported tag', () => {
  const name = 'C++ & C# / 算法（双语）';
  const links = communityLinks({ id: 'private-code', name: ' '+name+' ', teacher: 'private-teacher', studentNumber: 'private-student' });
  assert.deepEqual(links.map(x => x.label), ['全部资料', '历年真题', '学长笔记', '实验报告']);
  for (const { label, href } of links) {
    const url = new URL(href);
    assert.equal(url.origin, 'https://hrbustnekohub.vodyanitsa.top');
    assert.equal(url.search, '');
    assert.ok(url.hash.startsWith('#/?'));
    assert.deepEqual([...new URLSearchParams(url.hash.slice(3))], label === '全部资料' ? [['course', name]] : [['course', name], ['tag', label]]);
  }
  for (const empty of [null, {}, { name: '  ' }]) assert.deepEqual(communityLinks(empty), []);
});

test('school titles or attachment names can identify a course by its full name or code', () => {
  const items = [item('1', '《数据结构》实验指导'), item('2','课程资料','cx201 2025秋.pdf'), item('3','数据结构.pdf'), item('4','微数据结构导论'), item('5','CX2019-试卷'), item('6','《数据结构基础》'), item('7','2024年教学通知'), item('8','《数据结构》', 'CX201.pdf'), item('9', '《CX201-2》'), item('10','AA_CX201')];
  assert.deepEqual(matchSchoolMaterials(course, items).map(x => x.id), ['1','2','3','8']);
  assert.deepEqual(matchSchoolMaterials({ id: ' ＣＸ２０１ ', name: '' },items).map(x => x.id), ['2','8']);
  assert.deepEqual(matchSchoolMaterials({},items), []);
});

test('course variants and programming-language punctuation remain distinct', () => {
  const items = [item('1','《Ｃ＋＋》课程资料'),item('2','C#'),item('3','《C》'),item('4','《大学英语（双语）》教学安排'),item('5','《大学英语》')];
  for (const [name,ids] of [['C++',['1']],['C#',['2']],['C',['3']],['大学英语（双语）',['4']],['大学英语',['5']]]) {
    assert.deepEqual(matchSchoolMaterials({name},items).map(x => x.id), ids);
  }
});
