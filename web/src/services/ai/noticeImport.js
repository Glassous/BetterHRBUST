/**
 * AI 调课/补课通知提取（对齐 Android `DeepSeekNotices.kt`）
 *
 * 复用 `chatStream` 通道，在桌面端自动经由 `/__app/ai/chat` 代理，在 Web/油猴端直连模型接口。
 */

import { chatStream } from './client.js';
import { aiReadiness, loadAiConfig } from './config.js';
import { semesterOn } from '@/utils/schoolCalendar.js';
import {
  buildRescheduleSourceMatch,
  formatDaySectionLabel,
  normalizeCancelledCourse,
  normalizeCustomCourse,
  normalizeTimetableReschedule
} from '@/utils/timetableOverrides.js';
import { isCourseActiveInWeek } from '@/utils/courseWeeks.js';

const NOTICE_SYSTEM_PROMPT = `你是教务调课通知提取器。仅从用户提供的一条教务通知中提取结构化排课变更，只返回严格 JSON 对象（不要输出 Markdown 代码块或额外说明）。
字段说明：
- action: 仅可为 "move"（一次调课或同时间更换教室）、"add"（一次新增补课或实验课）、"cancel"（停课或取消课程）、"multiple"（通知含多项不同排课变更）、"unknown"（纯聊天、信息缺失、日期缺失或相对日期存在歧义）。
- course: 课程名字符串，保留通知原文。
- classes: 适用班级数组（如 ["软件24-3","软件24-4"]），通知未限定班级时为空数组 []。
- source: 仅 action="move" 或 "cancel" 时填写原上课时段对象；action="add" 时省略或为 null。
- target: action="move" 或 "add" 时填写目标上课时段对象。
- room: 调整后或新增课程的教室/地点，未注明时为空字符串 ""。
- reason: 仅当 action 为 "unknown"、"cancel" 或 "multiple" 时简短说明需要用户核对的原因。

source / target 对象字段：
- date: 必须为 ISO 年月日 "YYYY-MM-DD"。必须严格区分「通知发布日期」和「实际调课日期」；若通知使用“本周五”“下周一”等相对表述，仅在基于给出的通知发布日期能唯一确定时换算，存在歧义或缺少具体日期时返回 action="unknown" 并说明原因，绝不可猜测。
- weekday: 仅填写通知原文明确提到的星期（周一=1..周日=7）；原文未写星期时省略。
- unit: "combine"（大节，period 为 1..6）或 "base"（小节，period 为 1..12）。
- period: 节次整数（若原文为连续小节如“第9-10节”可写 unit="combine", period=5 或 unit="base", period=9, span=2）。
- span: 选填，连续小节数（1..4），大节或单小节可省略。
- start / end: 选填，仅当原文明确给出起止时刻时填写 "HH:mm"（如 "18:00"、"19:40"），否则省略。`;

function extractJsonObject(raw) {
  const text = String(raw || '').trim();
  const fenced = /```(?:json)?\s*([\s\S]*?)```/i.exec(text);
  const candidate = fenced ? fenced[1].trim() : text;
  const start = candidate.indexOf('{');
  const end = candidate.lastIndexOf('}');
  if (start < 0 || end <= start) {
    throw new Error('模型未返回有效 JSON 对象');
  }
  return JSON.parse(candidate.slice(start, end + 1));
}

function dateToWeekDay(isoDate, fallbackWeek = 1) {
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
    const week = Math.max(1, Math.min(sem.teachingWeeks || 26, Math.floor(diffDays / 7) + 1));
    return { week, day };
  }
  return { week: fallbackWeek, day };
}

export async function parseNoticeWithAi({ noticeText = '', imageDataUrl = '', publishDate = '', currentWeek = 1, rawCells = [] }) {
  const clean = String(noticeText || '').trim();
  if (!clean && !imageDataUrl) {
    throw new Error('请粘贴调课/补课通知正文或上传通知截图');
  }
  const view = await loadAiConfig();
  const state = aiReadiness(view);
  if (!state.ready) {
    throw new Error(state.reason);
  }

  const todayStr = publishDate || new Date().toISOString().slice(0, 10);
  const promptText = `通知发布日期：${todayStr}\n${clean || '请识别图片中的调课或补课通知。'}`;
  const userContent = imageDataUrl
    ? [
        { type: 'text', text: promptText },
        { type: 'image_url', image_url: { url: imageDataUrl } }
      ]
    : promptText;

  const { message } = await chatStream({
    view,
    messages: [
      { role: 'system', content: NOTICE_SYSTEM_PROMPT },
      { role: 'user', content: userContent }
    ],
    tools: [],
    temperature: 0
  });

  const draft = extractJsonObject(message?.content || '');
  const action = String(draft.action || 'unknown');
  if (action === 'unknown' || action === 'multiple') {
    throw new Error(draft.reason || '通知信息不完整或包含多项变更，请补充说明或在 AI 对话中分步处理');
  }

  const courseName = String(draft.course || '').trim();
  if (!courseName) throw new Error('未能识别课程名称');

  if (action === 'add') {
    const tgt = draft.target || {};
    const wd = dateToWeekDay(tgt.date, currentWeek);
    if (!wd) throw new Error('未能确定补课/实验课的具体日期');
    const unit = tgt.unit === 'base' ? 'base' : 'combine';
    const period = Math.max(1, Number(tgt.period) || 1);
    const span = Math.max(1, Math.min(4, Number(tgt.span) || 1));
    const entry = normalizeCustomCourse({
      courseName,
      category: 'custom',
      week: wd.week,
      day: wd.day,
      timeMode: tgt.start && tgt.end && unit === 'base' && span === 1 ? 'custom' : 'slot',
      slotType: unit,
      slotPeriod: period,
      slotSpan: span,
      startTime: tgt.start || '',
      endTime: tgt.end || '',
      location: String(draft.room || '').trim(),
      note: 'AI 通知导入'
    });
    return {
      action: 'add',
      courseName,
      classes: Array.isArray(draft.classes) ? draft.classes : [],
      summary: `第 ${entry.week} 周 · ${formatDaySectionLabel(entry.day, entry.slotPeriod, entry.slotType)}${entry.location ? ` · ${entry.location}` : ''}`,
      entry
    };
  }

  const src = draft.source || {};
  const srcWd = dateToWeekDay(src.date, currentWeek);
  if (!srcWd) throw new Error('未能确定原课程日期');
  const srcCombine = src.unit === 'base' ? Math.ceil((Number(src.period) || 1) / 2) : (Number(src.period) || 1);

  const matchedCell = (rawCells || []).find(c =>
    c &&
    String(c.courseName || '').includes(courseName) &&
    Number(c.day) === srcWd.day &&
    Number(c.sectionIndex) === srcCombine &&
    isCourseActiveInWeek(c, srcWd.week)
  ) || (rawCells || []).find(c =>
    c &&
    String(c.courseName || '').includes(courseName) &&
    isCourseActiveInWeek(c, srcWd.week)
  );

  if (!matchedCell) {
    throw new Error(`未在第 ${srcWd.week} 周课表中找到「${courseName}」的原排课，无法自动匹配`);
  }

  if (action === 'cancel') {
    const record = normalizeCancelledCourse({
      week: srcWd.week,
      sourceMatch: buildRescheduleSourceMatch(matchedCell, 'combine'),
      reason: String(draft.reason || '通知停课').trim()
    });
    return {
      action: 'cancel',
      courseName: matchedCell.courseName,
      classes: Array.isArray(draft.classes) ? draft.classes : [],
      summary: `第 ${srcWd.week} 周 · ${formatDaySectionLabel(matchedCell.day, matchedCell.sectionIndex, 'combine')} 停课`,
      record
    };
  }

  if (action === 'move') {
    const tgt = draft.target || {};
    const tgtWd = dateToWeekDay(tgt.date, srcWd.week) || srcWd;
    const mode = tgt.unit === 'base' ? 'base' : 'combine';
    const tgtPeriod = Math.max(1, Number(tgt.period) || 1);
    const record = normalizeTimetableReschedule({
      week: srcWd.week,
      targetWeek: tgtWd.week,
      sourceMatch: buildRescheduleSourceMatch(matchedCell, 'combine'),
      targetDay: tgtWd.day,
      targetSectionMode: mode,
      targetCombineSection: mode === 'base' ? Math.ceil(tgtPeriod / 2) : tgtPeriod,
      targetBaseSection: mode === 'base' ? tgtPeriod : (tgtPeriod - 1) * 2 + 1,
      location: String(draft.room || matchedCell.location || '').trim(),
      teacher: matchedCell.teacher || '',
      note: 'AI 通知导入'
    });
    const weekLabel = record.targetWeek !== record.week ? `第 ${record.week}→${record.targetWeek} 周` : `第 ${record.week} 周`;
    return {
      action: 'move',
      courseName: matchedCell.courseName,
      classes: Array.isArray(draft.classes) ? draft.classes : [],
      summary: `${weekLabel} · 调至 ${formatDaySectionLabel(record.targetDay, tgtPeriod, mode)}${record.location ? ` · ${record.location}` : ''}`,
      record
    };
  }

  throw new Error(`暂不支持的操作类型：${action}`);
}
