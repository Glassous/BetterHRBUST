import { test } from 'node:test';
import assert from 'node:assert/strict';
import { processClassKey, resolveClassChoice } from '../src/utils/processClassChoice.js';
test('the guest, two accounts, and an unresolved transition cannot share a class', () => {
  const guest=processClassKey({active:false,number:'sample-A',profileNumber:'sample-A'});
  const a=processClassKey({active:true,number:'sample-A',profileNumber:'sample-A'});
  const b=processClassKey({active:true,number:'sample-B',profileNumber:'sample-B'});
  assert.equal(new Set([guest,a,b]).size,3);
  assert.equal(processClassKey({active:true,number:'sample-B',profileNumber:'sample-A'}),null);
  assert.equal(processClassKey({active:true}),null);
});
test('a choice resolves against the campus and semester, not the first matching name', () => {
  const west={name:'示例西校区',classes:[['示例班',8,1]]};
  const east={name:'示例东校区',classes:[['示例班',12,2]]};
  assert.equal(resolveClassChoice([west,east],{name:'示例班'}),null);
  assert.equal(resolveClassChoice([west],{name:'示例班',campus:east.name}),null);
  assert.equal(resolveClassChoice([west,east],{name:'示例班',campus:east.name}).patternIndex,2);
});
