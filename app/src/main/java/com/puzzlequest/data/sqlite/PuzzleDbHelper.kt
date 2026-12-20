package com.puzzlequest.data.sqlite

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

object DbSchema {
    const val TABLE_SESSIONS = "sessions"
    const val COL_SESSION_ID = "session_id"
    const val COL_SCENARIO_ID = "scenario_id"
    const val COL_PLAYER_NAME = "player_name"
    const val COL_SESSION_STATUS = "status"
    const val COL_STARTED_AT = "started_at"
    const val COL_COMPLETED_AT = "completed_at"

    const val TABLE_TASK_PROGRESS = "task_progress"
    const val COL_TASK_ID = "task_id"
    const val COL_TASK_STATE = "state"
    const val COL_WRONG_ATTEMPTS = "wrong_attempts"
    const val COL_AWARDED_SCORE = "awarded_score"

    const val TABLE_USED_HINTS = "used_hints"
    const val COL_HINT_INDEX = "hint_index"
    const val COL_REVEALED_AT = "revealed_at"

    const val TABLE_CLUE_JOURNAL = "clue_journal"
    const val COL_CLUE_TITLE = "clue_title"
    const val COL_CLUE_TEXT = "clue_text"
    const val COL_DISCOVERED_AT = "discovered_at"
}

/**
 * Pure Android SQLiteOpenHelper managing the 4 persistent PuzzleQuest tables.
 * Enables foreign key constraints so session cascading deletes remain consistent.
 */
class PuzzleDbHelper(
    context: Context,
    databaseName: String = DEFAULT_DB_NAME
) : SQLiteOpenHelper(context, databaseName, null, DATABASE_VERSION) {

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE ${DbSchema.TABLE_SESSIONS} (
                ${DbSchema.COL_SESSION_ID} TEXT PRIMARY KEY,
                ${DbSchema.COL_SCENARIO_ID} TEXT NOT NULL,
                ${DbSchema.COL_PLAYER_NAME} TEXT NOT NULL,
                ${DbSchema.COL_SESSION_STATUS} TEXT NOT NULL,
                ${DbSchema.COL_STARTED_AT} INTEGER NOT NULL,
                ${DbSchema.COL_COMPLETED_AT} INTEGER
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE ${DbSchema.TABLE_TASK_PROGRESS} (
                ${DbSchema.COL_SESSION_ID} TEXT NOT NULL,
                ${DbSchema.COL_TASK_ID} TEXT NOT NULL,
                ${DbSchema.COL_TASK_STATE} TEXT NOT NULL,
                ${DbSchema.COL_WRONG_ATTEMPTS} INTEGER NOT NULL DEFAULT 0,
                ${DbSchema.COL_AWARDED_SCORE} INTEGER NOT NULL DEFAULT 0,
                ${DbSchema.COL_COMPLETED_AT} INTEGER,
                PRIMARY KEY (${DbSchema.COL_SESSION_ID}, ${DbSchema.COL_TASK_ID}),
                FOREIGN KEY (${DbSchema.COL_SESSION_ID})
                    REFERENCES ${DbSchema.TABLE_SESSIONS}(${DbSchema.COL_SESSION_ID})
                    ON DELETE CASCADE
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE ${DbSchema.TABLE_USED_HINTS} (
                ${DbSchema.COL_SESSION_ID} TEXT NOT NULL,
                ${DbSchema.COL_TASK_ID} TEXT NOT NULL,
                ${DbSchema.COL_HINT_INDEX} INTEGER NOT NULL,
                ${DbSchema.COL_REVEALED_AT} INTEGER NOT NULL,
                PRIMARY KEY (${DbSchema.COL_SESSION_ID}, ${DbSchema.COL_TASK_ID}, ${DbSchema.COL_HINT_INDEX}),
                FOREIGN KEY (${DbSchema.COL_SESSION_ID})
                    REFERENCES ${DbSchema.TABLE_SESSIONS}(${DbSchema.COL_SESSION_ID})
                    ON DELETE CASCADE
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE ${DbSchema.TABLE_CLUE_JOURNAL} (
                ${DbSchema.COL_SESSION_ID} TEXT NOT NULL,
                ${DbSchema.COL_TASK_ID} TEXT NOT NULL,
                ${DbSchema.COL_CLUE_TITLE} TEXT NOT NULL,
                ${DbSchema.COL_CLUE_TEXT} TEXT NOT NULL,
                ${DbSchema.COL_DISCOVERED_AT} INTEGER NOT NULL,
                PRIMARY KEY (${DbSchema.COL_SESSION_ID}, ${DbSchema.COL_TASK_ID}),
                FOREIGN KEY (${DbSchema.COL_SESSION_ID})
                    REFERENCES ${DbSchema.TABLE_SESSIONS}(${DbSchema.COL_SESSION_ID})
                    ON DELETE CASCADE
            )
            """.trimIndent()
        )

        db.execSQL(
            "CREATE INDEX idx_task_progress_session ON ${DbSchema.TABLE_TASK_PROGRESS}(${DbSchema.COL_SESSION_ID})"
        )
        db.execSQL(
            "CREATE INDEX idx_clue_journal_session ON ${DbSchema.TABLE_CLUE_JOURNAL}(${DbSchema.COL_SESSION_ID})"
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS ${DbSchema.TABLE_CLUE_JOURNAL}")
        db.execSQL("DROP TABLE IF EXISTS ${DbSchema.TABLE_USED_HINTS}")
        db.execSQL("DROP TABLE IF EXISTS ${DbSchema.TABLE_TASK_PROGRESS}")
        db.execSQL("DROP TABLE IF EXISTS ${DbSchema.TABLE_SESSIONS}")
        onCreate(db)
    }

    companion object {
        const val DEFAULT_DB_NAME = "puzzle_quest.db"
        const val DATABASE_VERSION = 1
    }
}
