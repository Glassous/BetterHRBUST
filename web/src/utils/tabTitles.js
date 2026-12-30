export const TAB_TITLES = {
  portal: '教务处门户',
  'course-search': '课程库检索',
  'skill-test': '等级考试成绩',
  native: '教务原生功能',
  dashboard: '概览',
  timetable: '智能课程表',
  score: '成绩与GPA分析',
  evaluation: '教学评价助手',
  elective: '选课中心',
  exam: '考试日程与倒计时',
  program: '培养方案与学分',
  process: '教学进程与阶段',
  classroom: '空教室与自习',
  course: '我的课程名录',
  resources: '资料查找',
  profile: '学籍档案与隐私',
  notice: '教学公告与校历',
  feedback: '意见反馈',
  settings: '设置与系统状态',
  language: '语言',
  login: '账号认证'
};

export const TAB_TITLES_EN = {
  portal: 'Academic Portal',
  'course-search': 'Course Catalog',
  'skill-test': 'Proficiency Exams',
  native: 'Native Portal',
  dashboard: 'Overview',
  timetable: 'Timetable',
  score: 'Grades & GPA',
  evaluation: 'Course Evaluation',
  elective: 'Course Enrollment',
  exam: 'Exams',
  program: 'Academic Plan',
  process: 'Academic Calendar',
  classroom: 'Available Classrooms',
  course: 'My Courses',
  resources: 'Resources',
  profile: 'Enrollment Record',
  notice: 'Notices & Calendar',
  feedback: 'Feedback',
  settings: 'Settings',
  language: 'Language',
  login: 'Sign In'
};

export function getTabTitle(tab, locale = 'zh-CN') {
  if (!tab || !Object.hasOwn(TAB_TITLES, tab)) return '';
  const isEn = String(locale || '').toLowerCase().startsWith('en');
  return isEn ? (TAB_TITLES_EN[tab] || TAB_TITLES[tab]) : TAB_TITLES[tab];
}
