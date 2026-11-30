// 门户与课程库解析测试（纯字符串，不依赖浏览器 DOM）
import assert from 'node:assert/strict';
import {
  parsePortalList,
  parsePortalSearch,
  parsePortalArticle,
  parsePortalColumnArticle,
  toPortalProxyPath
} from '../src/services/portal/parser.js';
import { parseCourseList } from '../src/services/academic/courseSearch.js';
import { parseSkillTestScores } from '../src/services/academic/skillTest.js';

/* 1. 列表：过滤导航、剥离 jsessionid、分页与下一页状态 */
const listHtml = `
<ul>
  <li><a href="/homepage/index.do?groupId=">首页</a><span>2026-01-01</span></li>
  <li><div><a href="infoSingleArticle.do?articleId=101&columnId=354;jsessionid=ABC.TH">示例公告一</a><span>2026-11-30</span></div></li>
  <li><a href="infoSingleArticle.do?articleId=102&columnId=354">示例公告二</a><span>2026-11-29</span></li>
  <li><a href="http://news.hrbust.edu.cn/info/1005/1.htm">示例外链</a><span>2026-11-28</span></li>
</ul>
<div class="page">共<b>3,454</b>条，<b>1</b> / <b>288</b>页</div>
<img src="/homepage/styles/forward(on).gif">
`;
const list = parsePortalList(listHtml);
assert.equal(list.items.length, 3, '导航行不应计入文章');
assert.equal(list.items[0].articleId, '101');
assert.equal(list.items[0].href, '/homepage/infoSingleArticle.do?articleId=101&columnId=354');
assert.equal(list.items[0].external, false);
assert.equal(list.items[2].external, true, '校级新闻网外链应标记 external');
assert.deepEqual(list.pager, { total: 3454, page: 1, pageCount: 288 });
assert.equal(list.nextOn, true);

/* 2. 搜索结果：表格结构 */
const searchHtml = `
<table><tr class="classicLook0">
  <td><a href="infoSingleArticle.do?articleId=368&columnId=">示例搜索结果</a></td>
  <td>教学新闻</td>
  <td><div class="c">2020-06-13</div></td>
  <td><div class="c">9471</div></td>
</tr></table>
`;
const hits = parsePortalSearch(searchHtml);
assert.equal(hits.length, 1);
assert.equal(hits[0].title, '示例搜索结果');
assert.equal(hits[0].column, '教学新闻');
assert.equal(hits[0].date, '2020-06-13');

/* 3. 详情：清洗危险标签、去面包屑、附件代理化 */
const articleHtml = `
<title>示例通知</title>
<div id="thirdcontent">
  <div>您当前的位置：<a href="info.do?columnId=354">教务公告</a></div>
  <div class="title">示例通知</div>
  <li>发布日期：2026-11-24</li>
  <li>浏览次数：12</li>
  <div style="color:red" onclick="x()">正文<b>内容</b><script>alert(1)</script>
    <a href="javascript:alert(2)">坏链</a>
    <img src="/homepage/common/a.png">
  </div>
  <p>附件：<a href="downloadTheolFile.do?id=ABC">示例.pdf</a></p>
</div>
`;
const article = parsePortalArticle(articleHtml);
assert.equal(article.title, '示例通知');
assert.equal(article.date, '2026-11-24');
assert.equal(article.views, '12');
assert.equal(article.attachments.length, 1);
assert.equal(article.attachments[0].href, '/homepage/downloadTheolFile.do?id=ABC');
assert.ok(!/<script|onclick|javascript:|style=/i.test(article.html), '危险标签与属性应被清除');
assert.ok(article.html.includes('src="/homepage/common/a.png"'), '图片应改写为代理地址');
assert.ok(!article.html.includes('您当前的位置'), '面包屑应被移除');
assert.ok(!article.html.includes('示例通知</div>'), '与标题重复的块应被移除');

/* 4. 课程库列表：按表头映射字段，跳过翻页行 */
const courseHtml = `
<table class="datalist">
  <tr><th>课程号</th><th>课程名</th><th>学分</th><th>总学时</th><th>开课院系</th><th>考核方式</th></tr>
  <tr><td>A01</td><td>示例课程</td><td>3</td><td>48</td><td>示例学院</td><td>闭卷</td></tr>
  <tr class="PagingTag"><td>1</td><td>2</td><td>3</td><td>4</td><td>5</td><td>6</td></tr>
</table>
`;
const courses = parseCourseList(courseHtml);
assert.equal(courses.length, 1);
assert.deepEqual(courses[0], {
  cid: '',
  code: 'A01',
  name: '示例课程',
  credit: '3',
  hours: '48',
  department: '示例学院',
  exam: '闭卷',
  teacher: ''
});

/* 5. 等级考试成绩：表头 + 数据行 */
const skillHtml = `
<table><tr><th>考试名称</th><th>考试时间</th><th>成绩</th></tr>
<tr><td>示例等级考试</td><td>2026-06-13</td><td>合格</td></tr></table>
`;
const skill = parseSkillTestScores(skillHtml);
assert.deepEqual(skill.headers, ['考试名称', '考试时间', '成绩']);
assert.equal(skill.rows.length, 1);
assert.equal(skill.rows[0][2], '合格');

/* 6. 单页栏目（工作职责/专业设置）：#article 正文、日期与图片代理 */
const columnHtml = `
<div id="article">
  <h2><span>示例栏目职责</span></h2>
  <div id="articleInfo"><ul><li>发布日期：2026-01-02</li><li>浏览次数：9</li></ul></div>
  <hr />
  <div class="body">
    <p><strong>示例栏目职责</strong></p>
    <p><strong>小标题</strong></p>
    <p>第一行<br>第二行</p>
    <p><img src="downloadTheolFile.do?id=XYZ" width="640" height="1266" /></p>
  </div>
</div>
`;
const column = parsePortalColumnArticle(columnHtml);
assert.ok(column, '单页栏目应解析出正文');
assert.equal(column.title, '示例栏目职责');
assert.equal(column.date, '2026-01-02');
assert.equal(column.views, '9');
assert.ok(column.html.includes('<strong>小标题</strong>'), '加粗小标题应保留');
assert.ok(!column.html.includes('示例栏目职责'), '正文首段重复的标题应被移除');
assert.ok(column.html.includes('src="/homepage/downloadTheolFile.do?id=XYZ"'), '图片应代理化');
assert.ok(!column.html.includes('发布日期'), '日期块不应进入正文');
assert.ok(!column.html.includes('<h2'), '标题不应重复进入正文');
assert.ok(column.text.includes('第一行'));

/* 7. 代理路径：站内相对路径与受限前缀 */
assert.equal(toPortalProxyPath('info.do?columnId=339'), '/homepage/info.do?columnId=339');
assert.equal(toPortalProxyPath('/homepage/info.do?columnId=339'), '/homepage/info.do?columnId=339');
assert.equal(toPortalProxyPath('javascript:alert(1)'), '');

console.log('通过：门户列表/搜索/详情清洗、课程库映射、等级考试成绩解析');
