package com.glassous.betterhrbust.core.database

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface TimetableDao {
    @Query("SELECT * FROM timetable_cache WHERE studentId = :studentId")
    fun getTimetable(studentId: String): Flow<TimetableEntity?>

    @Query("SELECT * FROM timetable_cache WHERE studentId = :studentId")
    suspend fun getTimetableOnce(studentId: String): TimetableEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: TimetableEntity)

    @Query("DELETE FROM timetable_cache WHERE studentId = :studentId")
    suspend fun clear(studentId: String)
}

@Dao
interface ScoreDao {
    @Query("SELECT * FROM score_cache WHERE studentId = :studentId")
    fun getScores(studentId: String): Flow<ScoreEntity?>

    @Query("SELECT * FROM score_cache WHERE studentId = :studentId")
    suspend fun getScoresOnce(studentId: String): ScoreEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: ScoreEntity)

    @Query("DELETE FROM score_cache WHERE studentId = :studentId")
    suspend fun clear(studentId: String)
}

@Dao
interface ExamDao {
    @Query("SELECT * FROM exam_cache WHERE studentId = :studentId")
    fun getExams(studentId: String): Flow<ExamEntity?>

    @Query("SELECT * FROM exam_cache WHERE studentId = :studentId")
    suspend fun getExamsOnce(studentId: String): ExamEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: ExamEntity)

    @Query("DELETE FROM exam_cache WHERE studentId = :studentId")
    suspend fun clear(studentId: String)
}

@Dao
interface ProfileDao {
    @Query("SELECT * FROM profile_cache WHERE studentNumber = :studentNumber")
    fun getProfile(studentNumber: String): Flow<ProfileEntity?>

    @Query("SELECT * FROM profile_cache WHERE studentNumber = :studentNumber")
    suspend fun getProfileOnce(studentNumber: String): ProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: ProfileEntity)

    @Query("DELETE FROM profile_cache WHERE studentNumber = :studentNumber")
    suspend fun clear(studentNumber: String)

    @Query("DELETE FROM profile_cache")
    suspend fun clearAll()
}

@Dao
interface NoticeDao {
    @Query("SELECT * FROM notice_cache ORDER BY date DESC")
    fun getNotices(): Flow<List<NoticeEntity>>

    @Query("SELECT * FROM notice_cache ORDER BY date DESC")
    suspend fun getNoticesOnce(): List<NoticeEntity>

    // IGNORE：id 为内容哈希，重复公告跳过插入，已读状态不被同步重置
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(entities: List<NoticeEntity>)

    /** 清理不在本次同步结果中的旧行（防止内容哈希更换后旧行无限累积） */
    @Query("DELETE FROM notice_cache WHERE id NOT IN (:ids)")
    suspend fun retainIds(ids: List<String>)

    @Query("UPDATE notice_cache SET isRead = 1 WHERE id = :id")
    suspend fun markAsRead(id: String)

    @Query("DELETE FROM notice_cache")
    suspend fun clearAll()
}

@Dao
interface CurriculumDao {
    @Query("SELECT * FROM curriculum_cache WHERE studentId = :studentId")
    fun getPlan(studentId: String): Flow<CurriculumPlanEntity?>

    @Query("SELECT * FROM curriculum_cache WHERE studentId = :studentId")
    suspend fun getPlanOnce(studentId: String): CurriculumPlanEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: CurriculumPlanEntity)

    @Query("DELETE FROM curriculum_cache WHERE studentId = :studentId")
    suspend fun clear(studentId: String)
}

@Dao
interface CurrentCoursesDao {
    @Query("SELECT * FROM current_courses_cache WHERE studentId = :studentId")
    fun getCurrentCourses(studentId: String): Flow<CurrentCoursesEntity?>

    @Query("SELECT * FROM current_courses_cache WHERE studentId = :studentId")
    suspend fun getCurrentCoursesOnce(studentId: String): CurrentCoursesEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: CurrentCoursesEntity)

    @Query("DELETE FROM current_courses_cache WHERE studentId = :studentId")
    suspend fun clear(studentId: String)
}

@Dao
interface TimetableOverrideDao {
    @Query("SELECT * FROM timetable_overrides WHERE studentId = :studentId")
    fun getOverrides(studentId: String): Flow<TimetableOverrideEntity?>

    @Query("SELECT * FROM timetable_overrides WHERE studentId = :studentId")
    suspend fun getOverridesOnce(studentId: String): TimetableOverrideEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: TimetableOverrideEntity)

    @Query("DELETE FROM timetable_overrides WHERE studentId = :studentId")
    suspend fun clear(studentId: String)
}

@Dao
interface AiChatSessionDao {
    @Query("SELECT * FROM ai_chat_sessions WHERE studentId = :studentId ORDER BY updatedAt DESC")
    fun observeSessions(studentId: String): Flow<List<AiChatSessionEntity>>

    @Query("SELECT * FROM ai_chat_sessions WHERE studentId = :studentId ORDER BY updatedAt DESC")
    suspend fun getSessionsOnce(studentId: String): List<AiChatSessionEntity>

    @Query("SELECT * FROM ai_chat_sessions WHERE id = :id AND studentId = :studentId LIMIT 1")
    suspend fun getSession(id: String, studentId: String): AiChatSessionEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(entity: AiChatSessionEntity): Long

    @Query("UPDATE ai_chat_sessions SET title = :title, messagesJson = :messagesJson, wireHistoryJson = :wireHistoryJson, turnCount = :turnCount, updatedAt = :updatedAt WHERE id = :id AND studentId = :studentId AND updatedAt <= :updatedAt")
    suspend fun updateOwned(
        id: String, studentId: String, title: String, messagesJson: String,
        wireHistoryJson: String, turnCount: Int, updatedAt: Long
    ): Int

    @Query("DELETE FROM ai_chat_sessions WHERE id = :id AND studentId = :studentId")
    suspend fun deleteById(id: String, studentId: String)

    @Query("DELETE FROM ai_chat_sessions WHERE studentId = :studentId")
    suspend fun clearForStudent(studentId: String)
}
