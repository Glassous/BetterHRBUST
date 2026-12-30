import assert from 'node:assert/strict';
import test from 'node:test';
import {hasServerTime} from '../src/utils/feedbackReceipt.js';

test('server feedback receipts require a real calendar date and an explicit offset',()=>{
  for(const date of [undefined,null,'','0','invalid','2030-02-31T08:00:00Z','2027-02-29T00:00:00Z','2030-08-10','2030-08-10T10:00:00']) assert.equal(hasServerTime(date),false,String(date));
  for(const date of ['2028-02-29T00:00:00Z','2030-01-10T08:09:10.123456789+08:00','2030-11-30T23:59:59-11:00']) assert.equal(hasServerTime(date),true,date);
});
