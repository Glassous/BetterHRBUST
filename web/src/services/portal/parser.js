/**
 * 教务处门户 HTML 解析
 *
 * 门户是 TRS 内容管理系统，没有 JSON 接口：
 *   · 列表行结构不统一（有的带外层 div/span，有的没有），按 <li> 切块更稳；
 *   · 搜索结果是 tr.classicLookN 表格，与列表页不同；
 *   · 详情正文是 Word 粘贴的 HTML，含内联样式与危险标签，必须白名单清洗。
 */

const BASE_FOR_URL = 'http://localhost/homepage/';

const NAMED_ENTITIES = {
  amp: '&', lt: '<', gt: '>', quot: '"', apos: "'", nbsp: ' ',
  ldquo: '“', rdquo: '”', lsquo: '‘', rsquo: '’', hellip: '…', mdash: '—'
};

/** 解码常见命名实体与数字实体 */
export function decodePortalEntities(text) {
  return String(text || '').replace(/&(#x[0-9a-f]+|#\d+|[a-z][a-z0-9]*);/gi, (m, body) => {
    if (body[0] === '#') {
      const code = body[1].toLowerCase() === 'x' ? parseInt(body.slice(2), 16) : parseInt(body.slice(1), 10);
      return Number.isFinite(code) && code > 0 && code <= 0x10ffff ? String.fromCodePoint(code) : m;
    }
    return NAMED_ENTITIES[body.toLowerCase()] ?? m;
  });
}

/** 纯文本化：去标签、压缩空白 */
export function toPortalText(html) {
  return decodePortalEntities(String(html || '').replace(/<[^>]+>/g, ' '))
    .replace(/\s+/g, ' ')
    .trim();
}

/** 去 jsessionid 与 HTML 实体，得到可再次请求的路径 */
export function cleanPortalHref(href) {
  return decodePortalEntities(href || '')
    .replace(/;jsessionid=[^?&#]*/gi, '')
    .trim();
}

/** 相对地址 → 同源 /homepage 代理地址；外链保持绝对地址 */
export function toPortalProxyPath(value, base = BASE_FOR_URL) {
  const raw = cleanPortalHref(value);
  if (!raw || /^(javascript|data|mailto):/i.test(raw) || raw.startsWith('#')) return '';
  if (/^https?:\/\//i.test(raw)) return raw;
  try {
    const url = new URL(raw, base);
    const path = url.pathname + url.search;
    if (path.startsWith('/homepage/')) return path;
    return path.startsWith('/') ? `/homepage${path}` : `/homepage/${path}`;
  } catch {
    return '';
  }
}

/** 取指定 id 的 div 内部 HTML（按 div 深度匹配，避免第一个 </div> 截断） */
export function extractPortalDiv(html, id) {
  const source = String(html || '');
  const open = new RegExp(`<div\\b[^>]*\\bid=["']${id}["'][^>]*>`, 'i').exec(source);
  if (!open) return '';
  const start = open.index + open[0].length;
  let depth = 1;
  const tag = /<div\b[^>]*>|<\/div\s*>/gi;
  tag.lastIndex = start;
  let match;
  while ((match = tag.exec(source))) {
    if (/^<\/div/i.test(match[0])) depth -= 1;
    else depth += 1;
    if (depth === 0) return source.slice(start, match.index);
  }
  return source.slice(start);
}

/** 解析列表页：条目 + 分页信息 */
export function parsePortalList(html) {
  const items = [];
  for (const block of String(html || '').matchAll(/<li\b[^>]*>([\s\S]*?)<\/li>/gi)) {
    const anchor = block[1].match(/<a\b[^>]*href\s*=\s*["']([^"']+)["'][^>]*>([\s\S]*?)<\/a>/i);
    if (!anchor) continue;
    const href = cleanPortalHref(anchor[1]);
    const isArticle = /articleId=\d+/.test(href);
    const isNews = /^https?:\/\/news\.hrbust\.edu\.cn\//i.test(href);
    if (!isArticle && !isNews) continue;

    const date = (block[1].match(/\d{4}-\d{2}-\d{2}/) || [])[0] || '';
    if (!date) continue;

    items.push({
      articleId: (href.match(/articleId=(\d+)/) || [])[1] || '',
      columnId: (href.match(/columnId=(\d+)/) || [])[1] || '',
      title: toPortalText(anchor[2]),
      date,
      href: toPortalProxyPath(href),
      external: isNews
    });
  }

  const summary = String(html || '').match(/共\s*<b>([\d,]+)<\/b>\s*条[\s\S]{0,60}?<b>(\d+)<\/b>\s*\/\s*<b>(\d+)<\/b>\s*页/i);
  return {
    items,
    pager: summary
      ? { total: Number(summary[1].replace(/,/g, '')), page: Number(summary[2]), pageCount: Number(summary[3]) }
      : null,
    nextOn: /forward\(on\)\.gif/i.test(String(html || ''))
  };
}

/** 解析搜索结果（tr.classicLookN：标题 | 栏目 | 日期 | 浏览次数） */
export function parsePortalSearch(html) {
  const items = [];
  for (const row of String(html || '').matchAll(/<tr\b[^>]*class="classicLook\d*"[^>]*>([\s\S]*?)<\/tr>/gi)) {
    const anchor = row[1].match(/<a\b[^>]*href\s*=\s*["']([^"']*articleId=\d+[^"']*)["'][^>]*>([\s\S]*?)<\/a>/i);
    if (!anchor) continue;
    const cells = [...row[1].matchAll(/<td\b[^>]*>([\s\S]*?)<\/td>/gi)].map((c) => toPortalText(c[1]));
    items.push({
      articleId: (cleanPortalHref(anchor[1]).match(/articleId=(\d+)/) || [])[1] || '',
      columnId: (cleanPortalHref(anchor[1]).match(/columnId=(\d+)/) || [])[1] || '',
      title: toPortalText(anchor[2]),
      column: cells[1] || '',
      date: cells.find((c) => /^\d{4}-\d{2}-\d{2}$/.test(c)) || '',
      href: toPortalProxyPath(anchor[1])
    });
  }
  return items;
}

const ALLOWED_TAGS = new Set([
  'p', 'br', 'div', 'span', 'strong', 'b', 'em', 'i', 'u', 's', 'sub', 'sup',
  'ul', 'ol', 'li', 'table', 'thead', 'tbody', 'tfoot', 'tr', 'td', 'th',
  'img', 'a', 'h1', 'h2', 'h3', 'h4', 'h5', 'h6', 'blockquote', 'pre', 'code'
]);

const ALLOWED_ATTRS = new Set(['href', 'src', 'alt', 'title', 'colspan', 'rowspan', 'width', 'height']);

function escapePortalAttr(value) {
  return String(value).replace(/&/g, '&amp;').replace(/"/g, '&quot;').replace(/</g, '&lt;');
}

/**
 * 正文白名单清洗：保留段落/表格/图片/链接，去掉脚本、样式、内联样式与事件属性。
 * 图片、附件、站内链接统一改写为 /homepage 代理地址。
 */
export function sanitizePortalHtml(raw, base = BASE_FOR_URL) {
  let html = String(raw || '');
  html = html.replace(/<!--[\s\S]*?-->/g, ' ');
  html = html.replace(/<(script|style|iframe|object|embed|form|input|button|textarea|select|noscript)\b[\s\S]*?<\/\1>/gi, ' ');
  html = html.replace(/<\/?(script|style|iframe|object|embed|form|input|button|textarea|select|noscript|meta|link|html|head|body)\b[^>]*>/gi, ' ');

  return html.replace(/<(\/?)([a-zA-Z][a-zA-Z0-9]*)((?:"[^"]*"|'[^']*'|[^>])*)>/g, (match, closing, name, attrs) => {
    const tag = name.toLowerCase();
    if (!ALLOWED_TAGS.has(tag)) return '';
    if (closing) return `</${tag}>`;

    const kept = [];
    let linkHref = '';
    for (const attr of attrs.matchAll(/([a-zA-Z_:][-a-zA-Z0-9_:.]*)\s*=\s*("([^"]*)"|'([^']*)')/g)) {
      const key = attr[1].toLowerCase();
      const value = attr[3] ?? attr[4] ?? '';
      if (!ALLOWED_ATTRS.has(key) || /^on/i.test(key)) continue;
      if (key === 'href') {
        const href = toPortalProxyPath(value, base);
        if (!href) continue;
        linkHref = href;
        kept.push(`href="${escapePortalAttr(href)}"`);
      } else if (key === 'src') {
        const src = toPortalProxyPath(value, base);
        if (!src) continue;
        kept.push(`src="${escapePortalAttr(src)}"`);
      } else {
        kept.push(`${key}="${escapePortalAttr(decodePortalEntities(value))}"`);
      }
    }
    if (tag === 'a' && /^https?:\/\//i.test(linkHref)) {
      kept.push('target="_blank"', 'rel="noopener noreferrer"');
    }
    return `<${tag}${kept.length ? ` ${kept.join(' ')}` : ''}>`;
  });
}

/**
 * 去掉正文里重复的页面装饰：
 *   · 「您当前的位置：…」面包屑
 *   · 「发布日期：…」「浏览次数：…」元信息（弹窗头部已展示）
 *   · fckeditor 的 rar/pdf 装饰小图标
 */
function stripPortalChrome(html, title = '') {
  let cleaned = String(html || '');
  cleaned = cleaned.replace(
    /<(div|p|li)\b[^>]*>((?:(?!<\/\1>)[\s\S])*?)<\/\1>/gi,
    (match, tag, inner) => {
      const text = toPortalText(inner);
      if (!text || text.length > 300) return match;
      if (/您当前的位置/.test(text)) return '';
      if (title && text === title) return '';
      if (/发布日期[：:]/.test(text) && text.length < 80) return '';
      if (/浏览次数[：:]/.test(text) && text.length < 80) return '';
      return match;
    }
  );
  cleaned = cleaned.replace(/<img\b[^>]*src=["'][^"']*fckeditor[^"']*\.gif["'][^>]*>/gi, '');
  return cleaned;
}

/** 解析文章详情；外链文章返回 external 标记，由视图提供「打开原文」 */
export function parsePortalArticle(html, options = {}) {
  const source = String(html || '');
  const title = toPortalText((source.match(/<title>([\s\S]*?)<\/title>/i) || [])[1] || '');
  const date = (source.match(/发布日期[：:]\s*([\d-]+)/) || [])[1] || '';
  const views = (source.match(/浏览次数[：:]\s*(\d+)/) || [])[1] || '';
  const body = stripPortalChrome(extractPortalDiv(source, 'thirdcontent'), title);

  const attachments = [];
  for (const anchor of body.matchAll(/<a\b[^>]*href\s*=\s*["']([^"']*(?:downloadTheolFile|\.(?:pdf|docx?|xlsx?|pptx?|zip|rar))[^"']*)["'][^>]*>([\s\S]*?)<\/a>/gi)) {
    attachments.push({
      name: toPortalText(anchor[2]) || '附件',
      href: toPortalProxyPath(anchor[1], options.base)
    });
  }

  const cleanHtml = sanitizePortalHtml(body, options.base);
  return {
    title,
    date,
    views,
    html: cleanHtml,
    text: toPortalText(cleanHtml).slice(0, 600),
    attachments,
    isExternal: options.external === true
  };
}

/**
 * 解析单页栏目（info.do?columnId=…）
 *
 * 这类栏目没有文章列表，正文在 `#article` 里：
 *   <div id="article">
 *     <h2>标题</h2>
 *     <div id="articleInfo"><ul><li>发布日期…</li><li>浏览次数…</li></ul></div>
 *     <hr>
 *     <div class="body">正文（段落 / 图片 / 表格）</div>
 *   </div>
 *
 * 「工作职责(340)」「专业设置(342)」「工作流程(341)」「教务信箱(346)」都是这个结构。
 * 专业设置只有一张表格图片（downloadTheolFile.do），必须走代理并允许缩放。
 */
export function parsePortalColumnArticle(html, base = BASE_FOR_URL) {
  const source = String(html || '');
  const article = extractPortalDiv(source, 'article');
  if (!article) return null;

  const title = toPortalText((article.match(/<h2\b[^>]*>([\s\S]*?)<\/h2>/i) || [])[1] || '');
  const info = extractPortalDiv(article, 'articleInfo');
  const date = (info.match(/发布日期[：:]\s*([\d-]+)/) || article.match(/发布日期[：:]\s*([\d-]+)/) || [])[1] || '';
  const views = (info.match(/浏览次数[：:]\s*(\d+)/) || article.match(/浏览次数[：:]\s*(\d+)/) || [])[1] || '';

  // 正文：去掉标题、日期/浏览块与横线，其余交给白名单清洗
  let body = article
    .replace(/<h2\b[\s\S]*?<\/h2>/i, '')
    .replace(/<div\b[^>]*id=["']articleInfo["'][\s\S]*?<\/div>/i, '')
    .replace(/<hr\b[^>]*>/gi, '');

  // 部分栏目正文首段重复一次标题（<p><strong>标题</strong></p>），弹窗头部已有，去掉
  const firstParagraph = body.match(/<p\b[^>]*>([\s\S]*?)<\/p>/i);
  if (firstParagraph && title && toPortalText(firstParagraph[1]) === title) {
    body = body.replace(firstParagraph[0], '');
  }

  // 专业设置这类栏目正文只有一张表格图片，没有文字，不能仅凭文本判空
  const hasContent = Boolean(toPortalText(body)) || /<(img|table|iframe)\b/i.test(body);
  if (!hasContent) return null;

  const cleanHtml = sanitizePortalHtml(body, base);
  return {
    title,
    date,
    views,
    html: cleanHtml,
    text: toPortalText(cleanHtml).slice(0, 800),
    attachments: [],
    isExternal: false
  };
}
