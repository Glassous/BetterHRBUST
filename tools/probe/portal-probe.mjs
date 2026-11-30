#!/usr/bin/env node
/**
 * 教务处门户（/homepage）定向探测
 *
 * 与 probe.mjs 的区别：
 *   · 门户是**公开站点**，不需要登录，也不在 /academic 目录下；
 *   · 首页、公告列表、文章详情、站内搜索都能匿名访问；
 *   · 门户与教务系统共用认证（登录表单提交到 /academic/j_acegi_security_check）。
 *
 * 探测链路：首页 → 栏目列表（可分页）→ 文章详情 → 站内搜索
 * 产物全部落在 `tools/probe/output/homepage/`（已被 output/.gitignore 忽略，不入库）。
 *
 * 用法：
 *   node tools/probe/portal-probe.mjs
 *   node tools/probe/portal-probe.mjs --columns 354,355 --pages 2
 *   node tools/probe/portal-probe.mjs --article 5574 --search 考试
 *   node tools/probe/portal-probe.mjs --no-save           # 只看摘要，不落样本
 *   node tools/probe/portal-probe.mjs --verbose
 *
 * 说明：
 *   · 列表分页参数是 `pagingPage`（不是 page/pageNo），每页 `pagingNumberPer=12`；
 *   · 栏目导航是 `javascript:showColumn('text','339','#','_self')`，没有真实 href，
 *     所以栏目必须按 columnId 显式指定，不能靠爬链接得到；
 *   · 文章 URL 会带 `;jsessionid=...`，落盘/展示前统一剥离。
 */

import fs from 'node:fs';
import path from 'node:path';
import { HttpClient } from './lib/http.mjs';

const BASE = 'http://jwzx.hrbust.edu.cn/';
const DEFAULT_OUT = path.join(process.cwd(), 'tools', 'probe', 'output', 'homepage');

/** 门户栏目：columnId → 名称（2026-11-30 实测） */
const COLUMNS = {
  354: '教务公告',
  355: '教学新闻',
  353: '热点新闻',
  3981: '教学成果',
  4055: '创新创业',
  344: '资料下载',
  339: '组织机构',
  340: '工作职责',
  341: '工作流程',
  342: '专业设置',
  343: '管理文件',
  346: '教务信箱'
};

const HELP = `教务处门户（homepage）探测

用法：
  node tools/probe/portal-probe.mjs [选项]

选项：
  --columns <ids>    要探测的栏目，逗号分隔（默认 354,355,353,3981,4055,344）
  --pages <n>        每个栏目抓几页（默认 1）
  --article <id>     额外抓一篇文章详情（默认取第一个列表的首条）
  --search <词>      执行一次站内搜索
  --search-column <id> 搜索限定栏目（默认 354；留空会命中 0 条）
  --per <n>          每页条数（默认 12，服务端默认值）
  --out <dir>        产物目录（默认 tools/probe/output/homepage）
  --no-save          不写样本文件
  --verbose          打印每个请求
  -h, --help         显示帮助

示例：
  node tools/probe/portal-probe.mjs --columns 354 --pages 2
  node tools/probe/portal-probe.mjs --search 考试 --no-save

说明：
  · 栏目导航是 JS 调用，没有 href，必须用 columnId 指定；
  · 分页参数是 pagingPage，越界会被服务端钳制到最后一页；
  · 门户编码为 UTF-8（不是教务系统的 GBK）。
`;

function parseArgs(argv) {
  const opts = {
    columns: [354, 355, 353, 3981, 4055, 344],
    pages: 1,
    article: '',
    search: '',
    searchColumn: 354,
    per: 12,
    out: DEFAULT_OUT,
    save: true,
    verbose: false
  };
  for (let i = 0; i < argv.length; i++) {
    const a = argv[i];
    const next = () => argv[++i];
    if (a === '-h' || a === '--help') {
      console.log(HELP);
      process.exit(0);
    } else if (a === '--columns') {
      opts.columns = String(next() || '')
        .split(',')
        .map((s) => Number(s.trim()))
        .filter(Boolean);
    } else if (a === '--pages') opts.pages = Math.max(1, Number(next()) || 1);
    else if (a === '--article') opts.article = String(next() || '');
    else if (a === '--search') opts.search = String(next() || '');
    else if (a === '--search-column') opts.searchColumn = Number(next()) || 354;
    else if (a === '--per') opts.per = Math.max(1, Number(next()) || 12);
    else if (a === '--out') opts.out = path.resolve(next() || DEFAULT_OUT);
    else if (a === '--no-save') opts.save = false;
    else if (a === '--verbose') opts.verbose = true;
    else if (a.startsWith('--')) console.warn(`[portal] 忽略未知参数：${a}`);
  }
  return opts;
}

const strip = (html) =>
  String(html || '')
    .replace(/<script[\s\S]*?<\/script>/gi, ' ')
    .replace(/<style[\s\S]*?<\/style>/gi, ' ')
    .replace(/<[^>]+>/g, ' ')
    .replace(/&nbsp;/g, ' ')
    .replace(/&amp;/g, '&')
    .replace(/&lt;/g, '<')
    .replace(/&gt;/g, '>')
    .replace(/\s+/g, ' ')
    .trim();

/** 去掉 URL 里的 jsessionid（服务端 URL 重写产物） */
const cleanUrl = (href) => String(href || '').replace(/;jsessionid=[^?&]*/gi, '').replace(/&amp;/g, '&');

/** 相对地址转绝对地址；门户的相对链接以 /homepage/ 为基准 */
function absolute(href) {
  const clean = cleanUrl(href);
  if (!clean) return '';
  try {
    return new URL(clean, `${BASE}homepage/`).toString();
  } catch {
    return clean;
  }
}

/**
 * 解析列表页：条目 + 分页信息
 *
 * 列表行结构不完全统一（有的 `<li><div><a>标题</a><span>日期</span></div></li>`，
 * 有的没有 div/span），所以按 `<li>` 切块后分别找链接与日期，比整行正则稳。
 */
function parseList(html) {
  const items = [];
  for (const block of html.matchAll(/<li\b[^>]*>([\s\S]*?)<\/li>/gi)) {
    const anchor = block[1].match(/<a\b[^>]*href\s*=\s*["']([^"']+)["'][^>]*>([\s\S]*?)<\/a>/i);
    if (!anchor) continue;

    const href = cleanUrl(anchor[1]);
    // 只保留文章链接：站内 articleId，或校级新闻网的外链（教学成果栏目用）
    if (!/articleId=\d+/.test(href) && !/^https?:\/\/news\.hrbust\.edu\.cn\//.test(href)) continue;

    const date = (block[1].match(/\d{4}-\d{2}-\d{2}/) || [])[0] || '';
    if (!date) continue;

    const title = strip(anchor[2]);
    if (!title) continue;

    const articleId = (href.match(/articleId=(\d+)/) || [])[1] || '';
    const columnId = (href.match(/columnId=(\d+)/) || [])[1] || '';
    items.push({ articleId, columnId, title, date, href: absolute(href) });
  }

  // 共 3,454 条，1 / 288 页
  const summary = html.match(/共\s*<b>([\d,]+)<\/b>\s*条[\s\S]{0,40}?<b>(\d+)<\/b>\s*\/\s*<b>(\d+)<\/b>\s*页/i);
  const pager = summary
    ? {
        total: Number(summary[1].replace(/,/g, '')),
        page: Number(summary[2]),
        pageCount: Number(summary[3])
      }
    : null;

  // 翻页图标：forward(on).gif 表示还有下一页
  const nextOn = /forward\(on\)\.gif/i.test(html);

  return { items, pager, nextOn };
}

/**
 * 解析搜索结果：结果页是表格（tr.classicLookN），不是列表页的 <li> 结构。
 * 列顺序：标题 | 栏目 | 日期 | 浏览次数
 */
function parseSearch(html) {
  const hits = [];
  for (const row of html.matchAll(/<tr\b[^>]*class="classicLook\d*"[^>]*>([\s\S]*?)<\/tr>/gi)) {
    const anchor = row[1].match(/<a\b[^>]*href\s*=\s*["']([^"']*articleId=\d+[^"']*)["'][^>]*>([\s\S]*?)<\/a>/i);
    if (!anchor) continue;
    const cells = [...row[1].matchAll(/<td\b[^>]*>([\s\S]*?)<\/td>/gi)].map((c) => strip(c[1]));
    const date = cells.find((c) => /^\d{4}-\d{2}-\d{2}$/.test(c)) || '';
    const href = cleanUrl(anchor[1]);
    hits.push({
      articleId: (href.match(/articleId=(\d+)/) || [])[1] || '',
      columnId: (href.match(/columnId=(\d+)/) || [])[1] || '',
      title: strip(anchor[2]),
      column: cells[1] || '',
      date,
      href: absolute(href)
    });
  }
  return hits;
}

/** 解析文章详情：标题、发布日期、浏览次数、正文、附件 */
function parseArticle(html, url) {
  const title = strip((html.match(/<title>([\s\S]*?)<\/title>/i) || [])[1] || '');
  const date = (html.match(/发布日期[：:]\s*([\d-]+)/) || [])[1] || '';
  const views = (html.match(/浏览次数[：:]\s*(\d+)/) || [])[1] || '';

  const bodyHtml = (html.match(/<div\s+id="thirdcontent"[^>]*>([\s\S]*?)<\/div>\s*<\/div>/i) || [])[1] || '';
  const text = strip(bodyHtml);

  const attachments = [];
  for (const a of bodyHtml.matchAll(/<a\b[^>]*href\s*=\s*["']([^"']*(?:downloadTheolFile|download)[^"']*)["'][^>]*>([\s\S]*?)<\/a>/gi)) {
    attachments.push({ name: strip(a[2]), href: absolute(a[1]) });
  }

  const images = [...bodyHtml.matchAll(/<img\b[^>]*src\s*=\s*["']([^"']+)["']/gi)]
    .map((m) => absolute(m[1]))
    .filter((src) => !/fckeditor\/.*\.gif$/i.test(src));

  return { url, title, date, views, text, attachments, images };
}

async function main() {
  const opts = parseArgs(process.argv.slice(2));
  const client = new HttpClient({
    baseUrl: BASE,
    timeout: 20000,
    log: opts.verbose ? (msg) => console.log(msg) : () => {}
  });

  if (opts.save) fs.mkdirSync(opts.out, { recursive: true });
  const write = (name, text) => {
    if (!opts.save) return;
    fs.writeFileSync(path.join(opts.out, name), text, 'utf8');
  };

  console.log('门户基址：', BASE);
  console.log('产物目录：', opts.save ? opts.out : '（不落盘）');

  /* ① 首页 */
  console.log('\n① 首页 homepage/index.do');
  const indexRes = await client.get('homepage/index.do', { headers: { Referer: BASE } });
  write('01-index.html', indexRes.text || '');
  console.log(`  ${indexRes.status}  ${indexRes.buffer?.length || 0}B  ${indexRes.charset || ''}`);

  const columns = [];
  const firstArticle = { id: '', columnId: '' };

  /* ② 栏目列表 */
  for (const columnId of opts.columns) {
    const name = COLUMNS[columnId] || `栏目 ${columnId}`;
    for (let page = 1; page <= opts.pages; page++) {
      const query =
        `homepage/infoArticleList.do?sortColumn=publicationDate&pagingNumberPer=${opts.per}` +
        `&columnId=${columnId}&sortDirection=-1&pagingPage=${page}&`;
      let res = await client.get(query, { headers: { Referer: `${BASE}homepage/info.do?columnId=${columnId}` } });
      write(`list-${columnId}-p${page}.html`, res.text || '');

      let parsed = parseList(res.text || '');
      let type = 'list';

      // 纯聚合栏目（如「资料下载」344）在 infoArticleList 下没有直属文章，
      // 回退到栏目页 info.do，它会把子栏目的文章一起列出来。
      if (parsed.items.length === 0) {
        res = await client.get(`homepage/info.do?columnId=${columnId}`, {
          headers: { Referer: `${BASE}homepage/index.do` }
        });
        write(`column-${columnId}.html`, res.text || '');
        parsed = parseList(res.text || '');
        type = 'column';
      }

      const entry = {
        columnId,
        name,
        page,
        type,
        status: res.status,
        bytes: res.buffer?.length || 0,
        pager: parsed.pager,
        nextOn: parsed.nextOn,
        items: parsed.items
      };
      columns.push(entry);

      const total = parsed.pager ? `共 ${parsed.pager.total} 条 / ${parsed.pager.pageCount} 页` : '无分页控件';
      console.log(`  [${name}] 第 ${page} 页  ${res.status}  ${parsed.items.length} 条  ${total}${type === 'column' ? '（栏目聚合）' : ''}`);

      if (!firstArticle.id && parsed.items[0]?.articleId) {
        firstArticle.id = parsed.items[0].articleId;
        firstArticle.columnId = String(columnId);
      }
    }
  }

  /* ③ 文章详情 */
  let article = null;
  const articleId = opts.article || firstArticle.id;
  if (articleId) {
    const res = await client.get(`homepage/infoSingleArticle.do?articleId=${articleId}`);
    write(`article-${articleId}.html`, res.text || '');
    article = parseArticle(res.text || '', `${BASE}homepage/infoSingleArticle.do?articleId=${articleId}`);
    console.log(
      `\n② 文章 ${articleId}  ${res.status}  ${res.buffer?.length || 0}B  ` +
        `发布 ${article.date || '未知'}  附件 ${article.attachments.length} 个  正文 ${article.text.length} 字`
    );
  }

  /* ④ 站内搜索 */
  let search = null;
  if (opts.search) {
    const body = new URLSearchParams({
      // 实测：pubStatus=0 会命中 0 条，留空才返回全部已发布文章
      pubStatus: '',
      // 实测：domainColumnId 留空同样命中 0 条，必须给具体栏目
      domainColumnId: String(opts.searchColumn),
      includeSubColumn: '1',
      keyword: opts.search
    }).toString();
    const res = await client.post('homepage/findArticleList.do', {
      body,
      headers: {
        'Content-Type': 'application/x-www-form-urlencoded',
        Referer: `${BASE}homepage/index.do`
      }
    });
    write(`search-${encodeURIComponent(opts.search)}.html`, res.text || '');
    const hits = parseSearch(res.text || '');
    search = {
      keyword: opts.search,
      columnId: opts.searchColumn,
      status: res.status,
      bytes: res.buffer?.length || 0,
      hits
    };
    console.log(`\n③ 搜索「${opts.search}」 ${res.status}  命中 ${hits.length} 条`);
  }

  /* ⑤ 结构摘要 */
  const structure = {
    generatedAt: new Date().toISOString(),
    baseUrl: BASE,
    encoding: 'utf-8',
    loginForm: {
      action: '/academic/j_acegi_security_check',
      captcha: '/academic/getCaptcha.do',
      fields: ['j_username', 'j_password', 'j_captcha']
    },
    columns: columns.map((c) => ({
      columnId: c.columnId,
      name: c.name,
      page: c.page,
      status: c.status,
      pager: c.pager,
      nextOn: c.nextOn,
      sample: c.items.slice(0, 5)
    })),
    article,
    search
  };
  write('structure.json', JSON.stringify(structure, null, 2));

  console.log('\n完成。样本与 structure.json 位于 output/homepage，仅本地保留。');
  console.log('下一步：按 docs/api/13-portal.md 的字段说明写解析，不要提交 output/。');
}

main().catch((err) => {
  console.error('\n探测失败：', err.message);
  process.exitCode = 1;
});
