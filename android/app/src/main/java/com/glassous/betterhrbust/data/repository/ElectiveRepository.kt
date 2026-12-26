package com.glassous.betterhrbust.data.repository

import com.glassous.betterhrbust.core.network.AcademicHttpClient
import kotlinx.serialization.json.*
import org.jsoup.Jsoup
import java.net.URLEncoder
import kotlin.text.Charsets

enum class ElectiveState { OPEN, CLOSED, TIMEOUT, SESSION_EXPIRED }

data class ElectiveTab(
    val prop: Int,
    val label: String,
    val title: String,
    val sgid: String = ""
)

data class ElectiveLimitRule(
    val examProperty: String,
    val courseProperty: String,
    val creditMax: Double?,
    val amountMax: Int?
)

data class ElectiveControlNote(
    val prop: String,
    val courseProperty: String,
    val remark: String
)

data class ElectiveMeta(
    val state: ElectiveState,
    val message: String = "",
    val year: String = "",
    val term: String = "",
    val batchMaxNum: Int = 1,
    val timeoutMinutes: Double = 5.0,
    val captchaRequired: Boolean = true,
    val filterFreeGroups: List<String> = emptyList(),
    val openTabs: List<ElectiveTab> = emptyList(),
    val studentUserId: String = "",
    val studentClassId: String = "",
    val studentAreaId: String = "",
    val studentProps: Map<String, String> = emptyMap(),
    val crossCampusAllowed: Boolean = false,
    val canAdd: Boolean = false,
    val canDropGlobal: Boolean = false,
    val adminCanDrop: Boolean = false,
    val entryUrl: String = ""
)

data class ElectiveStatus(
    val status: Int = 0,
    val message: String = "",
    val isDel: String = "1",
    val canAdd: String = "1",
    val admIsDel: String = "0",
    val area: String = "0",
    val studentAreaId: String = ""
)

data class ElectiveMessages(
    val startTime: String = "",
    val endTime: String = "",
    val ruleMemo: String = "",
    val limits: List<ElectiveLimitRule> = emptyList(),
    val controlNotes: List<ElectiveControlNote> = emptyList()
)

data class ElectiveArrangement(
    val epid: String,
    val crGroupId: String,
    val sectionName: String,
    val hourDist: String,
    val roomName: String,
    val weeks: String
)

data class ElectiveCapacity(
    val epid: String,
    val courseCapability: Int,
    val amount: Int,
    val remainCapability: Int
)

data class ElectiveCourse(
    val epid: String,
    val crGroupId: String,
    val cid: String,
    val pcourseId: String,
    val courseName: String,
    val cseq: String,
    val alias: String,
    val scheduleGroup: String,
    val cGroupId: String,
    val credit: Double,
    val prop: Int,
    val depName: String,
    val areaId: String,
    val areaName: String,
    val teacherNames: String,
    val isOnline: Boolean,
    val alreadyTaken: Boolean = false,
    val teachers: List<String> = emptyList(),
    val arrangements: List<ElectiveArrangement> = emptyList()
)

data class ElectiveFinishedCourse(
    val scoreId: String,
    val epid: String,
    val pcourseId: String,
    val courseName: String,
    val credit: String,
    val prop: Int,
    val courseProp: String,
    val canDrop: Boolean,
    val dropLockReason: String
)

data class ElectiveCourseStat(
    val groupId: Long,
    val groupName: String,
    val reqCredit: Double,
    val reqAmount: Int,
    val passedCredit: Double,
    val passedAmount: Int
)

data class ElectiveCatalogItem(
    val courseCode: String,
    val seq: String,
    val courseName: String,
    val credit: String,
    val property: String,
    val department: String,
    val campus: String,
    val capacity: String,
    val amount: String
)

data class ElectiveCatalogResult(
    val title: String,
    val departments: List<Pair<String, String>>,
    val items: List<ElectiveCatalogItem>,
    val total: Int,
    val page: Int,
    val totalPages: Int
)

data class ElectiveSubmitResult(
    val status: Int,
    val message: String,
    val itemMessages: List<String> = emptyList(),
    val rawBody: String = "",
    val captchaInvalid: Boolean = false
)

data class ElectiveOverview(
    val meta: ElectiveMeta,
    val status: ElectiveStatus = ElectiveStatus(),
    val messages: ElectiveMessages = ElectiveMessages(),
    val finished: List<ElectiveFinishedCourse> = emptyList(),
    val selectedCids: Set<String> = emptySet(),
    val courseStats: List<ElectiveCourseStat> = emptyList()
)

data class ElectiveDataset(
    val studentCourses: List<JsonObject>,
    val freeCourses: List<JsonObject>,
    val restrictions: List<JsonObject>,
    val arrByEpid: Map<String, List<ElectiveArrangement>>,
    val arrByCrGroup: Map<String, List<ElectiveArrangement>>,
    val teachersByEpid: Map<String, List<String>>
)

private fun JsonObject.str(key: String, fallback: String = ""): String {
    val el = this[key] ?: return fallback
    if (el is JsonNull) return fallback
    return (el as? JsonPrimitive)?.content?.trim() ?: fallback
}

private fun JsonObject.intVal(key: String, fallback: Int = 0): Int =
    str(key).toDoubleOrNull()?.toInt() ?: fallback

private fun JsonObject.longVal(key: String, fallback: Long = 0L): Long =
    str(key).toDoubleOrNull()?.toLong() ?: fallback

private fun JsonObject.doubleVal(key: String, fallback: Double = 0.0): Double =
    str(key).toDoubleOrNull() ?: fallback

private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

private fun JsonObject.arr(key: String): JsonArray = (this[key] as? JsonArray) ?: JsonArray(emptyList())

class ElectiveRepository(
    private val client: AcademicHttpClient
) {
    companion object {
        private const val ELECTIVE_REFERER = "manager/electcourse/elective.do"
        private const val MODULE_ID_ELECTIVE = "2050"
        private val json = Json { ignoreUnknownKeys = true; isLenient = true }
        private val CLOSED_REGEX = Regex("现在不能选课|不在选课时间|选课未开始|选课已结束|非选课时间")
        private val TIMEOUT_REGEX = Regex("选课已超时|请重新登录|登录信息失效")

        private fun parseObj(raw: String): JsonObject =
            runCatching { json.parseToJsonElement(raw.trim()).jsonObject }.getOrDefault(JsonObject(emptyMap()))

        private fun parseArr(raw: String): JsonArray =
            runCatching { json.parseToJsonElement(raw.trim()).jsonArray }.getOrDefault(JsonArray(emptyList()))

        fun parseJsonp(raw: String): String {
            val text = raw.trim()
            if (text.isEmpty()) return "[]"
            if (text.startsWith("[") || text.startsWith("{")) return text
            val match = Regex("^[a-zA-Z_$][\\w$]*\\s*\\(([\\s\\S]*)\\)\\s*;?\\s*$").matchEntire(text)
                ?: error("选课 JSONP 数据格式不符")
            return match.groupValues[1].trim()
        }

        fun parseEntry(html: String, entryUrl: String = ""): ElectiveMeta {
            val text = html.trim()
            if (text.isEmpty()) {
                return ElectiveMeta(ElectiveState.CLOSED, message = "选课页面返回空内容", entryUrl = entryUrl)
            }
            val doc = Jsoup.parse(text)
            val title = doc.title().trim()
            val visible = doc.body().text().replace(Regex("\\s+"), " ").trim()
            val hasShell = text.contains("electiveMgs.do")
            if (!hasShell && TIMEOUT_REGEX.containsMatchIn(visible)) {
                return ElectiveMeta(ElectiveState.SESSION_EXPIRED, message = visible.ifBlank { "请重新登录" }, entryUrl = entryUrl)
            }
            if (!hasShell && (title == "错误提示" || title == "提示信息" || CLOSED_REGEX.containsMatchIn(visible))) {
                val msg = doc.selectFirst("#content_margin, td.content, p")?.text()?.trim()
                    ?.takeIf { it.isNotEmpty() } ?: visible.ifBlank { "现在不能选课！" }
                return ElectiveMeta(ElectiveState.CLOSED, message = msg, entryUrl = entryUrl)
            }

            fun strVar(name: String): String =
                Regex("\\bvar\\s+$name\\s*=\\s*(?:parseInt\\(\\s*)?[\"']([^\"']*)[\"']").find(text)?.groupValues?.get(1)?.trim().orEmpty()

            fun boolVar(name: String, default: Boolean): Boolean =
                Regex("\\bvar\\s+$name\\s*=\\s*(true|false)\\b").find(text)?.groupValues?.get(1)?.let { it == "true" } ?: default

            val batchMax = strVar("batchMaxnum").toDoubleOrNull()?.toInt()?.takeIf { it > 0 } ?: 1
            val timeout = strVar("selectCourseTime").toDoubleOrNull()?.takeIf { it > 0 } ?: 5.0

            val stuObj = Regex("\\bvar\\s+student\\s*=\\s*(\\{[^\\n;]*\\})\\s*;").find(text)?.groupValues?.get(1)
                ?.let { runCatching { parseObj(it) }.getOrNull() }
            val stuProps = mutableMapOf<String, String>()
            stuObj?.keys?.forEach { key -> stuProps[key] = stuObj.str(key) }

            val filterGroups = linkedSetOf<String>()
            Regex("filterFreeGroupList\\s*\\+\\s*[\"']([^\"']+)[\"']").findAll(text).forEach { m ->
                m.groupValues[1].split(",").map { it.trim() }.filter { it.isNotEmpty() }.forEach(filterGroups::add)
            }

            val openTabs = doc.select("#navbar a[name='courseprop']").mapNotNull { a ->
                val prop = a.attr("data-prop").toIntOrNull() ?: return@mapNotNull null
                ElectiveTab(prop = prop, label = a.text().trim(), title = a.attr("title").trim(), sgid = a.attr("data-sgid").trim())
            }

            return ElectiveMeta(
                state = ElectiveState.OPEN,
                year = strVar("year"),
                term = strVar("term"),
                batchMaxNum = batchMax,
                timeoutMinutes = timeout,
                captchaRequired = boolVar("captchaCode", true),
                filterFreeGroups = filterGroups.toList(),
                openTabs = openTabs,
                studentUserId = stuProps["userid"].orEmpty(),
                studentClassId = stuProps["classid"].orEmpty(),
                studentAreaId = stuProps["studentAreaId"].orEmpty(),
                studentProps = stuProps,
                crossCampusAllowed = strVar("area") == "1",
                canAdd = strVar("canAdd") == "0",
                canDropGlobal = strVar("isdel") == "0",
                adminCanDrop = strVar("adm_isdel") == "1",
                entryUrl = entryUrl
            )
        }

        fun parseMessages(raw: String): ElectiveMessages {
            val obj = parseObj(raw)
            val limits = obj.arr("limit").mapNotNull { el ->
                val item = el as? JsonObject ?: return@mapNotNull null
                val ep = item.str("eproperty")
                val cp = item.str("courseprop")
                val cmax = item.str("creditmax").toDoubleOrNull()
                val amax = item.str("amountmax").toIntOrNull()
                if (ep.isEmpty() && cp.isEmpty() && cmax == null && amax == null) null
                else ElectiveLimitRule(ep, cp, cmax, amax)
            }
            val notes = obj.arr("selectcoursecontrol").mapNotNull { el ->
                val item = el as? JsonObject ?: return@mapNotNull null
                val prop = item.str("prop")
                val cp = item.str("courseprop")
                val remark = item.str("remark")
                if (prop.isEmpty() && cp.isEmpty() && remark.isEmpty()) null
                else ElectiveControlNote(prop, cp, remark)
            }
            return ElectiveMessages(
                startTime = obj.str("stime"),
                endTime = obj.str("etime"),
                ruleMemo = obj.str("electiveCreditRuleMemo"),
                limits = limits,
                controlNotes = notes
            )
        }

        fun checkCanDrop(status: ElectiveStatus, visibleMap: JsonObject?, prop: Int, commitor: String, epdel: String): Pair<Boolean, String> {
            if (status.isDel != "0") return false to "当前阶段不允许退课"
            if (status.admIsDel != "1" && commitor != "0") return false to "非本人提交课程，不允许退课"
            if (epdel == "1") return false to "该课程班已禁止退课"
            val vis = when (prop) {
                0 -> visibleMap?.str("mVisible")
                1 -> visibleMap?.str("rVisible")
                2 -> visibleMap?.str("fVisible")
                else -> ""
            }
            return if (vis == "0") true to "" else false to "当前类别不允许退课"
        }

        fun parseSubmitResult(raw: String): ElectiveSubmitResult {
            val obj = parseObj(raw)
            val messages = mutableListOf<String>()
            val itemStatuses = mutableListOf<Int>()
            obj.obj("result")?.let { r ->
                val s = r.intVal("status", -1)
                itemStatuses += s
                val label = r.str("coursename").ifBlank { r.str("epid") }
                val m = r.str("message").ifBlank { if (s == 0) "选课成功" else "选课失败" }
                messages += if (label.isNotBlank()) "$label：$m" else m
            }
            for (el in obj.arr("resultList")) {
                val r = el as? JsonObject ?: continue
                val s = r.intVal("status", -1)
                itemStatuses += s
                val label = r.str("coursename").ifBlank { r.str("epid") }
                val m = r.str("message").ifBlank { if (s == 0) "选课成功" else "选课失败" }
                messages += if (label.isNotBlank()) "$label：$m" else m
            }
            val outerStatus = obj.intVal("status", -1)
            // 服务端在单门失败（如课容量已满）时外层 status 仍可能为字符串 "0"，必须以内层 result/resultList 为准
            val effectiveStatus = when {
                outerStatus != 0 -> outerStatus
                itemStatuses.isNotEmpty() && itemStatuses.any { it != 0 } -> itemStatuses.first { it != 0 }
                else -> outerStatus
            }
            val msg = messages.joinToString("；").ifBlank { obj.str("message") }.ifBlank { raw.take(200) }
            return ElectiveSubmitResult(
                status = effectiveStatus,
                message = msg,
                itemMessages = messages,
                rawBody = raw
            )
        }

        fun groupLetterOf(name: String): String {
            for (ch in listOf("A", "B", "C", "D", "E")) {
                if (name.contains("简称${ch}类") || name.contains("(${ch}类)")) return ch
            }
            return ""
        }

        fun filterCourses(
            dataset: ElectiveDataset,
            meta: ElectiveMeta,
            prop: Int,
            sgid: String,
            selectedCids: Set<String>,
            includeTaken: Boolean = false
        ): List<ElectiveCourse> {
            val source = if (prop == 2) dataset.freeCourses else dataset.studentCourses
            val allowedGroups = meta.filterFreeGroups.toSet()
            val classBlack = mutableSetOf<String>()
            val classWhite = mutableSetOf<String>()
            val classHasWhite = mutableSetOf<String>()
            for (r in dataset.restrictions) {
                if (r.str("prop") != "classid") continue
                for (el in r.arr("list")) {
                    val it = el as? JsonObject ?: continue
                    val epid = it.str("epid")
                    val cid = it.str("classid")
                    val st = it.str("status")
                    if (epid.isEmpty() || cid.isEmpty()) continue
                    if (st == "0") {
                        classHasWhite.add(epid)
                        if (cid == meta.studentClassId) classWhite.add(epid)
                    } else if (st == "1" && cid == meta.studentClassId) {
                        classBlack.add(epid)
                    }
                }
            }

            return source.mapNotNull { o ->
                if (o.str("prop").toIntOrNull() != prop) return@mapNotNull null
                val epid = o.str("epid")
                val cid = o.str("cid")
                val taken = cid in selectedCids
                if (taken && !includeTaken) return@mapNotNull null
                if (meta.studentAreaId.isNotEmpty() && o.str("aid") != meta.studentAreaId) return@mapNotNull null
                val cg = o.str("cgroupid")
                if (sgid.isNotEmpty() && cg.isNotEmpty() && cg != sgid) return@mapNotNull null
                if (prop == 2) {
                    if (allowedGroups.isNotEmpty() && cg.isNotEmpty() && cg !in allowedGroups) return@mapNotNull null
                    if (epid in classBlack) return@mapNotNull null
                    if (epid in classHasWhite && epid !in classWhite) return@mapNotNull null
                }
                val name = o.str("coursename")
                val teacherNames = o.str("teachernames")
                val crGroupId = o.str("crgroupid")
                val arrs = if (prop < 2) dataset.arrByCrGroup[crGroupId].orEmpty() else dataset.arrByEpid[epid].orEmpty()
                ElectiveCourse(
                    epid = epid,
                    crGroupId = crGroupId,
                    cid = cid,
                    pcourseId = o.str("pcourseid"),
                    courseName = name,
                    cseq = o.str("cseq"),
                    alias = o.str("alias"),
                    scheduleGroup = o.str("schedulegroupname"),
                    cGroupId = cg,
                    credit = o.doubleVal("credit", 0.0),
                    prop = prop,
                    depName = o.str("depname"),
                    areaId = o.str("aid"),
                    areaName = o.str("aname"),
                    teacherNames = teacherNames,
                    isOnline = name.contains("网络") || teacherNames.contains("chaoxing.com"),
                    alreadyTaken = taken,
                    teachers = dataset.teachersByEpid[epid].orEmpty(),
                    arrangements = arrs
                )
            }
        }
    }

    private fun refererHeader(): Map<String, String> =
        mapOf("Referer" to "${client.currentBaseUrl()}$ELECTIVE_REFERER")

    private fun ajaxHeaders(): Map<String, String> = mapOf(
        "Referer" to "${client.currentBaseUrl()}$ELECTIVE_REFERER",
        "Accept" to "application/json, text/javascript, */*; q=0.01",
        "X-Requested-With" to "XMLHttpRequest"
    )

    private fun makeRandomString(): String {
        val cal = java.util.Calendar.getInstance()
        val stamp = "%04d%02d%02d%02d%02d%02d".format(
            cal.get(java.util.Calendar.YEAR),
            cal.get(java.util.Calendar.MONTH) + 1,
            cal.get(java.util.Calendar.DAY_OF_MONTH),
            cal.get(java.util.Calendar.HOUR_OF_DAY),
            cal.get(java.util.Calendar.MINUTE),
            cal.get(java.util.Calendar.SECOND)
        )
        val chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
        val suffix = (1..6).map { chars[(Math.random() * chars.length).toInt().coerceIn(0, chars.lastIndex)] }.joinToString("")
        return stamp + suffix
    }

    /** 初始化选课模块会话（302 至 jumppage.jsp），确保后续选课状态接口与内置浏览器可用。 */
    suspend fun ensureModuleSession() {
        val modPath = "accessModule.do?moduleId=$MODULE_ID_ELECTIVE&groupId=&randomString=${makeRandomString()}"
        client.get(modPath, preferredCharset = Charsets.UTF_8)
    }

    suspend fun loadOverview(viaModule: Boolean = true): ElectiveOverview {
        val base = client.currentBaseUrl()
        val entryUrl = "${base}$ELECTIVE_REFERER"
        if (viaModule) {
            ensureModuleSession()
        }
        val html = client.get(
            ELECTIVE_REFERER,
            preferredCharset = Charsets.UTF_8,
            headers = mapOf(
                "Referer" to "${base}student/selectcoursedb/jumppage.jsp",
                "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"
            )
        )
        val meta = parseEntry(html, entryUrl)
        if (meta.state != ElectiveState.OPEN) {
            return ElectiveOverview(meta = meta)
        }

        // 与浏览器 elective.do 初始化顺序一致：先请求 electiveMgs.do，再请求 electiveStatus.do
        val messages = runCatching {
            val raw = client.get("manager/electcourse/electiveMgs.do", preferredCharset = Charsets.UTF_8, headers = ajaxHeaders())
            parseMessages(raw)
        }.getOrDefault(ElectiveMessages())

        val statusRaw = client.get("manager/electcourse/electiveStatus.do", preferredCharset = Charsets.UTF_8, headers = ajaxHeaders())
        val statusJson = parseObj(statusRaw)
        if (statusJson.intVal("status", 0) == -1) {
            val errMsg = statusJson.str("message").ifBlank { "当前选课通道未开放" }
            val mappedState = if (errMsg.contains("超时") || errMsg.contains("最大在线")) {
                ElectiveState.TIMEOUT
            } else {
                ElectiveState.CLOSED
            }
            return ElectiveOverview(
                meta = meta.copy(state = mappedState, message = errMsg),
                messages = messages
            )
        }
        val d = statusJson.obj("datas") ?: JsonObject(emptyMap())
        val status = ElectiveStatus(
            status = 0,
            isDel = d.str("isdel", "1"),
            canAdd = d.str("canAdd", "1"),
            admIsDel = d.str("adm_isdel", "0"),
            area = d.str("area", "0"),
            studentAreaId = d.str("studentAreaId", "")
        )
        val mergedMeta = meta.copy(
            canAdd = status.canAdd == "0",
            canDropGlobal = status.isDel == "0",
            adminCanDrop = status.admIsDel == "1",
            crossCampusAllowed = status.area == "1",
            studentAreaId = status.studentAreaId.ifBlank { meta.studentAreaId }
        )

        val finished = runCatching {
            val raw = client.get("manager/electcourse/findElectiveFinshCourse.do", preferredCharset = Charsets.UTF_8, headers = ajaxHeaders())
            val finRoot = parseObj(raw)
            if (finRoot.intVal("status", 0) == -1) {
                return@runCatching emptyList()
            }
            val obj = finRoot.obj("datas") ?: JsonObject(emptyMap())
            val vis = obj.obj("visibleMap")
            obj.arr("scheduleScoreList").mapNotNull { el ->
                val item = el as? JsonObject ?: return@mapNotNull null
                val epid = item.str("epid")
                val name = item.str("coursename")
                if (epid.isEmpty() && name.isEmpty()) return@mapNotNull null
                val prop = item.intVal("prop", 2)
                val (canDrop, reason) = checkCanDrop(status, vis, prop, item.str("commitor"), item.str("epdel"))
                ElectiveFinishedCourse(
                    scoreId = item.str("scoreid"),
                    epid = epid,
                    pcourseId = item.str("pcourseid"),
                    courseName = name,
                    credit = item.str("credit"),
                    prop = prop,
                    courseProp = item.str("courseprop"),
                    canDrop = canDrop,
                    dropLockReason = reason
                )
            }
        }.getOrDefault(emptyList())

        val prop = mergedMeta.openTabs.firstOrNull()?.prop ?: 2
        val selectedCids = runCatching {
            val raw = client.get("manager/electcourse/findSelectedCidList.do?prop=$prop", preferredCharset = Charsets.UTF_8, headers = ajaxHeaders())
            raw.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        }.getOrDefault(emptySet())

        val courseStats = if (mergedMeta.studentUserId.isNotEmpty()) {
            runCatching {
                val raw = client.get("manager/electcourse/findCourseStatistics.do?userid=${mergedMeta.studentUserId}", preferredCharset = Charsets.UTF_8, headers = ajaxHeaders())
                parseArr(raw).mapNotNull { el ->
                    val o = el as? JsonObject ?: return@mapNotNull null
                    ElectiveCourseStat(
                        groupId = o.longVal("courseGroupId"),
                        groupName = o.str("courseGroupName"),
                        reqCredit = o.doubleVal("reqCredit", 0.0),
                        reqAmount = o.intVal("reqAmount", 0),
                        passedCredit = o.doubleVal("passedCredit", 0.0),
                        passedAmount = o.intVal("passedAmount", 0)
                    )
                }
            }.getOrDefault(emptyList())
        } else emptyList()

        return ElectiveOverview(mergedMeta, status, messages, finished, selectedCids, courseStats)
    }

    suspend fun loadDataset(meta: ElectiveMeta): ElectiveDataset {
        suspend fun fetchObjects(path: String): List<JsonObject> = runCatching {
            val raw = client.get(path, preferredCharset = Charsets.UTF_8, headers = refererHeader())
            val unwrapped = parseJsonp(raw)
            parseArr(unwrapped).mapNotNull { it as? JsonObject }
        }.getOrDefault(emptyList())

        val arrList = fetchObjects("tmpfile/ScCourseArrangementList.json")
        val teachList = fetchObjects("tmpfile/Schoolteaching.json")
        val restList = fetchObjects("tmpfile/ScStuCourseFreeRestrict.json")
        val stuList = if (meta.studentUserId.isNotEmpty()) fetchObjects("tmpfile/s${meta.studentUserId}.json") else emptyList()
        val freeList = fetchObjects("tmpfile/ScStuCourseFreeList.json")

        val arrByEpid = mutableMapOf<String, MutableList<ElectiveArrangement>>()
        val arrByCrGroup = mutableMapOf<String, MutableList<ElectiveArrangement>>()
        for (o in arrList) {
            val a = ElectiveArrangement(
                epid = o.str("epid"),
                crGroupId = o.str("crgroupid"),
                sectionName = o.str("sectionname"),
                hourDist = o.str("hname"),
                roomName = o.str("rname"),
                weeks = o.str("weeks")
            )
            if (a.epid.isNotEmpty()) arrByEpid.getOrPut(a.epid) { mutableListOf() }.add(a)
            if (a.crGroupId.isNotEmpty()) arrByCrGroup.getOrPut(a.crGroupId) { mutableListOf() }.add(a)
        }

        val teachersByEpid = mutableMapOf<String, MutableList<String>>()
        for (o in teachList) {
            val epid = o.str("epid")
            val name = o.str("realname")
            if (epid.isNotEmpty() && name.isNotEmpty()) {
                val list = teachersByEpid.getOrPut(epid) { mutableListOf() }
                if (name !in list) list.add(name)
            }
        }

        return ElectiveDataset(stuList, freeList, restList, arrByEpid, arrByCrGroup, teachersByEpid)
    }

    suspend fun refreshCapacities(epids: List<String>): Map<String, ElectiveCapacity> {
        val result = mutableMapOf<String, ElectiveCapacity>()
        val clean = epids.map { it.trim() }.filter { it.isNotEmpty() }
        for (chunk in clean.chunked(200)) {
            val body = chunk.joinToString("&") { "epid=${URLEncoder.encode(it, "UTF-8")}" }
            val raw = client.postEncoded(
                "manager/electcourse/findCoursecapabilityAmount.do",
                body,
                ELECTIVE_REFERER
            )
            for (el in parseArr(raw.ifBlank { "[]" })) {
                val o = el as? JsonObject ?: continue
                val id = o.str("epid")
                if (id.isNotEmpty()) {
                    result[id] = ElectiveCapacity(
                        epid = id,
                        courseCapability = o.intVal("courseCapability", 0),
                        amount = o.intVal("amount", 0),
                        remainCapability = o.intVal("remainCapability", 0)
                    )
                }
            }
        }
        return result
    }

    suspend fun searchCatalog(depId: String = "", keyword: String = "", page: Int = 1): ElectiveCatalogResult {
        val html = if (depId.isBlank() && keyword.isBlank()) {
            client.get("manager/electcourse/prefindcc.do", preferredCharset = Charsets.UTF_8)
        } else {
            client.post(
                "manager/electcourse/findcc.do",
                mapOf(
                    "depid" to depId.ifBlank { "1" },
                    "cname" to keyword.trim(),
                    "pagingNumberPer" to "20",
                    "pagingPage" to page.coerceAtLeast(1).toString()
                ),
                preferredCharset = Charsets.UTF_8
            )
        }
        val doc = Jsoup.parse(html)
        val deps = doc.select("select[name='depid'] option").mapNotNull {
            val v = it.attr("value").trim()
            val l = it.text().trim()
            if (v.isEmpty() || l.isEmpty()) null else v to l
        }
        val items = doc.select("table.datalist tr").mapNotNull { tr ->
            val tds = tr.select("td")
            if (tds.size < 14) return@mapNotNull null
            ElectiveCatalogItem(
                courseCode = tds[0].text().trim(),
                seq = tds[1].text().trim(),
                courseName = tds[2].text().trim(),
                credit = tds[3].text().trim(),
                property = tds[4].text().trim(),
                department = tds[5].text().trim(),
                campus = tds[6].text().trim(),
                capacity = tds[12].text().trim(),
                amount = tds[13].text().trim()
            )
        }
        val sum = Regex("共\\s*<b>\\s*(\\d+)\\s*</b>\\s*条[，,]\\s*<b>\\s*(\\d+)\\s*</b>\\s*/\\s*<b>\\s*(\\d+)\\s*</b>\\s*页").find(html)
        return ElectiveCatalogResult(
            title = doc.selectFirst(".title em")?.text()?.trim().orEmpty(),
            departments = deps,
            items = items,
            total = sum?.groupValues?.get(1)?.toIntOrNull() ?: items.size,
            page = sum?.groupValues?.get(2)?.toIntOrNull() ?: 1,
            totalPages = sum?.groupValues?.get(3)?.toIntOrNull() ?: 1
        )
    }

    suspend fun fetchCaptchaBytes(): ByteArray =
        client.getBytes("manager/electcourse/getCaptcha.do?${Math.random()}", headers = refererHeader(), sessionSensitive = true)

    suspend fun submitAdd(epids: List<String>, captchaCode: String, needCaptcha: Boolean): ElectiveSubmitResult {
        if (epids.isEmpty()) error("未选择课程")
        val trimmedCode = captchaCode.trim()
        if (needCaptcha) {
            if (trimmedCode.isEmpty()) {
                return ElectiveSubmitResult(-1, "请输入验证码", captchaInvalid = true)
            }
            val checkUrl = "manager/electcourse/checkCaptcha.do?captchaCode=${URLEncoder.encode(trimmedCode, "UTF-8")}"
            val check = client.post(
                checkUrl,
                emptyMap(),
                preferredCharset = Charsets.UTF_8,
                headers = ajaxHeaders()
            ).trim()
            if (!check.equals("true", ignoreCase = true)) {
                return ElectiveSubmitResult(-1, "验证码不正确，请刷新重试", rawBody = check, captchaInvalid = true)
            }
        }
        val addUrl = "manager/electcourse/electiveSelectCourseAdd.do?epid=${URLEncoder.encode(epids.joinToString(","), "UTF-8")}"
        val raw = client.get(addUrl, preferredCharset = Charsets.UTF_8, headers = ajaxHeaders())
        return parseSubmitResult(raw)
    }

    suspend fun submitDrop(epid: String, rollId: String): ElectiveSubmitResult {
        val dropUrl = "manager/electcourse/electiveRemovestusc.do?epid=${URLEncoder.encode(epid, "UTF-8")}&rollId=${URLEncoder.encode(rollId, "UTF-8")}"
        val raw = client.get(dropUrl, preferredCharset = Charsets.UTF_8, headers = ajaxHeaders())
        val obj = parseObj(raw)
        val status = obj.intVal("status", -1)
        val msg = obj.str("message").ifBlank { raw.take(200) }
        return ElectiveSubmitResult(status, msg, rawBody = raw)
    }
}
