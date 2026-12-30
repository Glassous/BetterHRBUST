/**
 * 教务在线业务 API 汇聚层
 * 提供直接调用的异步服务方法
 */

import {
  request,
  getCaptchaUrl,
  loadCaptchaImage,
  loadCaptchaImageData,
  captchaUsesProxy,
  checkCaptcha,
  postLogin,
  postLogout
} from './client.js';
import {
  parseStudentContext,
  parseStudentRecordId,
  parseSelectedSemester,
  parsePersonalInfo,
  parseScores,
  parseTimetable,
  hasTimetableGrid,
  parseExamHistoryPage,
  parseCalendarInfo,
  parseCurriculumPlan,
  parseClassroomQueryOptions,
  parseClassroomDaySchedule,
  parseUrupError
} from './parser.js';

/** 教室查询页的默认表单值（与教务页面 hidden/占位项一致） */
const CLASSROOM_FORM_DEFAULTS = {
  aid: '-1',
  buildingid: '-1',
  room: '-1',
  whichweek: '-1',
  week: '1'
};

/**
 * 教务会用 HTTP 200 返回「提示信息」错误页，必须在这里拦下来，
 * 否则错误页会被当成「没有教室」的空数据。
 */
function assertNoAcademicError(html) {
  const error = parseUrupError(html);
  if (!error) return;
  const err = new Error(error.message);
  err.isUrupError = true;
  err.urupCode = error.code;
  throw err;
}

/** POST 教室查询页（级联刷新：选教学区 / 选教学楼都提交本页） */
async function postClassroomQueryPage(body) {
  const res = await request('teacher/teachresource/roomschedulequery.jsdo', {
    method: 'POST',
    body: { ...CLASSROOM_FORM_DEFAULTS, ...body },
    encoding: 'gbk'
  });
  assertNoAcademicError(res.html);
  return parseClassroomQueryOptions(res.html);
}

export const academicApi = {
  getCaptchaUrl,
  loadCaptchaImage,
  loadCaptchaImageData,
  captchaUsesProxy,
  checkCaptcha,
  login: postLogin,
  logout: postLogout,

  /**
   * 校验会话有效性并拉取核心上下文
   */
  async getStudentContext() {
    const coursePage = await request('student/currcourse/currcourse.jsdo', { encoding: 'gbk' }).catch(() => null);
    const context = coursePage && !parseUrupError(coursePage.html)
      ? parseStudentContext(coursePage.html)
      : { studentId: '', year: '', term: '', courses: null };
    if (context.studentId && /^\d+$/.test(context.year) && /^[12]$/.test(context.term)) return context;

    if (!context.studentId) {
      const record = await request('student/studentinfo/studentInfoModifyIndex.do');
      assertNoAcademicError(record.html);
      context.studentId = parseStudentRecordId(record.html);
      if (!context.studentId) throw new Error('教务学籍页缺少内部学生 ID');
    }

    const scores = await request('manager/score/studentOwnScore.do').catch(() => null);
    const semester = scores ? parseSelectedSemester(scores.html) : { year: '', term: '' };
    return { ...context, ...semester };
  },

  /**
   * 获取个人详细信息档案与学籍异动
   */
  async getPersonalInfo() {
    const res = await request('showPersonalInfo.do', { encoding: 'utf-8' });
    assertNoAcademicError(res.html);
    const profile = parsePersonalInfo(res.html);
    if (!profile.studentNumber) throw new Error('教务个人资料页缺少账号字段');
    return profile;
  },

  /**
   * 获取成绩单
   * @param {Object} [params]
   * @param {string} [params.year] 学年序号（留空为全部）
   * @param {string} [params.term] 学期序号（1=春，2=秋，留空为全部）
   * @param {string} [params.prop] 属性筛选（0=必修，1=限选，2=任选）
   */
  async getScores(params = {}) {
    const query = new URLSearchParams({
      year: params.year || '',
      term: params.term || '',
      prop: params.prop || '',
      groupName: params.groupName || '',
      para: '0',
      sortColumn: params.sortColumn || ''
    });

    if (params.failedStatus) query.append('failedStatus', '1');
    if (params.passedStatus) query.append('passedStatus', '1');
    if (params.maxStatus) query.append('maxStatus', '1');

    const res = await request(`manager/score/studentOwnScore.do?${query.toString()}`, {
      encoding: 'utf-8'
    });
    assertNoAcademicError(res.html);
    const scores = parseScores(res.html);
    if (!scores.scores.length && !scores.yearOptions.length) throw new Error('教务成绩页结构无法识别，已保留本地成绩');
    return scores;
  },

  /**
   * 获取课表
   * @param {Object} params
   * @param {string} params.studentId 教务内部学生 ID
   * @param {string} params.yearId 学年序号
   * @param {string} params.termId 学期序号 (1 或 2)
   * @param {string} [params.sectionType] 'BASE' 或 'COMBINE'
   */
  async getTimetable({ studentId, yearId, termId, sectionType = 'COMBINE' }) {
    const res = await request(
      `manager/coursearrange/showTimetable.do?id=${studentId}&yearid=${yearId}&termid=${termId}&timetableType=STUDENT&sectionType=${sectionType}`,
      { encoding: 'gbk' }
    );
    assertNoAcademicError(res.html);
    if (!hasTimetableGrid(res.html)) throw new Error('教务课表结构无法识别，已保留本地课表');
    return parseTimetable(res.html, sectionType);
  },

  /**
   * 获取完整考试历史；近期考试只覆盖较小范围，不能替代本地历史。
   */
  async getExams() {
    const fail = message => new Error(message + '，已保留本地考试历史');
    const read = async page => {
      try {
        const query = new URLSearchParams({ pagingNumberPerVLID: '100', pagingPageVLID: String(page) });
        const res = await request('manager/examstu/studentQueryAllExam.do?' + query, { encoding: 'utf-8' });
        assertNoAcademicError(res.html);
        const result = parseExamHistoryPage(res.html);
        if (!result?.pagination) throw new Error('考试记录或分页信息无法识别');
        return result;
      } catch (err) {
        if (err.isSessionExpired || err.isVpnExpired) throw err;
        throw fail('全部考试第 ' + page + ' 页读取失败：' + err.message);
      }
    };

    const first = await read(1);
    const { total, current, pages } = first.pagination;
    const history = first.exams;
    if (total === 0 && history.length === 0 && ((current === 0 && pages === 0) || (current === 1 && pages === 1))) return history;
    if (current !== 1 || total < 1 || total > 10000 || pages < 1 || pages > 100 ||
      pages > total || !history.length || history.length > total) throw fail('全部考试分页信息与记录不一致');

    const key = exam => JSON.stringify([exam.courseId, exam.courseName, exam.time, exam.location, exam.property]);
    const seen = new Set(history.map(key));
    for (let page = 2; page <= pages; page++) {
      const next = await read(page);
      if (next.pagination.current !== page || next.pagination.total !== total || next.pagination.pages !== pages ||
        !next.exams.length || history.length + next.exams.length > total) throw fail('全部考试分页在读取过程中发生变化');
      if (next.exams.some(exam => seen.has(key(exam)))) throw fail('全部考试返回重复或重叠分页');
      next.exams.forEach(exam => seen.add(key(exam)));
      history.push(...next.exams);
    }
    if (history.length !== total) throw fail('全部考试记录数与声明总数不一致');
    return history;
  },

  /**
   * 获取教学周、学期及公告信息
   */
  async getCalendarInfo(week) {
    const url = week ? `calendarinfo/viewCalendarInfo.do?week=${week}` : 'calendarinfo/viewCalendarInfo.do';
    const res = await request(url, { encoding: 'utf-8' });
    assertNoAcademicError(res.html);
    return parseCalendarInfo(res.html);
  },

  /**
   * 获取培养方案及学分要求
   */
  async getCurriculumPlan({ studentId = '' } = {}) {
    const entry = await request('manager/studyschedule/studentSelfSchedule.jsdo', { encoding: 'gbk' });
    const match = entry.html.match(/studentId=([^&"'<>\s]+)/);
    let id = match?.[1] || studentId;
    if (!id) throw new Error('培养方案未返回学生查询参数，请重新同步');
    try { id = decodeURIComponent(id); } catch { /* 保留原站未编码参数 */ }
    const res = await request(`manager/studyschedule/studentScheduleShowByTerm.do?z=z&studentId=${encodeURIComponent(id)}`, { encoding: 'gbk' });
    const plan = parseCurriculumPlan(res.html);
    if (!plan.groups.length && !plan.totalRequiredCredits) throw new Error('学校未返回培养方案学分要求，未覆盖已有缓存');
    return plan;
  },

  /**
   * 获取教室查询的初始选项（教学区 / 教学楼 / 周次 / 星期）
   */
  async getClassroomQueryOptions() {
    const res = await request('teacher/teachresource/roomschedulequery.jsdo', {
      encoding: 'gbk'
    });
    assertNoAcademicError(res.html);
    return parseClassroomQueryOptions(res.html);
  },

  /**
   * 选定教学区后取该区的教学楼列表
   * @param {{aid: string}} params
   */
  async getClassroomBuildings({ aid }) {
    const options = await postClassroomQueryPage({ aid, buildingid: '-1', room: '-1' });
    return options;
  },

  /**
   * 选定教学楼后取该楼的教室列表
   * @param {{aid: string, buildingId: string}} params
   */
  async getClassroomRooms({ aid, buildingId }) {
    return postClassroomQueryPage({ aid, buildingid: buildingId, room: '-1' });
  },

  /**
   * 按周查询整栋教学楼的占用（一天 × 全部教室 × 12 小节）
   *
   * 教务只提供「指定星期」的整楼数据，整周需要由调用方按 day 1-7 聚合。
   *
   * @param {{aid: string, buildingId: string, week: number, day: number}} params
   * @returns {Promise<ReturnType<typeof parseClassroomDaySchedule>>}
   */
  async getClassroomDaySchedule({ aid, buildingId, week, day }) {
    const res = await request('teacher/teachresource/roomschedule_week.jsdo', {
      method: 'POST',
      body: {
        aid,
        buildingid: buildingId,
        room: '-1',
        whichweek: String(week),
        week: String(day)
      },
      encoding: 'gbk'
    });
    assertNoAcademicError(res.html);
    return parseClassroomDaySchedule(res.html, day);
  }
};
