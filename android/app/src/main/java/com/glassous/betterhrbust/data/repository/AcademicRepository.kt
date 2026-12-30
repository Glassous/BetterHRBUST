package com.glassous.betterhrbust.data.repository

import androidx.room.withTransaction
import com.glassous.betterhrbust.core.database.*
import com.glassous.betterhrbust.core.datastore.UserPreferencesManager
import com.glassous.betterhrbust.core.model.*
import com.glassous.betterhrbust.core.network.AcademicHttpClient
import com.glassous.betterhrbust.core.network.CharsetDecoderHelper
import com.glassous.betterhrbust.core.network.SessionExpiredException
import com.glassous.betterhrbust.core.parser.AcademicParsers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class AcademicRepository(
    private val client: AcademicHttpClient,
    private val database: AppDatabase,
    private val prefs: UserPreferencesManager
) {
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * 读取课表缓存时统一修复字段：旧版解析器按固定行号取「地点/教师/周次/学时类型」，
     * 缺教师行的课程（军训、体育等）会把学时类型当成周次，导致已结束的课程仍显示为正常颜色。
     * 修复只用缓存里已有的 rawLines，不需要重新联网。
     */
    private fun decodeCachedTimetable(jsonText: String): TimetableResult =
        AcademicParsers.normalizeTimetableCells(json.decodeFromString<TimetableResult>(jsonText))

    /** 旧账号的网络请求即使迟到，也不能写入或显示到新会话中。 */
    private suspend fun requireCurrentSession(snapshot: com.glassous.betterhrbust.core.datastore.AppPreferences?) {
        val current = prefs.preferencesFlow.firstOrNull()
        if (snapshot == null || current == null || snapshot.username != current.username ||
            snapshot.studentId != current.studentId || snapshot.lastLoginAt != current.lastLoginAt) {
            throw AccountSwitchedException()
        }
    }

    /**
     * 本学期课程列表（用于补齐课表学分，并同步落库供「我的课程名录」离线使用）。
     *
     * 该请求失败不应拖垮课表本身，因此除协程取消外一律退化为空列表；
     * 会话失效仍由 Http 客户端的回调统一上报。
     */
    private suspend fun fetchCurrentCourses(
        session: com.glassous.betterhrbust.core.datastore.AppPreferences? = null,
        studentId: String = ""
    ): List<CurrentCourseItem> {
        return try {
            val html = client.get("student/currcourse/currcourse.jsdo", preferredCharset = CharsetDecoderHelper.GBK)
            if (AcademicParsers.isLoginPage(html)) {
                emptyList()
            } else {
                val ctx = AcademicParsers.parseStudentContext(html)
                val courses = ctx.courses
                if (courses.isNotEmpty() && studentId.isNotEmpty() && session != null) {
                    requireCurrentSession(session)
                    val semesterId = com.glassous.betterhrbust.core.util.SchoolCalendar.normalizeSemesterId(ctx.year, ctx.term)
                        ?: session.currentSemesterId.orEmpty()
                    database.currentCoursesDao().insert(
                        CurrentCoursesEntity(
                            studentId = studentId,
                            json = json.encodeToString(courses),
                            semesterId = semesterId
                        )
                    )
                }
                courses
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (switched: AccountSwitchedException) {
            throw switched
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * 获取本学期在修课程（与成绩单共同构成「我的课程名录」）。
     */
    fun getCurrentCourses(
        studentId: String,
        forceRefresh: Boolean = false,
        cacheOnly: Boolean = false
    ): Flow<Resource<List<CurrentCourseItem>>> = flow {
        val session = prefs.preferencesFlow.firstOrNull()
        if (session?.studentId != studentId) throw AccountSwitchedException("请求账号已失效")
        emit(Resource.Loading)

        val expectedSemesterId = session.currentSemesterId
        val localEntity = database.currentCoursesDao().getCurrentCourses(studentId).firstOrNull()
        val validLocalEntity = localEntity?.takeIf { expectedSemesterId != null && it.semesterId == expectedSemesterId }
        if (validLocalEntity != null && !forceRefresh) {
            try {
                val cached = json.decodeFromString<List<CurrentCourseItem>>(validLocalEntity.json)
                requireCurrentSession(session)
                emit(Resource.Success(cached, isOfflineCache = true))
                if (cacheOnly) return@flow
            } catch (switched: AccountSwitchedException) {
                throw switched
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {}
        }

        if (cacheOnly) {
            emit(Resource.Error("本地暂无本学期课程缓存，请在顶部刷新数据"))
            return@flow
        }

        try {
            val html = client.get("student/currcourse/currcourse.jsdo", preferredCharset = CharsetDecoderHelper.GBK)
            if (AcademicParsers.isLoginPage(html)) {
                throw SessionExpiredException("会话已过期，请重新登录")
            }
            AcademicParsers.parseUrupErrorMessage(html)?.let { throw java.io.IOException(it) }
            if (!AcademicParsers.hasCurrentCoursesTable(html)) {
                throw java.io.IOException("教务课程名录结构无法识别")
            }
            val parsedCtx = AcademicParsers.parseStudentContext(html)
            val parsed = parsedCtx.courses

            if (parsed.isEmpty() && validLocalEntity != null) {
                val cached = json.decodeFromString<List<CurrentCourseItem>>(validLocalEntity.json)
                if (cached.isNotEmpty()) {
                    requireCurrentSession(session)
                    emit(Resource.Success(cached, isOfflineCache = true))
                    return@flow
                }
            }

            val encoded = json.encodeToString(parsed)
            val fetchedSemesterId = com.glassous.betterhrbust.core.util.SchoolCalendar.normalizeSemesterId(parsedCtx.year, parsedCtx.term)
                ?: expectedSemesterId.orEmpty()
            requireCurrentSession(session)
            database.currentCoursesDao().insert(
                CurrentCoursesEntity(studentId = studentId, json = encoded, semesterId = fetchedSemesterId)
            )

            requireCurrentSession(session)
            emit(Resource.Success(parsed, isOfflineCache = false))
        } catch (switched: AccountSwitchedException) {
            throw switched
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            if (validLocalEntity != null) {
                try {
                    val cached = json.decodeFromString<List<CurrentCourseItem>>(validLocalEntity.json)
                    requireCurrentSession(session)
                    emit(Resource.Success(cached, isOfflineCache = true, refreshError = e))
                    return@flow
                } catch (switched: AccountSwitchedException) {
                    throw switched
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (_: Exception) {}
            }
            emit(Resource.Error(e.message ?: "获取本学期课程失败", e))
        }
    }

    fun getTimetable(
        studentId: String,
        year: String,
        term: String,
        forceRefresh: Boolean = false,
        cacheOnly: Boolean = false
    ): Flow<Resource<TimetableResult>> = flow {
        val session = prefs.preferencesFlow.firstOrNull()
        if (session?.studentId != studentId) throw AccountSwitchedException("请求账号已失效")
        emit(Resource.Loading)

        // 1. Check local cache (must match requested academic semester)
        val expectedSemesterId = com.glassous.betterhrbust.core.util.SchoolCalendar.normalizeSemesterId(year, term)
        val localEntity = database.timetableDao().getTimetable(studentId).firstOrNull()
        val validLocalEntity = localEntity?.takeIf { expectedSemesterId != null && it.semesterId == expectedSemesterId }
        if (validLocalEntity != null && !forceRefresh) {
            try {
                val cached = decodeCachedTimetable(validLocalEntity.json)
                requireCurrentSession(session)
                emit(Resource.Success(cached, isOfflineCache = true))
                // 离线只读模式：命中缓存后不再联网
                if (cacheOnly) return@flow
            } catch (switched: AccountSwitchedException) {
                throw switched
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {}
        }

        if (cacheOnly) {
            emit(Resource.Error("本地暂无本学期课表缓存，请在顶部刷新数据"))
            return@flow
        }

        // 2. Fetch remote
        try {
            if (year.isBlank() || term.isBlank()) throw java.io.IOException("未取得当前学年学期")
            val url = "manager/coursearrange/showTimetable.do?id=$studentId&yearid=$year&termid=$term&timetableType=STUDENT&sectionType=COMBINE"
            val html = client.get(url, preferredCharset = CharsetDecoderHelper.GBK)
            AcademicParsers.parseUrupErrorMessage(html)?.let { throw java.io.IOException(it) }
            if (!AcademicParsers.hasTimetableGrid(html)) {
                throw java.io.IOException("教务课表结构无法识别，已保留本地课表")
            }
            val parsed = AcademicParsers.parseTimetable(html)

            // 远端返回空（异常页 / 登录页被解析为空结果）时保留既有缓存，
            // 避免一次失败的刷新把已持久化的课表永久覆盖为空
            if (parsed.cells.isEmpty() && parsed.unarranged.isEmpty() && validLocalEntity != null) {
                val cached = decodeCachedTimetable(validLocalEntity.json)
                if (cached.cells.isNotEmpty() || cached.unarranged.isNotEmpty()) {
                    requireCurrentSession(session)
                    emit(Resource.Success(cached, isOfflineCache = true))
                    return@flow
                }
            }

            // 课表页不提供学分，落缓存前用本学期课程列表补齐（请求失败时保持原样）
            val courses = fetchCurrentCourses(session = session, studentId = studentId)
            val enriched = if (courses.isEmpty()) parsed
            else parsed.copy(cells = AcademicParsers.enrichTimetableCredits(parsed.cells, courses))

            // Cache to database
            val encoded = json.encodeToString(enriched)
            requireCurrentSession(session)
            database.timetableDao().insert(
                TimetableEntity(studentId = studentId, json = encoded, semesterId = expectedSemesterId.orEmpty())
            )

            requireCurrentSession(session)
            emit(Resource.Success(enriched, isOfflineCache = false))
        } catch (switched: AccountSwitchedException) {
            throw switched
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            if (validLocalEntity != null) {
                try {
                    val cached = decodeCachedTimetable(validLocalEntity.json)
                    requireCurrentSession(session)
                    emit(Resource.Success(cached, isOfflineCache = true, refreshError = e))
                    return@flow
                } catch (switched: AccountSwitchedException) {
                    throw switched
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (_: Exception) {}
            }
            emit(Resource.Error(e.message ?: "获取课表失败", e))
        }
    }

    fun getScores(
        studentId: String,
        forceRefresh: Boolean = false,
        cacheOnly: Boolean = false
    ): Flow<Resource<ScoreResult>> = flow {
        val session = prefs.preferencesFlow.firstOrNull()
        if (session?.studentId != studentId) throw AccountSwitchedException("请求账号已失效")
        emit(Resource.Loading)

        val localEntity = database.scoreDao().getScores(studentId).firstOrNull()
        if (localEntity != null && !forceRefresh) {
            try {
                val cached = json.decodeFromString<ScoreResult>(localEntity.json)
                requireCurrentSession(session)
                emit(Resource.Success(cached, isOfflineCache = true))
                // 离线只读模式：命中缓存后不再联网
                if (cacheOnly) return@flow
            } catch (switched: AccountSwitchedException) {
                throw switched
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {}
        }

        if (cacheOnly) {
            emit(Resource.Error("本地暂无成绩缓存，请在顶部刷新数据"))
            return@flow
        }

        try {
            // 与桌面端对齐使用 GET，便于校外 aTrust 通票在 /verify 时透明续签，不触发 POST 续签拦截。
            val html = client.get(
                "manager/score/studentOwnScore.do?year=&term=&prop=&groupName=&para=0&sortColumn=",
                preferredCharset = CharsetDecoderHelper.UTF_8
            )
            AcademicParsers.parseUrupErrorMessage(html)?.let { throw java.io.IOException(it) }
            val parsed = AcademicParsers.parseScores(html)
            if (parsed.scores.isEmpty() && parsed.yearOptions.isEmpty()) {
                throw java.io.IOException("教务成绩页结构无法识别，已保留本地成绩")
            }

            // 远端返回空（异常页 / 登录页被解析为空结果）时保留既有缓存，
            // 避免一次失败的刷新把已持久化的成绩永久覆盖为空
            if (parsed.scores.isEmpty() && localEntity != null) {
                val cached = json.decodeFromString<ScoreResult>(localEntity.json)
                if (cached.scores.isNotEmpty()) {
                    requireCurrentSession(session)
                    emit(Resource.Success(cached, isOfflineCache = true))
                    return@flow
                }
            }

            val encoded = json.encodeToString(parsed)
            requireCurrentSession(session)
            database.scoreDao().insert(ScoreEntity(studentId = studentId, json = encoded))

            requireCurrentSession(session)
            emit(Resource.Success(parsed, isOfflineCache = false))
        } catch (switched: AccountSwitchedException) {
            throw switched
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            if (localEntity != null) {
                try {
                    val cached = json.decodeFromString<ScoreResult>(localEntity.json)
                    requireCurrentSession(session)
                    emit(Resource.Success(cached, isOfflineCache = true, refreshError = e))
                    return@flow
                } catch (switched: AccountSwitchedException) {
                    throw switched
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (_: Exception) {}
            }
            emit(Resource.Error(e.message ?: "获取成绩失败", e))
        }
    }

    private data class ExamFetch(
        val records: List<ExamItem>,
        val complete: Boolean,
        val incompleteReason: Throwable? = null
    )

    private fun examRecordKey(exam: ExamItem): List<String> = listOf(
        exam.courseId, exam.courseName, exam.time, exam.location, exam.property
    ).map { it.trim().replace(Regex("\\s+"), " ") }

    private suspend fun fetchExamList(
        session: com.glassous.betterhrbust.core.datastore.AppPreferences?
    ): ExamFetch {
        val gathered = mutableListOf<ExamItem>()
        val pageSignatures = mutableSetOf<Map<List<String>, Int>>()
        val seenPageKeys = mutableSetOf<List<String>>()
        fun signature(records: List<ExamItem>) = records.groupingBy(::examRecordKey).eachCount()
        val primaryFailure: Exception
        try {
            suspend fun read(page: Int): AcademicParsers.ExamPage {
                requireCurrentSession(session)
                val html = client.get(
                    "manager/examstu/studentQueryAllExam.do?pagingNumberPerVLID=100&pagingPageVLID=$page" +
                        "&sortColumnVLID=executionPlan.course.pcourseid&sortDirectionVLID=-1",
                    preferredCharset = CharsetDecoderHelper.UTF_8
                )
                requireCurrentSession(session)
                AcademicParsers.parseUrupErrorMessage(html)?.let { throw java.io.IOException(it) }
                return AcademicParsers.parseExamPage(html)
                    ?: throw java.io.IOException("教务全部考试页结构无法识别")
            }

            val first = read(1)
            gathered += first.exams
            pageSignatures += signature(first.exams)
            seenPageKeys += first.exams.map(::examRecordKey)
            val scope = first.pagination
                ?: throw java.io.IOException("全部考试未返回可核验的分页信息")
            if (scope.total == 0) {
                if (gathered.isNotEmpty() || scope.current !in 0..1 || scope.pages !in 0..1) {
                    throw java.io.IOException("全部考试零记录与页面内容不一致")
                }
                return ExamFetch(emptyList(), true)
            }
            if (scope.current != 1 || scope.pages !in 1..100 || scope.total !in 1..10_000 ||
                gathered.isEmpty() || gathered.size > scope.total || scope.pages > scope.total) {
                throw java.io.IOException("全部考试分页信息与记录不一致")
            }
            for (number in 2..scope.pages) {
                val page = read(number)
                val metadata = page.pagination
                if (metadata == null || metadata.current != number || metadata.total != scope.total ||
                    metadata.pages != scope.pages || page.exams.isEmpty()) {
                    throw java.io.IOException("全部考试分页在读取过程中发生变化")
                }
                val keys = page.exams.map(::examRecordKey)
                if (!pageSignatures.add(signature(page.exams)) || keys.any { it in seenPageKeys }) {
                    throw java.io.IOException("全部考试返回重复或重叠分页")
                }
                seenPageKeys += keys
                if (gathered.size + page.exams.size > scope.total) {
                    throw java.io.IOException("全部考试返回记录超过了声明总数")
                }
                gathered += page.exams
            }
            if (gathered.size != scope.total) {
                throw java.io.IOException("全部考试记录数与声明总数不一致")
            }
            return ExamFetch(gathered, true)
        } catch (expired: SessionExpiredException) {
            throw expired
        } catch (expired: com.glassous.betterhrbust.core.network.VpnExpiredException) {
            throw expired
        } catch (denied: com.glassous.betterhrbust.core.network.AcademicAccessDeniedException) {
            throw denied
        } catch (switched: AccountSwitchedException) {
            throw switched
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            primaryFailure = e
        }

        // The secondary endpoint is only the upcoming seven-day window.
        // It can contribute valid rows, never establish complete history.
        try {
            requireCurrentSession(session)
            val html = client.get("student/exam/index.jsdo", preferredCharset = CharsetDecoderHelper.GBK)
            requireCurrentSession(session)
            AcademicParsers.parseUrupErrorMessage(html)?.let { throw java.io.IOException(it) }
            val recent = AcademicParsers.parseExamPage(html)
                ?: throw java.io.IOException("近期考试页结构无法识别")
            gathered += recent.exams
        } catch (expired: SessionExpiredException) {
            throw expired
        } catch (expired: com.glassous.betterhrbust.core.network.VpnExpiredException) {
            throw expired
        } catch (denied: com.glassous.betterhrbust.core.network.AcademicAccessDeniedException) {
            throw denied
        } catch (switched: AccountSwitchedException) {
            throw switched
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            if (gathered.isEmpty()) throw java.io.IOException("未取得可核验的考试记录，请重试", primaryFailure)
        }
        return ExamFetch(
            gathered.distinctBy(::examRecordKey),
            false,
            java.io.IOException("仅取得部分考试记录，完整历史尚未同步", primaryFailure)
        )
    }

    private fun examCacheWarning(entity: ExamEntity): Throwable? = when (entity.historyComplete) {
        true -> null
        false -> java.io.IOException("本机仅有部分考试记录，完整历史尚未同步")
        null -> java.io.IOException("本机旧版考试缓存完整性待核验，请重新同步")
    }

    private fun decodeExamHistory(entity: ExamEntity): List<ExamItem> =
        AcademicParsers.refreshExamCountdown(json.decodeFromString<List<ExamItem>>(entity.json))

    /** Complete replacements and partial merges use the same serialized owner-checked transaction. */
    private suspend fun commitExamHistory(
        studentId: String,
        session: com.glassous.betterhrbust.core.datastore.AppPreferences?,
        fetched: ExamFetch
    ): List<ExamItem>? = database.withTransaction {
        requireCurrentSession(session)
        if (fetched.complete) {
            val exams = AcademicParsers.refreshExamCountdown(fetched.records)
            database.examDao().insert(
                ExamEntity(studentId = studentId, json = json.encodeToString(exams), historyComplete = true)
            )
            requireCurrentSession(session)
            return@withTransaction exams
        }

        // Reread after entering Room's write queue. A partial response must
        // not overwrite a better snapshot written while this request was running.
        val latest = database.examDao().getExamsOnce(studentId)
        val existing = latest?.let { runCatching { decodeExamHistory(it) }.getOrNull() }
        val known = existing.orEmpty().mapTo(HashSet()) { examRecordKey(it) }
        val additions = fetched.records.filter { known.add(examRecordKey(it)) }
        if (additions.isEmpty()) {
            requireCurrentSession(session)
            return@withTransaction existing
        }
        val merged = AcademicParsers.refreshExamCountdown(existing.orEmpty() + additions)
        database.examDao().insert(
            ExamEntity(studentId = studentId, json = json.encodeToString(merged), historyComplete = false)
        )
        requireCurrentSession(session)
        merged
    }

    fun getExams(
        studentId: String,
        forceRefresh: Boolean = false,
        cacheOnly: Boolean = false
    ): Flow<Resource<List<ExamItem>>> = flow {
        val session = prefs.preferencesFlow.firstOrNull()
        if (session?.studentId != studentId) throw AccountSwitchedException("请求账号已失效")
        emit(Resource.Loading)

        val localEntity = database.examDao().getExams(studentId).firstOrNull()
        if (localEntity != null && !forceRefresh) {
            try {
                val cached = decodeExamHistory(localEntity)
                requireCurrentSession(session)
                emit(Resource.Success(cached, isOfflineCache = true, refreshError = examCacheWarning(localEntity)))
                if (cacheOnly) return@flow
            } catch (switched: AccountSwitchedException) {
                throw switched
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {}
        }
        if (cacheOnly) {
            requireCurrentSession(session)
            emit(Resource.Error("本地暂无考试缓存，请在顶部刷新数据"))
            return@flow
        }

        try {
            val fetched = fetchExamList(session)
            val cached = commitExamHistory(studentId, session, fetched)
            requireCurrentSession(session)
            if (cached == null) {
                emit(Resource.Error("未取得完整考试历史，请稍后重试", fetched.incompleteReason))
            } else {
                emit(Resource.Success(cached, isOfflineCache = !fetched.complete, refreshError = fetched.incompleteReason))
            }
        } catch (switched: AccountSwitchedException) {
            throw switched
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            requireCurrentSession(session)
            val current = database.examDao().getExamsOnce(studentId)
            val cached = current?.let { runCatching { decodeExamHistory(it) }.getOrNull() }
            requireCurrentSession(session)
            if (cached != null) {
                emit(Resource.Success(cached, isOfflineCache = true, refreshError = e))
            } else {
                emit(Resource.Error(e.message ?: "获取考试失败", e))
            }
        }
    }

    fun getPersonalInfo(
        studentNumber: String,
        forceRefresh: Boolean = false,
        cacheOnly: Boolean = false
    ): Flow<Resource<PersonalInfo>> = flow {
        val session = prefs.preferencesFlow.firstOrNull()
        if (session?.username != studentNumber) throw AccountSwitchedException("请求账号已失效")
        emit(Resource.Loading)

        // 档案只按当前账号读取，禁止跨账号兜底。
        val localEntity = database.profileDao().getProfile(studentNumber).firstOrNull()
        if (localEntity != null && !forceRefresh) {
            try {
                val cached = json.decodeFromString<PersonalInfo>(localEntity.json)
                require(cached.studentNumber.trim() == studentNumber.trim()) { "档案缓存账号不一致" }
                requireCurrentSession(session)
                emit(Resource.Success(cached, isOfflineCache = true))
                // 离线只读模式：命中缓存后不再联网
                if (cacheOnly) return@flow
            } catch (switched: AccountSwitchedException) {
                throw switched
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {}
        }

        if (cacheOnly) {
            emit(Resource.Error("本地暂无档案缓存，请在顶部刷新数据"))
            return@flow
        }

        try {
            val html = client.get("showPersonalInfo.do", preferredCharset = CharsetDecoderHelper.UTF_8)
            val parsed = AcademicParsers.parsePersonalInfo(html)
            require(parsed.studentNumber.trim() == studentNumber.trim()) { "教务档案账号与当前登录账号不一致，已拒绝保存" }

            val encoded = json.encodeToString(parsed)
            requireCurrentSession(session)
            database.profileDao().insert(ProfileEntity(studentNumber = studentNumber, json = encoded))
            // 姓名落到 DataStore，缓存被清理后概览页仍能正确显示
            if (parsed.realName.isNotBlank() && prefs.preferencesFlow.firstOrNull()?.username == studentNumber) {
                requireCurrentSession(session)
                prefs.setRealName(parsed.realName, expected = session)
            }

            requireCurrentSession(session)
            emit(Resource.Success(parsed, isOfflineCache = false))
        } catch (switched: AccountSwitchedException) {
            throw switched
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            if (localEntity != null) {
                try {
                    val cached = json.decodeFromString<PersonalInfo>(localEntity.json)
                    require(cached.studentNumber.trim() == studentNumber.trim()) { "档案缓存账号不一致" }
                    requireCurrentSession(session)
                    emit(Resource.Success(cached, isOfflineCache = true, refreshError = e))
                    return@flow
                } catch (switched: AccountSwitchedException) {
                    throw switched
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (_: Exception) {}
            }
            emit(Resource.Error(e.message ?: "获取个人档案失败", e))
        }
    }

    /**
     * 学生证件照（学籍页 `<img src>` 指向的二进制图片）。
     *
     * 照片地址只能从学籍页里取：`loadphoto_added.jsdo?primary=userid&kind=student&userid=<加密串>`，
     * 加密串无法自行拼接（Web / Go 端同样是从页面解析）。因此 [photoUrl] 为空时会先拉一次
     * `showPersonalInfo.do` 解析地址；证件照属隐私数据，不落库，由界面层在进程内保留解码结果。
     */
    fun getStudentPhoto(photoUrl: String = ""): Flow<Resource<ByteArray>> = flow {
        val session = prefs.preferencesFlow.firstOrNull()
        emit(Resource.Loading)
        try {
            var path = photoUrl.trim()
            if (path.isEmpty()) {
                val html = client.get("showPersonalInfo.do", preferredCharset = CharsetDecoderHelper.UTF_8)
                path = AcademicParsers.parsePersonalInfo(html).photoUrl.trim()
            }
            if (path.isEmpty()) {
                emit(Resource.Error("学籍档案页未提供照片地址"))
                return@flow
            }
            val bytes = client.getBytes(path, sessionSensitive = true)
            requireCurrentSession(session)
            emit(Resource.Success(bytes))
        } catch (switched: AccountSwitchedException) {
            throw switched
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            emit(Resource.Error(e.message ?: "获取证件照失败", e))
        }
    }

    companion object {
        /** 与 JS `decodeURIComponent` 一致：保留 `+` 原义，避免 Base64 加密串中的 `+` 被误解码为空格。 */
        internal fun decodeUriComponent(raw: String): String =
            runCatching { java.net.URLDecoder.decode(raw.replace("+", "%2B"), "UTF-8") }.getOrDefault(raw)

        /** 与 JS `encodeURIComponent` 一致：将 `+` 编码为 `%2B`、空格编码为 `%20`。 */
        internal fun encodeUriComponent(value: String): String =
            java.net.URLEncoder.encode(value, "UTF-8").replace("+", "%20")

        internal fun buildCurriculumPlanUrl(rawEncId: String, classId: String? = null): String {
            val encodedId = encodeUriComponent(decodeUriComponent(rawEncId))
            val classQuery = classId?.takeIf { it.isNotBlank() }?.let {
                "&classId=${encodeUriComponent(decodeUriComponent(it))}"
            }.orEmpty()
            return "manager/studyschedule/studentScheduleShowByTerm.do?z=z&studentId=$encodedId$classQuery"
        }
    }

    private fun isValidPlan(plan: CurriculumPlanResult): Boolean =
        plan.groups.isNotEmpty() || plan.totalRequiredCredits != null

    private suspend fun fetchCurriculumPlanHtml(rawEncId: String, rawClassId: String?): String {
        // 与 Web 端 api.js 完全对齐：首选只带 z=z&studentId=...（不附带 classId）
        val primaryHtml = client.get(
            buildCurriculumPlanUrl(rawEncId, classId = null),
            preferredCharset = CharsetDecoderHelper.GBK
        )
        if (AcademicParsers.isLoginPage(primaryHtml)) {
            throw SessionExpiredException("会话已过期，请重新登录")
        }
        val primaryErr = AcademicParsers.parseUrupErrorMessage(primaryHtml)
        if (primaryErr == null) {
            return primaryHtml
        }
        if (rawClassId.isNullOrBlank()) {
            throw java.io.IOException(primaryErr)
        }
        // 兜底：部分部署要求补全链接里的 classId 参数
        val fallbackHtml = client.get(
            buildCurriculumPlanUrl(rawEncId, classId = rawClassId),
            preferredCharset = CharsetDecoderHelper.GBK
        )
        if (AcademicParsers.isLoginPage(fallbackHtml)) {
            throw SessionExpiredException("会话已过期，请重新登录")
        }
        AcademicParsers.parseUrupErrorMessage(fallbackHtml)?.let { throw java.io.IOException(it) }
        return fallbackHtml
    }

    fun getCurriculumPlan(
        studentId: String,
        forceRefresh: Boolean = false,
        cacheOnly: Boolean = false
    ): Flow<Resource<CurriculumPlanResult>> = flow {
        val session = prefs.preferencesFlow.firstOrNull()
        if (session?.studentId != studentId) throw AccountSwitchedException("请求账号已失效")
        emit(Resource.Loading)

        val localEntity = database.curriculumDao().getPlan(studentId).firstOrNull()
        if (localEntity != null && !forceRefresh) {
            try {
                val cached = json.decodeFromString<CurriculumPlanResult>(localEntity.json)
                if (isValidPlan(cached)) {
                    requireCurrentSession(session)
                    emit(Resource.Success(cached, isOfflineCache = true))
                    // 离线只读模式：命中有效缓存后不再联网
                    if (cacheOnly) return@flow
                }
            } catch (switched: AccountSwitchedException) {
                throw switched
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {}
        }

        if (cacheOnly) {
            emit(Resource.Error("本地暂无培养方案缓存，请在顶部刷新数据"))
            return@flow
        }

        try {
            // Step 1: Query studentSelfSchedule.jsdo to extract encrypted studentId (and optional classId)
            val jumpHtml = client.get("manager/studyschedule/studentSelfSchedule.jsdo", preferredCharset = CharsetDecoderHelper.GBK)
            if (AcademicParsers.isLoginPage(jumpHtml)) {
                throw SessionExpiredException("会话已过期，请重新登录")
            }
            AcademicParsers.parseUrupErrorMessage(jumpHtml)?.let { throw java.io.IOException(it) }

            val (rawEncId, rawClassId) = AcademicParsers.parseCurriculumJumpParams(jumpHtml)
            if (rawEncId.isBlank()) {
                throw java.io.IOException("培养方案未返回学生查询参数，请重新同步")
            }

            // Step 2: Query studentScheduleShowByTerm.do (aligned with Web api.js)
            var planHtml = fetchCurriculumPlanHtml(rawEncId, rawClassId)
            var parsed = AcademicParsers.parseCurriculumPlan(planHtml)
            if (!isValidPlan(parsed) && !rawClassId.isNullOrBlank()) {
                val retryHtml = client.get(
                    buildCurriculumPlanUrl(rawEncId, classId = rawClassId),
                    preferredCharset = CharsetDecoderHelper.GBK
                )
                if (AcademicParsers.isLoginPage(retryHtml)) {
                    throw SessionExpiredException("会话已过期，请重新登录")
                }
                if (AcademicParsers.parseUrupErrorMessage(retryHtml) == null) {
                    val retryParsed = AcademicParsers.parseCurriculumPlan(retryHtml)
                    if (isValidPlan(retryParsed)) {
                        planHtml = retryHtml
                        parsed = retryParsed
                    }
                }
            }

            // 远端返回空（异常页 / 登录页 / 未返回课组要求）时保留既有有效缓存，
            // 避免一次失败的刷新把已持久化的培养方案覆盖为空，也不把空方案当成成功写入缓存
            if (!isValidPlan(parsed)) {
                if (localEntity != null) {
                    val cached = json.decodeFromString<CurriculumPlanResult>(localEntity.json)
                    if (isValidPlan(cached)) {
                        requireCurrentSession(session)
                        emit(Resource.Success(cached, isOfflineCache = true))
                        return@flow
                    }
                }
                emit(Resource.Error("学校未返回培养方案学分要求，请稍后重试"))
                return@flow
            }

            val encoded = json.encodeToString(parsed)
            requireCurrentSession(session)
            database.curriculumDao().insert(CurriculumPlanEntity(studentId = studentId, json = encoded))

            requireCurrentSession(session)
            emit(Resource.Success(parsed, isOfflineCache = false))
        } catch (switched: AccountSwitchedException) {
            throw switched
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            if (localEntity != null) {
                try {
                    val cached = json.decodeFromString<CurriculumPlanResult>(localEntity.json)
                    if (isValidPlan(cached)) {
                        requireCurrentSession(session)
                        emit(Resource.Success(cached, isOfflineCache = true, refreshError = e))
                        return@flow
                    }
                } catch (switched: AccountSwitchedException) {
                    throw switched
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (_: Exception) {}
            }
            emit(Resource.Error(e.message ?: "获取培养方案失败", e))
        }
    }

    fun getClassroomQueryOptions(): Flow<Resource<ClassroomQueryOptions>> = flow {
        emit(Resource.Loading)
        try {
            val html = client.get("teacher/teachresource/roomschedulequery.jsdo", preferredCharset = CharsetDecoderHelper.GBK)
            AcademicParsers.parseUrupErrorMessage(html)?.let {
                emit(Resource.Error(it))
                return@flow
            }
            val options = AcademicParsers.parseClassroomQueryOptions(html)
            emit(Resource.Success(options))
        } catch (switched: AccountSwitchedException) {
            throw switched
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (expired: SessionExpiredException) {
            throw expired
        } catch (e: Exception) {
            emit(Resource.Error(e.message ?: "获取教室选项失败", e))
        }
    }

    /**
     * 选定教学区后取该区的教学楼列表
     * 教务的级联刷新是 POST 查询页自身（表单 method=post）
     */
    fun getClassroomBuildings(aid: String): Flow<Resource<ClassroomQueryOptions>> = flow {
        emit(Resource.Loading)
        try {
            val html = client.post(
                "teacher/teachresource/roomschedulequery.jsdo",
                formBody = classroomQueryForm(aid = aid),
                preferredCharset = CharsetDecoderHelper.GBK,
                encodeFormWithGbk = true
            )
            AcademicParsers.parseUrupErrorMessage(html)?.let {
                emit(Resource.Error(it))
                return@flow
            }
            emit(Resource.Success(AcademicParsers.parseClassroomQueryOptions(html)))
        } catch (switched: AccountSwitchedException) {
            throw switched
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (expired: SessionExpiredException) {
            throw expired
        } catch (e: Exception) {
            emit(Resource.Error(e.message ?: "获取教学楼列表失败", e))
        }
    }

    /**
     * 按周查询整栋教学楼的占用（一天 × 全部教室 × 12 小节）
     *
     * 注意：whichweek 是第几周（1-26），day 是星期几（1-7），两者都必须是数字；
     * 传 -1 教务会返回「提示信息」错误页（正文 -2）。
     */
    fun getClassroomDaySchedule(
        aid: String,
        buildingId: String,
        week: Int,
        day: Int
    ): Flow<Resource<ClassroomDaySchedule>> = flow {
        emit(Resource.Loading)
        try {
            require(week in 1..26) { "教学周需在 1-26 之间" }
            require(day in 1..7) { "星期需在 1-7 之间" }
            val html = client.post(
                "teacher/teachresource/roomschedule_week.jsdo",
                formBody = classroomQueryForm(
                    aid = aid,
                    buildingId = buildingId,
                    room = "-1",
                    whichweek = week.toString(),
                    week = day.toString()
                ),
                preferredCharset = CharsetDecoderHelper.GBK,
                encodeFormWithGbk = true
            )
            AcademicParsers.parseUrupErrorMessage(html)?.let {
                emit(Resource.Error(it))
                return@flow
            }
            emit(Resource.Success(AcademicParsers.parseClassroomDaySchedule(html, day)))
        } catch (switched: AccountSwitchedException) {
            throw switched
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (expired: SessionExpiredException) {
            throw expired
        } catch (e: Exception) {
            emit(Resource.Error(e.message ?: "查询教室占用失败", e))
        }
    }

    /** 教室查询页的表单字段（与教务页面保持一致的占位值） */
    private fun classroomQueryForm(
        aid: String = "-1",
        buildingId: String = "-1",
        room: String = "-1",
        whichweek: String = "-1",
        week: String = "1"
    ): Map<String, String> = mapOf(
        "aid" to aid,
        "buildingid" to buildingId,
        "room" to room,
        "whichweek" to whichweek,
        "week" to week
    )

    /**
     * 课程库检索。
     *
     * @param byCourseCode true 时按课程号检索（`keyword=pcourseid`），否则按课程名。
     *        表单其余字段与 web 端 / 教务原站保持一致，改动容易触发「提示信息」页。
     */
    fun searchCourses(
        keyword: String,
        byCourseCode: Boolean = false
    ): Flow<Resource<List<CourseSearchItem>>> = flow {
        emit(Resource.Loading)
        try {
            val form = mapOf(
                "depid" to "1",
                "depname" to "哈尔滨理工大学",
                "trgroup" to "-2",
                "trgroupname" to "全部",
                "keyword" to if (byCourseCode) "pcourseid" else "coursename",
                "keywordname" to if (byCourseCode) "课程号" else "课程名",
                "keyvalue" to keyword,
                "roomsort" to "-2",
                "roomsortname" to "全部",
                "emanner" to "-2",
                "emannername" to "全部",
                "emode" to "-2",
                "emodename" to "全部",
                "status" to "-2",
                "statusname" to "全部",
                "orderby" to "0",
                "orderseq" to "0"
            )
            val html = client.post(
                "manager/querycourse/course_list.jsdo",
                formBody = form,
                preferredCharset = CharsetDecoderHelper.GBK,
                encodeFormWithGbk = true
            )
            if (AcademicParsers.isLoginPage(html)) {
                throw SessionExpiredException("会话已过期，请重新登录")
            }
            AcademicParsers.parseUrupErrorMessage(html)?.let {
                emit(Resource.Error(it))
                return@flow
            }
            val list = AcademicParsers.parseCourseList(html)
            emit(Resource.Success(list))
        } catch (switched: AccountSwitchedException) {
            throw switched
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (expired: SessionExpiredException) {
            throw expired
        } catch (e: Exception) {
            emit(Resource.Error(e.message ?: "课程检索失败", e))
        }
    }

    fun getNotices(
        forceRefresh: Boolean = false,
        cacheOnly: Boolean = false
    ): Flow<Resource<List<NoticeItem>>> = flow {
        val session = prefs.preferencesFlow.firstOrNull()
        emit(Resource.Loading)

        val localEntities = database.noticeDao().getNotices().firstOrNull()
        if (!localEntities.isNullOrEmpty() && !forceRefresh) {
            val list = localEntities.map { NoticeItem(id = it.id, title = it.title, content = it.content, date = it.date) }
            emit(Resource.Success(list, isOfflineCache = true))
            // 离线只读模式：命中缓存后不再联网
            if (cacheOnly) return@flow
        }

        if (cacheOnly) {
            emit(Resource.Error("本地暂无公告缓存，请在顶部刷新数据"))
            return@flow
        }

        try {
            val html = client.get("calendarinfo/viewCalendarInfo.do", preferredCharset = CharsetDecoderHelper.UTF_8)
            val calendarInfo = AcademicParsers.parseCalendarInfo(html)

            // 解析结果无效（异常页 / 登录页：无公告、无学期信息、周次回退为 1）时，
            // 保留既有缓存与已记录的当前周，避免旧数据被覆盖为空、教学周被写坏
            val parsedUsable = calendarInfo.notices.isNotEmpty() ||
                calendarInfo.semesterName.isNotEmpty() ||
                calendarInfo.currentWeek > 1
            if (!parsedUsable && !localEntities.isNullOrEmpty()) {
                val list = localEntities.map { NoticeItem(id = it.id, title = it.title, content = it.content, date = it.date) }
                emit(Resource.Success(list, isOfflineCache = true))
                return@flow
            }

            val entities = calendarInfo.notices.map {
                NoticeEntity(id = it.id, title = it.title, content = it.content, date = it.date)
            }
            requireCurrentSession(session)
            database.noticeDao().insertAll(entities)
            // 清理不在本次结果中的旧行；内容未变的公告因 id 哈希一致得以保留（含已读状态）
            database.noticeDao().retainIds(entities.map { it.id })

            if (parsedUsable) {
                requireCurrentSession(session)
                prefs.setCurrentWeek(calendarInfo.currentWeek, expected = session, teachingWeeks = calendarInfo.teachingWeeks)
            }

            emit(Resource.Success(calendarInfo.notices, isOfflineCache = false))
        } catch (switched: AccountSwitchedException) {
            throw switched
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            if (!localEntities.isNullOrEmpty()) {
                val list = localEntities.map { NoticeItem(id = it.id, title = it.title, content = it.content, date = it.date) }
                emit(Resource.Success(list, isOfflineCache = true, refreshError = e))
                return@flow
            }
            emit(Resource.Error(e.message ?: "获取教学公告失败", e))
        }
    }

    /**
     * 拉取教学周。返回 Resource：解析失败为 Error，不再裸发回退值 1——
     * syncAll 的「已全部同步」判定把裸 Int 一律当新数据，失败的教学周会
     * 错误地满足完成条件。
     */
    fun getTeachingWeek(): Flow<Resource<Int>> = flow {
        val session = prefs.preferencesFlow.firstOrNull()
        try {
            val html = client.get("listLeft.do", preferredCharset = CharsetDecoderHelper.UTF_8)
            var week = AcademicParsers.parseTeachingWeek(html)

            // 每次同时取得校历，读取明确的学期长度；旧导航中的26不作为当前教学周。
            // 校历请求失败不阻断主流程，但账号切换的业务信号必须穿透（M-7）
            var calendarWeeks: Int? = null
            try {
                val calHtml = client.get("calendarinfo/viewCalendarInfo.do", preferredCharset = CharsetDecoderHelper.UTF_8)
                val calendar = AcademicParsers.parseCalendarInfo(calHtml)
                calendarWeeks = calendar.teachingWeeks
                val limit = calendarWeeks ?: session?.semesterTeachingWeeks ?: 20
                if (week !in 1..limit && calendar.currentWeek in 1..limit) week = calendar.currentWeek
            } catch (switched: AccountSwitchedException) {
                throw switched
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {}

            if (week in 1..(calendarWeeks ?: session?.semesterTeachingWeeks ?: 20)) {
                requireCurrentSession(session)
                prefs.setCurrentWeek(week, expected = session, teachingWeeks = calendarWeeks)
                emit(Resource.Success(week))
            } else {
                emit(Resource.Error("未能识别教学周"))
            }
        } catch (switched: AccountSwitchedException) {
            throw switched
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // listLeft.do 异常时兜底使用 calendarinfo/viewCalendarInfo.do
            try {
                val calHtml = client.get("calendarinfo/viewCalendarInfo.do", preferredCharset = CharsetDecoderHelper.UTF_8)
                val calWeek = AcademicParsers.parseCalendarInfo(calHtml).currentWeek
                // 仅接受明确识别出的周次（>1），避免把"解析失败"误当第 1 周写坏本地教学周
                if (calWeek > 1) {
                    requireCurrentSession(session)
                    prefs.setCurrentWeek(calWeek, expected = session)
                    emit(Resource.Success(calWeek))
                    return@flow
                }
            } catch (switched: AccountSwitchedException) {
                throw switched
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {}
            emit(Resource.Error("未能识别教学周"))
        }
    }

    /** 观察本地课表增强（单周临时调课 + 手动实验/自定义课程），教务全量刷新不覆盖此表。 */
    fun observeTimetableOverrides(studentId: String): Flow<TimetableOverridesPayload> {
        if (studentId.isBlank()) return kotlinx.coroutines.flow.flowOf(TimetableOverridesPayload())
        return database.timetableOverrideDao().getOverrides(studentId).map { entity ->
            if (entity == null) TimetableOverridesPayload()
            else runCatching { json.decodeFromString<TimetableOverridesPayload>(entity.json) }
                .getOrDefault(TimetableOverridesPayload())
        }
    }

    /** 在事务内直接读取本地课表快照（不使用 Room Flow，避免 withTransaction 内阻塞或死锁）。 */
    suspend fun latestUsableCacheUpdate(studentId: String, username: String): Long? {
        val timetable = database.timetableDao().getTimetableOnce(studentId)
        val scores = database.scoreDao().getScoresOnce(studentId)
        val exams = database.examDao().getExamsOnce(studentId)
        return listOfNotNull(
            timetable?.updatedAt?.takeIf { getCachedTimetableOnce(studentId) != null },
            scores?.updatedAt?.takeIf { getCachedScoresOnce(studentId) != null },
            exams?.updatedAt?.takeIf { getCachedExamsOnce(studentId) != null },
            database.profileDao().getProfile(username).firstOrNull()?.updatedAt
                ?.takeIf { getCachedProfileOnce(username) != null },
            database.curriculumDao().getPlanOnce(studentId)?.updatedAt
                ?.takeIf { getCachedCurriculumOnce(studentId) != null },
            database.currentCoursesDao().getCurrentCoursesOnce(studentId)?.updatedAt
                ?.takeIf { getCachedCurrentCoursesOnce(studentId) != null }
        ).maxOrNull()
    }

    suspend fun getCachedTimetableOnce(studentId: String): TimetableResult? {
        if (studentId.isBlank()) return null
        val expectedSemesterId = prefs.preferencesFlow.firstOrNull()?.currentSemesterId ?: return null
        val entity = database.timetableDao().getTimetableOnce(studentId) ?: return null
        if (entity.semesterId != expectedSemesterId) return null
        return runCatching { decodeCachedTimetable(entity.json) }.getOrNull()
    }

    /** 在事务内直接读取当前账号的个人档案快照（核对学号一致，避免跨账号串用）。 */
    suspend fun getCachedProfileOnce(studentNumber: String): PersonalInfo? {
        if (studentNumber.isBlank()) return null
        val entity = database.profileDao().getProfileOnce(studentNumber) ?: return null
        return runCatching {
            val info = json.decodeFromString<PersonalInfo>(entity.json)
            info.takeIf { it.studentNumber.trim() == studentNumber.trim() }
        }.getOrNull()
    }

    suspend fun getCachedScoresOnce(studentId: String): ScoreResult? {
        if (studentId.isBlank()) return null
        val entity = database.scoreDao().getScoresOnce(studentId) ?: return null
        return runCatching { json.decodeFromString<ScoreResult>(entity.json) }.getOrNull()
    }

    data class CachedExamHistory(val records: List<ExamItem>, val historyComplete: Boolean?)

    suspend fun getCachedExamHistoryOnce(studentId: String): CachedExamHistory? {
        if (studentId.isBlank()) return null
        val entity = database.examDao().getExamsOnce(studentId) ?: return null
        return runCatching {
            CachedExamHistory(json.decodeFromString<List<ExamItem>>(entity.json), entity.historyComplete)
        }.getOrNull()
    }

    suspend fun getCachedExamsOnce(studentId: String): List<ExamItem>? =
        getCachedExamHistoryOnce(studentId)?.records

    suspend fun getCachedCurriculumOnce(studentId: String): CurriculumPlanResult? {
        if (studentId.isBlank()) return null
        val entity = database.curriculumDao().getPlanOnce(studentId) ?: return null
        return runCatching { json.decodeFromString<CurriculumPlanResult>(entity.json) }.getOrNull()
    }

    suspend fun getCachedCurrentCoursesOnce(studentId: String): List<CurrentCourseItem>? {
        if (studentId.isBlank()) return null
        val expectedSemesterId = prefs.preferencesFlow.firstOrNull()?.currentSemesterId ?: return null
        val entity = database.currentCoursesDao().getCurrentCoursesOnce(studentId) ?: return null
        if (entity.semesterId != expectedSemesterId) return null
        return runCatching { json.decodeFromString<List<CurrentCourseItem>>(entity.json) }.getOrNull()
    }

    suspend fun getCachedNoticesOnce(): List<NoticeItem> {
        return runCatching {
            database.noticeDao().getNoticesOnce().map {
                NoticeItem(id = it.id, title = it.title, content = it.content, date = it.date)
            }
        }.getOrDefault(emptyList())
    }

    suspend fun getTimetableOverridesSnapshot(studentId: String): TimetableOverridesPayload {
        if (studentId.isBlank()) return TimetableOverridesPayload()
        val entity = database.timetableOverrideDao().getOverridesOnce(studentId) ?: return TimetableOverridesPayload()
        return runCatching { json.decodeFromString<TimetableOverridesPayload>(entity.json) }
            .getOrDefault(TimetableOverridesPayload())
    }

    private suspend fun saveTimetableOverrides(studentId: String, payload: TimetableOverridesPayload) {
        if (studentId.isBlank()) return
        database.timetableOverrideDao().insert(
            TimetableOverrideEntity(studentId = studentId, json = json.encodeToString(payload))
        )
    }

    private suspend fun resolveActiveSemesterId(): String =
        prefs.preferencesFlow.firstOrNull()?.currentSemesterId.orEmpty()

    suspend fun upsertTimetableReschedule(studentId: String, raw: TimetableRescheduleEntry): TimetableRescheduleEntry {
        val semesterId = raw.semesterId.ifBlank { resolveActiveSemesterId() }
        val entry = com.glassous.betterhrbust.core.util.TimetableOverrides.normalizeReschedule(
            raw.copy(semesterId = semesterId)
        )
        val current = getTimetableOverridesSnapshot(studentId)
        val updated = current.reschedules.toMutableList()
        val idx = updated.indexOfFirst { it.id == entry.id }
        if (idx >= 0) {
            updated[idx] = entry.copy(createdAt = updated[idx].createdAt.takeIf { it > 0L } ?: entry.createdAt)
        } else {
            updated.add(entry)
        }
        saveTimetableOverrides(studentId, current.copy(reschedules = updated))
        return entry
    }

    suspend fun removeTimetableReschedule(studentId: String, rescheduleId: String) {
        if (rescheduleId.isBlank()) return
        val current = getTimetableOverridesSnapshot(studentId)
        saveTimetableOverrides(
            studentId,
            current.copy(reschedules = current.reschedules.filterNot { it.id == rescheduleId })
        )
    }

    suspend fun upsertCustomCourse(studentId: String, raw: CustomCourseEntry): CustomCourseEntry {
        val semesterId = raw.semesterId.ifBlank { resolveActiveSemesterId() }
        val entry = com.glassous.betterhrbust.core.util.TimetableOverrides.normalizeCustomCourse(
            raw.copy(semesterId = semesterId)
        )
        val current = getTimetableOverridesSnapshot(studentId)
        val updated = current.customCourses.toMutableList()
        val idx = updated.indexOfFirst { it.id == entry.id }
        if (idx >= 0) {
            updated[idx] = entry.copy(createdAt = updated[idx].createdAt.takeIf { it > 0L } ?: entry.createdAt)
        } else {
            updated.add(entry)
        }
        saveTimetableOverrides(studentId, current.copy(customCourses = updated))
        return entry
    }

    suspend fun removeCustomCourse(studentId: String, customCourseId: String) {
        if (customCourseId.isBlank()) return
        val current = getTimetableOverridesSnapshot(studentId)
        saveTimetableOverrides(
            studentId,
            current.copy(customCourses = current.customCourses.filterNot { it.id == customCourseId })
        )
    }

    suspend fun upsertCancelledCourse(studentId: String, raw: CancelledCourseEntry): CancelledCourseEntry {
        val now = System.currentTimeMillis()
        val semesterId = raw.semesterId.ifBlank { resolveActiveSemesterId() }
        val entry = raw.copy(
            id = raw.id.ifBlank { com.glassous.betterhrbust.core.util.TimetableOverrides.newId("cancel") },
            week = raw.week.coerceIn(1, 26),
            reason = raw.reason.trim(),
            semesterId = semesterId,
            createdAt = if (raw.createdAt > 0L) raw.createdAt else now
        )
        val current = getTimetableOverridesSnapshot(studentId)
        val updated = current.cancelledCourses.toMutableList()
        val idx = updated.indexOfFirst {
            it.id == entry.id || (it.semesterId == entry.semesterId && it.week == entry.week &&
                it.sourceMatch.originDay == entry.sourceMatch.originDay &&
                it.sourceMatch.originCombineSection == entry.sourceMatch.originCombineSection &&
                it.sourceMatch.courseName == entry.sourceMatch.courseName)
        }
        if (idx >= 0) updated[idx] = entry else updated.add(entry)
        saveTimetableOverrides(studentId, current.copy(cancelledCourses = updated))
        return entry
    }

    suspend fun removeCancelledCourse(studentId: String, cancelledId: String) {
        if (cancelledId.isBlank()) return
        val current = getTimetableOverridesSnapshot(studentId)
        saveTimetableOverrides(
            studentId,
            current.copy(cancelledCourses = current.cancelledCourses.filterNot { it.id == cancelledId })
        )
    }
}
