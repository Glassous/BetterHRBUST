import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';
import { planGroupGaps, gapLabel } from '../src/utils/planGroupGaps.js';
const fixture = JSON.parse(
  readFileSync(
    new URL(
      '../../shared/parity/scenarios/plan-group-gaps.json',
      import.meta.url
    )
  )
);
for (const c of fixture.cases)
  test(c.label, () =>
    assert.deepEqual(
      Object.fromEntries(planGroupGaps(c.groups, c.scores, c.major)),
      c.rows
    )
  );
test('只提示仍未满足的单位', () => {
  assert.equal(
    gapLabel({ state: 'gap', creditGap: 0, countGap: 1 }),
    '按已出成绩还差 1 门'
  );
});
