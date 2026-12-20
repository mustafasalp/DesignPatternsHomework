package com.puzzlequest.data.sqlite

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import com.puzzlequest.domain.model.ClueEntry
import com.puzzlequest.domain.model.GameSession
import com.puzzlequest.domain.model.SessionStatus
import com.puzzlequest.domain.model.TaskProgress
import com.puzzlequest.domain.model.TaskStatus
import com.puzzlequest.domain.repository.GameRepository

/**
 * Concrete Repository Pattern implementation backed by Android SQLite ([PuzzleDbHelper]).
 *
 * Guarantees:
 * - Session creation archives any previous ACTIVE session atomically.
 * - Hint usage is idempotent via composite PK + CONFLICT_IGNORE.
 * - Task completion, score recording, clue insertion, prerequisite unlocking, and optional
 *   session completion happen inside a SINGLE atomic SQLite transaction.
 * - Total score is ALWAYS calculated from persisted task_progress rows.
 */
class SqliteGameRepository(
    private val dbHelper: PuzzleDbHelper
) : GameRepository {

    override fun createSession(
        sessionId: String,
        scenarioId: String,
        playerName: String,
        initialProgress: List<TaskProgress>,
        startedAt: Long
    ): GameSession {
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            val archiveValues = ContentValues().apply {
                put(DbSchema.COL_SESSION_STATUS, SessionStatus.ARCHIVED.name)
            }
            db.update(
                DbSchema.TABLE_SESSIONS,
                archiveValues,
                "${DbSchema.COL_SESSION_STATUS} = ?",
                arrayOf(SessionStatus.ACTIVE.name)
            )

            val sessionValues = ContentValues().apply {
                put(DbSchema.COL_SESSION_ID, sessionId)
                put(DbSchema.COL_SCENARIO_ID, scenarioId)
                put(DbSchema.COL_PLAYER_NAME, playerName)
                put(DbSchema.COL_SESSION_STATUS, SessionStatus.ACTIVE.name)
                put(DbSchema.COL_STARTED_AT, startedAt)
                putNull(DbSchema.COL_COMPLETED_AT)
            }
            db.insertOrThrow(DbSchema.TABLE_SESSIONS, null, sessionValues)

            for (progress in initialProgress) {
                val progressValues = ContentValues().apply {
                    put(DbSchema.COL_SESSION_ID, sessionId)
                    put(DbSchema.COL_TASK_ID, progress.taskId)
                    put(DbSchema.COL_TASK_STATE, progress.status.name)
                    put(DbSchema.COL_WRONG_ATTEMPTS, progress.wrongAttempts)
                    put(DbSchema.COL_AWARDED_SCORE, progress.awardedScore)
                    if (progress.completedAt != null) {
                        put(DbSchema.COL_COMPLETED_AT, progress.completedAt)
                    } else {
                        putNull(DbSchema.COL_COMPLETED_AT)
                    }
                }
                db.insertOrThrow(DbSchema.TABLE_TASK_PROGRESS, null, progressValues)
            }

            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }

        return GameSession(
            sessionId = sessionId,
            scenarioId = scenarioId,
            playerName = playerName,
            status = SessionStatus.ACTIVE,
            startedAt = startedAt,
            completedAt = null,
            totalScore = 0,
            completedTaskCount = 0,
            totalTaskCount = initialProgress.size
        )
    }

    override fun getActiveSession(): GameSession? {
        val db = dbHelper.readableDatabase
        val baseSession = db.rawQuery(
            """
            SELECT ${DbSchema.COL_SESSION_ID}, ${DbSchema.COL_SCENARIO_ID},
                   ${DbSchema.COL_PLAYER_NAME}, ${DbSchema.COL_SESSION_STATUS},
                   ${DbSchema.COL_STARTED_AT}, ${DbSchema.COL_COMPLETED_AT}
            FROM ${DbSchema.TABLE_SESSIONS}
            WHERE ${DbSchema.COL_SESSION_STATUS} = ?
            ORDER BY ${DbSchema.COL_STARTED_AT} DESC
            LIMIT 1
            """.trimIndent(),
            arrayOf(SessionStatus.ACTIVE.name)
        ).use { cursor ->
            if (!cursor.moveToFirst()) null else readSessionRow(cursor)
        }
        return baseSession?.let { enrichSession(db, it) }
    }

    override fun getSessionById(sessionId: String): GameSession? {
        val db = dbHelper.readableDatabase
        val baseSession = db.rawQuery(
            """
            SELECT ${DbSchema.COL_SESSION_ID}, ${DbSchema.COL_SCENARIO_ID},
                   ${DbSchema.COL_PLAYER_NAME}, ${DbSchema.COL_SESSION_STATUS},
                   ${DbSchema.COL_STARTED_AT}, ${DbSchema.COL_COMPLETED_AT}
            FROM ${DbSchema.TABLE_SESSIONS}
            WHERE ${DbSchema.COL_SESSION_ID} = ?
            LIMIT 1
            """.trimIndent(),
            arrayOf(sessionId)
        ).use { cursor ->
            if (!cursor.moveToFirst()) null else readSessionRow(cursor)
        }
        return baseSession?.let { enrichSession(db, it) }
    }

    override fun getSessionHistory(): List<GameSession> {
        val db = dbHelper.readableDatabase
        val sessions = mutableListOf<GameSession>()
        db.rawQuery(
            """
            SELECT ${DbSchema.COL_SESSION_ID}, ${DbSchema.COL_SCENARIO_ID},
                   ${DbSchema.COL_PLAYER_NAME}, ${DbSchema.COL_SESSION_STATUS},
                   ${DbSchema.COL_STARTED_AT}, ${DbSchema.COL_COMPLETED_AT}
            FROM ${DbSchema.TABLE_SESSIONS}
            ORDER BY ${DbSchema.COL_STARTED_AT} DESC
            """.trimIndent(),
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                sessions.add(readSessionRow(cursor))
            }
        }
        return sessions.map { enrichSession(db, it) }
    }

    override fun getTaskProgressMap(sessionId: String): Map<String, TaskProgress> {
        val db = dbHelper.readableDatabase
        val result = linkedMapOf<String, TaskProgress>()
        db.rawQuery(
            """
            SELECT ${DbSchema.COL_TASK_ID}, ${DbSchema.COL_TASK_STATE},
                   ${DbSchema.COL_WRONG_ATTEMPTS}, ${DbSchema.COL_AWARDED_SCORE},
                   ${DbSchema.COL_COMPLETED_AT}
            FROM ${DbSchema.TABLE_TASK_PROGRESS}
            WHERE ${DbSchema.COL_SESSION_ID} = ?
            ORDER BY ${DbSchema.COL_TASK_ID} ASC
            """.trimIndent(),
            arrayOf(sessionId)
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val taskId = cursor.getString(0)
                val status = TaskStatus.valueOf(cursor.getString(1))
                val wrongAttempts = cursor.getInt(2)
                val awardedScore = cursor.getInt(3)
                val completedAt = if (cursor.isNull(4)) null else cursor.getLong(4)
                result[taskId] = TaskProgress(
                    taskId = taskId,
                    status = status,
                    wrongAttempts = wrongAttempts,
                    awardedScore = awardedScore,
                    completedAt = completedAt
                )
            }
        }
        return result
    }

    override fun getUsedHints(sessionId: String, taskId: String): Set<Int> {
        val db = dbHelper.readableDatabase
        val result = mutableSetOf<Int>()
        db.rawQuery(
            """
            SELECT ${DbSchema.COL_HINT_INDEX}
            FROM ${DbSchema.TABLE_USED_HINTS}
            WHERE ${DbSchema.COL_SESSION_ID} = ? AND ${DbSchema.COL_TASK_ID} = ?
            ORDER BY ${DbSchema.COL_HINT_INDEX} ASC
            """.trimIndent(),
            arrayOf(sessionId, taskId)
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(cursor.getInt(0))
            }
        }
        return result
    }

    override fun getAllUsedHints(sessionId: String): Map<String, Set<Int>> {
        val db = dbHelper.readableDatabase
        val result = mutableMapOf<String, MutableSet<Int>>()
        db.rawQuery(
            """
            SELECT ${DbSchema.COL_TASK_ID}, ${DbSchema.COL_HINT_INDEX}
            FROM ${DbSchema.TABLE_USED_HINTS}
            WHERE ${DbSchema.COL_SESSION_ID} = ?
            ORDER BY ${DbSchema.COL_TASK_ID} ASC, ${DbSchema.COL_HINT_INDEX} ASC
            """.trimIndent(),
            arrayOf(sessionId)
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val taskId = cursor.getString(0)
                val hintIndex = cursor.getInt(1)
                result.getOrPut(taskId) { mutableSetOf() }.add(hintIndex)
            }
        }
        return result.mapValues { (_, set) -> set.toSet() }
    }

    override fun getClueJournal(sessionId: String): List<ClueEntry> {
        val db = dbHelper.readableDatabase
        val result = mutableListOf<ClueEntry>()
        db.rawQuery(
            """
            SELECT ${DbSchema.COL_TASK_ID}, ${DbSchema.COL_CLUE_TITLE},
                   ${DbSchema.COL_CLUE_TEXT}, ${DbSchema.COL_DISCOVERED_AT}
            FROM ${DbSchema.TABLE_CLUE_JOURNAL}
            WHERE ${DbSchema.COL_SESSION_ID} = ?
            ORDER BY ${DbSchema.COL_DISCOVERED_AT} ASC
            """.trimIndent(),
            arrayOf(sessionId)
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(
                    ClueEntry(
                        taskId = cursor.getString(0),
                        title = cursor.getString(1),
                        text = cursor.getString(2),
                        discoveredAt = cursor.getLong(3)
                    )
                )
            }
        }
        return result
    }

    override fun calculateSessionScore(sessionId: String): Int {
        return calculateSessionScoreInternal(dbHelper.readableDatabase, sessionId)
    }

    override fun updateTaskStatus(sessionId: String, taskId: String, status: TaskStatus): Boolean {
        val db = dbHelper.writableDatabase
        val values = ContentValues().apply {
            put(DbSchema.COL_TASK_STATE, status.name)
        }
        val rows = db.update(
            DbSchema.TABLE_TASK_PROGRESS,
            values,
            "${DbSchema.COL_SESSION_ID} = ? AND ${DbSchema.COL_TASK_ID} = ?",
            arrayOf(sessionId, taskId)
        )
        return rows == 1
    }

    override fun recordWrongAttempt(sessionId: String, taskId: String): Int? {
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            db.execSQL(
                """
                UPDATE ${DbSchema.TABLE_TASK_PROGRESS}
                SET ${DbSchema.COL_WRONG_ATTEMPTS} = ${DbSchema.COL_WRONG_ATTEMPTS} + 1
                WHERE ${DbSchema.COL_SESSION_ID} = ? AND ${DbSchema.COL_TASK_ID} = ?
                """.trimIndent(),
                arrayOf(sessionId, taskId)
            )
            val updatedCount = db.rawQuery(
                """
                SELECT ${DbSchema.COL_WRONG_ATTEMPTS}
                FROM ${DbSchema.TABLE_TASK_PROGRESS}
                WHERE ${DbSchema.COL_SESSION_ID} = ? AND ${DbSchema.COL_TASK_ID} = ?
                LIMIT 1
                """.trimIndent(),
                arrayOf(sessionId, taskId)
            ).use { cursor ->
                if (cursor.moveToFirst()) cursor.getInt(0) else null
            } ?: return null

            db.setTransactionSuccessful()
            return updatedCount
        } finally {
            db.endTransaction()
        }
    }

    override fun recordHintIfNew(
        sessionId: String,
        taskId: String,
        hintIndex: Int,
        revealedAt: Long
    ): Boolean {
        val db = dbHelper.writableDatabase
        val values = ContentValues().apply {
            put(DbSchema.COL_SESSION_ID, sessionId)
            put(DbSchema.COL_TASK_ID, taskId)
            put(DbSchema.COL_HINT_INDEX, hintIndex)
            put(DbSchema.COL_REVEALED_AT, revealedAt)
        }
        val rowId = db.insertWithOnConflict(
            DbSchema.TABLE_USED_HINTS,
            null,
            values,
            SQLiteDatabase.CONFLICT_IGNORE
        )
        return rowId != -1L
    }

    override fun completeTaskAtomically(
        sessionId: String,
        taskId: String,
        awardedScore: Int,
        clueEntry: ClueEntry,
        unlockedTaskIds: List<String>,
        scenarioCompleted: Boolean,
        completedAt: Long
    ): Boolean {
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            val currentState = db.rawQuery(
                """
                SELECT ${DbSchema.COL_TASK_STATE}
                FROM ${DbSchema.TABLE_TASK_PROGRESS}
                WHERE ${DbSchema.COL_SESSION_ID} = ? AND ${DbSchema.COL_TASK_ID} = ?
                LIMIT 1
                """.trimIndent(),
                arrayOf(sessionId, taskId)
            ).use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }

            // Guard against missing task or duplicate reward on already completed task.
            if (currentState == null || currentState == TaskStatus.COMPLETED.name) {
                return false
            }

            val completeValues = ContentValues().apply {
                put(DbSchema.COL_TASK_STATE, TaskStatus.COMPLETED.name)
                put(DbSchema.COL_AWARDED_SCORE, awardedScore)
                put(DbSchema.COL_COMPLETED_AT, completedAt)
            }
            val updatedRows = db.update(
                DbSchema.TABLE_TASK_PROGRESS,
                completeValues,
                "${DbSchema.COL_SESSION_ID} = ? AND ${DbSchema.COL_TASK_ID} = ? AND ${DbSchema.COL_TASK_STATE} != ?",
                arrayOf(sessionId, taskId, TaskStatus.COMPLETED.name)
            )
            if (updatedRows != 1) {
                return false
            }

            val clueValues = ContentValues().apply {
                put(DbSchema.COL_SESSION_ID, sessionId)
                put(DbSchema.COL_TASK_ID, clueEntry.taskId)
                put(DbSchema.COL_CLUE_TITLE, clueEntry.title)
                put(DbSchema.COL_CLUE_TEXT, clueEntry.text)
                put(DbSchema.COL_DISCOVERED_AT, clueEntry.discoveredAt)
            }
            db.insertWithOnConflict(
                DbSchema.TABLE_CLUE_JOURNAL,
                null,
                clueValues,
                SQLiteDatabase.CONFLICT_IGNORE
            )

            val readyValues = ContentValues().apply {
                put(DbSchema.COL_TASK_STATE, TaskStatus.READY.name)
            }
            for (unlockId in unlockedTaskIds) {
                db.update(
                    DbSchema.TABLE_TASK_PROGRESS,
                    readyValues,
                    "${DbSchema.COL_SESSION_ID} = ? AND ${DbSchema.COL_TASK_ID} = ? AND ${DbSchema.COL_TASK_STATE} = ?",
                    arrayOf(sessionId, unlockId, TaskStatus.LOCKED.name)
                )
            }

            if (scenarioCompleted) {
                val sessionCompleteValues = ContentValues().apply {
                    put(DbSchema.COL_SESSION_STATUS, SessionStatus.COMPLETED.name)
                    put(DbSchema.COL_COMPLETED_AT, completedAt)
                }
                db.update(
                    DbSchema.TABLE_SESSIONS,
                    sessionCompleteValues,
                    "${DbSchema.COL_SESSION_ID} = ?",
                    arrayOf(sessionId)
                )
            }

            db.setTransactionSuccessful()
            return true
        } finally {
            db.endTransaction()
        }
    }

    fun close() {
        dbHelper.close()
    }

    private fun readSessionRow(cursor: android.database.Cursor): GameSession {
        return GameSession(
            sessionId = cursor.getString(0),
            scenarioId = cursor.getString(1),
            playerName = cursor.getString(2),
            status = SessionStatus.valueOf(cursor.getString(3)),
            startedAt = cursor.getLong(4),
            completedAt = if (cursor.isNull(5)) null else cursor.getLong(5)
        )
    }

    private fun enrichSession(db: SQLiteDatabase, session: GameSession): GameSession {
        val totalScore = calculateSessionScoreInternal(db, session.sessionId)
        val counts = db.rawQuery(
            """
            SELECT
                COUNT(*),
                COALESCE(SUM(CASE WHEN ${DbSchema.COL_TASK_STATE} = ? THEN 1 ELSE 0 END), 0)
            FROM ${DbSchema.TABLE_TASK_PROGRESS}
            WHERE ${DbSchema.COL_SESSION_ID} = ?
            """.trimIndent(),
            arrayOf(TaskStatus.COMPLETED.name, session.sessionId)
        ).use { cursor ->
            if (cursor.moveToFirst()) {
                cursor.getInt(0) to cursor.getInt(1)
            } else {
                0 to 0
            }
        }
        return session.copy(
            totalScore = totalScore,
            completedTaskCount = counts.second,
            totalTaskCount = counts.first
        )
    }

    private fun calculateSessionScoreInternal(db: SQLiteDatabase, sessionId: String): Int {
        return db.rawQuery(
            """
            SELECT COALESCE(SUM(${DbSchema.COL_AWARDED_SCORE}), 0)
            FROM ${DbSchema.TABLE_TASK_PROGRESS}
            WHERE ${DbSchema.COL_SESSION_ID} = ? AND ${DbSchema.COL_TASK_STATE} = ?
            """.trimIndent(),
            arrayOf(sessionId, TaskStatus.COMPLETED.name)
        ).use { cursor ->
            if (cursor.moveToFirst()) cursor.getInt(0) else 0
        }
    }
}
