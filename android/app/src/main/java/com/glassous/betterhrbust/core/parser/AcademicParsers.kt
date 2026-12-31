package com.glassous.betterhrbust.core.parser

import com.glassous.betterhrbust.core.model.*
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.min

/** 课表单元格拆解结果，见 [AcademicParsers.splitCellFields]。 */
data class TimetableCellFields(
    val location: String,
    val teacher: String,
    val weeks: String,
    val hoursType: String
)

object AcademicParsers {

    private val NAMED_ENTITIES = mapOf(
        "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ",
        "copy" to "©", "reg" to "®", "trade" to "™", "hellip" to "…",
        "mdash" to "—", "ndash" to "–", "middot" to "·", "deg" to "°",
        "laquo" to "«", "raquo" to "»",
        "ldquo" to "“", "rdquo" to "”", "lsquo" to "‘", "rsquo" to "’"
    )

    fun stripHtmlComments(html: String?): String {
        if (html.isNullOrEmpty()) return ""
        return html.replace(Regex("<!--[\\s\\S]*?-->"), "")
    }

    fun decodeEntities(text: String?): String {
        if (text == null || !text.contains('&')) return text ?: ""
        val pattern = Regex("&(?:#x([0-9a-fA-F]+)|#([0-9]+)|([a-zA-Z][a-zA-Z0-9]*));")
        var out: String = text
        for (i in 0 until 3) {
            var replaced = false
            val next = pattern.replace(out) { matchResult ->
                replaced = true
                val hex = matchResult.groups[1]?.value
                val dec = matchResult.groups[2]?.value
                val name = matchResult.groups[3]?.value
                when {
                    hex != null -> {
                        val code = hex.toIntOrNull(16)
                        if (code != null && code in 1..0x10FFFF) String(Character.toChars(code)) else matchResult.value
                    }
                    dec != null -> {
                        val code = dec.toIntOrNull(10)
                        if (code != null && code in 1..0x10FFFF) String(Character.toChars(code)) else matchResult.value
                    }
                    name != null -> NAMED_ENTITIES[name.lowercase()] ?: matchResult.value
                    else -> matchResult.value
                }
            }
            if (!replaced || next == out) break
            out = next
        }
        return out
    }

    fun isLoginPage(html: String?): Boolean {
        if (html.isNullOrEmpty()) return false
        val doc = Jsoup.parse(html)
        return doc.selectFirst("form[action*=j_acegi_security_check], input[name=j_captcha]") != null ||
            parseUrupErrorMessage(html)?.trimEnd('！', '!') == "请重新登录" ||
            html.contains("登录信息失效")
    }

    fun parseLoginFailureReason(html: String?): String {
        if (html.isNullOrEmpty()) return "登录失败，请检查学号与密码"
        val text = Jsoup.parse(html).text()
        return when {
            Regex("锁定|已冻结|已禁用|accountLocked", RegexOption.IGNORE_CASE).containsMatchIn(text) -> "账号已被系统锁定，请稍后再试"
            Regex("用户不存在|学号不存在|用户名不存在").containsMatchIn(text) -> "该学号不存在"
            Regex("验证码\\s*(?:输入|校验|验证)?\\s*(错误|已?过期|失效|不正确|无效)|captcha\\s*(invalid|incorrect|expired)", RegexOption.IGNORE_CASE).containsMatchIn(text) -> "验证码错误或已过期，请刷新重试"
            Regex("密码\\s*(?:输入)?\\s*(错误|不正确|无效)|badCredentials|Bad credentials", RegexOption.IGNORE_CASE).containsMatchIn(text) -> "学号或密码错误"
            else -> "登录失败，请检查学号与密码"
        }
    }

    fun parseStudentContext(html: String): StudentContext {
        val doc: Document = Jsoup.parse(html)

        var studentId = ""
        var year = ""
        val ctrtMatch = Regex("""studentid=["']?(\d+)["']?[\s\S]*?year=["']?(\d+)["']?""", RegexOption.IGNORE_CASE).find(html)
        if (ctrtMatch != null) {
            studentId = ctrtMatch.groupValues[1]
            year = ctrtMatch.groupValues[2]
        } else {
            val sidM = Regex("""studentid\s*=\s*["']?(\d+)["']?""", RegexOption.IGNORE_CASE).find(html)
            val yrM = Regex("""year\s*=\s*["']?(\d+)["']?""", RegexOption.IGNORE_CASE).find(html)
            if (sidM != null) studentId = sidM.groupValues[1]
            if (yrM != null) year = yrM.groupValues[1]
        }

        var term = ""
        val termSelect = doc.selectFirst("select[name=term]")
        if (termSelect != null) {
            val selectedOption = termSelect.selectFirst("option[selected]") ?: termSelect.selectFirst("option")
            if (selectedOption != null) {
                term = selectedOption.`val`()
            }
        }

        val courses = mutableListOf<CurrentCourseItem>()
        val table = doc.selectFirst("table.infolist_tab")
        if (table != null) {
            val rows = table.select("tr.infolist_common")
            for (tr in rows) {
                val tds = tr.select("td")
                if (tds.size >= 6) {
                    courses.add(
                        CurrentCourseItem(
                            courseId = tds.getOrNull(0)?.text()?.trim() ?: "",
                            courseSeq = tds.getOrNull(1)?.text()?.trim() ?: "",
                            courseName = tds.getOrNull(2)?.text()?.trim() ?: "",
                            teacher = tds.getOrNull(3)?.text()?.trim() ?: "",
                            credit = tds.getOrNull(4)?.text()?.trim()?.toDoubleOrNull() ?: 0.0,
                            property = tds.getOrNull(5)?.text()?.trim() ?: "",
                            examWay = tds.getOrNull(6)?.text()?.trim() ?: "",
                            examType = tds.getOrNull(7)?.text()?.trim() ?: "",
                            timeAndPlace = tds.getOrNull(9)?.text()?.trim() ?: ""
                        )
                    )
                }
            }
        }

        return StudentContext(studentId = studentId, year = year, term = term, courses = courses)
    }

    fun parseStudentRecordId(html: String): String =
        Jsoup.parse(html).selectFirst("input[type=hidden][name=stuUserId]")?.attr("value")
            ?.takeIf { it.matches(Regex("[0-9]+")) }.orEmpty()

    fun parseSelectedSemester(html: String): Pair<String, String> {
        val doc = Jsoup.parse(html)
        val year = doc.selectFirst("select[name=year] option[selected]")?.attr("value").orEmpty()
        val term = doc.selectFirst("select[name=term] option[selected]")?.attr("value").orEmpty()
        return if (year.matches(Regex("[0-9]+")) && (term == "1" || term == "2")) year to term
        else "" to ""
    }

    fun hasTimetableGrid(html: String): Boolean =
        Jsoup.parse(html).selectFirst("table#timetable tr.infolist_hr_common td") != null

    fun hasCurrentCoursesTable(html: String): Boolean =
        Jsoup.parse(html).selectFirst("table.infolist_tab") != null

    fun parsePersonalInfo(html: String): PersonalInfo {
        val doc: Document = Jsoup.parse(html)
        var studentNumber = ""
        var realName = ""
        var college = ""
        var major = ""
        var direction = ""
        var studentType = ""
        var grade = ""
        var className = ""
        var idCard = ""
        var email = ""
        var phone = ""
        var address = ""
        var postalCode = ""
        var status = ""
        var photoUrl = ""
        val changes = mutableListOf<StatusChange>()

        val photoImg = doc.selectFirst("img[src*=loadphoto_added.jsdo], img[src*=showStudentImage.jsp]")
        if (photoImg != null) {
            photoUrl = photoImg.attr("src")
        }

        val formTable = doc.selectFirst("table.form")
        if (formTable != null) {
            val rows = formTable.select("tr")
            for (row in rows) {
                val ths = row.select("th")
                val tds = row.select("td")
                for (i in 0 until min(ths.size, tds.size)) {
                    val key = ths[i].text().trim()
                    val value = tds[i].text().replace("\u00A0", "").trim()
                    when {
                        key.contains("用户名") -> studentNumber = value
                        key.contains("学籍状态") || key.contains("在籍状态") -> status = value
                        key.contains("真实姓名") -> realName = value
                        key.contains("所在院系") -> college = value
                        key.contains("专业") && !key.contains("方向") -> major = value
                        key.contains("方向") -> direction = value
                        key.contains("学生类别") -> studentType = value
                        key.contains("年级") -> grade = value
                        key.contains("班级") -> className = value
                        key.contains("证件号码") -> idCard = value
                        key.contains("电子邮箱") -> email = value
                        key.contains("联系电话") -> phone = value
                        key.contains("通讯地址") -> address = value
                        key.contains("邮政编码") -> postalCode = value
                    }
                }
            }
        }

        val changesTable = doc.selectFirst("table.datalist")
        if (changesTable != null) {
            val rows = changesTable.select("tr.infolist_hr_common, tr.infolist_common")
            for (tr in rows) {
                val tds = tr.select("td")
                if (tds.size >= 4) {
                    changes.add(
                        StatusChange(
                            type = tds[0].text().trim(),
                            date = tds[1].text().trim(),
                            reason = tds[2].text().trim(),
                            remark = tds[3].text().trim()
                        )
                    )
                }
            }
        }

        return PersonalInfo(
            studentNumber = studentNumber,
            realName = realName,
            college = college,
            major = major,
            direction = direction,
            studentType = studentType,
            grade = grade,
            className = className,
            idCard = idCard,
            email = email,
            phone = phone,
            address = address,
            postalCode = postalCode,
            status = status,
            statusKnown = status.isNotBlank(),
            photoUrl = photoUrl,
            changes = changes
        )
    }

    fun parseTimetable(html: String): TimetableResult {
        val doc: Document = Jsoup.parse(html)
        val cells = mutableListOf<TimetableCell>()
        val unarranged = mutableListOf<UnarrangedCourse>()
        var completeGrid = false

        val table = doc.selectFirst("table#timetable")
        if (table != null) {
            val rows = table.select("tr.infolist_hr_common")
            completeGrid = rows.size == 6 && rows.all { row ->
                val columns = row.select("td")
                columns.size == 7 && columns.withIndex().all { (i, cell) ->
                    cell.id().startsWith("${i + 1}-") && cell.attr("colspan") in listOf("", "1") &&
                        cell.attr("rowspan") in listOf("", "1")
                }
            }
            for ((rowIndex, tr) in rows.withIndex()) {
                val th = tr.selectFirst("th")
                val sectionLabel = if (th != null) {
                    decodeEntities(th.text().replace(Regex("<br\\s*/?>"), "").trim())
                } else {
                    "第${rowIndex + 1}大节"
                }

                val tds = tr.select("td")
                for ((dayIndex, td) in tds.withIndex()) {
                    val id = td.attr("id")
                    val rawHtml = td.html().trim()
                    if (rawHtml.isEmpty() || rawHtml == "&nbsp;" || td.text().trim().isEmpty()) {
                        continue
                    }

                    val lines = rawHtml
                        .split(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE))
                        .map { decodeEntities(it.replace(Regex("<[^>]+>"), "")).trim() }
                        .filter { it.isNotEmpty() }
                    if (lines.isEmpty()) continue

                    var courseName = lines[0]
                    var courseSeq = ""
                    val nameMatch = Regex("""<<?(.*?)(?:>>|;)?(?:\s*;\s*(\d+))?$""").find(courseName)
                    if (nameMatch != null) {
                        courseName = nameMatch.groups[1]?.value ?: courseName
                        courseSeq = nameMatch.groups[2]?.value ?: ""
                    }
                    courseName = courseName.replace(Regex("""^[<《]+|[>》]+$"""), "").trim()

                    // 单元格行数并不固定（缺教师行 / 周次后多一行说明），按内容定位周次行再取字段
                    val fields = splitCellFields(lines)

                    var day = dayIndex + 1
                    var courseId = ""
                    if (id.isNotEmpty()) {
                        val parts = id.split("-")
                        val parsedDay = parts[0].toIntOrNull()
                        if (parsedDay != null && parsedDay in 1..7) day = parsedDay
                        if (parts.size > 1 && parts[1].matches(Regex("""\d+"""))) courseId = parts[1]
                    }

                    cells.add(
                        TimetableCell(
                            id = id,
                            courseId = courseId,
                            day = day,
                            sectionIndex = rowIndex + 1,
                            sectionLabel = sectionLabel,
                            courseName = courseName,
                            courseSeq = courseSeq,
                            location = fields.location,
                            teacher = fields.teacher,
                            weeks = fields.weeks,
                            hoursType = fields.hoursType,
                            rawLines = lines
                        )
                    )
                }
            }
        }

        val noArrTable = doc.selectFirst("table#noArrangement")
        if (noArrTable != null) {
            val rows = noArrTable.select("tr")
            for (i in 1 until rows.size) {
                val tds = rows[i].select("td")
                if (tds.size >= 8) {
                    unarranged.add(
                        UnarrangedCourse(
                            courseId = decodeEntities(tds[0].text().trim()),
                            courseName = decodeEntities(tds[1].text().trim()),
                            courseSeq = decodeEntities(tds[2].text().trim()),
                            teacher = decodeEntities(tds[3].text().trim()),
                            mergeClass = decodeEntities(tds[4].text().trim()),
                            weeks = decodeEntities(tds[5].text().trim()),
                            day = decodeEntities(tds[6].text().trim()),
                            location = decodeEntities(tds[7].text().trim())
                        )
                    )
                }
            }
        }

        return TimetableResult(cells = cells, unarranged = unarranged, completeGrid = completeGrid)
    }

    /**
     * 用本学期课程列表补齐课表单元格的学分与考核方式。
     *
     * 课表页（showTimetable.do）的单元格只有课程名与课序号，学分和考核方式来自 currcourse.jsdo。
     * 关联键与教务口径一致为「课程名 + 课序号」；课序号缺失时，仅在同名课程唯一时按课程名回退。
     */
    fun enrichTimetableCredits(
        cells: List<TimetableCell>,
        courses: List<CurrentCourseItem>
    ): List<TimetableCell> {
        if (cells.isEmpty() || courses.isEmpty()) return cells
        val byKey = courses.groupBy { courseKey(it.courseName, it.courseSeq) }
        val byId = courses.filter { it.courseId.isNotBlank() }.groupBy { it.courseId.trim() }
        val byName = courses.groupBy { it.courseName.trim() }
        return cells.map { cell ->
            if (cell.credit != null && cell.examWay.isNotBlank()) return@map cell
            val keyMatches = byKey[courseKey(cell.courseName, cell.courseSeq)]
            val idMatches = if (cell.courseId.isNotBlank()) byId[cell.courseId.trim()] else null
            val nameMatches = if (cell.courseSeq.isBlank()) byName[cell.courseName.trim()] else null

            val credit = cell.credit ?: pickUnique(
                keyMatches,
                idMatches,
                nameMatches
            ) { it.credit }
            val examWay = cell.examWay.ifBlank {
                pickUnique(
                    keyMatches,
                    idMatches,
                    nameMatches
                ) { it.examWay.trim().takeIf(String::isNotEmpty) }.orEmpty()
            }
            if (credit != cell.credit || examWay != cell.examWay) {
                cell.copy(credit = credit, examWay = examWay)
            } else {
                cell
            }
        }
    }

    /** 按「课程名 + 课序号」→「课程号」→「同名唯一（无课序号时）」查找考核方式。 */
    fun resolveExamWay(
        courseName: String,
        courseSeq: String,
        courseId: String,
        courses: List<CurrentCourseItem>
    ): String {
        if (courses.isEmpty()) return ""
        val byKey = courses.filter { courseKey(it.courseName, it.courseSeq) == courseKey(courseName, courseSeq) }
        val byId = if (courseId.isNotBlank()) courses.filter { it.courseId.trim() == courseId.trim() } else null
        val byName = if (courseSeq.isBlank()) courses.filter { it.courseName.trim() == courseName.trim() } else null
        return pickUnique(byKey, byId, byName) { it.examWay.trim().takeIf(String::isNotEmpty) }.orEmpty()
    }

    private fun <T> pickUnique(
        keyMatches: List<CurrentCourseItem>?,
        idMatches: List<CurrentCourseItem>?,
        nameMatches: List<CurrentCourseItem>?,
        selector: (CurrentCourseItem) -> T?
    ): T? {
        keyMatches?.mapNotNull(selector)?.distinct()?.singleOrNull()?.let { return it }
        idMatches?.mapNotNull(selector)?.distinct()?.singleOrNull()?.let { return it }
        return nameMatches?.mapNotNull(selector)?.distinct()?.singleOrNull()
    }

    private fun courseKey(courseName: String, courseSeq: String): String =
        "${courseName.trim()}#${courseSeq.trim()}"

    /**
     * 从单元格各行拆出地点 / 教师 / 周次 / 学时类型。
     *
     * 教务单元格的常规格式是「课程名 / 地点 / 教师 / 周次 / 学时类型」五行，但行数并不固定：
     * - 没录入任课教师的课程（军训、体育等实践类）会少一行，后续字段整体前移；
     * - 部分课程在周次之后还会多出一行说明（如「一上午」），学时类型被挤到下一行。
     *
     * 按固定下标读取就会错位：缺教师时「学时类型」被当成周次，[isCourseActiveInWeek]
     * 随之判断失效 —— 已结束的课程在后续教学周仍显示为正常颜色。
     * 这里以「周次行」为锚点（同时包含数字与「周」）定位，再按相对位置取其余字段。
     */
    fun splitCellFields(lines: List<String>): TimetableCellFields {
        // 兜底：无法识别周次行时按常规五行位置读取，与原实现保持一致
        val fallback = TimetableCellFields(
            location = lines.getOrNull(1) ?: "",
            teacher = lines.getOrNull(2) ?: "",
            weeks = lines.getOrNull(3) ?: "",
            hoursType = lines.getOrNull(4) ?: ""
        )

        val rest = lines.drop(1)
        val weeksIndex = rest.indexOfFirst { it.contains("周") && it.any { ch -> ch.isDigit() } }
        if (weeksIndex < 0) return fallback

        val before = rest.take(weeksIndex)
        val after = rest.drop(weeksIndex + 1)

        var location = ""
        var teacher = ""
        if (before.size >= 2) {
            location = before[0]
            teacher = before.drop(1).joinToString(" ")
        } else if (before.size == 1) {
            // 只剩一行时无法可靠区分地点与教师：按地点处理（教务中地点通常必填、教师可缺省）。
            // 即便实际是教师名，也只影响这一行的展示，不影响周次判断。
            location = before[0]
        }

        // 周次之后是学时类型；存在多余说明行时优先取带「学时」的那一行
        val hoursType = after.firstOrNull { it.contains("学时") } ?: after.firstOrNull() ?: ""

        return TimetableCellFields(
            location = location,
            teacher = teacher,
            weeks = rest[weeksIndex],
            hoursType = hoursType
        )
    }

    /**
     * 修复历史缓存中的课表单元格。
     *
     * 旧解析器按固定行号取字段，缺教师行时会把学时类型当成周次。本地缓存的 JSON 里
     * 一直保留着 rawLines，读取时按内容重算即可，无需等待下一次联网同步。
     */
    fun normalizeTimetableCells(result: TimetableResult): TimetableResult {
        if (result.cells.isEmpty()) return result
        return result.copy(
            cells = result.cells.map { cell ->
                if (cell.rawLines.size < 2) return@map cell
                val fields = splitCellFields(cell.rawLines)
                cell.copy(
                    location = fields.location,
                    teacher = fields.teacher,
                    weeks = fields.weeks,
                    hoursType = fields.hoursType
                )
            }
        )
    }

    private val WEEK_RANGE_REGEX = Regex("""\d+(?:-\d+)?""")

    private class WeekScheduleMask(
        val allWeeks: Boolean,
        val mask: Long,
        val overflowRanges: List<IntRange>?,
        val isOdd: Boolean,
        val isEven: Boolean
    ) {
        fun matches(targetWeek: Int): Boolean {
            if (isOdd && targetWeek % 2 == 0) return false
            if (isEven && targetWeek % 2 != 0) return false
            if (allWeeks) return true
            if (targetWeek in 1..62) {
                return (mask and (1L shl targetWeek)) != 0L
            }
            return overflowRanges?.any { targetWeek in it } == true
        }
    }

    private val weekMaskCache = ConcurrentHashMap<String, WeekScheduleMask>()

    private fun parseWeekScheduleMask(weeksExpr: String): WeekScheduleMask {
        val isOdd = weeksExpr.contains("单")
        val isEven = weeksExpr.contains("双")
        val matches = WEEK_RANGE_REGEX.findAll(weeksExpr).toList()
        if (matches.isEmpty()) {
            return WeekScheduleMask(
                allWeeks = true,
                mask = 0L,
                overflowRanges = null,
                isOdd = isOdd,
                isEven = isEven
            )
        }
        var mask = 0L
        var overflow: MutableList<IntRange>? = null
        for (match in matches) {
            val raw = match.value
            val dashIdx = raw.indexOf('-')
            val start: Int
            val end: Int
            if (dashIdx < 0) {
                start = raw.toIntOrNull() ?: continue
                end = start
            } else {
                start = raw.substring(0, dashIdx).toIntOrNull() ?: continue
                end = raw.substring(dashIdx + 1).toIntOrNull() ?: start
            }
            if (start <= end) {
                val clampedStart = start.coerceAtLeast(1)
                val clampedEnd = end.coerceAtMost(62)
                for (w in clampedStart..clampedEnd) {
                    mask = mask or (1L shl w)
                }
                if (start < 1 || end > 62) {
                    if (overflow == null) overflow = mutableListOf()
                    overflow.add(start..end)
                }
            }
        }
        return WeekScheduleMask(
            allWeeks = false,
            mask = mask,
            overflowRanges = overflow,
            isOdd = isOdd,
            isEven = isEven
        )
    }

    fun isCourseActiveInWeek(weeksExpr: String?, targetWeek: Int): Boolean {
        if (weeksExpr.isNullOrBlank()) return true
        val cached = weekMaskCache[weeksExpr] ?: parseWeekScheduleMask(weeksExpr).also { parsed ->
            if (weekMaskCache.size >= 512) weekMaskCache.clear()
            weekMaskCache[weeksExpr] = parsed
        }
        return cached.matches(targetWeek)
    }

    /**
     * DJB2 稳定哈希，映射到 12 个固定色板槽位。
     *
     * 课表配色已改用 [com.glassous.betterhrbust.core.ui.theme.CourseColorPalette] 的黄金角 HSL
     * 方案（颜色数量不限），该函数仅作为通用稳定哈希保留，供其他场景与既有测试使用。
     */
    fun hashCourseColor(key: String): Int {
        var hash = 5381L
        for (ch in key.replace(Regex("""\s+"""), "")) {
            hash = (((hash shl 5) + hash) + ch.code) and 0xFFFFFFFFL
        }
        return (hash % 12).toInt()
    }

    fun parseScores(html: String): ScoreResult {
        val doc: Document = Jsoup.parse(html)
        val yearOptions = mutableListOf<YearOption>()
        val yearSelect = doc.selectFirst("select[name=year]")
        if (yearSelect != null) {
            val options = yearSelect.select("option")
            for (opt in options) {
                val value = opt.`val`().trim()
                val label = opt.text().trim()
                if (value.isNotEmpty()) {
                    yearOptions.add(YearOption(value = value, label = label))
                }
            }
        }

        val scores = mutableListOf<ScoreItem>()
        val table = doc.selectFirst("table.datalist")
        if (table != null) {
            val trList = table.select("tr")
            if (trList.size > 1) {
                val ths = trList[0].select("th")
                val headers = ths.map { it.text().trim() }

                val colYear = headers.indexOfFirst { it == "学年" }
                val colTerm = headers.indexOfFirst { it == "学期" }
                val colCode = headers.indexOfFirst { it == "课程号" }
                val colName = headers.indexOfFirst { it == "课程名" }
                val colSeq = headers.indexOfFirst { it == "课序号" }
                val colGroup = headers.indexOfFirst { it == "课组" }
                val colTotal = headers.indexOfFirst { it == "总评" } // 精确匹配总评
                val colCredit = headers.indexOfFirst { it == "学分" }
                val colHours = headers.indexOfFirst { it == "学时" }
                val colProp = headers.indexOfFirst { it == "选课属性" }
                val colRemark = headers.indexOfFirst { it == "备注" }
                val colExamType = headers.indexOfFirst { it == "考试性质" }
                val colPassMark = headers.indexOfFirst { it == "及格标志" }

                // 等级制成绩文本（二级制/五级制/免修类）：总评列本身即是明确的通过结论，
                // 反之为明确的不通过；其余文本（缓考/缺考/未出分）仍按 pending 保守处理（与 web parser.js 同构）
                val passGradeTexts = setOf("优秀", "良好", "中等", "及格", "合格", "通过", "免修", "免听", "免考")
                val failGradeTexts = setOf("不及格", "不合格", "不通过")

                for (i in 1 until trList.size) {
                    val tds = trList[i].select("td")
                    if (tds.isEmpty()) continue

                    fun getTd(index: Int): String = if (index >= 0 && index < tds.size) tds[index].text().trim() else ""

                    val year = getTd(colYear)
                    val term = getTd(colTerm)
                    val courseId = getTd(colCode)
                    val courseName = getTd(colName)
                    val courseSeq = getTd(colSeq)
                    val courseGroup = getTd(colGroup)
                    val rawScore = getTd(colTotal)
                    val credit = getTd(colCredit).toDoubleOrNull() ?: 0.0
                    val hours = getTd(colHours).toIntOrNull() ?: 0
                    val property = getTd(colProp)
                    val remark = getTd(colRemark)
                    val examType = getTd(colExamType)
                    val passMark = getTd(colPassMark)

                    // 保守方向：未确认通过 ≠ 已通过——未出分（无成绩无标志）与
                    // 缓考/缺考等无明确结论的行标记 pending，不计入已获学分也不计入挂科
                    val numScore = rawScore.toDoubleOrNull()
                    var passed = false
                    var pending = false
                    when {
                        numScore != null -> passed = numScore >= 60.0
                        passMark.isNotEmpty() -> passed = !passMark.contains("不") && passMark != "不及格"
                        rawScore in passGradeTexts -> passed = true
                        rawScore in failGradeTexts -> passed = false
                        else -> pending = true
                    }

                    scores.add(
                        ScoreItem(
                            year = year,
                            term = term,
                            courseId = courseId,
                            courseName = courseName,
                            courseSeq = courseSeq,
                            courseGroup = courseGroup,
                            score = rawScore,
                            credit = credit,
                            hours = hours,
                            property = property,
                            remark = remark,
                            examType = examType,
                            passMark = passMark,
                            passed = passed,
                            pending = pending
                        )
                    )
                }
            }
        }

        return ScoreResult(scores = scores, yearOptions = yearOptions)
    }

    /**
     * 学业统计（保留原有签名以兼容既有调用点与单元测试）
     *
     * 算法已收敛到 [com.glassous.betterhrbust.core.util.GpaCalculator]：
     * 五分制绩点、重修/补考合并去重、必修课学分口径与四项特色算法。
     */
    fun calculateGpaStats(scores: List<ScoreItem>): ScoreStats =
        com.glassous.betterhrbust.core.util.GpaCalculator.buildStats(scores)

    data class ExamPagination(val total: Int, val current: Int, val pages: Int)
    data class ExamPage(val exams: List<ExamItem>, val pagination: ExamPagination?)

    private fun parseExamPagination(doc: Document): ExamPagination? {
        val pattern = Regex("""共\s*(\d+)\s*条[，,]?\s*(\d+)\s*/\s*(\d+)\s*页""")
        val summaries = doc.select(".classicLookSummary, .Summary").mapNotNull { el ->
            val match = pattern.find(el.text()) ?: return@mapNotNull null
            val total = match.groupValues[1].toIntOrNull() ?: return@mapNotNull null
            val current = match.groupValues[2].toIntOrNull() ?: return@mapNotNull null
            val pages = match.groupValues[3].toIntOrNull() ?: return@mapNotNull null
            ExamPagination(total, current, pages)
        }.distinct()
        return summaries.singleOrNull()
    }

    /**
     * Header semantics, not a particular table class or a count of td cells,
     * establish that a response is an exam list. A recognized empty exam
     * table is valid; an unknown or malformed layout is never an empty result.
     */
    fun parseExamPage(html: String): ExamPage? {
        val cleanHtml = stripHtmlComments(html)
        if (isLoginPage(cleanHtml) || parseUrupErrorMessage(cleanHtml) != null) return null
        val doc = Jsoup.parse(cleanHtml)
        val pagination = parseExamPagination(doc)

        for (table in doc.select("table")) {
            // Exclude nested pagination/layout tables from the record rows.
            val rows = table.select("tr").filter { row ->
                row.parents().firstOrNull { it.tagName() == "table" } == table
            }
            for ((headerIndex, row) in rows.withIndex()) {
                val headers = row.children().filter { it.tagName() == "th" }.map { it.text().trim() }
                val colCode = headers.indexOfFirst { it.contains("课程号") || it.contains("课程代码") }
                val colName = headers.indexOfFirst { it.contains("课程名") }
                val colTime = headers.indexOfFirst { it.contains("考试时间") }
                val colLoc = headers.indexOfFirst { it.contains("考试地点") || it.contains("考场") }
                val colProp = headers.indexOfFirst { it.contains("考试性质") }
                if (listOf(colCode, colName, colTime, colLoc).any { it < 0 }) continue
                val requiredLast = maxOf(colCode, colName, colTime, colLoc, colProp)
                val exams = mutableListOf<ExamItem>()
                for (tr in rows.drop(headerIndex + 1)) {
                    if (tr.className().contains("PagingTag") || tr.children().any {
                        it.className().contains("PagingTag") || it.classNames().contains("Summary")
                    }) continue
                    val cells = tr.children().filter { it.tagName() == "td" }
                    if (cells.isEmpty()) continue
                    val text = cells.joinToString(" ") { it.text().trim() }.trim()
                    if (text.isEmpty()) continue
                    if (cells.size <= requiredLast) {
                        // Known no-record placeholder, not a partially parsed record.
                        if (cells.size == 1 && Regex("""(?:暂无(?:考试(?:安排|记录)?|数据|记录)?|没有(?:考试(?:安排|记录)?|数据|记录)|无(?:考试(?:安排|记录)?|数据|记录)|未查询到(?:考试(?:安排|记录)?|数据|记录))[！!。]?""")
                                .matches(text)) continue
                        return null
                    }
                    fun cell(index: Int) = if (index >= 0) cells[index].text().trim() else ""
                    val courseId = cell(colCode)
                    val courseName = cell(colName)
                    if (courseId.isBlank() && courseName.isBlank()) return null
                    exams += ExamItem(
                        courseId = courseId,
                        courseName = courseName,
                        time = cell(colTime),
                        location = cell(colLoc),
                        property = cell(colProp).ifBlank { "正常考试" }
                    )
                }
                return ExamPage(refreshExamCountdown(exams), pagination)
            }
        }
        // Some zero-record full views omit the data table altogether.
        if (doc.title().trim().contains("考试安排") && pagination?.total == 0) {
            return ExamPage(emptyList(), pagination)
        }
        return null
    }

    fun parseExams(html: String): List<ExamItem> = parseExamPage(html)?.exams.orEmpty()

    data class ParsedExamDateTime(
        val date: LocalDate,
        val start: LocalDateTime?,
        val end: LocalDateTime?
    )

    private val examDateRegex = Regex("""(\d{4})[-/.年](\d{1,2})[-/.月](\d{1,2})""")
    private val examTimeRangeRegex = Regex("""(\d{1,2})[:：](\d{2})\s*(?:[-–—~～]+|至|to)\s*(\d{1,2})[:：](\d{2})""")

    /**
     * 解析教务考试时间文本（支持 `2026-01-05 14:00-16:00`、`2026年1月5日 14:00~16:00` 等格式）。
     */
    fun parseExamDateTime(timeText: String?): ParsedExamDateTime? {
        val text = timeText.orEmpty()
        val dm = examDateRegex.find(text) ?: return null
        val date = runCatching {
            LocalDate.of(
                dm.groupValues[1].toInt(),
                dm.groupValues[2].toInt(),
                dm.groupValues[3].toInt()
            )
        }.getOrNull() ?: return null

        val tm = examTimeRangeRegex.find(text) ?: return ParsedExamDateTime(date, null, null)
        val start = runCatching {
            date.atTime(LocalTime.of(tm.groupValues[1].toInt(), tm.groupValues[2].toInt()))
        }.getOrNull()
        val end = runCatching {
            date.atTime(LocalTime.of(tm.groupValues[3].toInt(), tm.groupValues[4].toInt()))
        }.getOrNull()
        return ParsedExamDateTime(date, start, end)
    }

    /**
     * 依据当前时刻重算考试倒计时与「是否未考」，并按时间先后排序：
     * - 未结束考试排在前面，按开考时间升序（越近越靠前，无时间信息排在未考末尾）；
     * - 已结束考试排在后面，按时间降序（刚考完的在前）。
     */
    fun refreshExamCountdown(
        exams: List<ExamItem>,
        now: LocalDateTime = LocalDateTime.now()
    ): List<ExamItem> {
        if (exams.isEmpty()) return exams
        val today = now.toLocalDate()

        val withSortKey = exams.map { exam ->
            val parsed = parseExamDateTime(exam.time)
            if (parsed == null) {
                exam to LocalDateTime.MAX
            } else {
                val diff = ChronoUnit.DAYS.between(today, parsed.date).toInt()
                val upcoming = when {
                    diff > 0 -> true
                    diff < 0 -> false
                    else -> parsed.end == null || !parsed.end.isBefore(now)
                }
                val sortTime = parsed.start ?: parsed.date.atTime(23, 59)
                exam.copy(countdownDays = diff, isUpcoming = upcoming) to sortTime
            }
        }

        val upcoming = withSortKey
            .filter { it.first.isUpcoming }
            .sortedBy { it.second }
            .map { it.first }
        val finished = withSortKey
            .filterNot { it.first.isUpcoming }
            .sortedByDescending { it.second }
            .map { it.first }

        return upcoming + finished
    }

    /**
     * 从 `studentSelfSchedule.jsdo` 页面提取跳转 `studentScheduleShowByTerm.do` 所需的加密 `studentId` 与 `classId`。
     * 与 Web 端 `api.js` 保持一致：优先匹配指向 `studentScheduleShowByTerm.do` 的跳转链接，
     * 若未命中或参数为空则回退扫描页面内任意 `studentId=...`。
     */
    fun parseCurriculumJumpParams(html: String): Pair<String, String?> {
        val doc = Jsoup.parse(stripHtmlComments(html))
        val links = doc.select("a[href]")
        val preferredHref = links
            .firstOrNull { it.attr("href").contains("studentScheduleShowByTerm.do", ignoreCase = true) }
            ?.attr("href")
            ?: links.firstOrNull { it.attr("href").contains("studentId=") }?.attr("href")

        val studentIdPattern = Regex("""studentId=([^&"'<>\s]+)""")
        val classIdPattern = Regex("""classId=([^&"'<>\s]*)""")
        val encId = preferredHref?.let { studentIdPattern.find(it)?.groupValues?.get(1)?.trim() }
            ?.takeIf { it.isNotEmpty() }
            ?: studentIdPattern.find(html)?.groupValues?.get(1)?.trim().orEmpty()
        val classId = (preferredHref?.let { classIdPattern.find(it)?.groupValues?.get(1)?.trim() }
            ?: classIdPattern.find(html)?.groupValues?.get(1)?.trim())
            ?.takeIf { it.isNotEmpty() }
        return encId to classId
    }

    fun parseCurriculumPlan(html: String): CurriculumPlanResult {
        val doc: Document = Jsoup.parse(stripHtmlComments(html))
        val groups = mutableListOf<CurriculumGroup>()
        val groupCoursesByKey = LinkedHashMap<String, MutableList<PlanCourseDetail>>()
        val seenCourseKeysByGroup = HashMap<String, MutableSet<String>>()

        val optionPattern = Regex("""^(.*?)\s+选课属性\s*[：:]\s*(.*?)?\s*学分要求\s*[=：:]\s*([\d.]+)\s*门数要求\s*[=：:]\s*(\d+)""")
        val selects = doc.select("select#syt12, select[id^=syt], select[name=syt]")
        for (select in selects) {
            for (opt in select.select("option")) {
                val text = opt.text().trim()
                val m = optionPattern.find(text)
                if (m != null) {
                    val id = opt.`val`().trim()
                    val name = m.groupValues[1].trim()
                    val key = id.ifBlank { name }
                    if (!groupCoursesByKey.containsKey(key)) {
                        groupCoursesByKey[key] = mutableListOf()
                        seenCourseKeysByGroup[key] = mutableSetOf()
                        groups.add(
                            CurriculumGroup(
                                id = id,
                                name = name,
                                property = m.groupValues[2].trim().ifEmpty { "必修" },
                                requiredCredits = m.groupValues[3].toDoubleOrNull() ?: 0.0,
                                requiredCourses = m.groupValues[4].toIntOrNull() ?: 0,
                                courses = emptyList(),
                                requirementsKnown = true
                            )
                        )
                    }
                }
            }
        }

        fun findTargetGroup(sgid: String, groupName: String): CurriculumGroup? {
            if (sgid.isNotEmpty()) return groups.singleOrNull { it.id == sgid }
            val normalized = groupName.filterNot(Char::isWhitespace)
            return if (normalized.isEmpty()) null else groups.singleOrNull { it.name.filterNot(Char::isWhitespace) == normalized }
        }

        val detailTable = doc.selectFirst("table#output_ctx") ?: doc.selectFirst("table.output_ctx")
        if (detailTable != null) {
            val rows = detailTable.select("tr")
            var currentGroupName = ""
            // 默认列序与教务 studentScheduleShowByTerm.do 保持一致：
            // 0=课程号, 1=课程名, 2=考核方式, 3=学分, 4=学时, 5=课程类别, 6=课组, 7=课组要求
            var colCode = 0
            var colName = 1
            var colCredit = 3
            var colHours = 4
            var colGroup = 6
            var colProp = 7

            for (tr in rows) {
                val ths = tr.select("th")
                if (ths.isNotEmpty()) {
                    val headers = ths.map { it.text().trim() }
                    if (headers.any { it.contains("课程号") || it.contains("课程名") }) {
                        headers.indexOfFirst { it.contains("课程号") || it.contains("课程代码") }.takeIf { it >= 0 }?.let { colCode = it }
                        headers.indexOfFirst { it.contains("课程名") }.takeIf { it >= 0 }?.let { colName = it }
                        headers.indexOfFirst { it == "学分" || it.contains("学分") }.takeIf { it >= 0 }?.let { colCredit = it }
                        headers.indexOfFirst { it == "学时" || it.contains("学时") }.takeIf { it >= 0 }?.let { colHours = it }
                        headers.indexOfFirst { it == "课组" }.takeIf { it >= 0 }?.let { colGroup = it }
                        colProp = headers.indexOfFirst { it.contains("课组要求") || it.contains("选课属性") }
                            .takeIf { it >= 0 }
                            ?: headers.indexOfFirst { it.contains("课程类别") }.takeIf { it >= 0 }
                            ?: colProp
                    } else if (ths.size == 1 && ths[0].text().contains("课组")) {
                        currentGroupName = ths[0].text().replace(Regex(".*课组[：:]\\s*"), "").trim()
                    }
                    continue
                }

                val tds = tr.select("td")
                if (tds.size < 5) continue

                val cCode = tds.getOrNull(colCode)?.text()?.trim().orEmpty()
                val cName = tds.getOrNull(colName)?.text()?.trim().orEmpty()
                val cCredit = tds.getOrNull(colCredit)?.text()?.trim()?.toDoubleOrNull() ?: continue
                val rawHours = tds.getOrNull(colHours)?.text()?.trim().orEmpty()
                val cHours = rawHours.toIntOrNull()
                    ?: if (!rawHours.contains("周")) Regex("""\d+""").find(rawHours)?.value?.toIntOrNull() ?: 0 else 0
                val groupTd = tds.getOrNull(colGroup)
                val rowGroupName = groupTd?.text()?.trim().orEmpty().ifEmpty { currentGroupName }
                val sgid = groupTd?.selectFirst("a[href]")?.attr("href")
                    ?.let { Regex("""sgid=([^&"']+)""").find(it)?.groupValues?.get(1)?.trim() }
                    .orEmpty()

                if (cCode.isEmpty() || cName.isEmpty()) continue
                val targetGroup = findTargetGroup(sgid, rowGroupName)
                    ?: run {
                        // A table without dropdowns can contain multiple groups.
                        // Preserve each explicit source group and leave its
                        // requirements unknown instead of assigning to the first.
                        val fallbackName = rowGroupName.ifBlank {
                            if (sgid.isBlank()) "未归类课程" else "课组 $sgid"
                        }
                        val rowProp = tds.getOrNull(colProp)?.text()?.trim().orEmpty()
                        val key = sgid.ifBlank { fallbackName }
                        groups.firstOrNull { it.id.ifBlank { it.name } == key }
                            ?: CurriculumGroup(
                                id = sgid,
                                name = fallbackName,
                                property = rowProp,
                                requiredCredits = 0.0,
                                requiredCourses = 0,
                                courses = emptyList(),
                                requirementsKnown = false
                            ).also {
                                groupCoursesByKey[key] = mutableListOf()
                                seenCourseKeysByGroup[key] = mutableSetOf()
                                groups.add(it)
                            }
                    }
                val resolvedGroup = targetGroup

                val cProp = tds.getOrNull(colProp)?.text()?.trim().orEmpty().ifEmpty { resolvedGroup.property }

                val groupKey = resolvedGroup.id.ifBlank { resolvedGroup.name }
                val dedupeKey = "${cCode}#${cName}"
                val seen = seenCourseKeysByGroup.getOrPut(groupKey) { mutableSetOf() }
                if (seen.add(dedupeKey)) {
                    groupCoursesByKey.getOrPut(groupKey) { mutableListOf() }.add(
                        PlanCourseDetail(
                            code = cCode,
                            name = cName,
                            credit = cCredit,
                            hours = cHours,
                            property = cProp
                        )
                    )
                }
            }
        }

        val populatedGroups = groups.map { group ->
            val key = group.id.ifBlank { group.name }
            group.copy(courses = groupCoursesByKey[key].orEmpty())
        }
        val total = Regex("""(?:方案总学分|毕业总学分|总学分要求|要求总学分|教学计划学分要求|总学分)\s*[：:=]?\s*([0-9]+(?:\.[0-9]+)?)""")
            .find(doc.text())?.groupValues?.get(1)?.toDoubleOrNull()
        return CurriculumPlanResult(groups = populatedGroups, totalRequiredCredits = total)
    }

    /** 读取下拉选项，过滤「请选择」占位项（value=-1） */
    private fun readClassroomOptions(doc: Document, name: String): List<NamedOption> {
        return doc.select("select[name=$name] option")
            .mapNotNull { opt ->
                val value = opt.`val`().trim()
                if (value.isEmpty() || value == "-1") null
                else NamedOption(value, opt.text().replace(Regex("\\s+"), " ").trim())
            }
    }

    fun parseClassroomQueryOptions(html: String): ClassroomQueryOptions {
        val doc: Document = Jsoup.parse(stripHtmlComments(html))
        val weeks = readClassroomOptions(doc, "whichweek")
            .filter { it.id.toIntOrNull() != null }
        val days = readClassroomOptions(doc, "week")
            .filter { it.id.toIntOrNull() in 1..7 }

        return ClassroomQueryOptions(
            areas = readClassroomOptions(doc, "aid"),
            buildings = readClassroomOptions(doc, "buildingid"),
            rooms = readClassroomOptions(doc, "room"),
            weeks = weeks,
            days = days
        )
    }

    /* ------------------------------------------------------------------ *
     * 空教室查询（教室时间占用）
     *
     * 实测（2026-11-04）：只有 roomschedule_week.jsdo（按周、整楼、一天）
     * 返回真实占用；roomschedule.jsdo（按教室）返回 26 周空骨架。
     * 结构：table.infolist_tab，每个教室一行（id=tr<教室ID>），前 6 列是
     * 教室信息，第 7 列内嵌 2 行表：第 1 行是第1-12节标签，第 2 行是占用标记。
     * ------------------------------------------------------------------ */

    private val CLASSROOM_WEEKDAY_TEXTS = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

    /** 教务「提示信息」错误页（HTTP 200 但正文是错误） */
    fun isUrupErrorPage(html: String?): Boolean {
        if (html.isNullOrEmpty()) return false
        return Regex("<title>\\s*提示信息\\s*</title>", RegexOption.IGNORE_CASE).containsMatchIn(html)
    }

    /**
     * 提取「提示信息」错误页的可读文案；非错误页返回 null
     */
    fun parseUrupErrorMessage(html: String?): String? {
        if (!isUrupErrorPage(html)) return null
        val doc = Jsoup.parse(stripHtmlComments(html))
        val raw = doc.selectFirst("#content_margin")?.text()
            ?.replace(Regex("\\s+"), " ")
            ?.trim()
            .orEmpty()
        val code = raw
            .replace(Regex("\\d{4}-\\d{2}-\\d{2}\\s+\\d{2}:\\d{2}:\\d{2}"), "")
            .replace(Regex("\\bTA\\d+\\b"), "")
            .trim()
        return when {
            code.isEmpty() -> "教务系统返回了提示信息页，未取到具体原因"
            code.startsWith("For input string") -> "查询参数为空或格式不正确"
            code == "null" -> "教务未返回数据，请更换筛选条件重试"
            code == "-1" -> "教务会话无效，请重新登录后重试"
            code == "-2" -> "查询条件不合法（周次、星期需为有效值）"
            Regex("^-?\\d+$").matches(code) -> "教务拒绝了本次查询（返回码 $code）"
            else -> code
        }
    }

    /** 只取表格的直接子行，避免把内嵌表格的行也算进来 */
    private fun directRows(table: org.jsoup.nodes.Element): List<org.jsoup.nodes.Element> {
        val rows = mutableListOf<org.jsoup.nodes.Element>()
        table.children().forEach { child ->
            when (child.tagName()) {
                "tr" -> rows.add(child)
                "tbody", "thead", "tfoot" -> rows.addAll(child.children().filter { it.tagName() == "tr" })
            }
        }
        return rows
    }

    /** 只取一行的直接单元格 */
    private fun directCells(row: org.jsoup.nodes.Element): List<org.jsoup.nodes.Element> =
        row.children().filter { it.tagName() == "td" || it.tagName() == "th" }

    private fun parseOccupancyType(cell: org.jsoup.nodes.Element): String {
        val marker = cell.selectFirst("font[color]")
        if (marker != null) {
            return when (marker.attr("color").lowercase()) {
                "#ff0000" -> "course"
                "#ff6600" -> "exam"
                "#006600" -> "other"
                else -> "occupied"
            }
        }
        return if (cell.text().isBlank()) "" else "occupied"
    }

    /** 解析占用标记的 title，跳过「占用人」（个人信息不展示） */
    private fun parseOccupancyReason(cell: org.jsoup.nodes.Element): String {
        val title = cell.selectFirst("a[title]")?.attr("title").orEmpty()
        if (title.isBlank()) return ""
        return title
            .split(Regex("\r?\n|\\s{2,}"))
            .map { it.replace(Regex("\\s+"), " ").trim() }
            .filter { it.isNotEmpty() && !it.startsWith("占用人") }
            .joinToString(" · ")
    }

    private fun parseNestedOccupancy(cell: org.jsoup.nodes.Element, day: Int): List<ClassroomOccupancy> {
        val nested = cell.selectFirst("table") ?: return emptyList()
        val rows = directRows(nested)
        val dataRow = rows.getOrNull(1) ?: return emptyList()
        return directCells(dataRow).mapIndexedNotNull { index, sectionCell ->
            val type = parseOccupancyType(sectionCell)
            if (type.isEmpty()) return@mapIndexedNotNull null
            ClassroomOccupancy(
                day = day,
                start = index + 1,
                span = 1,
                type = type,
                reason = parseOccupancyReason(sectionCell)
            )
        }
    }

    private data class ClassroomHeading(
        val semester: String = "",
        val buildingName: String = "",
        val week: Int = 0,
        val day: Int = 0,
        val date: String = ""
    )

    private fun parseScheduleHeading(doc: Document, fallbackDay: Int): ClassroomHeading {
        val heading = doc.selectFirst("table#title td div")?.text()
            ?.replace(Regex("\\s+"), " ")
            ?.trim()
            .orEmpty()
        val week = Regex("第\\s*(\\d+)\\s*周").find(heading)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val dayMatch = Regex("(周[一二三四五六日])\\s*[（(]\\s*(\\d{1,2}-\\d{1,2})\\s*[)）]").find(heading)
        val weekdayText = dayMatch?.groupValues?.get(1)
            ?: Regex("第\\s*\\d+\\s*周[\\s,，、]*(?:周|星期)([一二三四五六日])")
                .find(heading)?.groupValues?.get(1)?.let { "周$it" }
        val day = weekdayText
            ?.let { CLASSROOM_WEEKDAY_TEXTS.indexOf(it) + 1 }
            ?.takeIf { it > 0 } ?: fallbackDay
        val date = dayMatch?.groupValues?.get(2).orEmpty()
        val head = heading.replace(Regex("\\s*第\\s*\\d+\\s*周[\\s\\S]*$"), "").trim()
        val semesterMatch = Regex("^(\\d{4}(?:-\\d{4})?\\s*(?:春|夏|秋|冬)?)(.*)$").find(head)

        return ClassroomHeading(
            semester = semesterMatch?.groupValues?.get(1)?.trim().orEmpty(),
            buildingName = semesterMatch?.groupValues?.get(2)?.trim() ?: head,
            week = week,
            day = day,
            date = date
        )
    }

    /**
     * 解析按周查询（roomschedule_week.jsdo）的整楼占用
     * @param fallbackDay 页面标题未标明星期时使用的兜底值
     * @param expectedWeek 请求的教学周；指定时校验响应中明确标明的周次和星期
     */
    fun parseClassroomDaySchedule(
        html: String,
        fallbackDay: Int = 0,
        expectedWeek: Int? = null
    ): ClassroomDaySchedule {
        val doc = Jsoup.parse(stripHtmlComments(html))
        val heading = parseScheduleHeading(doc, fallbackDay)
        if (expectedWeek != null) {
            require(heading.week == 0 || heading.week == expectedWeek) {
                "教务返回第${heading.week}周，与所选第${expectedWeek}周不一致，请重试"
            }
            require(fallbackDay == 0 || heading.day == fallbackDay) {
                "教务返回${CLASSROOM_WEEKDAY_TEXTS[heading.day - 1]}，与所选日期不一致，请重试"
            }
        }

        val rooms = mutableListOf<ClassroomRoom>()
        val table = doc.selectFirst("table.infolist_tab")
        if (table != null) {
            directRows(table).forEach { row ->
                if (row.select("th").isNotEmpty()) return@forEach
                val cells = directCells(row)
                if (cells.size < 7) return@forEach
                val name = cells[0].text().replace(Regex("\\s+"), " ").trim()
                if (name.isEmpty()) return@forEach

                rooms.add(
                    ClassroomRoom(
                        id = row.id().removePrefix("tr"),
                        name = name,
                        seats = cells[1].text().trim().toIntOrNull() ?: 0,
                        roomType = cells[5].text().replace(Regex("\\s+"), " ").trim(),
                        deskType = cells[4].text().replace(Regex("\\s+"), " ").trim(),
                        occupancy = parseNestedOccupancy(cells[6], heading.day)
                    )
                )
            }
        }

        return ClassroomDaySchedule(
            semester = heading.semester,
            buildingName = heading.buildingName,
            week = heading.week,
            day = heading.day,
            date = heading.date,
            rooms = rooms
        )
    }

    /**
     * An empty, recognized course table is a successful empty result. An
     * unrelated page (even one using the same CSS class) is a failed lookup.
     */
    fun parseCourseList(html: String): List<CourseSearchItem> {
        val doc = Jsoup.parse(stripHtmlComments(html))
        for (table in doc.select("table")) {
            val rows = directRows(table)
            for ((headerIdx, headerRow) in rows.withIndex()) {
                val cells = directCells(headerRow)
                if (cells.isEmpty() || cells.any { it.tagName() != "th" }) continue
                val headers = cells.map { it.text().trim() }
                val colCode = headers.indexOfFirst { it.contains("课程号") || it.contains("课程代码") }
                val colName = headers.indexOfFirst { it.contains("课程名") }
                if (colCode < 0 || colName < 0) continue
                val colCredit = headers.indexOfFirst { it.contains("学分") }
                val colHours = headers.indexOfFirst { it.contains("总学时") || it.contains("学时") }
                val colDep = headers.indexOfFirst { it.contains("院系") || it.contains("系所") || it.contains("部门") }
                val colExam = headers.indexOfFirst { it.contains("考核") || it.contains("考试方式") }
                val colTeacher = headers.indexOfFirst { it.contains("任课") || it.contains("教师") }
                val list = mutableListOf<CourseSearchItem>()
                for (row in rows.drop(headerIdx + 1)) {
                    if (row.className().contains("PagingTag")) continue
                    val data = directCells(row)
                    if (data.isEmpty() || data.all { it.tagName() == "th" || it.text().isBlank() }) continue
                    // A nonempty row without both identifier and name is not
                    // evidence of zero matches (it may be a failed response).
                    if (data.size <= maxOf(colCode, colName)) {
                        throw IllegalArgumentException("课程库返回了无法读取的记录，请重试或打开教务原站")
                    }
                    fun cell(index: Int): String = data.getOrNull(index)?.text()?.trim().orEmpty()
                    val courseId = cell(colCode)
                    val courseName = cell(colName)
                    if (courseId.isEmpty() || courseName.isEmpty()) {
                        throw IllegalArgumentException("课程库返回了不完整的记录，请重试或打开教务原站")
                    }
                    val credit = cell(colCredit).toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 }
                    list.add(
                        CourseSearchItem(
                            courseId = courseId,
                            courseName = courseName,
                            credit = credit ?: 0.0,
                            hours = cell(colHours).toIntOrNull() ?: 0,
                            department = cell(colDep),
                            examWay = cell(colExam),
                            teacher = cell(colTeacher),
                            creditKnown = credit != null
                        )
                    )
                }
                return list
            }
        }
        throw IllegalArgumentException("教务没有返回课程列表，请重试或打开教务原站")
    }

    fun parseCalendarInfo(html: String): CalendarInfo {
        val doc: Document = Jsoup.parse(html)
        if (isLoginPage(html) || parseUrupErrorMessage(html) != null) return CalendarInfo()
        val currentWeek = parseTeachingWeek(html)

        val semesterPattern = Regex("""(?:19|20)\d{2}\s*[春秋]""")
        val semesterName = sequenceOf(".curweek", "#date").flatMap { doc.select(it).asSequence() }
            .filterNot { element -> element.parents().any { it.id() == "textwrapper" } }
            .mapNotNull { element -> semesterPattern.find(element.text())?.value }
            .firstOrNull().orEmpty()

        // 教务源页面不含发布日期；留空而非用当天日期伪造（错误日期永不纠正），
        // UI 对空日期隐藏日期字段。id 用内容哈希：按序号会在每次同步后变化，
        // 配合 IGNORE 插入会把已读状态整表重置
        val notices = mutableListOf<NoticeItem>()
        val textWrapper = doc.selectFirst("#textwrapper")
        if (textWrapper != null) {
            // select() also matches the root div. Do not turn the complete
            // announcement list into an additional fabricated announcement.
            val items = textWrapper.select("p, div, li").filter { it != textWrapper }
            val texts = items.map { it.text().trim() }.filter { it.isNotEmpty() }
                .ifEmpty { listOfNotNull(textWrapper.ownText().trim().takeIf { it.isNotEmpty() }) }
                .distinct()
            for (text in texts) {
                notices.add(
                    NoticeItem(
                        id = "notice_" + kotlin.math.abs(text.hashCode()),
                        title = if (text.length > 50) text.substring(0, 50) else text,
                        content = text,
                        date = ""
                    )
                )
            }
        }

        // 只接受校历明确写出的学期总周数，不把通用的 1..26 导航当作学期长度。
        val semesterText = doc.select("#semesterWeeks, .semester-weeks, .semesterweeks, .semester-calendar").text()
        val count = Regex("(?:共|总计|总周数[:：]?)\\s*(\\d{1,2})\\s*(?:个)?(?:教学)?周").find(semesterText.ifEmpty { doc.select("#textwrapper").text() })
            ?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 1..26 }
        return CalendarInfo(
            teachingWeeks = count,
            currentWeek = currentWeek,
            semesterName = semesterName,
            notices = notices,
            noticesKnown = textWrapper != null
        )
    }

    /**
     * 只识别当前周的明确标记，而非页面中任意日期、活动周或通用导航数字。
     * 返回 0 代表未取得当前教学周，不能用 1 代替。
     */
    fun parseTeachingWeek(html: String): Int {
        if (isLoginPage(html) || parseUrupErrorMessage(html) != null) return 0
        val doc = Jsoup.parse(html)
        val weekPattern = Regex("""第\s*(\d+)\s*周""")
        for (selector in listOf(".curweek strong", ".curweek", "#date",
                ".week td.cur span", ".week td.cur")) {
            for (element in doc.select(selector)) {
                if (element.parents().any { it.id() == "textwrapper" }) continue
                val text = element.text().trim()
                val week = weekPattern.find(text)?.groupValues?.get(1)?.toIntOrNull()
                    ?: text.toIntOrNull()
                if (week != null && week in 1..26) return week
            }
        }
        // Some older wrappers contain only the current week's text.
        // A generic paragraph containing an activity date is not this format.
        if (doc.selectFirst("#textwrapper") != null) return 0
        val standalone = Regex("""(?:当前\s*)?第\s*(\d+)\s*周""")
            .matchEntire(doc.text().trim())?.groupValues?.get(1)?.toIntOrNull()
        return standalone?.takeIf { it in 1..26 } ?: 0
    }

}
