<template>
  <div class="space-y-5 sm:space-y-6">
    <!-- 初始认证探测中：MD3E Tonal 骨架屏 -->
    <div v-if="!authChecked && !hasCachedData" class="space-y-5">
      <div class="rounded-[var(--md-sys-shape-corner-extra-large-increased)] bg-[var(--app-color-card-surface)] p-6 space-y-3">
        <UiSkeleton width="9rem" height="1rem" />
        <UiSkeleton height="3.5rem" radius="var(--md-sys-shape-corner-large)" />
      </div>
      <div class="academic-summary-grid grid gap-4 sm:gap-5">
        <div
          v-for="i in 6"
          :key="i"
          class="p-5 rounded-[var(--app-shape-bento)] bg-[var(--app-color-card-surface)] space-y-3"
        >
          <UiSkeleton width="5rem" height="0.875rem" />
          <UiSkeleton width="7rem" height="2rem" />
          <UiSkeleton height="0.75rem" />
        </div>
      </div>
      <div class="p-10 rounded-[var(--app-shape-bento)] bg-[var(--app-color-card-surface)] text-center text-[13px] text-[var(--app-color-on-surface-muted)] flex flex-col items-center gap-3">
        <UiLoadingIndicator size="xl" class="text-[var(--md-sys-color-primary)]" />
        <span>正在连接教务在线网关并验证身份...</span>
      </div>
    </div>

    <!-- 未登录且无离线缓存：集中登录引导 -->
    <div v-else-if="authChecked && !isLoggedIn && !hasCachedData" class="max-w-xl mx-auto py-8">
      <LoginCard />
    </div>

    <!-- 已登录或持离线缓存：对标 Android DashboardScreen 的 M3E Bento 瀑布流 -->
    <template v-else>
      <!-- 1. 顶部编辑式问候栏（命中节日彩蛋时替换左侧日期与「概览」为图片+祝福） -->
      <div class="flex flex-wrap items-center justify-between gap-3 pt-1">
        <div v-if="activeFestival" class="flex items-center gap-3.5 min-w-0">
          <img
            v-if="festivalImage"
            :src="festivalImage"
            :alt="activeFestival.title"
            class="w-20 sm:w-22 h-auto shrink-0 rounded-2xl object-contain"
          />
          <div class="min-w-0">
            <h2 class="text-[22px] sm:text-[26px] leading-[1.2] font-bold tracking-[-0.02em] text-[var(--md-sys-color-on-surface)]">
              {{ activeFestival.title }}
            </h2>
            <p class="text-[13px] text-[var(--md-sys-color-on-surface-variant)] mt-1 leading-relaxed">
              {{ activeFestival.subtitle }}
            </p>
          </div>
        </div>
        <div v-else>
          <div class="text-[13px] font-semibold text-[var(--md-sys-color-primary)] tracking-wide">
            {{ greeting }} · {{ todayDateLabel }} ({{ currentDayName }})
          </div>
          <h2 class="text-[28px] sm:text-[34px] leading-[1.15] font-bold tracking-[-0.025em] text-[var(--md-sys-color-on-surface)] mt-1">
            概览
          </h2>
        </div>
        <div class="flex items-center gap-2">
          <UiButton size="sm" variant="secondary" @click="$emit('navigate', 'timetable')">
            <template #prefix>
              <Icon name="timetable" customClass="w-4 h-4" />
            </template>
            完整课表
          </UiButton>
        </div>
      </div>

      <!-- 2. 全宽今日课程 Hero 焦点卡（对标 Android TodayCourseHeroCard） -->
      <UiBentoCard
        v-if="heroCourses.length === 0"
        tone="surface"
        shape="hero"
        padding="lg"
        interactive
        @click="$emit('navigate', 'timetable')"
      >
        <div class="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
          <div class="flex items-center gap-4 min-w-0">
            <img
              v-if="isHolidayEgg"
              :src="holidayEggImage"
              :alt="holidayEggSubtitle"
              class="w-24 sm:w-28 h-auto shrink-0 rounded-2xl object-contain"
            />
            <UiOrganicIcon
              v-else
              icon="calendar"
              shape="clover"
              tone="primary"
              size="lg"
            />
            <div class="min-w-0">
              <div class="text-[17px] font-bold text-[var(--md-sys-color-on-surface)] tracking-tight">
                {{ isHolidayEgg || isSchoolHoliday || scheduleAdvance.semesterCoursesFinished ? '假期快乐' : '今日课程已全部结束' }}
              </div>
              <div class="text-[13px] text-[var(--md-sys-color-on-surface-variant)] mt-0.5 leading-relaxed">
                {{
                  isHolidayEgg
                    ? holidayEggSubtitle
                    : isSchoolHoliday
                      ? '当前不在教学周内，可前往课表或成绩页核对下学期安排'
                      : scheduleAdvance.semesterCoursesFinished
                        ? '本学期课程已全部结束，祝你假期快乐！'
                        : '放松一下，或提前浏览本周课表与空教室自习'
                }}
              </div>
            </div>
          </div>
          <div class="flex items-center gap-2 shrink-0" @click.stop>
            <UiButton size="sm" variant="secondary" @click="$emit('navigate', 'classroom')">
              自习教室
            </UiButton>
            <UiButton size="sm" variant="primary" @click="$emit('navigate', 'timetable')">
              看课表
            </UiButton>
          </div>
        </div>
      </UiBentoCard>

      <UiBentoCard
        v-else
        tone="course"
        shape="hero"
        padding="lg"
        decor-shape="soft-burst"
        decor-position="top-right"
        :decor-size="148"
        :card-style="getCourseColor(heroCourses[0]).style"
        interactive
        @click="$emit('navigate', 'timetable')"
      >
        <div class="space-y-3.5">
          <!-- 顶栏：下一节状态 + 时间胶囊 + 今日待上数量 -->
          <div class="flex flex-wrap items-center justify-between gap-2">
            <div class="flex flex-wrap items-center gap-2">
              <span class="w-2.5 h-2.5 rounded-full course-dot shrink-0" :style="getCourseColor(heroCourses[0]).style" />
              <span class="text-[13px] font-bold">{{ isTomorrowHero ? '明日第一节' : '下一节' }}</span>
              <span class="inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full text-[12px] font-semibold num-tabular bg-current/10">
                <Icon name="clock" customClass="w-3.5 h-3.5 opacity-80" />
                <span>{{ heroCourses[0].customTimeText || getCombineSlotTime(heroCourses[0].sectionIndex) || heroCourses[0].sectionLabel }}</span>
              </span>
              <span
                v-if="heroCourses[0].category === 'lab'"
                class="px-2 py-0.5 rounded-full text-[11px] font-semibold bg-[var(--md-sys-color-tertiary-container)] text-[var(--md-sys-color-on-tertiary-container)]"
              >实验</span>
              <span
                v-else-if="heroCourses[0].category === 'custom'"
                class="px-2 py-0.5 rounded-full text-[11px] font-semibold bg-[var(--md-sys-color-tertiary-container)] text-[var(--md-sys-color-on-tertiary-container)]"
              >自定</span>
              <span
                v-if="heroCourses[0].isRescheduled"
                class="px-2 py-0.5 rounded-full text-[11px] font-semibold bg-[var(--md-sys-color-secondary-container)] text-[var(--md-sys-color-on-secondary-container)]"
              >调课</span>
            </div>
            <span class="px-3 py-1 rounded-full text-[12px] font-semibold num-tabular bg-current/15">
              {{ isTomorrowHero ? `明日 ${heroCourses.length} 节` : `${heroCourses.length} 节待上` }}
            </span>
          </div>

          <!-- 课程主标题 -->
          <div>
            <h3 class="text-[22px] sm:text-[26px] leading-tight font-bold tracking-tight">
              {{ heroCourses[0].courseName }}
            </h3>
            <div class="flex flex-wrap items-center gap-x-5 gap-y-1.5 text-[13.5px] opacity-85 mt-2">
              <span v-if="heroCourses[0].location" class="inline-flex items-center gap-1.5 font-medium">
                <Icon name="map-pin" customClass="w-4 h-4 shrink-0" />
                {{ heroCourses[0].location }}
              </span>
              <span v-if="heroCourses[0].teacher" class="inline-flex items-center gap-1.5">
                <Icon name="profile" customClass="w-4 h-4 shrink-0" />
                {{ heroCourses[0].teacher }}
              </span>
              <span v-if="heroCourses[0].weeks" class="text-[12.5px] opacity-75 num-tabular">
                {{ heroCourses[0].weeks }}
              </span>
            </div>
          </div>

          <!-- 今日后续课程紧凑预告条 -->
          <div v-if="heroCourses.length > 1" class="pt-3 border-t border-current/15 space-y-1.5">
            <div
              v-for="(later, idx) in heroCourses.slice(1, 3)"
              :key="later.courseName + later.sectionIndex + idx"
              class="flex items-center justify-between gap-3 text-[13px]"
            >
              <div class="flex items-center gap-2.5 min-w-0">
                <span class="text-[12px] font-semibold opacity-75 num-tabular shrink-0">
                  {{ later.customTimeText || getCombineSlotTime(later.sectionIndex) || later.sectionLabel }}
                </span>
                <span class="font-medium truncate">{{ later.courseName }}</span>
              </div>
              <span v-if="later.location" class="text-[12px] opacity-75 truncate shrink-0">
                {{ later.location }}
              </span>
            </div>
            <div v-if="heroCourses.length > 3" class="text-[12px] opacity-70 pt-0.5">
              还有 {{ heroCourses.length - 3 }} 节课程 · 点击查看完整课表
            </div>
          </div>
        </div>
      </UiBentoCard>

      <!-- 3. 核心 Bento 瀑布流网格（保留 .academic-summary-grid 响应容器查询与 2 列缩放校验） -->
      <UiWaterfall grid-class="academic-summary-grid" :max-cols="3">
        <!-- 卡片 1：总 GPA 仪表卡（primaryContainer + Cookie 底纹 + 波浪进度条） -->
        <UiBentoCard
          :data-weight="1.8"
          tone="primary"
          shape="bento"
          decor-shape="cookie"
          decor-position="bottom-right"
          :decor-size="112"
          interactive
          @click="$emit('navigate', 'score')"
        >
          <div class="space-y-3">
            <div class="flex items-center justify-between gap-2">
              <span class="text-[13px] font-semibold opacity-85">总 GPA（五分制）</span>
              <span class="px-2.5 py-0.5 rounded-[var(--app-shape-badge)] text-[11.5px] font-semibold bg-current/10 num-tabular">
                均分 {{ stats.weightedAvg.toFixed(1) }}
              </span>
            </div>

            <div class="flex items-baseline gap-1.5">
              <span class="text-[36px] sm:text-[40px] leading-none font-bold tracking-[-0.03em] num-tabular">
                {{ stats.gpa.toFixed(2) }}
              </span>
              <span class="text-[13px] font-medium opacity-65 num-tabular">/ 5.0</span>
            </div>

            <UiWavyProgress
              :progress="Math.min(1, Math.max(0, stats.gpa / 5))"
              tone="primary"
              label="GPA 进度"
            />

            <div class="text-[12.5px] opacity-75 num-tabular">
              必修已修 {{ stats.totalCredits }} 学分 · 共 {{ stats.courseCount }} 门
            </div>

            <div class="pt-1" @click.stop>
              <GpaCalculationHelp />
            </div>
          </div>
        </UiBentoCard>

        <!-- 卡片 2：学期进度脉冲卡 & 今日剩余课程（严格维持文本结构以保障 E2E /0 门/ 校验） -->
        <UiBentoCard
          :data-weight="1.5"
          tone="secondary"
          shape="bento"
          decor-shape="soft-burst"
          decor-position="top-right"
          :decor-size="98"
          interactive
          @click="$emit('navigate', 'timetable')"
        >
          <div class="space-y-3">
            <div class="flex items-center gap-2 text-[13px] font-semibold opacity-85">
              <Icon name="timetable" customClass="w-4 h-4 shrink-0" />
              <span>学期进度</span>
            </div>

            <div>
              <div class="text-[28px] leading-tight font-bold tracking-tight num-tabular">
                {{ isSchoolHoliday ? '假期中' : `第 ${currentWeek} 周` }}
              </div>
              <div class="text-[12.5px] opacity-75 mt-0.5 num-tabular">
                {{ isSchoolHoliday ? '本学期共 20 教学周' : `共 20 教学周 · ${Math.min(100, Math.round((currentWeek / 20) * 100))}%` }}
              </div>
            </div>

            <UiWavyProgress
              :progress="isSchoolHoliday ? 0 : Math.min(1, currentWeek / 20)"
              tone="secondary"
              label="学期周次进度"
            />

            <!-- 今日剩余课程遥测条（保持 E2E /0 门/ DOM 结构） -->
            <div class="pt-2.5 border-t border-current/12 flex items-center justify-between gap-2">
              <div class="text-[12.5px] font-medium opacity-80">今日剩余课程</div>
              <div class="text-[15px] font-bold num-tabular">
                {{ todayCourses.length }} <span class="text-[12px] font-normal opacity-75">门待上</span>
              </div>
            </div>
          </div>
        </UiBentoCard>

        <!-- 卡片 3：近期考试倒计时卡（对标 Android ExamCountdownBentoCard） -->
        <UiBentoCard
          :data-weight="1.35"
          :tone="examCardTone"
          shape="bento"
          :decor-shape="upcomingExams.length > 0 ? 'clover' : ''"
          decor-position="bottom-right"
          :decor-size="96"
          interactive
          @click="$emit('navigate', 'exam')"
        >
          <div v-if="upcomingExams.length === 0" class="space-y-3">
            <div class="flex items-center justify-between">
              <UiOrganicIcon icon="exam" shape="clover" tone="tertiary" size="md" />
              <Icon name="chevron-right" customClass="w-4 h-4 text-[var(--app-color-on-surface-muted)]" />
            </div>
            <div>
              <div class="text-[16px] font-semibold text-[var(--md-sys-color-on-surface)]">考试日程</div>
              <div class="text-[13px] text-[var(--md-sys-color-on-surface-variant)] mt-0.5">近期暂无待考科目</div>
            </div>
          </div>

          <div v-else class="space-y-2.5">
            <div class="flex items-center justify-between gap-2">
              <span class="text-[13px] font-semibold opacity-85">近期考试</span>
              <span
                v-if="nextExamDays <= 3"
                class="px-2.5 py-0.5 rounded-full text-[11px] font-semibold bg-[var(--md-sys-color-error)] text-[var(--md-sys-color-on-error)]"
              >
                临近
              </span>
              <span
                v-else
                class="px-2.5 py-0.5 rounded-full text-[11px] font-semibold bg-current/10 num-tabular"
              >
                共 {{ upcomingExams.length }} 门
              </span>
            </div>

            <div class="flex items-baseline gap-1">
              <span class="text-[36px] leading-none font-bold tracking-tight num-tabular">
                {{ nextExamDays <= 0 ? '今天' : nextExamDays }}
              </span>
              <span v-if="nextExamDays > 0" class="text-[13px] font-medium opacity-75">天后</span>
            </div>

            <div class="pt-1">
              <div class="text-[15px] font-semibold leading-snug line-clamp-2">
                {{ upcomingExams[0].courseName }}
              </div>
              <div class="text-[12.5px] opacity-75 mt-1 truncate num-tabular">
                {{ upcomingExams[0].location || upcomingExams[0].time || '考场待定' }}
              </div>
            </div>
          </div>
        </UiBentoCard>

        <!-- 卡片 4：培养方案与学分完成度卡（对标 Android CreditsProgressBentoCard） -->
        <UiBentoCard
          :data-weight="1.45"
          tone="surface"
          shape="bento"
          interactive
          @click="$emit('navigate', 'program')"
        >
          <div class="space-y-3">
            <div class="flex items-center justify-between">
              <UiOrganicIcon icon="program" shape="arch" tone="primary" size="md" />
              <Icon name="chevron-right" customClass="w-4 h-4 text-[var(--app-color-on-surface-muted)]" />
            </div>

            <div>
              <div class="text-[13px] font-medium text-[var(--md-sys-color-on-surface-variant)]">培养方案学分</div>
              <div class="flex items-baseline gap-1.5 mt-1">
                <span class="text-[30px] leading-tight font-bold text-[var(--md-sys-color-on-surface)] num-tabular">
                  {{ creditsProgress.earnedTotal }}
                </span>
                <span class="text-[13px] text-[var(--app-color-on-surface-muted)] num-tabular">
                  / {{ creditsProgress.requiredTotal || '待同步' }}
                </span>
              </div>
            </div>

            <template v-if="creditsPercent !== null">
              <UiWavyProgress
                :progress="creditsPercent / 100"
                tone="primary"
                label="培养方案学分完成度"
              />
              <div class="text-[12px] text-[var(--app-color-on-surface-muted)] num-tabular">
                已完成 {{ creditsPercent }}%
              </div>
            </template>
          </div>
        </UiBentoCard>

        <!-- 卡片 5：学业口径核对卡（保留 Web 端学业风险与学位绩点核对） -->
        <UiBentoCard
          :data-weight="1.5"
          tone="surface"
          shape="bento"
          interactive
          @click="$emit('navigate', 'score')"
        >
          <div class="space-y-3.5">
            <div class="flex items-center justify-between gap-2">
              <div>
                <div class="text-[15px] font-semibold text-[var(--md-sys-color-on-surface)]">学业口径核对</div>
                <div class="text-[12px] text-[var(--app-color-on-surface-muted)] mt-0.5">与成绩分析共用同一去重规则</div>
              </div>
              <UiBadge
                size="sm"
                :variant="stats.courseCount === 0 ? 'default' : stats.risk.level === 'none' ? 'success' : 'danger'"
                dot
              >
                {{ stats.courseCount === 0 ? '待同步成绩' : stats.risk.label }}
              </UiBadge>
            </div>

            <div class="grid grid-cols-3 gap-2.5 pt-1">
              <div class="p-3 rounded-[var(--md-sys-shape-corner-large)] bg-[var(--md-sys-color-surface-container-low)]">
                <div class="text-[11.5px] text-[var(--app-color-on-surface-muted)]">学位绩点</div>
                <div
                  class="text-[19px] font-bold num-tabular mt-1"
                  :class="stats.courseCount === 0
                    ? 'text-[var(--app-color-on-surface-muted)]'
                    : stats.degree.qualified ? 'text-[var(--app-color-success)]' : 'text-[var(--app-color-danger)]'"
                >
                  {{ stats.degree.gpa.toFixed(2) }}
                </div>
              </div>
              <div class="p-3 rounded-[var(--md-sys-shape-corner-large)] bg-[var(--md-sys-color-surface-container-low)]">
                <div class="text-[11.5px] text-[var(--app-color-on-surface-muted)]">补考 / 重修</div>
                <div
                  class="text-[19px] font-bold num-tabular mt-1"
                  :class="stats.courseCount === 0
                    ? 'text-[var(--app-color-on-surface-muted)]'
                    : stats.recommend.qualified ? 'text-[var(--app-color-success)]' : 'text-[var(--app-color-danger)]'"
                >
                  {{ stats.retakeCount }}
                </div>
              </div>
              <div class="p-3 rounded-[var(--md-sys-shape-corner-large)] bg-[var(--md-sys-color-surface-container-low)]">
                <div class="text-[11.5px] text-[var(--app-color-on-surface-muted)]">挂科学分</div>
                <div
                  class="text-[19px] font-bold num-tabular mt-1"
                  :class="stats.courseCount === 0
                    ? 'text-[var(--app-color-on-surface-muted)]'
                    : stats.risk.level === 'none' ? 'text-[var(--md-sys-color-on-surface)]' : 'text-[var(--app-color-danger)]'"
                >
                  {{ stats.risk.failedCredits }}
                </div>
              </div>
            </div>
          </div>
        </UiBentoCard>

        <!-- 卡片 6：紧凑 2×2 教务工具卡（对标 Android CompactToolsBentoCard） -->
        <UiBentoCard :data-weight="1.5" tone="surface" shape="bento" padding="sm">
          <div class="grid grid-cols-2 gap-2.5">
            <button
              v-for="tool in compactTools"
              :key="tool.target"
              type="button"
              class="p-3.5 rounded-[var(--md-sys-shape-corner-large)] bg-[var(--md-sys-color-surface-container-low)] hover:bg-[var(--md-sys-color-surface-container-high)] active:scale-[0.95] transition-all duration-150 cursor-pointer flex flex-col items-center text-center gap-2 group"
              @click="$emit('navigate', tool.target)"
            >
              <div
                class="w-11 h-11 rounded-[var(--md-sys-shape-corner-large)] flex items-center justify-center transition-transform duration-200 group-hover:scale-105"
                :class="tool.tileClass"
              >
                <Icon :name="tool.icon" customClass="w-5 h-5" />
              </div>
              <span class="text-[12.5px] font-semibold text-[var(--md-sys-color-on-surface)] truncate w-full">
                {{ tool.label }}
              </span>
            </button>
          </div>
        </UiBentoCard>

        <!-- 卡片 7：教务动态入口卡 -->
        <UiBentoCard
          :data-weight="1.15"
          tone="surface"
          shape="bento"
          interactive
          @click="$emit('navigate', 'portal')"
        >
          <div class="space-y-3">
            <div class="flex items-center justify-between">
              <UiOrganicIcon icon="notice" shape="clover" tone="primary" size="md" />
              <Icon name="chevron-right" customClass="w-4 h-4 text-[var(--app-color-on-surface-muted)]" />
            </div>
            <div>
              <div class="text-[16px] font-semibold text-[var(--md-sys-color-on-surface)]">教务动态</div>
              <div class="text-[12.5px] text-[var(--md-sys-color-on-surface-variant)] mt-0.5 leading-relaxed">
                公告、新闻、资料下载与教学成果，免登录可查看
              </div>
            </div>
          </div>
        </UiBentoCard>

        <!-- 卡片 8：空教室高频入口卡 -->
        <UiBentoCard
          :data-weight="1.15"
          tone="surface"
          shape="bento"
          interactive
          @click="$emit('navigate', 'classroom')"
        >
          <div class="space-y-3">
            <div class="flex items-center justify-between">
              <UiOrganicIcon icon="classroom" shape="arch" tone="secondary" size="md" />
              <Icon name="chevron-right" customClass="w-4 h-4 text-[var(--app-color-on-surface-muted)]" />
            </div>
            <div>
              <div class="text-[16px] font-semibold text-[var(--md-sys-color-on-surface)]">空教室与自习</div>
              <div class="text-[12.5px] text-[var(--md-sys-color-on-surface-variant)] mt-0.5 leading-relaxed">
                按校区与教学楼实时查找空闲自习室
              </div>
            </div>
            <span class="inline-flex px-2.5 py-0.5 rounded-[var(--app-shape-badge)] text-[11px] font-medium bg-[var(--md-sys-color-surface-container-high)] text-[var(--md-sys-color-on-surface-variant)]">
              自习推荐
            </span>
          </div>
        </UiBentoCard>

        <!-- 卡片 9：教学进程入口卡 -->
        <UiBentoCard
          :data-weight="1.15"
          tone="surface"
          shape="bento"
          interactive
          @click="$emit('navigate', 'process')"
        >
          <div class="space-y-3">
            <div class="flex items-center justify-between">
              <UiOrganicIcon icon="process" shape="cookie" tone="tertiary" size="md" />
              <Icon name="chevron-right" customClass="w-4 h-4 text-[var(--app-color-on-surface-muted)]" />
            </div>
            <div>
              <div class="text-[16px] font-semibold text-[var(--md-sys-color-on-surface)]">教学进程</div>
              <div class="text-[12.5px] text-[var(--md-sys-color-on-surface-variant)] mt-0.5 leading-relaxed">
                校历周次、军训实习、考试与放假阶段总览
              </div>
            </div>
            <span class="inline-flex px-2.5 py-0.5 rounded-[var(--app-shape-badge)] text-[11px] font-medium bg-[var(--md-sys-color-surface-container-high)] text-[var(--md-sys-color-on-surface-variant)]">
              校历视图
            </span>
          </div>
        </UiBentoCard>

        <!-- 卡片 10：最新教务通知卡 -->
        <UiBentoCard
          :data-weight="1.6"
          tone="surface"
          shape="bento"
        >
          <div class="space-y-3">
            <div class="flex items-center justify-between gap-2">
              <UiBadge variant="accent" size="sm">教务通知</UiBadge>
              <button
                type="button"
                class="text-[12px] font-semibold text-[var(--md-sys-color-primary)] hover:underline cursor-pointer"
                @click="$emit('navigate', 'notice')"
              >
                全部 {{ notices.length > 0 ? `(${notices.length})` : '' }} →
              </button>
            </div>

            <div v-if="latestNotices.length === 0" class="text-[13px] text-[var(--app-color-on-surface-muted)] py-2">
              本周暂无发布的教学运行新公告
            </div>

            <div v-else class="space-y-1.5">
              <button
                v-for="(n, idx) in latestNotices"
                :key="idx"
                type="button"
                class="w-full text-left p-2.5 -mx-1 rounded-[var(--md-sys-shape-corner-medium)] hover:bg-[var(--md-sys-color-surface-container-low)] transition-colors cursor-pointer"
                @click="$emit('navigate', 'notice')"
              >
                <div class="text-[13px] font-medium text-[var(--md-sys-color-on-surface)] line-clamp-2 leading-snug">
                  {{ n.title }}
                </div>
                <div v-if="n.date" class="text-[11.5px] text-[var(--app-color-on-surface-muted)] font-mono num-tabular mt-1">
                  {{ n.date }}
                </div>
              </button>
            </div>
          </div>
        </UiBentoCard>
      </UiWaterfall>
    </template>
  </div>
</template>

<script setup>
import { computed, ref, onUnmounted } from 'vue';
import GpaCalculationHelp from '@/components/GpaCalculationHelp.vue';
import UiBentoCard from '@/components/ui/UiBentoCard.vue';
import UiOrganicIcon from '@/components/ui/UiOrganicIcon.vue';
import UiWavyProgress from '@/components/ui/UiWavyProgress.vue';
import UiLoadingIndicator from '@/components/ui/UiLoadingIndicator.vue';
import UiSkeleton from '@/components/ui/UiSkeleton.vue';
import UiWaterfall from '@/components/ui/UiWaterfall.vue';
import UiButton from '@/components/ui/UiButton.vue';
import UiBadge from '@/components/ui/UiBadge.vue';
import Icon from '@/components/icons/Icon.vue';
import LoginCard from '@/components/auth/LoginCard.vue';
import { useSession } from '@/composables/useSession.js';
import { useAcademicData } from '@/composables/useAcademicData.js';
import { buildAcademicStats, computeCreditsProgress } from '@/services/academic/stats.js';
import { getCombineSlotTime, getCourseTimeRange, hasCourseEnded } from '@/utils/periodTimes.js';
import { getCourseColor } from '@/utils/courseColors.js';
import { isCourseActiveInWeek } from '@/utils/courseWeeks.js';
import { buildEffectiveTimetableCells } from '@/utils/timetableOverrides.js';
import { resolveScheduleAdvance } from '@/utils/timetableDates.js';
import { teachingWeekOn } from '@/utils/schoolCalendar.js';
import { parseExamDateTime } from '@/utils/examTime.js';
import holidayWinterImg from '@/assets/holiday-winter.webp';
import holidaySummerImg from '@/assets/holiday-summer.webp';
import holidayChristmasImg from '@/assets/holiday-christmas.webp';
import holidayChristmasEveImg from '@/assets/holiday-christmas-eve.webp';
import holidayNewYearImg from '@/assets/holiday-new-year.webp';
import holidayEasterImg from '@/assets/holiday-easter.webp';
import holidayHalloweenImg from '@/assets/holiday-halloween.webp';
import holidayChuxiImg from '@/assets/holiday-chuxi.webp';
import holidaySpringFestivalImg from '@/assets/holiday-spring-festival.webp';
import holidayLanternFestivalImg from '@/assets/holiday-lantern-festival.webp';
import holidayDragonBoatImg from '@/assets/holiday-dragon-boat.webp';
import holidayMidAutumnImg from '@/assets/holiday-mid-autumn.webp';
import holidayThanksgivingImg from '@/assets/holiday-thanksgiving.webp';
import holidaySetsubunImg from '@/assets/holiday-setsubun.webp';
import holidayYiPengImg from '@/assets/holiday-yi-peng.webp';

defineEmits(['navigate']);

const { isLoggedIn, authChecked, currentWeek, semesterTeachingWeeks, isSchoolHoliday } = useSession();
// 登录后数据全部走本地缓存，仅顶栏刷新按钮与每日首次打开会触网
const {
  scores,
  plan,
  timetableCombine,
  timetableReschedules,
  timetableCustomCourses,
  timetableCancelledCourses,
  exams,
  notices,
  hasCachedData
} = useAcademicData();

const stats = computed(() => buildAcademicStats(scores.value));

// 与"培养方案与学分"页共用同一函数，保证两页数据完全一致
const creditsProgress = computed(() =>
  computeCreditsProgress(scores.value, plan.value?.groups || [], {
    planTotalCredits: plan.value?.totalRequiredCredits
  })
);

const creditsPercent = computed(() => {
  const earned = Number(creditsProgress.value?.earnedTotal);
  const req = Number(creditsProgress.value?.requiredTotal);
  if (!Number.isFinite(earned) || !Number.isFinite(req) || req <= 0) return null;
  return Math.min(100, Math.round((earned / req) * 100));
});

const dayMap = ['周日', '周一', '周二', '周三', '周四', '周五', '周六'];
const now = ref(new Date());
const clock = setInterval(() => { now.value = new Date(); }, 30_000);
onUnmounted(() => clearInterval(clock));

const currentDayIndex = computed(() => now.value.getDay() || 7);
const currentDayName = computed(() => dayMap[now.value.getDay()]);
const todayDateLabel = computed(() => {
  const m = String(now.value.getMonth() + 1).padStart(2, '0');
  const d = String(now.value.getDate()).padStart(2, '0');
  return `${now.value.getFullYear()}-${m}-${d}`;
});

const greeting = computed(() => {
  const h = now.value.getHours();
  if (h >= 5 && h <= 8) return '早上好';
  if (h >= 9 && h <= 11) return '上午好';
  if (h >= 12 && h <= 13) return '中午好';
  if (h >= 14 && h <= 17) return '下午好';
  return '晚上好';
});

const todayCourses = computed(() => {
  if (isSchoolHoliday.value) return [];
  const cells = buildEffectiveTimetableCells({
    rawCells: timetableCombine.value?.cells || [],
    week: currentWeek.value,
    viewMode: 'combine',
    reschedules: timetableReschedules.value,
    customCourses: timetableCustomCourses.value
  });
  return cells
    .filter(
      c =>
        !c.isMovedOut &&
        c.day === currentDayIndex.value &&
        isCourseActiveInWeek(c, currentWeek.value) &&
        !hasCourseEnded(c, now.value, 'combine')
    )
    .toSorted((a, b) => {
      const ta = getCourseTimeRange(a, 'combine')?.startMinutes ?? a.sectionIndex * 100;
      const tb = getCourseTimeRange(b, 'combine')?.startMinutes ?? b.sectionIndex * 100;
      return ta - tb;
    });
});

const scheduleAdvance = computed(() =>
  resolveScheduleAdvance({
    rawCells: timetableCombine.value?.cells || [],
    reschedules: timetableReschedules.value,
    customCourses: timetableCustomCourses.value,
    cancelledCourses: timetableCancelledCourses.value,
    exams: exams.value,
    currentWeek: currentWeek.value,
    semesterTeachingWeeks: semesterTeachingWeeks.value,
    isSchoolHoliday: isSchoolHoliday.value,
    now: now.value,
    weekForDate: teachingWeekOn
  })
);

const tomorrowCourses = computed(() => {
  if (isSchoolHoliday.value || scheduleAdvance.value.semesterCoursesFinished) return [];
  const targetWeek = scheduleAdvance.value.tomorrowWeek;
  if (!targetWeek) return [];
  const cells = buildEffectiveTimetableCells({
    rawCells: timetableCombine.value?.cells || [],
    week: targetWeek,
    viewMode: 'combine',
    reschedules: timetableReschedules.value,
    customCourses: timetableCustomCourses.value,
    cancelledCourses: timetableCancelledCourses.value,
    exams: exams.value,
    weekForDate: teachingWeekOn
  });
  return cells
    .filter(
      c =>
        !c.isMovedOut &&
        !c.isCancelled &&
        c.day === scheduleAdvance.value.tomorrowDay &&
        isCourseActiveInWeek(c, targetWeek)
    )
    .toSorted((a, b) => {
      const ta = getCourseTimeRange(a, 'combine')?.startMinutes ?? a.sectionIndex * 100;
      const tb = getCourseTimeRange(b, 'combine')?.startMinutes ?? b.sectionIndex * 100;
      return ta - tb;
    });
});

const isTomorrowHero = computed(() => todayCourses.value.length === 0 && tomorrowCourses.value.length > 0);
const heroCourses = computed(() => (todayCourses.value.length > 0 ? todayCourses.value : tomorrowCourses.value));
const activeFestival = computed(() => scheduleAdvance.value.activeFestival);
const FESTIVAL_IMAGES = {
  new_year: holidayNewYearImg,
  chuxi: holidayChuxiImg,
  spring_festival: holidaySpringFestivalImg,
  lantern_festival: holidayLanternFestivalImg,
  easter: holidayEasterImg,
  dragon_boat: holidayDragonBoatImg,
  mid_autumn: holidayMidAutumnImg,
  halloween: holidayHalloweenImg,
  yi_peng: holidayYiPengImg,
  thanksgiving: holidayThanksgivingImg,
  setsubun: holidaySetsubunImg,
  christmas_eve: holidayChristmasEveImg,
  christmas: holidayChristmasImg
};
const festivalImage = computed(() =>
  activeFestival.value ? FESTIVAL_IMAGES[activeFestival.value.id] || '' : ''
);

const hasTimetableData = computed(() =>
  (timetableCombine.value?.cells?.length || 0) > 0 ||
  (timetableCombine.value?.unarranged?.length || 0) > 0 ||
  (timetableCustomCourses.value?.length || 0) > 0
);
const isHolidayEgg = computed(() =>
  hasTimetableData.value &&
  heroCourses.value.length === 0 &&
  (isSchoolHoliday.value || scheduleAdvance.value.semesterCoursesFinished) &&
  upcomingExams.value.length === 0
);
const holidayEggImage = computed(() =>
  scheduleAdvance.value.holidaySeason === 'winter' ? holidayWinterImg : holidaySummerImg
);
const holidayEggSubtitle = computed(() =>
  scheduleAdvance.value.holidaySeason === 'winter' ? '去享受寒假吧' : '去享受暑假吧'
);

function isUpcomingExam(exam) {
  if (!exam.time) return true;
  const parsed = parseExamDateTime(exam.time);
  if (!parsed) return true;

  const today = new Date(now.value.getFullYear(), now.value.getMonth(), now.value.getDate());
  if (parsed.date > today) return true;
  if (parsed.date < today) return false;
  return !parsed.end || parsed.end.getTime() >= now.value.getTime();
}

const upcomingExams = computed(() => {
  return (exams.value || [])
    .filter(isUpcomingExam)
    .toSorted((a, b) => {
      const pa = parseExamDateTime(a.time);
      const pb = parseExamDateTime(b.time);
      const ta = pa ? (pa.start || pa.date).getTime() : Number.MAX_SAFE_INTEGER;
      const tb = pb ? (pb.start || pb.date).getTime() : Number.MAX_SAFE_INTEGER;
      return ta - tb;
    });
});

const nextExamDays = computed(() => {
  const first = upcomingExams.value[0];
  if (!first?.time) return 0;
  const parsed = parseExamDateTime(first.time);
  if (!parsed) return 0;
  const today = new Date(now.value.getFullYear(), now.value.getMonth(), now.value.getDate());
  return Math.max(0, Math.round((parsed.date.getTime() - today.getTime()) / (1000 * 3600 * 24)));
});

const examCardTone = computed(() => {
  if (upcomingExams.value.length === 0) return 'surface';
  return nextExamDays.value <= 3 ? 'error' : 'tertiary';
});

const latestNotices = computed(() => (notices.value || []).slice(0, 3));

const compactTools = [
  {
    label: '课程名录',
    icon: 'course',
    target: 'course',
    tileClass: 'bg-[var(--md-sys-color-primary-container)] text-[var(--md-sys-color-on-primary-container)]'
  },
  {
    label: '教学评价',
    icon: 'evaluation',
    target: 'evaluation',
    tileClass: 'bg-[var(--md-sys-color-tertiary-container)] text-[var(--md-sys-color-on-tertiary-container)]'
  },
  {
    label: '资料查找',
    icon: 'resources',
    target: 'resources',
    tileClass: 'bg-[var(--md-sys-color-secondary-container)] text-[var(--md-sys-color-on-secondary-container)]'
  },
  {
    label: '课程库',
    icon: 'search',
    target: 'course-search',
    tileClass: 'bg-[var(--md-sys-color-surface-container-high)] text-[var(--md-sys-color-primary)]'
  }
];
</script>
