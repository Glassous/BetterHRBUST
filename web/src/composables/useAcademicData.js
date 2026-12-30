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
import { termScope, getOverlayScope, recordForScope, visibleOverrides, replaceScopedOverride, removeScopedOverride, legacyOverrideOwner, pendingLegacyOverrides, adoptOneLegacyOverride } from '@/utils/termScopedOverrides.js';
import { resolveNoticeScope, cacheNoticeWeek, findNoticeWeek } from '@/utils/noticeWeekCache.js';
import { ref, reactive, computed } from 'vue';
import { academicApi } from '@/services/academic/api.js';
import { OFFICIAL_ACADEMIC_BASE, isATrustBase, ACADEMIC_BASE_KEY } from '@/services/academic/base.js';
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
import { storageGetItem, storageSetItem, storageRemoveItem, storageWriteBatchChecked } from '@/services/storage.js';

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
  overlayTerm: 'better_hrbust_cache_timetable_overlay_term',
  legacyOverrideOwner: 'better_hrbust_cache_override_legacy_owner',
  exams: 'better_hrbust_cache_exams',
  notices: 'better_hrbust_cache_notices',
  noticeWeeks: 'better_hrbust_cache_notices_weeks',
  noticeEpoch: 'better_hrbust_cache_notice_weeks_v2',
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
const savedReschedules = ref([]);
const savedCustomCourses = ref([]);
const savedCancelled = ref([]);
const verifiedOverlayTerm = ref(null);
const legacyOwner = ref('');
function officialLegacySource() {
  const base = storageGetItem(ACADEMIC_BASE_KEY) || '';
  return !base || base===OFFICIAL_ACADEMIC_BASE || isATrustBase(base);
}
const localOverlayScope = computed(() => {
  const { studentNumber, studentId, currentSemester } = useSession();
  return getOverlayScope(verifiedOverlayTerm.value, studentNumber.value, studentId.value,
    currentSemester.yearId,currentSemester.termId,semesterOn()?.label,todayKey());
});
const timetableReschedules = computed(() => visibleOverrides(savedReschedules.value,localOverlayScope.value));
const timetableCustomCourses = computed(() => visibleOverrides(savedCustomCourses.value,localOverlayScope.value));
const timetableCancelledCourses = computed(() => visibleOverrides(savedCancelled.value,localOverlayScope.value));
const exams = ref([]);
const noticeState = ref(null);
const noticePending = new Map();
let noticeSequence = 0;
function noticeContext() {
  const { studentNumber,studentId,currentSemester } = useSession();
  const account=String(studentNumber.value||''),sid=String(studentId.value||'');
  const date=todayKey(),period=semesterOn()?.label||date;
  const scope=resolveNoticeScope(noticeState.value,account,sid,currentSemester.yearId,currentSemester.termId,period);
  return {account,sid,date,period,scope,verified:!!(currentSemester.yearId&&currentSemester.termId),owner:JSON.stringify([account,sid])};
}
const noticeContextToken = computed(()=> {
  const c=noticeContext();
  return JSON.stringify([c.owner,c.scope,c.period]);
});
const notices = computed(()=> {
  const {currentWeek,isSessionExpired}=useSession();
  const c=noticeContext();
  return sanitizeNotices(findNoticeWeek(noticeState.value,c.scope,currentWeek.value,isSessionExpired.value?undefined:c.date)||[]);
});
function rememberNotice(context,week,items,sequence) {
  const now=noticeContext();
  if (!context.scope || !context.verified || context.scope!==now.scope || context.date!==now.date) return;
  noticeState.value=cacheNoticeWeek(noticeState.value,context.scope,context.owner,context.period,week,
    sanitizeNotices(items),context.date,sequence);
  writeJson(CACHE_KEYS.noticeEpoch,noticeState.value);
}
function verifyNoticeResult(result) {
  if (result?.noticesRecognized === false || !Array.isArray(result?.notices))
    throw new Error('公告页面返回不完整，请重新加载');
  return result;
}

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
  verifiedOverlayTerm.value = readJson(CACHE_KEYS.overlayTerm,null);
  const ownerRaw = storageGetItem(CACHE_KEYS.legacyOverrideOwner);
  if (ownerRaw === null || ownerRaw === undefined) {
    const cachedProfile = readJson('better_hrbust_cached_profile',null);
    // A custom source can reuse an ID; only a known original school profile can claim legacy records.
    legacyOwner.value = officialLegacySource()
      ? legacyOverrideOwner(cachedProfile?.studentNumber,cachedProfile?.internalId) : '';
    try {
      storageSetItem(CACHE_KEYS.legacyOverrideOwner,legacyOwner.value);
      if (storageGetItem(CACHE_KEYS.legacyOverrideOwner)!==legacyOwner.value) legacyOwner.value='';
    } catch { legacyOwner.value=''; }
  } else { legacyOwner.value = ownerRaw; }
  const rawReschedules = readJson(CACHE_KEYS.timetableReschedules, []);
  savedReschedules.value = Array.isArray(rawReschedules)
    ? rawReschedules.filter(Boolean).map(raw=>recordForScope(raw,normalizeTimetableReschedule))
    : [];
  const rawCustomCourses = readJson(CACHE_KEYS.timetableCustomCourses, []);
  savedCustomCourses.value = Array.isArray(rawCustomCourses)
    ? rawCustomCourses.filter(Boolean).map(raw=>recordForScope(raw,normalizeCustomCourse))
    : [];
  const rawCancelled = readJson(CACHE_KEYS.timetableCancelledCourses, []);
  savedCancelled.value = Array.isArray(rawCancelled)
    ? rawCancelled.filter(Boolean).map(raw=>recordForScope(raw,normalizeCancelledCourse))
    : [];
  exams.value = readJson(CACHE_KEYS.exams, []);
  noticeState.value = readJson(CACHE_KEYS.noticeEpoch,null);
  noticeSequence=Math.max(0,...Object.values(noticeState.value?.weeks || {}).map(entry=>Number(entry?.sequence)||0));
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
  registerCourseColors(savedCustomCourses.value);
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

function persistJsonChecked(entries) {
  storageWriteBatchChecked(entries.map(([key, value]) => [key, JSON.stringify(value)]));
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
const examHistoryIncomplete = computed(() => String(syncMeta.lastError || '').split('；').some(item => item.startsWith('考试：')));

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
  let incomingCombine = null, incomingBase = null;
  const stage = (label, commit) => applyResults.push({ label, commit });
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
    let overlaySid = '';
    let yearId = '';
    let termId = '';
    try {
      const ctx = await academicApi.getStudentContext();
      if (!isCurrent()) return { success: false, expired: false, message: '账号已切换，旧同步结果已丢弃' };
      if (expectedStudentId && ctx.studentId && ctx.studentId !== expectedStudentId) return accountChanged();
      verifiedSid = ctx.studentId || '';
      if (verifiedSid) studentId.value = verifiedSid;
      overlaySid = verifiedSid;
      yearId = ctx.year || '';
      termId = ctx.term || '';
      if (ctx.courses) {
        stage('本学期课程', () => {
          persistJsonChecked([[CACHE_KEYS.currentCourses, ctx.courses]]);
          currentCourses.value = ctx.courses;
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
    stage('学籍档案', () => {
      const next = { ...userProfile, ...profile, ...profileStatusFields(profile), internalId: sid };
      persistJsonChecked([['better_hrbust_cached_profile', next]]);
      Object.assign(userProfile, next);
    });
    if (!yearId || !termId) {
      failures.push('课表：未获取到当前学年学期，已跳过本次课表同步');
    }

    const run = async (label, fn, apply) => {
      try {
        const res = await fn();
        if (!isCurrent()) return false;
        stage(label, () => apply(res));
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

    const noticeRequestContext=noticeContext();
    const noticeRequestId=++noticeSequence;
    const requestedNoticeWeek=currentWeek.value;
    const tasks = [
      run(
        '成绩',
        () => academicApi.getScores(),
        res => {
          const nextScores = res.scores || [];
          const nextYears = res.yearOptions || [];
          persistJsonChecked([[CACHE_KEYS.scores, nextScores], [CACHE_KEYS.yearOptions, nextYears]]);
          scores.value = nextScores;
          yearOptions.value = nextYears;
        }
      ),
      run(
        '培养方案',
        () => academicApi.getCurriculumPlan({ studentId: sid }),
        res => {
          const next = res || { groups: [] };
          persistJsonChecked([[CACHE_KEYS.plan, next]]);
          plan.value = next;
        }
      ),
      run(
        '考试',
        () => academicApi.getExams(),
        res => {
          const next = Array.isArray(res) ? res : [];
          persistJsonChecked([[CACHE_KEYS.exams, next]]);
          exams.value = next;
        }
      ),
      run(
        '公告',
        () => academicApi.getCalendarInfo(requestedNoticeWeek).then(verifyNoticeResult),
        res => {
          const next = res.notices || [];
          persistJsonChecked([[CACHE_KEYS.notices, next]]);
          // 学期总周数来自校历（shared 校历数据）；旧导航的 26 不作为当前教学周上限
          if (res.teachingWeeks) {
            semesterTeachingWeeks.value = res.teachingWeeks;
            calendarWeekCountKnown.value = true;
          }
          if (res.currentWeek >= 1 && res.currentWeek <= semesterTeachingWeeks.value) currentWeek.value = res.currentWeek;
          if (res.semesterName) currentSemester.name = res.semesterName;
          rememberNotice(noticeRequestContext,requestedNoticeWeek,res.notices,noticeRequestId);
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
            incomingCombine = { cells: res.cells || [], unarranged: res.unarranged || [] };
          }
        )
      );
      tasks.push(
        run(
          '课表(小节)',
          () => academicApi.getTimetable({ studentId: sid, yearId, termId, sectionType: 'BASE' }),
          res => {
            baseResponse = res;
            incomingBase = { cells: res.cells || [], unarranged: res.unarranged || [] };
          }
        )
      );
    }

    const outcomes = await Promise.allSettled(tasks);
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

    let storageFailed = false;
    for (const { label, commit } of applyResults) {
      try { commit(); }
      catch (error) {
        storageFailed = true;
        failures.push(`${label}：${error.message || '本机缓存保存失败'}`);
      }
    }
    // The two timetable layouts refer to the same official data. A missing
    // fetch or failed second write must not leave one layout from a different sync.
    if (incomingCombine && incomingBase) {
      try {
        persistJsonChecked([[CACHE_KEYS.timetableCombine, incomingCombine], [CACHE_KEYS.timetableBase, incomingBase]]);
        timetableCombine.value = incomingCombine;
        timetableBase.value = incomingBase;
        registerCourseColors(timetableCombine.value.cells);
        registerCourseColors(timetableBase.value.cells);
      } catch (error) {
        storageFailed = true;
        failures.push(`课表：${error.message || '本机缓存保存失败'}`);
      }
    }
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

    // Keep the existing partial-network attempt semantics. A local storage
    // failure cannot advertise fresh cached data.
    const nextMeta = {
      lastSyncAt: storageFailed ? syncMeta.lastSyncAt : Date.now(),
      lastSyncDate: storageFailed ? syncMeta.lastSyncDate : todayKey(),
      lastError: failures.join('；')
    };
    try {
      persistJsonChecked([[CACHE_KEYS.meta, nextMeta]]);
      Object.assign(syncMeta, nextMeta);
    } catch (error) {
      failures.push(`同步记录：${error.message || '本机缓存保存失败'}`);
      // The timestamp stays at the previous durable full sync.
    }
    syncMeta.lastError = failures.join('；');
    syncError.value = syncMeta.lastError;

    if (overlaySid && yearId && termId && outcomes.length === 6 &&
        outcomes.slice(-2).every(r=>r.status==='fulfilled' && r.value===true)) {
      verifiedOverlayTerm.value = {
        scope:termScope(account,overlaySid,yearId,termId), account,sid:overlaySid,
        calendarLabel:semesterOn()?.label || '', date:todayKey()
      };
      writeJson(CACHE_KEYS.overlayTerm,verifiedOverlayTerm.value);
    }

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
async function loadNoticeWeekResult(week) {
  const {currentWeek,isLoggedIn}=useSession();
  const requested=Number(week)||currentWeek.value;
  if (!Number.isInteger(requested) || requested<1 || requested>26) throw new Error('无效教学周次');
  const generation = cacheGeneration;
  const context=noticeContext();
  const cached=findNoticeWeek(noticeState.value,context.scope,requested,context.date);
  if (cached!==null) return {items:sanitizeNotices(cached),cachedDate:null};
  const earlier=findNoticeWeek(noticeState.value,context.scope,requested);
  const earlierDate=earlier!==null?noticeState.value?.weeks?.[requested]?.date:null;
  const fallback=()=>({items:sanitizeNotices(earlier),cachedDate:earlierDate});
  if (!isLoggedIn.value && earlier!==null) return fallback();
  const key=JSON.stringify([generation,context.owner,context.scope,context.date,requested]);
  if(noticePending.has(key))return noticePending.get(key);
  const sequence=++noticeSequence;
  const isCurrent=()=>generation===cacheGeneration && context.owner===noticeContext().owner &&
    context.scope===noticeContext().scope && context.date===noticeContext().date;
  const task=(async()=>{
    try {
      const res=verifyNoticeResult(await academicApi.getCalendarInfo(requested));
      if(!isCurrent()) throw new Error('学期或账号已变化，请重新加载公告');
      rememberNotice(context,requested,res.notices,sequence);
      return {items:sanitizeNotices(findNoticeWeek(noticeState.value,context.scope,requested,context.date) ?? res.notices),cachedDate:null};
    } catch(err) {
      if(isCurrent()) {
        if(isSessionExpiredError(err)) useSession().markSessionExpired({manual:false});
        if(earlier!==null) return fallback();
      }
      throw err;
    }
  })();
  noticePending.set(key,task);
  try{return await task;}finally{if(noticePending.get(key)===task)noticePending.delete(key);}
}

async function loadNoticesForWeek(week) { return (await loadNoticeWeekResult(week)).items; }

const overlayStores = {
  move:[savedReschedules,CACHE_KEYS.timetableReschedules,normalizeTimetableReschedule],
  custom:[savedCustomCourses,CACHE_KEYS.timetableCustomCourses,normalizeCustomCourse],
  cancel:[savedCancelled,CACHE_KEYS.timetableCancelledCourses,normalizeCancelledCourse]
};
const legacyOverrides = computed(()=>!officialLegacySource()?[]:Object.entries(overlayStores).flatMap(([kind,[records]])=>
  pendingLegacyOverrides(records.value,localOverlayScope.value,legacyOwner.value).map(record=>({kind,record}))));
function adoptLegacyOverride(kind,id) {
  const store = overlayStores[kind];
  const scope = localOverlayScope.value;
  if (!scope || !store || !officialLegacySource()) return false;
  const [records,key] = store;
  const next = adoptOneLegacyOverride(records.value,id,scope,legacyOwner.value);
  if (!next) return false;
  try { storageSetItem(key,JSON.stringify(next)); }
  catch { return false; }
  if (storageGetItem(key)!==JSON.stringify(next)) return false;
  records.value = next;
  return true;
}

function upsertScoped(kind, raw) {
  const [records,key,normalize] = overlayStores[kind];
  const scope=localOverlayScope.value;
  if (!scope) return null;
  const record=normalize(raw);
  records.value=replaceScopedOverride(records.value,record,scope);
  writeJson(key,records.value);
  return record;
}
function removeScoped(kind,id) {
  const scope=localOverlayScope.value;
  if (!scope || !id) return false;
  const [records,key]=overlayStores[kind];
  records.value=removeScopedOverride(records.value,id,scope);
  writeJson(key,records.value);
  return true;
}
const upsertTimetableReschedule = raw=>upsertScoped('move',raw);
const removeTimetableReschedule = id=>removeScoped('move',id);
function upsertCustomCourse(raw) {
  const record=upsertScoped('custom',raw);
  if (record) registerCourseColors(timetableCustomCourses.value);
  return record;
}
const removeCustomCourse = id=>removeScoped('custom',id);
function addTimetableCancelledCourse(raw) {
  const record=normalizeCancelledCourse(raw);
  const exists=timetableCancelledCourses.value.find(item=>
    item.week===record.week &&
    item.sourceMatch?.courseName===record.sourceMatch?.courseName &&
    item.sourceMatch?.originDay===record.sourceMatch?.originDay &&
    item.sourceMatch?.originCombineSection===record.sourceMatch?.originCombineSection);
  return exists || upsertScoped('cancel',record);
}
const removeTimetableCancelledCourse = id=>removeScoped('cancel',id);

/** 清空全部本地数据缓存（退出登录 / 切换账号时调用） */
function clearDataCache({preserveOfficialSchedule = false, preserveTimetableOverrides = true} = {}) {
  ++cacheGeneration;
  if (!preserveOfficialSchedule) officialJournal.value = null;
  officialChangesReadError.value = '';
  syncing.value = false;
  const kept = preserveTimetableOverrides ? [...Object.values(overlayStores).map(([,key])=>key),CACHE_KEYS.legacyOverrideOwner] : [];
  if (preserveOfficialSchedule) kept.push(CACHE_KEYS.officialChanges);
  Object.values(CACHE_KEYS).forEach(key => {
    if (kept.includes(key)) return;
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
  verifiedOverlayTerm.value = null;
  if (!preserveTimetableOverrides) {
    legacyOwner.value = '';
    savedReschedules.value = [];
    savedCustomCourses.value = [];
    savedCancelled.value = [];
  }
  exams.value = [];
  noticeState.value = null;
  noticePending.clear();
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
    localOverlayScope, legacyOverrides, adoptLegacyOverride,
    timetableReschedules,
    timetableCustomCourses,
    timetableCancelledCourses,
    exams,
    notices,
    noticeContextToken,
    currentCourses,
    hasCachedData,
    needsDailySync,
    lastSyncText,
    examHistoryIncomplete,
    syncMeta,
    syncing,
    syncError,

    // 行为
    syncAll,
    ensureDailySync,
    refreshAll,
    loadNoticesForWeek, loadNoticeWeekResult,
    upsertTimetableReschedule,
    removeTimetableReschedule,
    upsertCustomCourse,
    removeCustomCourse,
    addTimetableCancelledCourse,
    removeTimetableCancelledCourse,
    clearDataCache
  };
}
