import { test } from 'node:test';
import assert from 'node:assert/strict';
import {
  checkCanDropCourse,
  detectCourseConflicts,
  filterElectiveCourses,
  groupLetterOf,
  parseElectiveEntry,
  parseElectiveJSONP,
  parseElectiveMessages,
  parseElectiveSubmitResult
} from '../src/services/academic/elective.js';

test('闭窗态识别：错误提示「现在不能选课！」', () => {
  const html = '<html><head><title>错误提示</title></head><body><div id="content_margin">现在不能选课！</div></body></html>';
  const meta = parseElectiveEntry(html);
  assert.equal(meta.state, 'closed');
  assert.equal(meta.message, '现在不能选课！');
});

test('开窗态解析动态 tab、batchMaxnum、filterFreeGroupList', () => {
  const html = `<html><head><title>选课</title></head><body>
    <ul id="navbar"><li><a name="courseprop" data-prop="2" title="2027春 任选">任选选课</a></li></ul>
    <script>
      var batchMaxnum = parseInt("2.0");
      var captchaCode = true;
      var student = {"userid":"100","classid":"28008","studentAreaId":"353"};
      var filterFreeGroupList = "";
      filterFreeGroupList = filterFreeGroupList + "194160555,194160556";
      $.ajax({ url: "./electiveMgs.do" });
    </script></body></html>`;
  const meta = parseElectiveEntry(html);
  assert.equal(meta.state, 'open');
  assert.equal(meta.batchMaxNum, 2);
  assert.equal(meta.captchaRequired, true);
  assert.equal(meta.openTabs.length, 1);
  assert.deepEqual(meta.filterFreeGroups, ['194160555', '194160556']);
});

test('JSONP 去壳与尾随空 {} 哨兵过滤', () => {
  const parsed = parseElectiveJSONP('jcallback([{"epid":"1"}]);');
  assert.deepEqual(parsed, [{ epid: '1' }]);
  const msg = parseElectiveMessages({
    stime: '2026-12-26 08:00',
    etime: '2026-12-28 08:00',
    limit: [{ eproperty: '正常考试', courseprop: '任选', creditmax: '3.0', amountmax: '2' }, {}],
    selectcoursecontrol: [{ prop: '2', courseprop: '任选', remark: '说明' }, {}]
  });
  assert.equal(msg.limits.length, 1);
  assert.equal(msg.controlNotes.length, 1);
});

test('课组/校区/班级黑名单过滤与冲突单双周判断', () => {
  const dataset = {
    freeCourses: [
      { epid: '1', cid: '10', prop: '2', aid: '353', cgroupid: '194160555', coursename: '允许', schedulegroupname: '简称A类' },
      { epid: '2', cid: '11', prop: '2', aid: '353', cgroupid: '181299216', coursename: '荣成' },
      { epid: '3', cid: '12', prop: '2', aid: '353', cgroupid: '194160555', coursename: '黑名单' }
    ],
    restrictions: [{ prop: 'classid', list: [{ epid: '3', classid: '28008', status: '1' }] }],
    arrByEpid: new Map([['1', [{ weeks: '周六', sectionname: '第二大节', hname: '3-17单周' }]]]),
    arrByCrGroup: new Map(),
    teachersByEpid: new Map()
  };
  const meta = { studentAreaId: '353', filterFreeGroups: ['194160555'], student: { classid: '28008' } };
  const list = filterElectiveCourses(dataset, meta, 2, '', new Set());
  assert.equal(list.length, 1);
  assert.equal(groupLetterOf(list[0].schedulegroupname), 'A');

  const noConflict = detectCourseConflicts(list[0], [{ day: 6, sectionIndex: 2, weeks: '2-16双周', courseName: '编译原理' }]);
  assert.equal(noConflict.length, 0);
  const hasConflict = detectCourseConflicts(list[0], [{ day: 6, sectionIndex: 2, weeks: '1-10周', courseName: '算法' }]);
  assert.equal(hasConflict.length, 1);
});

test('退课资格判定', () => {
  assert.equal(checkCanDropCourse({ isdel: '1', adm_isdel: '0' }, { fVisible: '0' }, { prop: 2, commitor: '0' }).canDrop, false);
  assert.equal(checkCanDropCourse({ isdel: '0', adm_isdel: '0' }, { fVisible: '0' }, { prop: 2, commitor: '0' }).canDrop, true);
});

test('登录信息失效与选课内层 result.status 判定', () => {
  const expired = '<html><head><title>登录信息失效，请重新登录！</title></head><body>登录信息失效，请重新登录！</body></html>';
  assert.equal(parseElectiveEntry(expired).state, 'session_expired');

  const fullFail = parseElectiveSubmitResult({
    status: '0',
    result: { type: '2', status: '1', coursename: '测试课程', epid: '235295232', message: '课容量已满！' }
  });
  assert.equal(fullFail.status, 1);
  assert.match(fullFail.message, /课容量已满/);

  const ok = parseElectiveSubmitResult({
    status: '0',
    result: { type: '1', status: '0', coursename: '测试课程2', epid: '235365951', message: '选课成功' }
  });
  assert.equal(ok.status, 0);
});
