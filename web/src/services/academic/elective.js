/**
 * 选课系统服务（Web / 油猴共用）
 *
 * 与 core/campus/elective.go 与 core/academic/elective.go 保持同语义：
 *   - 兼容开窗态与闭窗态（<title>错误提示</title> / 「现在不能选课！」 / electiveStatus status=-1）
 *   - tmpfile/*.json 按 UTF-8 解码并剥离 jcallback(...) JSONP 包装
 *   - 过滤 limit / selectcoursecontrol / currule* / cids / epids 中的空 {} 哨兵
 *   - 严格复刻 elective.js 的限制过滤与退课资格判定
 *   - 绝不自动抢课、循环轮询余量或自动重试写请求
 */

import { getAcademicBase, isLoginPage, request } from './client.js';
import { createDom } from './parser.js';

const OFFICIAL_BASE = 'http://jwzx.hrbust.edu.cn/academic/';

export function electiveEntryUrl() {
  const base = getAcademicBase() || OFFICIAL_BASE;
  return new URL('manager/electcourse/elective.do', base).href;
}

function cleanText(s) {
  return String(s ?? '').replace(/\s+/g, ' ').trim();
}

function matchStrVar(html, name) {
  const re = new RegExp(`\\bvar\\s+${name}\\s*=\\s*(?:parseInt\\(\\s*)?["']([^"']*)["']`);
  return html.match(re)?.[1]?.trim() || '';
}

function matchBoolVar(html, name) {
  const re = new RegExp(`\\bvar\\s+${name}\\s*=\\s*(true|false)\\b`);
  const m = html.match(re)?.[1];
  return m === undefined ? undefined : m === 'true';
}

export function parseElectiveJSONP(raw) {
  const text = String(raw ?? '').trim();
  if (!text) return [];
  if (text.startsWith('[') || text.startsWith('{')) return JSON.parse(text);
  const m = text.match(/^[a-zA-Z_$][\w$]*\s*\(([\s\S]*)\)\s*;?\s*$/);
  if (!m) throw new Error('选课 JSONP 数据格式不符');
  return JSON.parse(m[1].trim());
}

export function parseElectiveEntry(html) {
  const text = String(html ?? '').trim();
  const base = {
    state: 'open',
    message: '',
    title: '',
    year: '',
    term: '',
    batchMaxNum: 1,
    timeoutMinutes: 5,
    captchaRequired: true,
    showSingleAddBtn: true,
    filterFreeGroups: [],
    openTabs: [],
    student: {},
    studentAreaId: '',
    crossCampusAllowed: false,
    canAdd: false,
    canDropGlobal: false,
    adminCanDrop: false,
    entryUrl: electiveEntryUrl()
  };
  if (!text) {
    return { ...base, state: 'closed', message: '选课页面返回空内容，请前往教务原站确认' };
  }
  if (isLoginPage(text)) {
    return { ...base, state: 'session_expired', message: '教务会话已失效，请重新登录' };
  }
  const hasDom = typeof DOMParser !== 'undefined';
  const doc = hasDom ? createDom(text) : null;
  const title = cleanText(
    doc ? doc.querySelector('title')?.textContent : (text.match(/<title[^>]*>([\s\S]*?)<\/title>/i)?.[1] || '')
  );
  base.title = title;
  const stripHtml = (s) => cleanText(String(s || '').replace(/<script\b[^>]*>[\s\S]*?<\/script>/gi, ' ').replace(/<style\b[^>]*>[\s\S]*?<\/style>/gi, ' ').replace(/<[^>]+>/g, ' '));
  const visible = doc ? cleanText(doc.body?.textContent || '') : stripHtml(text);
  const hasShell = text.includes('electiveMgs.do');

  if (!hasShell && /选课已超时|请重新登录|登录信息失效/.test(visible)) {
    return { ...base, state: 'session_expired', message: visible || '选课已超时，请重新登录' };
  }
  if (!hasShell && (title === '错误提示' || title === '提示信息' || /现在不能选课|不在选课时间|选课未开始|选课已结束|非选课时间/.test(visible))) {
    const errText = doc
      ? (cleanText(doc.querySelector('#content_margin, td.content, p')?.textContent) || visible || '现在不能选课！')
      : (stripHtml(text.match(/id=["']content_margin["'][^>]*>([\s\S]*?)<\//i)?.[1]) || visible || '现在不能选课！');
    return { ...base, state: 'closed', message: errText };
  }

  base.year = matchStrVar(text, 'year');
  base.term = matchStrVar(text, 'term');
  const maxN = parseInt(matchStrVar(text, 'batchMaxnum'), 10);
  if (Number.isFinite(maxN) && maxN > 0) base.batchMaxNum = maxN;
  const timeout = parseFloat(matchStrVar(text, 'selectCourseTime'));
  if (Number.isFinite(timeout) && timeout > 0) base.timeoutMinutes = timeout;
  const cap = matchBoolVar(text, 'captchaCode');
  if (cap !== undefined) base.captchaRequired = cap;
  const single = matchBoolVar(text, 'showSingleAddBtn');
  if (single !== undefined) base.showSingleAddBtn = single;
  base.crossCampusAllowed = matchStrVar(text, 'area') === '1';
  base.canAdd = matchStrVar(text, 'canAdd') === '0';
  base.canDropGlobal = matchStrVar(text, 'isdel') === '0';
  base.adminCanDrop = matchStrVar(text, 'adm_isdel') === '1';

  const stuMatch = text.match(/\bvar\s+student\s*=\s*(\{[^\n;]*\})\s*;/);
  if (stuMatch) {
    try {
      base.student = JSON.parse(stuMatch[1]);
      base.studentAreaId = String(base.student.studentAreaId || '');
    } catch { /* ignore */ }
  }

  const grpSet = new Set();
  for (const m of text.matchAll(/filterFreeGroupList\s*\+\s*["']([^"']+)["']/g)) {
    for (const part of m[1].split(',')) {
      const id = part.trim();
      if (id) grpSet.add(id);
    }
  }
  base.filterFreeGroups = [...grpSet];

  if (doc) {
    for (const a of doc.querySelectorAll("#navbar a[name='courseprop']")) {
      const prop = parseInt(a.getAttribute('data-prop'), 10);
      if (!Number.isFinite(prop)) continue;
      base.openTabs.push({
        prop,
        label: cleanText(a.textContent),
        title: cleanText(a.getAttribute('title')),
        sgid: String(a.getAttribute('data-sgid') || '').trim()
      });
    }
  } else {
    for (const m of text.matchAll(/<a\b[^>]*name=["']courseprop["'][^>]*>([\s\S]*?)<\/a>/gi)) {
      const tag = m[0];
      const prop = parseInt(tag.match(/data-prop=["']?(\d+)/i)?.[1], 10);
      if (!Number.isFinite(prop)) continue;
      base.openTabs.push({
        prop,
        label: cleanText(m[1].replace(/<[^>]+>/g, '')),
        title: cleanText(tag.match(/title=["']([^"']*)["']/i)?.[1] || ''),
        sgid: cleanText(tag.match(/data-sgid=["']([^"']*)["']/i)?.[1] || '')
      });
    }
  }
  return base;
}

export function parseElectiveMessages(raw) {
  const obj = typeof raw === 'string' ? JSON.parse(raw) : raw;
  const limits = (obj.limit || [])
    .filter((x) => x && (x.eproperty || x.courseprop || x.creditmax !== undefined || x.amountmax !== undefined))
    .map((x) => ({
      examProperty: String(x.eproperty || ''),
      courseProperty: String(x.courseprop || ''),
      creditMax: x.creditmax !== undefined && x.creditmax !== '' ? Number(x.creditmax) : null,
      amountMax: x.amountmax !== undefined && x.amountmax !== '' ? parseInt(x.amountmax, 10) : null
    }));
  const controlNotes = (obj.selectcoursecontrol || [])
    .filter((x) => x && (x.prop !== undefined || x.courseprop || x.remark))
    .map((x) => ({ prop: String(x.prop ?? ''), courseProperty: String(x.courseprop || ''), remark: String(x.remark || '') }));
  return {
    startTime: String(obj.stime || ''),
    endTime: String(obj.etime || ''),
    area: String(obj.area || ''),
    ruleMemo: String(obj.electiveCreditRuleMemo || ''),
    limits,
    controlNotes,
    finished: obj.finshcourse || {}
  };
}

export function checkCanDropCourse(status, visibleMap, course) {
  if (String(status?.isdel) !== '0') return { canDrop: false, reason: '当前阶段不允许退课' };
  if (String(status?.adm_isdel) !== '1' && String(course?.commitor) !== '0') return { canDrop: false, reason: '非本人提交课程，不允许退课' };
  if (String(course?.epdel) === '1') return { canDrop: false, reason: '该课程班已禁止退课' };
  const prop = Number(course?.prop);
  if (prop === 0 && String(visibleMap?.mVisible) !== '0') return { canDrop: false, reason: '必修课当前不允许退课' };
  if (prop === 1 && String(visibleMap?.rVisible) !== '0') return { canDrop: false, reason: '限选课当前不允许退课' };
  if (prop === 2 && String(visibleMap?.fVisible) !== '0') return { canDrop: false, reason: '任选课当前不允许退课' };
  return { canDrop: true, reason: '' };
}

export function filterElectiveCourses(dataset, meta, prop, sgid, selectedCids, includeTaken = false) {
  const source = Number(prop) === 2 ? (dataset.freeCourses || []) : (dataset.studentCourses || []);
  const allowedGroups = new Set(meta.filterFreeGroups || []);
  const classBlack = new Set();
  const classWhite = new Set();
  const classHasWhite = new Set();
  for (const rule of dataset.restrictions || []) {
    if (rule.prop !== 'classid') continue;
    for (const item of rule.list || []) {
      if (!item || !item.epid || !item.classid) continue;
      if (String(item.status) === '0') {
        classHasWhite.add(String(item.epid));
        if (String(item.classid) === String(meta.student?.classid)) classWhite.add(String(item.epid));
      } else if (String(item.status) === '1' && String(item.classid) === String(meta.student?.classid)) {
        classBlack.add(String(item.epid));
      }
    }
  }

  const propMap = {
    gender: meta.student?.gender,
    politicalStatusId: meta.student?.politicalStatusId,
    nationalityId: meta.student?.nationalityId,
    folkid: meta.student?.folkid,
    foreignLanguageId: meta.student?.foreignLanguageId,
    entranceTypeId: meta.student?.entranceTypeId,
    classTypeId: meta.student?.classTypeId,
    characteristicId: meta.student?.characteristicId,
    enrollTypeId: meta.student?.enrollTypeId,
    languageLevelId: meta.student?.languageLevelId,
    trainingModeId: meta.student?.trainingModeId,
    stusourceId: meta.student?.stusourceId,
    postGraduateId: meta.student?.postGraduateId,
    directionId: meta.student?.directionId,
    'pubclass.gradeid': meta.student?.gradeid,
    'pubclass.majorid': meta.student?.majorId,
    'pubclass.major.departmentid': meta.student?.departmentId,
    'pubclass.areaid': meta.student?.studentAreaId
  };

  const checkKV = (stuVal, id, entries) => {
    const valid = (entries || []).filter((e) => e && e.id !== undefined && e.id !== '');
    if (!valid.length) return true;
    const hit = valid.filter((e) => String(e.id) === String(id));
    if (!hit.length) return true;
    return hit.some((e) => String(e.val) === String(stuVal ?? ''));
  };

  return source
    .filter((c) => {
      if (Number(c.prop) !== Number(prop)) return false;
      const taken = selectedCids?.has(String(c.cid));
      if (taken && !includeTaken) return false;
      if (meta.studentAreaId && String(c.aid) !== String(meta.studentAreaId)) return false;
      if (sgid && c.cgroupid && String(c.cgroupid) !== String(sgid)) return false;
      if (Number(prop) === 2) {
        if (allowedGroups.size && c.cgroupid && !allowedGroups.has(String(c.cgroupid))) return false;
        if (classBlack.has(String(c.epid))) return false;
        if (classHasWhite.has(String(c.epid)) && !classWhite.has(String(c.epid))) return false;
        for (const r of dataset.restrictions || []) {
          if (!(r.prop in propMap)) continue;
          if (!checkKV(propMap[r.prop], c.cid, r.cids)) return false;
          if (!checkKV(propMap[r.prop], c.epid, r.epids)) return false;
        }
      }
      return true;
    })
    .map((c) => {
      const arrangements = Number(prop) < 2
        ? (dataset.arrByCrGroup.get(String(c.crgroupid)) || [])
        : (dataset.arrByEpid.get(String(c.epid)) || []);
      const teachers = dataset.teachersByEpid.get(String(c.epid)) || [];
      return {
        ...c,
        credit: Number(c.credit) || 0,
        prop: Number(c.prop) || 0,
        alreadyTaken: Boolean(selectedCids?.has(String(c.cid))),
        isOnline: String(c.coursename || '').includes('网络') || String(c.teachernames || '').includes('chaoxing.com'),
        arrangements,
        teachers
      };
    });
}

export function groupLetterOf(name) {
  const text = String(name || '');
  for (const ch of ['A', 'B', 'C', 'D', 'E']) {
    if (text.includes(`简称${ch}类`) || text.includes(`(${ch}类)`)) return ch;
  }
  return '';
}

function parseWeekday(raw) {
  const t = String(raw || '');
  if (t.includes('一')) return 1;
  if (t.includes('二')) return 2;
  if (t.includes('三')) return 3;
  if (t.includes('四')) return 4;
  if (t.includes('五')) return 5;
  if (t.includes('六')) return 6;
  if (t.includes('日') || t.includes('天')) return 7;
  return 0;
}

function parseSection(raw) {
  const t = String(raw || '');
  if (t.includes('第一') || t.includes('1-2')) return 1;
  if (t.includes('第二') || t.includes('3-4')) return 2;
  if (t.includes('第三') || t.includes('5-6')) return 3;
  if (t.includes('第四') || t.includes('7-8')) return 4;
  if (t.includes('第五') || t.includes('9-10')) return 5;
  if (t.includes('第六') || t.includes('11-12')) return 6;
  return 0;
}

export function isWeekActive(expr, week) {
  const text = String(expr || '').trim();
  if (!text) return false;
  const oddOnly = text.includes('单');
  const evenOnly = text.includes('双');
  const matches = [...text.matchAll(/(\d+)(?:\s*-\s*(\d+))?/g)];
  if (!matches.length) return false;
  for (const m of matches) {
    const start = parseInt(m[1], 10);
    const end = m[2] ? parseInt(m[2], 10) : start;
    if (week >= start && week <= end) {
      if (oddOnly && week % 2 === 0) continue;
      if (evenOnly && week % 2 === 1) continue;
      return true;
    }
  }
  return false;
}

export function detectCourseConflicts(course, timetableCells = [], staged = []) {
  const conflicts = [];
  for (const arr of course.arrangements || []) {
    const day = parseWeekday(arr.weeks);
    const sec = parseSection(arr.sectionname);
    if (!day || !sec) continue;
    for (const cell of timetableCells) {
      if (cell.isMovedOut || cell.isCancelled) continue;
      if (Number(cell.day) !== day || Number(cell.sectionIndex) !== sec) continue;
      const overlap = [];
      for (let w = 1; w <= 26; w++) {
        if (isWeekActive(arr.hname, w) && isWeekActive(cell.weeks, w)) overlap.push(w);
      }
      if (overlap.length) {
        conflicts.push({ source: 'timetable', otherName: cell.courseName, day, sectionIndex: sec, overlapWeeks: overlap });
      }
    }
    for (const other of staged) {
      if (String(other.epid) === String(course.epid)) continue;
      for (const oa of other.arrangements || []) {
        if (parseWeekday(oa.weeks) !== day || parseSection(oa.sectionname) !== sec) continue;
        const overlap = [];
        for (let w = 1; w <= 26; w++) {
          if (isWeekActive(arr.hname, w) && isWeekActive(oa.hname, w)) overlap.push(w);
        }
        if (overlap.length) {
          conflicts.push({ source: 'staged', otherName: other.coursename, day, sectionIndex: sec, overlapWeeks: overlap });
        }
      }
    }
  }
  return conflicts;
}

export function parseElectiveCatalogHtml(html) {
  const doc = createDom(html);
  const departments = [...doc.querySelectorAll("select[name='depid'] option")]
    .map((o) => ({ value: o.getAttribute('value') || '', label: cleanText(o.textContent) }))
    .filter((o) => o.value && o.label);
  const items = [];
  const table = doc.querySelector('table.datalist');
  if (table) {
    for (const tr of table.querySelectorAll('tr')) {
      const tds = tr.querySelectorAll('td');
      if (tds.length < 14) continue;
      const raw = tr.innerHTML || '';
      items.push({
        epid: raw.match(/data-epid=["']?(\d+)/i)?.[1] || raw.match(/[?&]epid=(\d+)/i)?.[1] || '',
        cid: raw.match(/[?&]cid=(\d+)/i)?.[1] || '',
        courseCode: cleanText(tds[0].textContent),
        seq: cleanText(tds[1].textContent),
        courseName: cleanText(tds[2].textContent),
        credit: cleanText(tds[3].textContent),
        property: cleanText(tds[4].textContent),
        department: cleanText(tds[5].textContent),
        campus: cleanText(tds[6].textContent),
        limit: cleanText(tds[7].textContent),
        examManner: cleanText(tds[8].textContent),
        alias: cleanText(tds[10].textContent),
        capacity: cleanText(tds[12].textContent),
        amount: cleanText(tds[13].textContent)
      });
    }
  }
  const sum = String(html || '').match(/共\s*<b>\s*(\d+)\s*<\/b>\s*条[，,]\s*<b>\s*(\d+)\s*<\/b>\s*\/\s*<b>\s*(\d+)\s*<\/b>\s*页/);
  return {
    title: cleanText(doc.querySelector('.title em')?.textContent),
    departments,
    items,
    total: sum ? parseInt(sum[1], 10) : items.length,
    page: sum ? parseInt(sum[2], 10) : 1,
    totalPages: sum ? parseInt(sum[3], 10) : 1
  };
}

function makeElectiveRandomString() {
  const d = new Date();
  const p = (n) => String(n).padStart(2, '0');
  const stamp = `${d.getFullYear()}${p(d.getMonth() + 1)}${p(d.getDate())}${p(d.getHours())}${p(d.getMinutes())}${p(d.getSeconds())}`;
  const alphabet = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789';
  let suffix = '';
  for (let i = 0; i < 6; i++) suffix += alphabet[Math.floor(Math.random() * alphabet.length)];
  return stamp + suffix;
}

const AJAX_HEADERS = {
  Accept: 'application/json, text/javascript, */*; q=0.01',
  'X-Requested-With': 'XMLHttpRequest'
};

export function parseElectiveSubmitResult(raw) {
  const json = typeof raw === 'string' ? JSON.parse(raw.trim()) : raw;
  const items = [];
  if (json.result) items.push(json.result);
  if (Array.isArray(json.resultList)) items.push(...json.resultList);
  const outerStatus = Number(json.status ?? -1);
  // 服务端在单门失败（如课容量已满）时外层 status 仍可能为字符串 "0"，必须以内层 result/resultList 为准
  let effectiveStatus = outerStatus;
  if (outerStatus === 0 && items.length) {
    const failed = items.find((it) => Number(it.status ?? 0) !== 0);
    if (failed) effectiveStatus = Number(failed.status);
  }
  const message = items.length
    ? items.map((it) => `${it.coursename || it.epid || ''}：${it.message || (Number(it.status) === 0 ? '选课成功' : '选课失败')}`.replace(/^：/, '')).join('；')
    : (json.message || '');
  return { status: effectiveStatus, message, items };
}

export async function fetchElectiveOverview() {
  // 实测必须先经模块入口（302 至 jumppage.jsp）初始化选课会话令牌，否则 electiveStatus.do 会返回 -1「选课超时或者达到最大在线人数！」
  try {
    await request(`accessModule.do?moduleId=2050&groupId=&randomString=${makeElectiveRandomString()}`, { encoding: 'utf-8' });
  } catch (err) {
    if (err?.isSessionExpired || err?.isVpnExpired) throw err;
  }
  const entry = await request('manager/electcourse/elective.do', { encoding: 'utf-8' });
  const meta = parseElectiveEntry(entry.html);
  if (meta.state !== 'open') {
    return { meta, status: null, messages: null, finished: { courses: [], visibleMap: {} }, selectedCids: new Set(), groupStats: [], groupMemo: '', courseStats: [] };
  }
  // 与原站初始化顺序一致：先请求 electiveMgs.do，再请求 electiveStatus.do
  let messages = null;
  try {
    const msgRes = await request('manager/electcourse/electiveMgs.do', { encoding: 'utf-8', headers: AJAX_HEADERS, referrer: electiveEntryUrl() });
    messages = parseElectiveMessages(msgRes.html);
  } catch { /* optional before status check */ }

  const statusRes = await request('manager/electcourse/electiveStatus.do', { encoding: 'utf-8', headers: AJAX_HEADERS, referrer: electiveEntryUrl() });
  const statusJson = JSON.parse(statusRes.html.trim());
  if (Number(statusJson.status) === -1) {
    const errMsg = statusJson.message || '当前选课通道未开放';
    meta.state = /超时|最大在线/.test(errMsg) ? 'timeout' : 'closed';
    meta.message = errMsg;
    return { meta, status: statusJson, messages, finished: { courses: [], visibleMap: {} }, selectedCids: new Set(), groupStats: [], groupMemo: '', courseStats: [] };
  }
  const status = statusJson.datas || {};
  meta.canAdd = String(status.canAdd) === '0';
  meta.canDropGlobal = String(status.isdel) === '0';
  meta.adminCanDrop = String(status.adm_isdel) === '1';
  meta.crossCampusAllowed = String(status.area) === '1';
  if (status.studentAreaId) meta.studentAreaId = String(status.studentAreaId);

  const finRes = await request('manager/electcourse/findElectiveFinshCourse.do', { encoding: 'utf-8', headers: AJAX_HEADERS, referrer: electiveEntryUrl() });
  const finJson = JSON.parse(finRes.html.trim());
  const vis = finJson.datas?.visibleMap || {};
  const finishedCourses = Number(finJson.status) === -1
    ? []
    : (finJson.datas?.scheduleScoreList || []).filter((x) => x && (x.epid || x.coursename)).map((c) => {
      const drop = checkCanDropCourse(status, vis, c);
      return { ...c, canDrop: drop.canDrop, dropLockReason: drop.reason };
    });

  const prop = meta.openTabs[0]?.prop ?? 2;
  const cidRes = await request(`manager/electcourse/findSelectedCidList.do?prop=${prop}`, { encoding: 'utf-8', headers: AJAX_HEADERS, referrer: electiveEntryUrl() });
  const selectedCids = new Set(cidRes.html.trim().split(',').map((s) => s.trim()).filter(Boolean));

  let groupStats = [];
  let groupMemo = '';
  try {
    const gsRes = await request(`manager/electcourse/findScheduleGroupStat.do?propSc=${prop}`, { encoding: 'utf-8', headers: AJAX_HEADERS, referrer: electiveEntryUrl() });
    const gsJson = JSON.parse(gsRes.html.trim());
    groupStats = (gsJson.datas?.stuCourseGroupStatList || []).filter((x) => x && x.name);
    groupMemo = gsJson.datas?.memo || '';
  } catch { /* optional */ }

  let courseStats = [];
  if (meta.student?.userid) {
    try {
      const csRes = await request(`manager/electcourse/findCourseStatistics.do?userid=${encodeURIComponent(meta.student.userid)}`, { encoding: 'utf-8', headers: AJAX_HEADERS, referrer: electiveEntryUrl() });
      courseStats = JSON.parse(csRes.html.trim());
    } catch { /* optional */ }
  }

  return { meta, status, messages, finished: { courses: finishedCourses, visibleMap: vis }, selectedCids, groupStats, groupMemo, courseStats };
}

export async function fetchElectiveDataset(meta) {
  const safeJsonp = async (path) => {
    try {
      const r = await request(path, { encoding: 'utf-8' });
      return parseElectiveJSONP(r.html);
    } catch {
      return [];
    }
  };
  const [arrs, teachers, restrictions, studentCourses, freeCourses] = await Promise.all([
    safeJsonp('tmpfile/ScCourseArrangementList.json'),
    safeJsonp('tmpfile/Schoolteaching.json'),
    safeJsonp('tmpfile/ScStuCourseFreeRestrict.json'),
    meta.student?.userid ? safeJsonp(`tmpfile/s${meta.student.userid}.json`) : Promise.resolve([]),
    safeJsonp('tmpfile/ScStuCourseFreeList.json')
  ]);
  const arrByEpid = new Map();
  const arrByCrGroup = new Map();
  for (const a of arrs) {
    if (a.epid) {
      const k = String(a.epid);
      if (!arrByEpid.has(k)) arrByEpid.set(k, []);
      arrByEpid.get(k).push(a);
    }
    if (a.crgroupid) {
      const k = String(a.crgroupid);
      if (!arrByCrGroup.has(k)) arrByCrGroup.set(k, []);
      arrByCrGroup.get(k).push(a);
    }
  }
  const teachersByEpid = new Map();
  for (const t of teachers) {
    if (!t.epid || !t.realname) continue;
    const k = String(t.epid);
    if (!teachersByEpid.has(k)) teachersByEpid.set(k, []);
    if (!teachersByEpid.get(k).includes(t.realname)) teachersByEpid.get(k).push(t.realname);
  }
  return { studentCourses, freeCourses, restrictions, arrByEpid, arrByCrGroup, teachersByEpid };
}

export async function fetchElectiveCapacities(epids) {
  const map = new Map();
  const clean = epids.map((e) => String(e || '').trim()).filter(Boolean);
  for (let i = 0; i < clean.length; i += 200) {
    const chunk = clean.slice(i, i + 200);
    const body = chunk.map((id) => `epid=${encodeURIComponent(id)}`).join('&');
    const res = await request('manager/electcourse/findCoursecapabilityAmount.do', {
      method: 'POST',
      encoding: 'utf-8',
      headers: { 'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8' },
      body,
      referrer: electiveEntryUrl()
    });
    const list = JSON.parse(res.html.trim() || '[]');
    for (const c of list) {
      if (c && c.epid !== undefined) {
        map.set(String(c.epid), {
          courseCapability: Number(c.courseCapability) || 0,
          amount: Number(c.amount) || 0,
          remainCapability: Number(c.remainCapability) || 0
        });
      }
    }
  }
  return map;
}

export async function fetchElectiveCatalog({ depId = '', keyword = '', page = 1, perPage = 20 } = {}) {
  if (!depId && !keyword) {
    const r = await request('manager/electcourse/prefindcc.do', { encoding: 'utf-8' });
    return parseElectiveCatalogHtml(r.html);
  }
  const r = await request('manager/electcourse/findcc.do', {
    method: 'POST',
    encoding: 'utf-8',
    body: { depid: depId || '1', cname: keyword.trim(), pagingNumberPer: String(perPage), pagingPage: String(page) }
  });
  return parseElectiveCatalogHtml(r.html);
}

export async function fetchElectiveCaptchaDataUrl() {
  const path = `manager/electcourse/getCaptcha.do?${Date.now()}`;
  const res = await fetch(`/academic/${path}`, { credentials: 'include', cache: 'no-store' });
  if (!res.ok) throw new Error(`验证码加载失败（HTTP ${res.status}）`);
  const blob = await res.blob();
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(String(reader.result));
    reader.onerror = () => reject(new Error('验证码读取失败'));
    reader.readAsDataURL(blob);
  });
}

export async function submitElectiveAdd(epids, captchaCode, needCaptcha = true) {
  if (!epids.length) throw new Error('未选择课程');
  if (needCaptcha) {
    const chk = await request(`manager/electcourse/checkCaptcha.do?captchaCode=${encodeURIComponent(captchaCode.trim())}`, {
      method: 'POST',
      encoding: 'utf-8',
      headers: AJAX_HEADERS,
      referrer: electiveEntryUrl()
    });
    if (chk.html.trim().toLowerCase() !== 'true') {
      return { status: -1, message: '验证码不正确，请刷新重试', items: [] };
    }
  }
  const res = await request(`manager/electcourse/electiveSelectCourseAdd.do?epid=${encodeURIComponent(epids.join(','))}`, {
    encoding: 'utf-8',
    headers: AJAX_HEADERS,
    referrer: electiveEntryUrl()
  });
  return parseElectiveSubmitResult(res.html);
}

export async function submitElectiveDrop(epid, rollId) {
  const res = await request(
    `manager/electcourse/electiveRemovestusc.do?epid=${encodeURIComponent(epid)}&rollId=${encodeURIComponent(rollId)}`,
    { encoding: 'utf-8', headers: AJAX_HEADERS, referrer: electiveEntryUrl() }
  );
  return parseElectiveSubmitResult(res.html);
}
