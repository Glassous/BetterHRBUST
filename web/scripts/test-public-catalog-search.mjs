import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { searchPublicCatalog } from '../src/utils/searchPublicCatalog.js';
const catalog = JSON.parse(readFileSync(new URL('../../shared/resources.json', import.meta.url)));
const find = (query, category = '') => searchPublicCatalog(catalog.items, query, category);
assert.deepEqual(find('学籍异动告知单').map(x => [x.title, x.attachments.map(f => f.title)]),
  [['主动降级、休学、复学、退学办理流程', ['哈尔滨理工大学学籍异动告知单.doc']]]);
assert.deepEqual(find(' 封皮８ｋ ').flatMap(x => x.attachments.map(f => f.title)), ['封皮8K.doc']);
assert.equal(find('封皮８ｋ', '学籍管理').length, 0);
assert.equal(find('任何地方都找不到的附件').length, 0);
assert.deepEqual(find('毕业设计封皮')[0].attachments.map(f => f.title), ['封皮8K.doc', '封皮B5.doc']);
assert.deepEqual(find('　'), catalog.items);
console.log('通过：按附件名、全半角和分类检索；标题命中保留全部附件。');
