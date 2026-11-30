/**
 * 课程库检索（manager/querycourse/course_list.jsdo）
 *
 * 该列表接口在 web 端尚未拿到有效会话验证，参数与表头映射取自 Android 端已跑通的实现：
 *   POST manager/querycourse/course_list.jsdo
 *   depid/trgroup/keyword/keyvalue/roomsort/emanner/emode/status/orderby/orderseq
 *
 * 解析按表头定位列，避免课程库改版后列顺序漂移。
 * 若接口返回登录页，client.js 会抛 isSessionExpired；页面据此提示登录。
 */

import { request } from './client.js';

const ENDPOINT = 'manager/querycourse/course_list.jsdo';

/** 去掉 HTML 标签并解码常见实体 */
function cellText(html) {
  return String(html || '')
    .replace(/<[^>]+>/g, ' ')
    .replace(/&nbsp;/g, ' ')
    .replace(/&amp;/g, '&')
    .replace(/&lt;/g, '<')
    .replace(/&gt;/g, '>')
    .replace(/&quot;/g, '"')
    .replace(/\s+/g, ' ')
    .trim();
}

/** 按表头定位列下标 */
function locateColumns(headers) {
  const find = (re, fallback) => {
    const index = headers.findIndex((h) => re.test(h));
    return index >= 0 ? index : fallback;
  };
  return {
    code: find(/课程号|课程代码/, 0),
    name: find(/课程名/, 1),
    credit: find(/学分/, 2),
    hours: find(/总学时|学时/, 3),
    department: find(/院系|系所|部门|开课/, 4),
    exam: find(/考核|考试方式/, -1),
    teacher: find(/任课|教师/, -1)
  };
}

/** 解析课程库列表：按表头映射，跳过翻页行 */
export function parseCourseList(html) {
  const source = String(html || '').replace(/<!--[\s\S]*?-->/g, '');
  const rows = [...source.matchAll(/<tr\b[^>]*>([\s\S]*?)<\/tr>/gi)];
  const headerRow = rows.find((row) => /<th\b/i.test(row[1]));
  if (!headerRow) return [];

  const headers = [...headerRow[1].matchAll(/<th\b[^>]*>([\s\S]*?)<\/th>/gi)].map((m) => cellText(m[1]));
  const columns = locateColumns(headers);

  const items = [];
  let started = false;
  for (const row of rows) {
    const attrs = row[0].slice(0, row[0].indexOf('>') + 1);
    if (!started) {
      if (row === headerRow) started = true;
      continue;
    }
    if (/PagingTag/i.test(attrs)) continue;

    const cells = [...row[1].matchAll(/<td\b[^>]*>([\s\S]*?)<\/td>/gi)].map((m) => cellText(m[1]));
    if (cells.length < 4) continue;

    const code = cells[columns.code] || '';
    const name = cells[columns.name] || '';
    if (!code && !name) continue;

    const cid = (row[1].match(/course_detail\.jsdo\?cid=(\d+)/i) || [])[1] || '';
    items.push({
      cid,
      code,
      name,
      credit: cells[columns.credit] || '',
      hours: cells[columns.hours] || '',
      department: columns.department >= 0 ? cells[columns.department] || '' : '',
      exam: columns.exam >= 0 ? cells[columns.exam] || '' : '',
      teacher: columns.teacher >= 0 ? cells[columns.teacher] || '' : ''
    });
  }
  return items;
}

/**
 * 检索课程库。
 * @param {{keyword:string, keywordType?:'coursename'|'pcourseid'}} options
 */
export async function searchCourses({ keyword, keywordType = 'coursename' }) {
  const text = String(keyword || '').trim();
  if (!text) throw new Error('请输入课程名或课程号');

  const body = {
    depid: '1',
    depname: '哈尔滨理工大学',
    trgroup: '-2',
    trgroupname: '全部',
    keyword: keywordType,
    keywordname: keywordType === 'pcourseid' ? '课程号' : '课程名',
    keyvalue: text,
    roomsort: '-2',
    roomsortname: '全部',
    emanner: '-2',
    emannername: '全部',
    emode: '-2',
    emodename: '全部',
    status: '-2',
    statusname: '全部',
    orderby: '0',
    orderseq: '0'
  };

  const response = await request(ENDPOINT, {
    method: 'POST',
    body,
    encoding: 'gbk',
    referrer: 'manager/querycourse/index.jsdo'
  });

  const items = parseCourseList(response.html);
  const notice = response.html.match(/提示信息[\s\S]{0,200}?<td[^>]*>([\s\S]*?)<\/td>/i)?.[1];
  return { items, notice: notice ? cellText(notice) : '' };
}
