/**
 * 教务处门户（/homepage）栏目常量
 *
 * 门户导航是 `javascript:showColumn(...)`，没有真实 href，栏目只能按 columnId 维护。
 * 集中放在这里，避免散落到视图与解析器里。
 */

/** 信息流栏目（带分页） */
export const PORTAL_COLUMNS = {
  notices: { id: 354, name: '教务公告', per: 8 },
  news: { id: 355, name: '教学新闻', per: 6 },
  hot: { id: 353, name: '热点新闻', per: 4 },
  achievements: { id: 3981, name: '教学成果', per: 4 },
  innovation: { id: 4055, name: '创新创业', per: 6 }
};

/** 资料下载聚合栏目的子栏目（顺序即页面展示顺序） */
export const DOWNLOAD_GROUPS = [
  { id: 442, name: '教学大纲模板' },
  { id: 445, name: '竞赛与期刊' },
  { id: 3508, name: '多媒体教室' },
  { id: 3519, name: '实验室' },
  { id: 443, name: '出国与四六级' },
  { id: 3271, name: '网络教学平台' },
  { id: 444, name: '学生证与缓考' },
  { id: 2730, name: '成果奖励' },
  { id: 2334, name: '毕业证明' },
  { id: 2106, name: '调课动画' },
  { id: 354, name: '考风通知' }
];

/** 机构与制度（单篇栏目，用 info.do 取正文） */
export const PORTAL_PAGES = [
  { key: 'org', columnId: 339, name: '组织机构', summary: '教务处科室设置与人员分工' },
  { key: 'duties', columnId: 340, name: '工作职责', summary: '各科室职责范围' },
  { key: 'flows', columnId: 341, name: '工作流程', summary: '常用业务办理流程' },
  { key: 'majors', columnId: 342, name: '专业设置', summary: '本科专业与学院分布' },
  { key: 'docs', columnId: 343, name: '管理文件', summary: '教学管理规章制度' }
];

/** 常用资料：固定文章，点击时按需加载正文 */
export const USEFUL_ARTICLES = [
  { id: 416, title: '校历及节假日安排', tag: '校历' },
  { id: 3354, title: '新作息时间表', tag: '作息' },
  { id: 3451, title: '教学工作要点（一）', tag: '要点' },
  { id: 3452, title: '教学工作要点（二）', tag: '要点' },
  { id: 3453, title: '教学工作要点（三）', tag: '要点' }
];

/** 教务处处长信箱（门户 346 栏目公开的部门邮箱，页面中用 % 代替 @） */
export const PORTAL_MAILBOX = 'jwccz@hrbust.edu.cn';

/** 教务原生入口：只跳转，不提交 */
export const NATIVE_ENTRIES = [
  {
    moduleId: 2050,
    name: '学生选课',
    description: '选课、退课与课节分组',
    note: '非选课期进入会提示「现在不能选课」',
    icon: 'course'
  },
  {
    moduleId: 2090,
    name: '等级考试报名',
    description: '四六级等等级考试报名与取消',
    note: '报名条件与时间由考试通知决定',
    icon: 'file-text'
  },
  {
    moduleId: 2010,
    name: '重修重考报名',
    description: '重修、重考、补考与缓考申请',
    note: '管理员同意后不可自行取消',
    icon: 'refresh'
  },
  {
    moduleId: 155,
    name: '修改密码',
    description: '教务在线登录密码修改',
    note: '会真实修改账号密码，请谨慎操作',
    icon: 'key'
  }
];

/** 教务模块调度地址：由教务自己决定落到哪个业务页 */
export function nativeEntryUrl(moduleId) {
  return `/academic/accessModule.do?moduleId=${moduleId}`;
}
