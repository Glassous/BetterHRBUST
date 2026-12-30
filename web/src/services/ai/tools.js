/**
 * AI 只读工具集（9 个，与 TUI `internal/query/toolset.go` 同名同参）
 *
 * 设计前提：工具读的是**页面渲染用的同一批缓存数据**，因此模型给出的数字
 * 与界面完全一致；任何字段离开进程前都必须已经打码（mask.js）。
 *
 * 两条硬规则：
 *  1. `send_profile=false` 时把 `query_profile` 从定义里**摘掉**（不是运行时拒绝）——
 *     模型看不到工具，也就不可能调用它；
 *  2. 返回记录数上限 40（MaxToolRecords），超出用 meta.truncated 标注，不要悄悄截断。
 */

import { useAcademicData } from '@/composables/useAcademicData.js';
import { useSession } from '@/composables/useSession.js';
import { searchPlanCourses } from '@/utils/planCourseSearch.js';
import { computeCreditsProgress, dedupeScores, isCountedCourse } from '@/services/academic/stats.js';
import { isCourseActiveInWeek } from '@/utils/courseWeeks.js';
import { buildEffectiveTimetableCells } from '@/utils/timetableOverrides.js';
import {
  buildRescheduleSourceMatch,
  formatDaySectionLabel,
  normalizeCancelledCourse,
  normalizeCustomCourse,
  normalizeTimetableReschedule,
  resolveCustomTimeAnchor
} from '@/utils/timetableOverrides.js';
import { semesterOn } from '@/utils/schoolCalendar.js';
import { maskProfile } from './mask.js';
import { factsFromScores } from './academicFacts.js';

/** 单次工具结果的记录上限（与 TUI 一致） */
export const MAX_TOOL_RECORDS = 40;

/** 工具参数里允许的课程属性取值 */
const PROPERTY_VALUES = ['必修', '限选', '任选', '其他'];

function clampInt(value, low, high, fallback) {
  const number = Math.trunc(Number(value));
  if (!Number.isFinite(number)) return fallback;
  return Math.min(high, Math.max(low, number));
}

function todayIso() {
  const now = new Date();
  const pad = n => String(n).padStart(2, '0');
  return `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}`;
}

/** ISO 日期 → 星期几（1=周一）；非法输入返回今天 */
function weekdayOf(iso) {
  const text = String(iso || '').trim();
  const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(text);
  const date = match
    ? new Date(Number(match[1]), Number(match[2]) - 1, Number(match[3]))
    : new Date();
  if (Number.isNaN(date.getTime())) return new Date().getDay() || 7;
  return date.getDay() || 7;
}

/** 考试时间是「2026-01-05 14:00-16:00」这类字符串，取日期部分 */
function examDate(time) {
  const match = /(\d{4})-(\d{2})-(\d{2})/.exec(String(time || ''));
  if (!match) return null;
  return new Date(Number(match[1]), Number(match[2]) - 1, Number(match[3]));
}

function daysBetween(from, to) {
  const day = 24 * 60 * 60 * 1000;
  const start = new Date(from.getFullYear(), from.getMonth(), from.getDate());
  const end = new Date(to.getFullYear(), to.getMonth(), to.getDate());
  return Math.round((end - start) / day);
}

/** 记录裁剪：显式给出 total / truncated，避免模型把"被截断"当成"只有这些" */
function limit(items, max = MAX_TOOL_RECORDS) {
  const list = Array.isArray(items) ? items : [];
  return {
    records: list.slice(0, max),
    total: list.length,
    truncated: list.length > max
  };
}

/** 当前学期的展示信息 */
function semesterInfo(session) {
  const { currentSemester, currentWeek, semesterTeachingWeeks, calendarWeekCountKnown } = session;
  return {
    name: currentSemester?.name || '',
    yearId: currentSemester?.yearId || '',
    termId: currentSemester?.termId || '',
    week: Number(currentWeek?.value ?? currentWeek) || 0,
    teachingWeeks: Number(semesterTeachingWeeks?.value ?? semesterTeachingWeeks) || 0,
    weeksKnown: !!calendarWeekCountKnown?.value
  };
}

/** 数据就绪状态：ready=已登录且有缓存 / cached=离线缓存 / empty=无数据 */
function readinessOf(loggedIn, hasCachedData) {
  if (loggedIn) return hasCachedData ? 'ready' : 'empty';
  return hasCachedData ? 'cached' : 'empty';
}

/** 统一包装：工具结果 = data + meta（TUI wrap() 的等价物） */
function wrap(data, context, total) {
  return {
    data,
    meta: {
      generatedAt: new Date().toISOString(),
      lastSyncText: context.lastSyncText,
      offline: !context.loggedIn,
      readiness: context.readiness,
      total: typeof total === 'number' ? total : undefined,
      truncated: typeof total === 'number' ? total > MAX_TOOL_RECORDS : false
    }
  };
}

/** 课表投影：按周过滤单元格（含单周临时调课与手动实验课），按天分组 */
function timetableData({ week, base }, context) {
  const source = base ? context.timetableBase : context.timetableCombine;
  const activeWeek = week || context.semester.week || 1;
  const merged = buildEffectiveTimetableCells({
    rawCells: source?.cells || [],
    week: activeWeek,
    viewMode: base ? 'base' : 'combine',
    reschedules: context.timetableReschedules || [],
    customCourses: context.timetableCustomCourses || [],
    cancelledCourses: context.timetableCancelledCourses || []
  });
  const cells = merged.filter(cell => !cell.isMovedOut && !cell.isCancelled && isCourseActiveInWeek(cell, activeWeek));

  const days = new Map();
  for (const cell of cells) {
    const day = Number(cell.day) || 0;
    if (!days.has(day)) days.set(day, []);
    days.get(day).push({
      cellId: cell.id || '',
      section: cell.sectionIndex || 0,
      sectionLabel: cell.sectionLabel || '',
      name: cell.courseName || '',
      teacher: cell.teacher || '',
      room: cell.location || '',
      weeks: cell.weeks || '',
      hoursType: cell.hoursType || '',
      customTime: cell.customTimeText || undefined,
      rescheduled: cell.isRescheduled || undefined,
      rescheduleId: cell.rescheduleId || undefined,
      customCourseId: cell.isCustomCourse ? cell.id : undefined,
      category: cell.category || undefined
    });
  }

  const dayList = [...days.entries()]
    .sort((a, b) => a[0] - b[0])
    .map(([day, courses]) => ({
      day,
      courses: courses.sort((a, b) => a.section - b.section)
    }));

  const unarranged = (source?.unarranged || [])
    .filter(item => !item.weeks || isCourseActiveInWeek(item, activeWeek))
    .map(item => ({
      name: item.courseName || '',
      teacher: item.teacher || '',
      room: item.location || '',
      weeks: item.weeks || '',
      day: item.day || ''
    }));

  return {
    week: activeWeek,
    slotMode: base ? 'base' : 'combine',
    days: dayList,
    unarranged
  };
}

/** 成绩投影：按课号（缺失时回退课程名）去重后输出，失败课程可单独筛 */
function scoresData({ course, property, failed, limit: max }, context) {
  let list = context.scoreFacts.courses;
  if (course) {
    const keyword = String(course).trim().toLowerCase();
    list = list.filter(item => String(item.courseName || '').toLowerCase().includes(keyword));
  }
  if (property) {
    list = list.filter(item => String(item.property || '').includes(property));
  }
  if (failed) {
    list = list.filter(item => !item.passed && !item.pending);
  }
  const capped = limit(list, clampInt(max, 1, 500, MAX_TOOL_RECORDS));
  return {
    stats: context.stats,
    courses: capped.records.map(item => ({
      name: item.courseName || '',
      property: item.property || '',
      credit: Number(item.credit) || 0,
      score: item.score ?? null,
      passed: item.passed,
      pending: !!item.pending,
      gradePoint: item.gradePoint,
      resultStatus: item.resultStatus,
      retake: !!item.isRetake,
      term: [item.year, item.term].filter(Boolean).join(' ')
    })),
    total: capped.total,
    truncated: capped.truncated
  };
}

/** 考试投影：days 窗口（默认 7 天，负数表示回看），all 返回全部 */
function examsData({ days, all, course }, context) {
  const now = new Date();
  let list = [...(context.exams || [])];
  if (course) {
    const keyword = String(course).trim().toLowerCase();
    list = list.filter(item => String(item.courseName || '').toLowerCase().includes(keyword));
  }
  if (!all) {
    const window = clampInt(days, -3650, 3650, 7);
    list = list.filter(item => {
      const date = examDate(item.time);
      if (!date) return true; // 时间无法解析的保留，避免静默丢数据
      const offset = daysBetween(now, date);
      return offset >= -Math.abs(window) && offset <= Math.abs(window);
    });
  }
  const capped = limit(list);
  return {
    exams: capped.records.map(item => ({
      name: item.courseName || '',
      time: item.time || '',
      room: item.location || '',
      type: item.property || ''
    })),
    total: capped.total,
    truncated: capped.truncated
  };
}

/**
 * 构建工具集
 * @param {{sendProfile?: boolean}} [options]
 */
export function buildToolset(options = {}) {
  const data = useAcademicData();
  const session = useSession();

  const allDefinitions = [
    {
      type: 'function',
      function: {
        name: 'query_summary',
        description:
          '查询学业概览：身份（已打码）、当前学期与教学周、GPA 与学分指标、指定日期的课程、近期考试。回答「我今天有什么课」「我绩点多少」这类问题优先用它。stats.gpa 为 null 表示暂无可计算成绩，真实零绩点是 0；推免 qualified 为 null 表示待确认；status 为 rule-unknown 时只报告已确认的必修成绩和历史补考重修门数，不推断上限或资格；有匹配学院细则时以 stats.recommend.policy 和 scope 明示的规则范围为准。',
        parameters: {
          type: 'object',
          additionalProperties: false,
          properties: {
            date: { type: 'string', description: '查询哪一天的课程，格式 YYYY-MM-DD，缺省为今天' },
            days: { type: 'integer', description: '近期考试窗口天数，1..3650，默认 7' }
          }
        }
      }
    },
    {
      type: 'function',
      function: {
        name: 'query_timetable',
        description: '查询某一教学周的课表，按星期返回课程、地点、教师与周次。',
        parameters: {
          type: 'object',
          additionalProperties: false,
          properties: {
            week: { type: 'integer', description: '教学周 1..26，缺省为当前周' },
            base: { type: 'boolean', description: 'true 使用小节课表，默认大节（COMBINE）' },
            date: { type: 'string', description: '可选的基准日期 YYYY-MM-DD（仅用于确定默认周）' }
          }
        }
      }
    },
    {
      type: 'function',
      function: {
        name: 'query_scores',
        description: '查询已录入的成绩与 GPA：按课程名 / 属性筛选，或只看已确认挂科。询问成绩构成、考核比例、平时/期末/实验各占多少时，应使用 query_courses，而不是此工具。score、gradePoint 和 passed 为 null 时代表未出分或无可用结果；真实 0 分是数值 0 或字符串 "0"。区分 pending、passed、failed。',
        parameters: {
          type: 'object',
          additionalProperties: false,
          properties: {
            course: { type: 'string', description: '课程名关键字' },
            property: { type: 'string', enum: PROPERTY_VALUES, description: '课程属性' },
            failed: { type: 'boolean', description: '只看已确认不通过，排除未出分' },
            limit: { type: 'integer', description: '最多返回多少条，默认 40' }
          }
        }
      }
    },
    {
      type: 'function',
      function: {
        name: 'query_exams',
        description: '查询考试日程：默认未来（与过去）7 天内，可用 days 调整窗口。',
        parameters: {
          type: 'object',
          additionalProperties: false,
          properties: {
            days: { type: 'integer', description: '窗口天数，默认 7' },
            all: { type: 'boolean', description: '返回全部考试' },
            course: { type: 'string', description: '课程名关键字' }
          }
        }
      }
    },
    {
      type: 'function',
      function: {
        name: 'query_plan',
        description: '查询培养方案各课组的学分完成度，可按课组、课组属性、课名或课程号筛选。',
        parameters: {
          type: 'object',
          additionalProperties: false,
          properties: {
            group: { type: 'string', description: '课组、课组属性、课名或课程号关键字' }
          }
        }
      }
    },
    {
      type: 'function',
      function: {
        name: 'query_notices',
        description: '查询教学公告（本地缓存）。公告没有发布日期，不要编造日期。',
        parameters: {
          type: 'object',
          additionalProperties: false,
          properties: {
            week: { type: 'integer', description: '教学周（当前仅使用本地缓存）' },
            query: { type: 'string', description: '标题 / 正文关键字' },
            limit: { type: 'integer', description: '最多返回多少条，默认 10' }
          }
        }
      }
    },
    {
      type: 'function',
      function: {
        name: 'query_profile',
        description: '查询学籍档案。证件号、手机号、邮箱、地址已打码，保持打码原样。',
        parameters: { type: 'object', additionalProperties: false, properties: {} }
      }
    },
    {
      type: 'function',
      function: {
        name: 'query_courses',
        description: '查询本学期课程名录（课程号、教师、学分、属性、考试方式）。「成绩分成」「成绩构成」「平时/期末/实验占比」等问题优先查询此工具的 examWay（教务考核方式原文），不要把占比理解为已获得的成绩。',
        parameters: {
          type: 'object',
          additionalProperties: false,
          properties: {
            query: { type: 'string', description: '课程名 / 教师关键字' },
            limit: { type: 'integer', description: '最多返回多少条，默认 40' }
          }
        }
      }
    },
    {
      type: 'function',
      function: {
        name: 'query_check',
        description: '检查本地数据完整性：登录态、数据条数、上次同步时间、同步失败项。',
        parameters: {
          type: 'object',
          additionalProperties: false,
          properties: {
            strict: { type: 'boolean', description: '严格模式：任何注意项都算失败' }
          }
        }
      }
    },
    {
      type: 'function',
      function: {
        name: 'propose_add_course',
        description:
          '在对话中生成「新增课程 / 补课 / 实验课」确认卡片，由用户点击确认后写入本地课表。支持按日期或周次+星期、按大节/小节或 HH:mm 起止时间（连续两小节如 1-2/3-4 节请传 combine_section）。',
        parameters: {
          type: 'object',
          additionalProperties: false,
          required: ['course_name'],
          properties: {
            course_name: { type: 'string', description: '课程名称（必填）' },
            date: { type: 'string', description: '具体上课日期 YYYY-MM-DD（与 week/day 二选一）' },
            week: { type: 'integer', description: '教学周 1..26' },
            weeks: {
              type: 'array',
              items: { type: 'integer' },
              description: '多周批量添加时的教学周数组，如 [14, 15]'
            },
            day: { type: 'integer', description: '星期几 1=周一..7=周日' },
            combine_section: { type: 'integer', description: '第几大节 1..6（常规 2 小节大课优先使用）' },
            base_section: { type: 'integer', description: '起始小节 1..12（单小节或跨 3 小节时使用）' },
            base_span: { type: 'integer', description: '连续小节数 1..4，默认 2' },
            start_time: { type: 'string', description: '开始时间 HH:mm（可选）' },
            end_time: { type: 'string', description: '结束时间 HH:mm（可选）' },
            location: { type: 'string', description: '上课教室/地点，未知可留空' },
            teacher: { type: 'string', description: '任课教师，未知可留空' },
            category: { type: 'string', description: 'custom 或 lab，默认 custom' },
            note: { type: 'string', description: '备注说明，可选' }
          }
        }
      }
    },
    {
      type: 'function',
      function: {
        name: 'propose_move_course',
        description:
          '在对话中生成「调课 / 跨周调课 / 换教室」确认卡片。调用前必须先用 query_timetable 查到原课程信息与 cellId。',
        parameters: {
          type: 'object',
          additionalProperties: false,
          required: ['course_name'],
          properties: {
            course_name: { type: 'string', description: '原课程名称（必填）' },
            source_cell_id: { type: 'string', description: '原课程 cellId（推荐）' },
            source_date: { type: 'string', description: '原课日期 YYYY-MM-DD，可选' },
            source_week: { type: 'integer', description: '原课所在教学周 1..26' },
            source_day: { type: 'integer', description: '原课星期 1..7' },
            source_combine_section: { type: 'integer', description: '原课第几大节 1..6' },
            target_date: { type: 'string', description: '调整后日期 YYYY-MM-DD' },
            target_week: { type: 'integer', description: '调整后教学周 1..26' },
            target_day: { type: 'integer', description: '调整后星期 1..7' },
            target_combine_section: { type: 'integer', description: '调整后第几大节 1..6' },
            target_base_section: { type: 'integer', description: '调整后精确小节 1..12' },
            target_start_time: { type: 'string', description: '调整后开始时间 HH:mm，可选' },
            location: { type: 'string', description: '调整后教室，未变更可留空' },
            teacher: { type: 'string', description: '调整后教师，未变更可留空' },
            note: { type: 'string', description: '调课备注，可选' }
          }
        }
      }
    },
    {
      type: 'function',
      function: {
        name: 'propose_delete_or_restore_course',
        description:
          '在对话中生成「删除自定义课 / 取消某周排课（停课）/ 还原已调课或已停课」确认卡片。调用前必须先用 query_timetable 查出目标课程。',
        parameters: {
          type: 'object',
          additionalProperties: false,
          required: ['action', 'course_name'],
          properties: {
            action: {
              type: 'string',
              description: 'delete_custom | cancel_scheduled | restore_reschedule | restore_cancelled'
            },
            course_name: { type: 'string', description: '课程名称' },
            target_id: { type: 'string', description: '目标记录 ID（customCourseId / cellId / rescheduleId / cancelledId）' },
            date: { type: 'string', description: '目标日期 YYYY-MM-DD，可选' },
            week: { type: 'integer', description: '目标教学周 1..26' },
            day: { type: 'integer', description: '目标星期 1..7，可选' },
            combine_section: { type: 'integer', description: '目标第几大节 1..6，可选' },
            reason: { type: 'string', description: '删除/停课原因备注，可选' }
          }
        }
      }
    }
  ];

  // 关闭「发送学籍」时直接摘掉工具定义：模型根本没有调用入口
  const definitions = options.sendProfile
    ? allDefinitions
    : allDefinitions.filter(item => item.function.name !== 'query_profile');

  function context() {
    const loggedIn = !!session.isLoggedIn.value;
    const hasCachedData = !!data.hasCachedData.value;
    let scoreFacts;
    return {
      loggedIn,
      readiness: readinessOf(loggedIn, hasCachedData),
      lastSyncText: data.lastSyncText.value,
      scores: data.scores.value,
      exams: data.exams.value,
      notices: data.notices.value,
      currentCourses: data.currentCourses.value,
      plan: data.plan.value,
      timetableCombine: data.timetableCombine.value,
      timetableBase: data.timetableBase.value,
      overlayScope: data.localOverlayScope?.value || '',
      timetableReschedules: data.timetableReschedules?.value || [],
      timetableCustomCourses: data.timetableCustomCourses?.value || [],
      timetableCancelledCourses: data.timetableCancelledCourses?.value || [],
      get scoreFacts() { return scoreFacts ??= factsFromScores(data.scores.value, session.userProfile); },
      get stats() { return this.scoreFacts.stats; },
      semester: semesterInfo(session)
    };
  }

  /** 同步执行（数据都在内存里）；未知工具 / 参数非法 → 抛错，由会话循环回填给模型 */
  function invoke(name, args = {}) {
    const ctx = context();
    const input = args && typeof args === 'object' ? args : {};

    switch (name) {
      case 'query_summary': {
        const day = weekdayOf(input.date || todayIso());
        const week = ctx.semester.week;
        const today = timetableData({ week }, ctx).days.find(item => item.day === day);
        const exams = examsData({ days: input.days, all: false }, ctx);
        return wrap(
          {
            profile: maskProfile(session.userProfile),
            semester: ctx.semester,
            stats: ctx.stats,
            date: input.date || todayIso(),
            weekday: day,
            coursesToday: today?.courses || [],
            upcomingExams: exams.exams
          },
          ctx
        );
      }
      case 'query_timetable': {
        const payload = timetableData(
          {
            week: input.week ? clampInt(input.week, 1, 26, ctx.semester.week || 1) : ctx.semester.week,
            base: !!input.base
          },
          ctx
        );
        const total = payload.days.reduce((sum, item) => sum + item.courses.length, 0);
        return wrap(payload, ctx, total);
      }
      case 'query_scores': {
        const payload = scoresData(input, ctx);
        return wrap(payload, ctx, payload.total);
      }
      case 'query_exams': {
        const payload = examsData(input, ctx);
        return wrap(payload, ctx, payload.total);
      }
      case 'query_plan': {
        const allGroups = ctx.plan?.groups || [];
        const matches = searchPlanCourses(allGroups, input.group);
        const progress = computeCreditsProgress(ctx.scores, allGroups, { planTotalCredits: ctx.plan?.totalRequiredCredits });
        const capped = limit(matches);
        const keyword = String(input.group || '').trim();
        let remainingCourseRows = MAX_TOOL_RECORDS;
        return wrap(
          {
            completionPercent: progress.completionPercent,
            earnedTotal: progress.earnedTotal,
            requiredTotal: progress.requiredTotal,
            groups: capped.records.map(({ group, courses }) => {
              const picked = keyword ? courses.slice(0, remainingCourseRows) : [];
              remainingCourseRows -= picked.length;
              return {
                name: group.name || '',
                property: group.property || '',
                requiredCredits: Number(group.requiredCredits) || 0,
                earnedCredits: Number(group.earnedCredits) || 0,
                requiredCourses: Number(group.requiredCourses) || 0,
                passedCourses: Number(group.passedCourses) || 0,
                ...(keyword ? {
                  courseCount: courses.length,
                  courses: picked.map(c => ({ name: c.name, code: c.code })),
                  coursesTruncated: picked.length < courses.length
                } : {})
              };
            }),
            total: capped.total,
            truncated: capped.truncated
          },
          ctx,
          capped.total
        );
      }
      case 'query_notices': {
        let list = [...(ctx.notices || [])];
        if (input.query) {
          const keyword = String(input.query).toLowerCase();
          list = list.filter(
            item =>
              String(item.title || '').toLowerCase().includes(keyword) ||
              String(item.content || '').toLowerCase().includes(keyword)
          );
        }
        const capped = limit(list, clampInt(input.limit, 1, 500, 10));
        return wrap(
          {
            notices: capped.records.map(item => ({
              title: item.title || '',
              content: String(item.content || '').slice(0, 400)
            })),
            total: capped.total,
            truncated: capped.truncated
          },
          ctx,
          capped.total
        );
      }
      case 'query_profile': {
        if (!options.sendProfile) {
          throw new Error('query_profile 已被关闭：设置页「发送学籍」未开启');
        }
        return wrap({ profile: maskProfile(session.userProfile) }, ctx);
      }
      case 'query_courses': {
        let list = [...(ctx.currentCourses || [])];
        if (input.query) {
          const keyword = String(input.query).toLowerCase();
          list = list.filter(
            item =>
              String(item.courseName || '').toLowerCase().includes(keyword) ||
              String(item.teacher || '').toLowerCase().includes(keyword)
          );
        }
        const capped = limit(list, clampInt(input.limit, 1, 500, MAX_TOOL_RECORDS));
        return wrap(
          {
            courses: capped.records.map(item => ({
              name: item.courseName || '',
              teacher: item.teacher || '',
              credit: Number(item.credit) || 0,
              property: item.property || '',
              examWay: item.examWay || '',
              timeAndPlace: item.timeAndPlace || ''
            })),
            total: capped.total,
            truncated: capped.truncated
          },
          ctx,
          capped.total
        );
      }
      case 'query_check': {
        const counted = dedupeScores(ctx.scores).filter(item => isCountedCourse(item.property));
        const issues = [];
        if (!ctx.loggedIn) issues.push('当前未登录，展示的是上次登录时的缓存');
        if (!ctx.lastSyncText || ctx.lastSyncText === '尚未同步') issues.push('尚未同步过任何数据');
        if (ctx.scores.length === 0) issues.push('本地没有成绩数据');
        if ((ctx.timetableCombine?.cells || []).length === 0) issues.push('本地没有课表数据');
        const payload = {
          loggedIn: ctx.loggedIn,
          offline: !ctx.loggedIn,
          lastSyncText: ctx.lastSyncText,
          readiness: ctx.readiness,
          counts: {
            scores: ctx.scores.length,
            countedCourses: counted.length,
            exams: ctx.exams.length,
            timetableCells: (ctx.timetableCombine?.cells || []).length,
            notices: ctx.notices.length,
            currentCourses: ctx.currentCourses.length,
            planGroups: ctx.plan?.groups?.length || 0
          },
          issues
        };
        if (input.strict && issues.length > 0) {
          payload.verdict = 'attention';
        } else {
          payload.verdict = issues.length > 0 ? 'notice' : 'ok';
        }
        return wrap(payload, ctx);
      }
      case 'propose_add_course': {
        return proposeAddCourse(input, ctx);
      }
      case 'propose_move_course': {
        return proposeMoveCourse(input, ctx);
      }
      case 'propose_delete_or_restore_course': {
        return proposeDeleteOrRestoreCourse(input, ctx);
      }
      default:
        throw new Error(`未知工具：${name}（可用：${definitions.map(d => d.function.name).join('、')}）`);
    }
  }

  return {
    definitions,
    invoke,
    names: definitions.map(item => item.function.name)
  };
}

function resolveDateToWeekDay(isoDate, fallbackWeek) {
  const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(String(isoDate || '').trim());
  if (!match) return null;
  const date = new Date(Number(match[1]), Number(match[2]) - 1, Number(match[3]));
  if (Number.isNaN(date.getTime())) return null;
  const day = date.getDay() || 7;
  const sem = semesterOn(date);
  if (sem?.startDate) {
    const [sy, sm, sd] = sem.startDate.split('-').map(Number);
    const start = new Date(sy, sm - 1, sd);
    const diffDays = Math.floor((date - start) / (24 * 60 * 60 * 1000));
    const week = clampInt(Math.floor(diffDays / 7) + 1, 1, sem.teachingWeeks || 26, fallbackWeek || 1);
    return { week, day };
  }
  return { week: fallbackWeek || 1, day };
}

function proposeAddCourse(input, ctx) {
  if (!ctx.overlayScope) throw new Error('请先刷新教务数据以确认本学期，再发起课表调整');
  const courseName = String(input.course_name || '').trim();
  if (!courseName) throw new Error('请提供课程名称 course_name');
  const resolved = input.date ? resolveDateToWeekDay(input.date, ctx.semester.week || 1) : null;
  const baseWeeks = Array.isArray(input.weeks) && input.weeks.length
    ? input.weeks.map(w => clampInt(w, 1, 26, ctx.semester.week || 1))
    : [clampInt(input.week ?? resolved?.week ?? ctx.semester.week ?? 1, 1, 26, 1)];
  const day = clampInt(input.day ?? resolved?.day ?? 1, 1, 7, 1);

  let timeMode = 'slot';
  let slotType = 'combine';
  let slotPeriod = 1;
  let slotSpan = 1;
  let startTime = String(input.start_time || '').trim();
  let endTime = String(input.end_time || '').trim();

  if (input.combine_section) {
    slotType = 'combine';
    slotPeriod = clampInt(input.combine_section, 1, 6, 1);
  } else if (input.base_section) {
    const bs = clampInt(input.base_section, 1, 12, 1);
    const span = clampInt(input.base_span, 1, 4, 2);
    if (bs % 2 === 1 && span === 2) {
      slotType = 'combine';
      slotPeriod = Math.ceil(bs / 2);
    } else {
      slotType = 'base';
      slotPeriod = bs;
      slotSpan = span;
    }
  } else if (startTime) {
    if (endTime) {
      timeMode = 'custom';
      const anchor = resolveCustomTimeAnchor(startTime, endTime);
      slotType = 'combine';
      slotPeriod = anchor.combineSection;
    } else {
      const anchor = resolveCustomTimeAnchor(startTime, startTime);
      slotType = 'combine';
      slotPeriod = anchor.combineSection;
    }
  }

  const entries = [...new Set(baseWeeks)].map(w => normalizeCustomCourse({
    courseName,
    category: input.category === 'lab' ? 'lab' : 'custom',
    week: w,
    day,
    timeMode,
    slotType,
    slotPeriod,
    slotSpan,
    startTime,
    endTime,
    location: String(input.location || '').trim(),
    teacher: String(input.teacher || '').trim(),
    note: String(input.note || '').trim()
  }));

  const first = entries[0];
  const weekLabel = entries.length > 1
    ? `第 ${entries.map(e => e.week).join(', ')} 周`
    : `第 ${first.week} 周`;
  const slotLabel = timeMode === 'custom'
    ? `${startTime}-${endTime}`
    : formatDaySectionLabel(day, slotPeriod, slotType);

  const proposal = {
    overlayScope: ctx.overlayScope,
    id: `prop_add_${Date.now()}_${Math.random().toString(36).slice(2, 6)}`,
    type: 'add_course',
    status: 'pending',
    title: `新增${first.category === 'lab' ? '实验课' : '课程'}：${courseName}`,
    summary: `${weekLabel} · ${slotLabel}${first.location ? ` · ${first.location}` : ''}`,
    entries
  };

  return {
    ...wrap({ ok: true, proposalId: proposal.id, summary: proposal.summary, status: 'awaiting_user_confirmation' }, ctx),
    _proposal: proposal
  };
}

function proposeMoveCourse(input, ctx) {
  if (!ctx.overlayScope) throw new Error('请先刷新教务数据以确认本学期，再发起课表调整');
  const courseName = String(input.course_name || '').trim();
  if (!courseName) throw new Error('请提供原课程名称 course_name');
  const srcResolved = input.source_date ? resolveDateToWeekDay(input.source_date, ctx.semester.week || 1) : null;
  const sourceWeek = clampInt(input.source_week ?? srcResolved?.week ?? ctx.semester.week ?? 1, 1, 26, 1);

  const rawCells = ctx.timetableCombine?.cells || [];
  let matchedCell = null;
  if (input.source_cell_id) {
    matchedCell = rawCells.find(c => c && c.id === input.source_cell_id);
  }
  if (!matchedCell) {
    matchedCell = rawCells.find(c =>
      c &&
      String(c.courseName || '').includes(courseName) &&
      (!input.source_day || Number(c.day) === Number(input.source_day)) &&
      (!input.source_combine_section || Number(c.sectionIndex) === Number(input.source_combine_section)) &&
      isCourseActiveInWeek(c, sourceWeek)
    );
  }
  if (!matchedCell) {
    throw new Error(`未在第 ${sourceWeek} 周课表中找到「${courseName}」，请先调用 query_timetable 确认`);
  }

  const tgtResolved = input.target_date ? resolveDateToWeekDay(input.target_date, sourceWeek) : null;
  const targetWeek = clampInt(input.target_week ?? tgtResolved?.week ?? sourceWeek, 1, 26, sourceWeek);
  const targetDay = clampInt(input.target_day ?? tgtResolved?.day ?? matchedCell.day, 1, 7, matchedCell.day);
  let targetMode = 'combine';
  let targetCombineSection = clampInt(input.target_combine_section ?? matchedCell.sectionIndex, 1, 6, 1);
  let targetBaseSection = (targetCombineSection - 1) * 2 + 1;

  if (input.target_base_section) {
    targetMode = 'base';
    targetBaseSection = clampInt(input.target_base_section, 1, 12, 1);
    targetCombineSection = Math.ceil(targetBaseSection / 2);
  } else if (input.target_start_time && !input.target_combine_section) {
    const anchor = resolveCustomTimeAnchor(input.target_start_time, input.target_start_time);
    targetCombineSection = anchor.combineSection;
    targetBaseSection = anchor.baseSection;
  }

  const sourceMatch = buildRescheduleSourceMatch(matchedCell, 'combine');
  const record = normalizeTimetableReschedule({
    week: sourceWeek,
    targetWeek,
    sourceMatch,
    targetDay,
    targetSectionMode: targetMode,
    targetCombineSection,
    targetBaseSection,
    location: input.location !== undefined ? String(input.location).trim() : (matchedCell.location || ''),
    teacher: input.teacher !== undefined ? String(input.teacher).trim() : (matchedCell.teacher || ''),
    note: String(input.note || '').trim()
  });

  const targetSlotLabel = formatDaySectionLabel(
    record.targetDay,
    targetMode === 'base' ? record.targetBaseSection : record.targetCombineSection,
    targetMode
  );
  const weekDesc = targetWeek !== sourceWeek ? `第 ${sourceWeek}→${targetWeek} 周` : `第 ${sourceWeek} 周`;
  const proposal = {
    overlayScope: ctx.overlayScope,
    id: `prop_move_${Date.now()}_${Math.random().toString(36).slice(2, 6)}`,
    type: 'move_course',
    status: 'pending',
    title: `调课：${sourceMatch.courseName}`,
    summary: `${weekDesc} · 调至 ${targetSlotLabel}${record.location ? ` · ${record.location}` : ''}`,
    record
  };

  return {
    ...wrap({ ok: true, proposalId: proposal.id, summary: proposal.summary, status: 'awaiting_user_confirmation' }, ctx),
    _proposal: proposal
  };
}

function proposeDeleteOrRestoreCourse(input, ctx) {
  if (!ctx.overlayScope) throw new Error('请先刷新教务数据以确认本学期，再发起课表调整');
  const action = String(input.action || '').trim();
  const courseName = String(input.course_name || '').trim();
  if (!action || !courseName) throw new Error('请提供 action 与 course_name');
  const resolved = input.date ? resolveDateToWeekDay(input.date, ctx.semester.week || 1) : null;
  const week = clampInt(input.week ?? resolved?.week ?? ctx.semester.week ?? 1, 1, 26, 1);

  if (action === 'delete_custom') {
    const custom = (ctx.timetableCustomCourses || []).find(c =>
      (input.target_id && c.id === input.target_id) ||
      (c.courseName.includes(courseName) && Number(c.week) === week)
    );
    if (!custom) throw new Error(`未找到自定义课程「${courseName}」`);
    const proposal = {
      overlayScope: ctx.overlayScope,
      id: `prop_del_${Date.now()}_${Math.random().toString(36).slice(2, 6)}`,
      type: 'delete_or_restore',
      action,
      status: 'pending',
      title: `删除自定义课程：${custom.courseName}`,
      summary: `第 ${custom.week} 周 · ${formatDaySectionLabel(custom.day, custom.slotPeriod, custom.slotType)}`,
      targetId: custom.id
    };
    return { ...wrap({ ok: true, proposalId: proposal.id, summary: proposal.summary, status: 'awaiting_user_confirmation' }, ctx), _proposal: proposal };
  }

  if (action === 'restore_reschedule') {
    const rec = (ctx.timetableReschedules || []).find(r =>
      (input.target_id && r.id === input.target_id) ||
      (r.sourceMatch?.courseName?.includes(courseName) && Number(r.week) === week)
    );
    if (!rec) throw new Error(`未找到第 ${week} 周「${courseName}」的调课记录`);
    const proposal = {
      overlayScope: ctx.overlayScope,
      id: `prop_rest_${Date.now()}_${Math.random().toString(36).slice(2, 6)}`,
      type: 'delete_or_restore',
      action,
      status: 'pending',
      title: `还原调课：${rec.sourceMatch.courseName}`,
      summary: `第 ${rec.week} 周调课记录将被还原为原排课`,
      targetId: rec.id
    };
    return { ...wrap({ ok: true, proposalId: proposal.id, summary: proposal.summary, status: 'awaiting_user_confirmation' }, ctx), _proposal: proposal };
  }

  if (action === 'restore_cancelled') {
    const rec = (ctx.timetableCancelledCourses || []).find(c =>
      (input.target_id && c.id === input.target_id) ||
      (c.sourceMatch?.courseName?.includes(courseName) && Number(c.week) === week)
    );
    if (!rec) throw new Error(`未找到第 ${week} 周「${courseName}」的停课记录`);
    const proposal = {
      overlayScope: ctx.overlayScope,
      id: `prop_uncancel_${Date.now()}_${Math.random().toString(36).slice(2, 6)}`,
      type: 'delete_or_restore',
      action,
      status: 'pending',
      title: `恢复已停课课程：${rec.sourceMatch.courseName}`,
      summary: `第 ${rec.week} 周 · ${formatDaySectionLabel(rec.sourceMatch.originDay, rec.sourceMatch.originCombineSection, 'combine')}`,
      targetId: rec.id
    };
    return { ...wrap({ ok: true, proposalId: proposal.id, summary: proposal.summary, status: 'awaiting_user_confirmation' }, ctx), _proposal: proposal };
  }

  if (action === 'cancel_scheduled') {
    const rawCells = ctx.timetableCombine?.cells || [];
    const matchedCell = rawCells.find(c =>
      c &&
      ((input.target_id && c.id === input.target_id) ||
        (String(c.courseName || '').includes(courseName) &&
          (!input.day || Number(c.day) === Number(input.day)) &&
          (!input.combine_section || Number(c.sectionIndex) === Number(input.combine_section)) &&
          isCourseActiveInWeek(c, week)))
    );
    if (!matchedCell) throw new Error(`未在第 ${week} 周找到排课「${courseName}」`);
    const record = normalizeCancelledCourse({
      week,
      sourceMatch: buildRescheduleSourceMatch(matchedCell, 'combine'),
      reason: String(input.reason || '停课').trim()
    });
    const proposal = {
      overlayScope: ctx.overlayScope,
      id: `prop_cancel_${Date.now()}_${Math.random().toString(36).slice(2, 6)}`,
      type: 'delete_or_restore',
      action,
      status: 'pending',
      title: `停课：${matchedCell.courseName}`,
      summary: `第 ${week} 周 · ${formatDaySectionLabel(matchedCell.day, matchedCell.sectionIndex, 'combine')}${record.reason ? ` (${record.reason})` : ''}`,
      record
    };
    return { ...wrap({ ok: true, proposalId: proposal.id, summary: proposal.summary, status: 'awaiting_user_confirmation' }, ctx), _proposal: proposal };
  }

  throw new Error(`不支持的操作类型：${action}`);
}

export function applyTimetableProposal(proposal, academicData) {
  if (!proposal || !academicData) return false;
  if (!academicData.localOverlayScope?.value || proposal.overlayScope !== academicData.localOverlayScope.value) return false;
  if (proposal.type === 'add_course' && Array.isArray(proposal.entries)) {
    for (const entry of proposal.entries) {
      academicData.upsertCustomCourse(entry);
    }
    return true;
  }
  if (proposal.type === 'move_course' && proposal.record) {
    academicData.upsertTimetableReschedule(proposal.record);
    return true;
  }
  if (proposal.type === 'delete_or_restore') {
    if (proposal.action === 'delete_custom' && proposal.targetId) {
      academicData.removeCustomCourse(proposal.targetId);
      return true;
    }
    if (proposal.action === 'restore_reschedule' && proposal.targetId) {
      academicData.removeTimetableReschedule(proposal.targetId);
      return true;
    }
    if (proposal.action === 'restore_cancelled' && proposal.targetId) {
      academicData.removeTimetableCancelledCourse(proposal.targetId);
      return true;
    }
    if (proposal.action === 'cancel_scheduled' && proposal.record) {
      academicData.addTimetableCancelledCourse(proposal.record);
      return true;
    }
  }
  return false;
}
