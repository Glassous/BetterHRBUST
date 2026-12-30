/**
 * 教务数据集中层（全量加载 + 本地持久化）
 *
 * 策略（与用户约定一致）：
 * 1. 登录成功后一次性全量拉取（上下文 / 档案 / 校历 / 课表 / 成绩 / 考试 / 培养方案 / 公告）并持久化到本地存储；
 * 2. 之后进入任何页面只读本地缓存，不再自动联网；
 * 3. 仅在【每天首次打开】与【用户手动刷新】两种情况下触网；
 * 4. 手动刷新时若会话已失效，则要求用户重新登录（交由 useSession 的节流判定处理）。
 */

import { semesterOn } from '@/utils/schoolCalendar.js';
import { ref, reactive, computed } from 'vue';
import { academicApi } from '@/services/academic/api.js';
import { useSession } from '@/composables/useSession.js';
import { profileStatusFields } from '@/utils/profileStatus.js';
import { registerDataCacheCleaner, clearRegisteredDataCaches } from '@/composables/dataCacheBridge.js';
import { verifiedOfficialScope, schoolDateKey, officialJournalRevision, advanceOfficialJournal, diffOfficialRows, usableJournal, localScheduleNotes } from '@/utils/officialScheduleChanges.js';
import { registerCourseColors } from '@/utils/courseColors.js';
import { splitCourseCellFields } from '@/utils/courseCell.js';
import {
  normalizeCancelledCourse,
  normalizeCustomCourse,
  normalizeTimetableReschedule
} from '@/utils/timetableOverrides.js';
import { storageGetItem, storageSetItem, storageRemoveItem } from '@/services/storage.js';

const CACHE_KEYS = {
  meta: 'better_hrbust_cache_sync_meta',
  scores: 'better_hrbust_cache_scores',
  yearOptions: 'better_hrbust_cache_score_years',
  plan: 'better_hrbust_cache_program_plan',
  timetableCombine: 'better_hrbust_cache_timetable',
  timetableBase: 'better_hrbust_cache_timetable_base',
  officialChanges: 'better_hrbust_cache_official_changes_v1',
  timetableReschedules: 'better_hrbust_cache_timetable_reschedules',
  timetableCustomCourses: 'better_hrbust_cache_timetable_custom',
  timetableCancelledCourses: 'better_hrbust_cache_timetable_cancelled',
  exams: 'better_hrbust_cache_exams',
  notices: 'better_hrbust_cache_notices',
  noticeWeeks: 'better_hrbust_cache_notices_weeks',
  currentCourses: 'better_hrbust_cache_current_courses'
};

function todayKey() {
  const d = new Date();
  const m = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  return `${d.getFullYear()}-${m}-${day}`;
}

function readJson(key, fallback) {
  try {
    const raw = storageGetItem(key);
    if (!raw) return fallback;
    const parsed = JSON.parse(raw);
    return parsed === null || parsed === undefined ? fallback : parsed;
  } catch {
    return fallback;
  }
}

function writeJson(key, value) {
  try {
    storageSetItem(key, JSON.stringify(value));
  } catch {
    // 存储配额不足时静默忽略，不影响内存态
  }
}

/**
 * 修复历史缓存中的课表单元格。
 *
 * 旧解析器按固定行号读取「地点/教师/周次/学时类型」，遇到没有教师行的课程
 * （军训、体育等）会整体错位，把学时类型当成周次 —— 周次判断因此失效，
 * 已结束的课程在后续教学周仍显示为正常颜色。
 * rawLines 一直随缓存持久化，这里按内容重算字段，无需等待下一次全量同步。
 */
function normalizeTimetable(cached) {
  const data = cached && Array.isArray(cached.cells) ? cached : { cells: [], unarranged: [] };
  return {
    ...data,
    cells: data.cells.map(cell => {
      if (!cell || !Array.isArray(cell.rawLines) || cell.rawLines.length < 2) return cell;
      return { ...cell, ...splitCourseCellFields(cell.rawLines) };
    })
  };
}

/** 历史版本曾用当天日期伪造公告日期（源页面并无该信息）：读取缓存时统一清除 */
function sanitizeNotices(list) {
  if (!Array.isArray(list) || !list.some(n => n && n.date)) return list;
  return list.map(n => (n && n.date ? { ...n, date: '' } : n));
}

// ---------------- 单例状态 ----------------

const scores = ref([]);
const yearOptions = ref([]);
const plan = ref({ groups: [] });
const timetableCombine = ref({ cells: [], unarranged: [] });
const timetableBase = ref({ cells: [], unarranged: [] });
const officialJournal = ref(null);
const officialDate = ref(schoolDateKey());
const officialChangesReadError = ref('');
function refreshOfficialScheduleClock() {
  officialDate.value = schoolDateKey();
}
function officialCalendarLabel() {
  return semesterOn(new Date(officialDate.value + 'T12:00:00'))?.label || '';
}
function persistOfficialJournal(journal) {
  try {
    const value = JSON.stringify(journal);
    storageSetItem(CACHE_KEYS.officialChanges, value);
    if (storageGetItem(CACHE_KEYS.officialChanges) !== value) return false;
    officialJournal.value = journal;
    return true;
  } catch {
    return false;
  }
}
const timetableReschedules = ref([]);
const timetableCustomCourses = ref([]);
const timetableCancelledCourses = ref([]);
const exams = ref([]);
const notices = ref([]);
const currentCourses = ref([]);
const syncMeta = reactive({
  lastSyncAt: 0,
  lastSyncDate: '',
  lastError: ''
});

let cacheGeneration = 0;
const syncing = ref(false);
const syncError = ref('');

function loadCache() {
  scores.value = readJson(CACHE_KEYS.scores, []);
  yearOptions.value = readJson(CACHE_KEYS.yearOptions, []);
  plan.value = readJson(CACHE_KEYS.plan, { groups: [] }) || { groups: [] };
  timetableCombine.value = normalizeTimetable(readJson(CACHE_KEYS.timetableCombine, { cells: [], unarranged: [] }));
  timetableBase.value = normalizeTimetable(readJson(CACHE_KEYS.timetableBase, { cells: [], unarranged: [] }));
  officialJournal.value = readJson(CACHE_KEYS.officialChanges, null);
  const rawReschedules = readJson(CACHE_KEYS.timetableReschedules, []);
  timetableReschedules.value = Array.isArray(rawReschedules)
    ? rawReschedules.filter(Boolean).map(normalizeTimetableReschedule)
    : [];
  const rawCustomCourses = readJson(CACHE_KEYS.timetableCustomCourses, []);
  timetableCustomCourses.value = Array.isArray(rawCustomCourses)
    ? rawCustomCourses.filter(Boolean).map(normalizeCustomCourse)
    : [];
  const rawCancelled = readJson(CACHE_KEYS.timetableCancelledCourses, []);
  timetableCancelledCourses.value = Array.isArray(rawCancelled)
    ? rawCancelled.filter(Boolean).map(normalizeCancelledCourse)
    : [];
  exams.value = readJson(CACHE_KEYS.exams, []);
  notices.value = sanitizeNotices(readJson(CACHE_KEYS.notices, []));
  currentCourses.value = readJson(CACHE_KEYS.currentCourses, []);

  const meta = readJson(CACHE_KEYS.meta, null);
  if (meta) {
    syncMeta.lastSyncAt = meta.lastSyncAt || 0;
    syncMeta.lastSyncDate = meta.lastSyncDate || '';
    syncMeta.lastError = meta.lastError || '';
  }

  // 为缓存中的全部课程注册色相槽位：保证每门课颜色唯一，且课表/概览等页面取色一致
  registerCourseColors(timetableCombine.value.cells);
  registerCourseColors(timetableBase.value.cells);
  registerCourseColors(timetableCustomCourses.value);
}

loadCache();

// Only expose a verified current scope; never show the last student's or last term's changes.
const currentJournal = computed(() => {
  const { studentId, studentNumber, currentSemester } = useSession();
  const journal = officialJournal.value;
  if (!usableJournal(journal)) return null;
  const label = officialCalendarLabel();
  const samePeriod = label ? journal.calendarLabel === label : journal.date === officialDate.value;
  if (!samePeriod) return null;
  const scope = verifiedOfficialScope(studentNumber.value, studentId.value, currentSemester.yearId, currentSemester.termId, label);
  if (scope) return journal.scope === scope ? journal : null;
  return !currentSemester.yearId && !currentSemester.termId &&
    journal.account === studentNumber.value && journal.sid === studentId.value ? journal : null;
});
const officialChanges = computed(() => {
  const journal = currentJournal.value;
  return journal ? diffOfficialRows(journal.reference, journal.latest).map(change => ({
    ...change, notes: localScheduleNotes(change, timetableReschedules.value, timetableCancelledCourses.value)
  })) : [];
});
const officialChangesRead = computed(() => !!currentJournal.value?.read);
const officialChangesRevision = computed(() => officialJournalRevision(currentJournal.value));
function setChangesRead(read, revision) {
  refreshOfficialScheduleClock();
  const journal = currentJournal.value;
  if (!journal || revision !== officialJournalRevision(journal)) {
    officialChangesReadError.value = '课表变更已有更新，请重新查看后确认';
    return false;
  }
  if (!persistOfficialJournal({ ...journal, read: !!read })) {
    officialChangesReadError.value = '已读状态未保存，请重试';
    return false;
  }
  officialChangesReadError.value = '';
  return true;
}

function persistMeta() {
  writeJson(CACHE_KEYS.meta, {
    lastSyncAt: syncMeta.lastSyncAt,
    lastSyncDate: syncMeta.lastSyncDate,
    lastError: syncMeta.lastError
  });
}

/** 是否已有可用的本地数据 */
const hasCachedData = computed(() => {
  return (
    scores.value.length > 0 ||
    (plan.value?.groups?.length || 0) > 0 ||
    (timetableCombine.value?.cells?.length || 0) > 0 ||
    exams.value.length > 0
  );
});

/** 今天是否尚未做过全量同步 */
const needsDailySync = computed(() => syncMeta.lastSyncDate !== todayKey());

/** 上次同步时间的人类可读文本 */
const lastSyncText = computed(() => {
  if (!syncMeta.lastSyncAt) return '尚未同步';
  const d = new Date(syncMeta.lastSyncAt);
  const pad = n => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}`;
});

function isSessionExpiredError(err) {
  return !!(err && (err.isSessionExpired || err.status === 401));
}

/**
 * 执行一次全量同步（并发）
 * @returns {Promise<{ success: boolean, expired: boolean, message?: string }>}
 */
async function syncAll({ markManual = false } = {}) {
  const { studentId, studentNumber, currentSemester, currentWeek, semesterTeachingWeeks, calendarWeekCountKnown, isLoggedIn, userProfile, markSessionExpired, resetProfile } =
    useSession();

  if (!isLoggedIn.value) {
    // 手动刷新时未登录 → 要求重新登录（无条件提示）
    if (markManual) markSessionExpired({ manual: true });
    return { success: false, expired: true, message: '当前未登录，请重新登录后再刷新数据' };
  }
  if (syncing.value) {
    return { success: false, expired: false, message: '正在同步中，请稍候' };
  }

  syncing.value = true;
  syncError.value = '';
  const generation = cacheGeneration;
  const account = studentNumber.value;
  const expectedStudentId = studentId.value;
  const isCurrent = () => generation === cacheGeneration && account === studentNumber.value && isLoggedIn.value;

  let expired = false;
  const failures = [];
  const applyResults = [];
  const accountChanged = () => {
    clearRegisteredDataCaches();
    resetProfile();
    studentId.value = '';
    markSessionExpired({ manual: markManual });
    return { success: false, expired: true, message: '教务会话账号已变化，请重新登录' };
  };

  try {
    let profile;
    try {
      profile = await academicApi.getPersonalInfo();
    } catch (error) {
      if (!isCurrent()) return { success: false, expired: false, message: '账号已切换，旧同步结果已丢弃' };
      if (isSessionExpiredError(error)) {
        markSessionExpired({ manual: markManual });
        return { success: false, expired: true, message: '会话已失效，请重新登录' };
      }
      syncError.value = `无法验证教务账号：${error.message}`;
      return { success: false, expired: false, message: syncError.value };
    }
    if (!isCurrent()) return { success: false, expired: false, message: '账号已切换，旧同步结果已丢弃' };
    if (String(profile.studentNumber || '').trim() !== account) return accountChanged();

    // 先取上下文：内部学生 ID 与当前学年学期是课表请求的必要参数
    let verifiedSid = '';
    let yearId = '';
    let termId = '';
    try {
      const ctx = await academicApi.getStudentContext();
      if (!isCurrent()) return { success: false, expired: false, message: '账号已切换，旧同步结果已丢弃' };
      if (expectedStudentId && ctx.studentId && ctx.studentId !== expectedStudentId) return accountChanged();
      verifiedSid = ctx.studentId || '';
      if (verifiedSid) studentId.value = verifiedSid;
      yearId = ctx.year || '';
      termId = ctx.term || '';
      if (ctx.courses) {
        applyResults.push(() => {
          currentCourses.value = ctx.courses;
          writeJson(CACHE_KEYS.currentCourses, currentCourses.value);
        });
      } else if (ctx.studentId) {
        failures.push('本学期课程：教务未返回课程名录');
      }
    } catch (err) {
      if (!isCurrent()) return { success: false, expired: false, message: '账号已切换，旧同步结果已丢弃' };
      failures.push(isSessionExpiredError(err) ? '上下文：教务拒绝访问该接口' : `上下文：${err.message}`);
    }

    // 课表只使用本轮确认的完整学期，避免换学期时用旧参数覆写缓存。
    currentSemester.yearId = yearId;
    currentSemester.termId = termId;
    const sid = studentId.value;
    applyResults.push(() => {
      Object.assign(userProfile, profile, profileStatusFields(profile), { internalId: sid });
      writeJson('better_hrbust_cached_profile', { ...userProfile });
    });
    if (!yearId || !termId) {
      failures.push('课表：未获取到当前学年学期，已跳过本次课表同步');
    }

    const run = async (label, fn, apply) => {
      try {
        const res = await fn();
        if (!isCurrent()) return false;
        applyResults.push(() => apply(res));
        return true;
      } catch (err) {
        if (!isCurrent()) return false;
        if (isSessionExpiredError(err)) {
          expired = true;
          failures.push(`${label}：教务拒绝访问该接口`);
          return false;
        }
        failures.push(`${label}：${err.message}`);
        return false;
      }
    };

    const tasks = [
      run(
        '成绩',
        () => academicApi.getScores(),
        res => {
          scores.value = res.scores || [];
          yearOptions.value = res.yearOptions || [];
          writeJson(CACHE_KEYS.scores, scores.value);
          writeJson(CACHE_KEYS.yearOptions, yearOptions.value);
        }
      ),
      run(
        '培养方案',
        () => academicApi.getCurriculumPlan({ studentId: sid }),
        res => {
          plan.value = res || { groups: [] };
          writeJson(CACHE_KEYS.plan, plan.value);
        }
      ),
      run(
        '考试',
        () => academicApi.getExams(),
        res => {
          exams.value = Array.isArray(res) ? res : [];
          writeJson(CACHE_KEYS.exams, exams.value);
        }
      ),
      run(
        '公告',
        // 全量同步应查询教务当前周；带 week 参数会把此前浏览的周次误作当前周。
        () => academicApi.getCalendarInfo(),
        res => {
          // 学期总周数来自校历（shared 校历数据）；旧导航的 26 不作为当前教学周上限
          if (res.teachingWeeks) {
            semesterTeachingWeeks.value = res.teachingWeeks;
            calendarWeekCountKnown.value = true;
          }
          if (res.currentWeek >= 1 && res.currentWeek <= semesterTeachingWeeks.value) currentWeek.value = res.currentWeek;
          if (res.semesterName) currentSemester.name = res.semesterName;
          notices.value = res.notices || [];
          writeJson(CACHE_KEYS.notices, notices.value);
        }
      )
    ];

    // 课表：大节 (COMBINE) 与小节 (BASE) 各缓存一份，供课表页切换视图时离线使用
    let combineResponse, baseResponse;
    if (sid && yearId && termId) {
      tasks.push(
        run(
          '课表(大节)',
          () => academicApi.getTimetable({ studentId: sid, yearId, termId, sectionType: 'COMBINE' }),
          res => {
            combineResponse = res;
            timetableCombine.value = { cells: res.cells || [], unarranged: res.unarranged || [] };
            registerCourseColors(timetableCombine.value.cells);
            writeJson(CACHE_KEYS.timetableCombine, timetableCombine.value);
          }
        )
      );
      tasks.push(
        run(
          '课表(小节)',
          () => academicApi.getTimetable({ studentId: sid, yearId, termId, sectionType: 'BASE' }),
          res => {
            baseResponse = res;
            timetableBase.value = { cells: res.cells || [], unarranged: res.unarranged || [] };
            registerCourseColors(timetableBase.value.cells);
            writeJson(CACHE_KEYS.timetableBase, timetableBase.value);
          }
        )
      );
    }

    await Promise.allSettled(tasks);
    if (!isCurrent()) return { success: false, expired: false, message: '账号已切换，旧同步结果已丢弃' };

    if (expired) {
      try {
        const confirmed = await academicApi.getPersonalInfo();
        if (!isCurrent()) return { success: false, expired: false, message: '账号已切换，旧同步结果已丢弃' };
        if (confirmed.studentNumber !== account) return accountChanged();
      } catch (error) {
        if (!isCurrent()) return { success: false, expired: false, message: '账号已切换，旧同步结果已丢弃' };
        if (isSessionExpiredError(error)) {
          markSessionExpired({ manual: markManual });
          return { success: false, expired: true, message: '会话已失效，请重新登录' };
        }
        failures.push(`会话复核：${error.message}`);
        syncError.value = failures.join('；');
        return { success: false, expired: false, message: syncError.value };
      }
    }

    for (const apply of applyResults) apply();
    if (!failures.length && verifiedSid && combineResponse?.completeGrid && baseResponse?.completeGrid &&
        Array.isArray(combineResponse.cells) && Array.isArray(baseResponse.cells) &&
        Boolean(combineResponse.cells.length) === Boolean(baseResponse.cells.length)) {
      refreshOfficialScheduleClock();
      const label = officialCalendarLabel();
      const scope = verifiedOfficialScope(account, verifiedSid, yearId, termId, label);
      const journal = advanceOfficialJournal(officialJournal.value, scope, combineResponse.cells);
      if (scope && usableJournal(journal)) {
        // An unchanged successful pair must also establish today's date outside a known calendar.
        const next = {...journal, account, sid:verifiedSid, calendarLabel:label, date:officialDate.value};
        if (JSON.stringify(next) !== JSON.stringify(officialJournal.value)) {
          if (persistOfficialJournal(next)) officialChangesReadError.value = '';
          else officialChangesReadError.value = '课表变更记录未保存，下次同步可重试';
        }
      }
    }

    syncMeta.lastSyncAt = Date.now();
    syncMeta.lastSyncDate = todayKey();
    syncMeta.lastError = failures.join('；');
    syncError.value = syncMeta.lastError;
    persistMeta();

    return {
      success: failures.length === 0,
      expired: false,
      message: failures.length === 0 ? '数据已全部同步' : `部分数据同步失败：${failures.join('；')}`
    };
  } finally {
    // 同一代同步无论成功或早退均须复位；账号切换已重置状态，
    // 此时旧请求的 finally 不得解除新一轮同步的互斥保护。
    if (generation === cacheGeneration) syncing.value = false;
  }
}

/**
 * 每天首次打开时自动同步
 * @returns {Promise<{ skipped: boolean }>}
 */
async function ensureDailySync() {
  const { isLoggedIn } = useSession();
  if (!isLoggedIn.value) return { skipped: true };
  if (!needsDailySync.value) return { skipped: true };
  await syncAll({ markManual: false });
  return { skipped: false };
}

/**
 * 用户手动刷新（顶部工具栏 / 页面刷新按钮）
 * 会话失效时无条件要求重新登录
 */
async function refreshAll() {
  return syncAll({ markManual: true });
}

/**
 * 读取指定周次的公告（优先本地缓存，未命中时按需拉取一次）
 * @throws 网络失败时抛出原始错误，调用方据此区分「本周无公告」与「加载失败」；
 *         会话失效错误在抛出前已触发 markSessionExpired
 */
async function loadNoticesForWeek(week) {
  const generation = cacheGeneration;
  if (!week) return notices.value;
  const weekMap = readJson(CACHE_KEYS.noticeWeeks, {}) || {};
  const weekKey = String(week);
  // 已查询过的周次直接返回（含"该周确实无公告"的空结果，避免反复联网）
  if (Object.prototype.hasOwnProperty.call(weekMap, weekKey)) {
    return sanitizeNotices(weekMap[weekKey]);
  }
  try {
    const res = await academicApi.getCalendarInfo(week);
    if (generation !== cacheGeneration) return [];
    const list = res.notices || [];
    // 等待期间其他周次可能已写缓存；合并最新快照而非请求发起时的旧副本。
    const latestWeekMap = readJson(CACHE_KEYS.noticeWeeks, {}) || {};
    latestWeekMap[weekKey] = list;
    writeJson(CACHE_KEYS.noticeWeeks, latestWeekMap);
    return list;
  } catch (err) {
    if (generation === cacheGeneration && isSessionExpiredError(err)) {
      useSession().markSessionExpired({ manual: false });
    }
    throw err;
  }
}

function persistReschedules() {
  writeJson(CACHE_KEYS.timetableReschedules, timetableReschedules.value);
}

function persistCustomCourses() {
  writeJson(CACHE_KEYS.timetableCustomCourses, timetableCustomCourses.value);
}

function persistCancelledCourses() {
  writeJson(CACHE_KEYS.timetableCancelledCourses, timetableCancelledCourses.value);
}

/** 新增或更新一条单周临时调课记录 */
function upsertTimetableReschedule(raw) {
  const record = normalizeTimetableReschedule(raw);
  const idx = timetableReschedules.value.findIndex(item => item.id === record.id);
  if (idx >= 0) {
    const next = [...timetableReschedules.value];
    next[idx] = { ...record, createdAt: timetableReschedules.value[idx].createdAt || record.createdAt };
    timetableReschedules.value = next;
  } else {
    timetableReschedules.value = [...timetableReschedules.value, record];
  }
  persistReschedules();
  return record;
}

/** 还原（移除）一条单周临时调课记录 */
function removeTimetableReschedule(id) {
  if (!id) return;
  timetableReschedules.value = timetableReschedules.value.filter(item => item.id !== id);
  persistReschedules();
}

/** 新增或更新一条手动实验/自定义课程 */
function upsertCustomCourse(raw) {
  const record = normalizeCustomCourse(raw);
  const idx = timetableCustomCourses.value.findIndex(item => item.id === record.id);
  if (idx >= 0) {
    const next = [...timetableCustomCourses.value];
    next[idx] = { ...record, createdAt: timetableCustomCourses.value[idx].createdAt || record.createdAt };
    timetableCustomCourses.value = next;
  } else {
    timetableCustomCourses.value = [...timetableCustomCourses.value, record];
  }
  registerCourseColors(timetableCustomCourses.value);
  persistCustomCourses();
  return record;
}

/** 删除一条手动实验/自定义课程 */
function removeCustomCourse(id) {
  if (!id) return;
  timetableCustomCourses.value = timetableCustomCourses.value.filter(item => item.id !== id);
  persistCustomCourses();
}

/** 新增一条停课/取消排课记录 */
function addTimetableCancelledCourse(raw) {
  const record = normalizeCancelledCourse(raw);
  const exists = timetableCancelledCourses.value.some(
    item =>
      item.week === record.week &&
      item.sourceMatch?.courseName === record.sourceMatch?.courseName &&
      item.sourceMatch?.originDay === record.sourceMatch?.originDay &&
      item.sourceMatch?.originCombineSection === record.sourceMatch?.originCombineSection
  );
  if (!exists) {
    timetableCancelledCourses.value = [...timetableCancelledCourses.value, record];
    persistCancelledCourses();
  }
  return record;
}

/** 还原一条停课/取消排课记录 */
function removeTimetableCancelledCourse(id) {
  if (!id) return;
  timetableCancelledCourses.value = timetableCancelledCourses.value.filter(item => item.id !== id);
  persistCancelledCourses();
}

/** 清空全部本地数据缓存（退出登录 / 切换账号时调用） */
function clearDataCache({preserveOfficialSchedule = false} = {}) {
  ++cacheGeneration;
  if (!preserveOfficialSchedule) officialJournal.value = null;
  officialChangesReadError.value = '';
  syncing.value = false;
  Object.values(CACHE_KEYS).filter(key => !preserveOfficialSchedule || key !== CACHE_KEYS.officialChanges).forEach(key => {
    try {
      storageRemoveItem(key);
    } catch {
      // 忽略
    }
  });
  scores.value = [];
  yearOptions.value = [];
  plan.value = { groups: [] };
  timetableCombine.value = { cells: [], unarranged: [] };
  timetableBase.value = { cells: [], unarranged: [] };
  timetableReschedules.value = [];
  timetableCustomCourses.value = [];
  timetableCancelledCourses.value = [];
  exams.value = [];
  notices.value = [];
  currentCourses.value = [];
  syncMeta.lastSyncAt = 0;
  syncMeta.lastSyncDate = '';
  syncMeta.lastError = '';
  syncError.value = '';
}

// 供 useSession 在登出 / 切换账号时清理集中式数据缓存
registerDataCacheCleaner(clearDataCache);

export function useAcademicData() {
  return {
    // 数据态
    officialChanges, officialChangesRead, officialChangesRevision, officialChangesReadError, setChangesRead, refreshOfficialScheduleClock,
    scores,
    yearOptions,
    plan,
    timetableCombine,
    timetableBase,
    timetableReschedules,
    timetableCustomCourses,
    timetableCancelledCourses,
    exams,
    notices,
    currentCourses,
    hasCachedData,
    needsDailySync,
    lastSyncText,
    syncing,
    syncError,

    // 行为
    syncAll,
    ensureDailySync,
    refreshAll,
    loadNoticesForWeek,
    upsertTimetableReschedule,
    removeTimetableReschedule,
    upsertCustomCourse,
    removeCustomCourse,
    addTimetableCancelledCourse,
    removeTimetableCancelledCourse,
    clearDataCache
  };
}
