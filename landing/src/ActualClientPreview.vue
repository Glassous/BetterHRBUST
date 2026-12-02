<script setup>
import { computed } from 'vue'
import AppLayout from '../../web/src/components/layout/AppLayout.vue'
import DashboardView from '../../web/src/views/DashboardView.vue'
import TimetableView from '../../web/src/views/TimetableView.vue'
import ScoreView from '../../web/src/views/ScoreView.vue'
import ExamView from '../../web/src/views/ExamView.vue'
import ProgramView from '../../web/src/views/ProgramView.vue'
import TeachingProcessView from '../../web/src/views/TeachingProcessView.vue'
import NoticeView from '../../web/src/views/NoticeView.vue'
import ResourcesView from '../../web/src/views/ResourcesView.vue'
import EvaluationView from '../../web/src/views/EvaluationView.vue'
import { useSession } from '../../web/src/composables/useSession.js'
import { useAcademicData } from '../../web/src/composables/useAcademicData.js'
import { useAiChat } from '../../web/src/composables/useAiChat.js'
import { useTheme } from '../../web/src/composables/useTheme.js'
import { registerCourseColors } from '../../web/src/utils/courseColors.js'
const params = new URLSearchParams(location.search)
const view = params.get('client-preview') || 'dashboard'
const session = useSession(), data = useAcademicData()
session.isLoggedIn.value = true; session.authChecked.value = true
session.currentWeek.value = 6; session.semesterTeachingWeeks.value = 19; session.calendarWeekCountKnown.value = true
session.studentNumber.value = '2401234567'; session.studentId.value = 'preview-only'
Object.assign(session.userProfile, { realName:'林同学', studentNumber:'2401234567', college:'计算机科学与技术学院', major:'软件工程', grade:'2024级' })
data.exams.value = [
  { courseId: 'DEMO1', courseName: '计算机网络', time: '2026-10-18 09:00-11:00', location: '示例楼B-203 · 18号', property: '正常考试', countdownDays: 9, isUpcoming: true },
  { courseId: 'DEMO2', courseName: '操作系统', time: '2026-10-24 14:00-16:00', location: '示例楼A-205 · 07号', property: '正常考试', countdownDays: 15, isUpcoming: true }
]
data.notices.value = [
  { id: 'n1', title: '关于开展本学期期中教学检查的通知', content: '各学院、教学单位：现将本学期期中教学检查安排通知如下，请按教学进程做好自查。', date: '2026-10-08', isRead: false },
  { id: 'n2', title: '关于四六级模拟与考场查询提示', content: '请各位同学提前核对准考证与考场座位信息，遵守考场纪律。', date: '2026-10-05', isRead: true }
]
data.currentCourses.value=[]; data.yearOptions.value=[]
const names=['高等数学','数据结构','计算机网络','操作系统','示例课程I','软件工程']
data.scores.value=names.map((name,i)=>({courseId:`DEMO${i}`,courseName:name,score:String([93,95,90,88,96,92][i]),credit:[4,4,3,3,2,3][i],passed:true,property:'必修',examType:'正常考试',courseGroup:'专业基础课程',year:'2025',term:i<3?'1':'2',hours:48}))
data.plan.value={totalRequiredCredits:160,groups:[
  {id:'example',name:'专业基础课程',property:'必修',requiredCredits:48,requiredCourses:12,earnedCredits:19,passedCourses:6,courses:[{code:'DEMO0',name:'高等数学',credit:4,hours:64,property:'必修'},{code:'DEMO1',name:'数据结构',credit:4,hours:64,property:'必修'}]},
  {id:'core',name:'专业核心课程',property:'必修',requiredCredits:32,requiredCourses:9,earnedCredits:12,passedCourses:4,courses:[{code:'DEMO2',name:'计算机网络',credit:3,hours:48,property:'必修'}]}
]}
data.timetableCombine.value={cells:[1,2,3,4,5,6,7].flatMap(day=>[1,3].map((section,i)=>({id:`${day}-${section}`,courseId:`DEMO${(day+i)%6}`,day,sectionIndex:section,sectionLabel:`第${section}大节`,courseName:names[(day+i)%6],teacher:['教师庚','陈老师'][i],location:['示例楼A-110','示例楼A-112'][i],weeks:'1-18周',courseSeq:'1',hoursType:''}))),unarranged:[]}
data.timetableBase.value=data.timetableCombine.value
registerCourseColors(data.timetableCombine.value.cells)
useTheme().setTheme(params.get('theme')==='dark'?'dark':'light')
const viewMap = {
  dashboard: DashboardView,
  timetable: TimetableView,
  gpa: ScoreView,
  exams: ExamView,
  plan: ProgramView,
  process: TeachingProcessView,
  notices: NoticeView,
  resources: ResourcesView,
  evaluation: EvaluationView,
  ai: DashboardView
}
const activeTabMap = { gpa: 'score', process: 'teaching-process', ai: 'dashboard' }
if (view === 'ai') {
  const aiChat = useAiChat()
  aiChat.view.value = {
    config: {
      enabled: true,
      consent: true,
      base_url: 'https://api.deepseek.com/v1',
      model: 'deepseek-chat',
      temperature: 0.2,
      max_tool_rounds: 6,
      timeout_seconds: 30,
      send_profile: true
    },
    hasKey: true,
    mode: 'local',
    apiKey: 'sk-demo-placeholder',
    apiKeyMasked: 'sk-****demo',
    path: ''
  }
  aiChat.sessions.value = [
    { id: 'demo-session-1', title: 'GPA 统计与近期考试查询', updatedAt: Date.now() }
  ]
  aiChat.entries.value = [
    { id: 1, role: 'user', text: '我目前的必修课 GPA 和学位绩点是多少？近期还有哪些考试？', pending: false },
    { id: 2, role: 'tool', text: '已调用 query_gpa · query_exams（只读本地缓存）', pending: false },
    {
      id: 3,
      role: 'assistant',
      text: '根据本地缓存统计（必修课口径）：\n\n- **平均学分绩点 GPA**：`4.23`（加权平均分 `92.3`）\n- **学位绩点**：`4.23`（已达标 ≥ 1.50）\n- **推免资格自检**：必修课全部合格，补考重修 `0 / 2` 门\n\n近期共有 **2 场待考**：\n1. **计算机网络**（9 天后 · 10-18 09:00 · 示例楼B-203 18号）\n2. **操作系统**（15 天后 · 10-24 14:00 · 示例楼A-205 07号）',
      pending: false
    }
  ]
  aiChat.open.value = true
}
const current = computed(() => viewMap[view] || DashboardView)
</script>
<template><AppLayout :active-tab="activeTabMap[view] || view" :initial-collapsed="view === 'ai'"><component :is="current" /></AppLayout></template>
