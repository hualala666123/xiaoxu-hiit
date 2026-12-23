package dev.bri.polarbear.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import dev.bri.polarbear.data.model.BlockPhase
import dev.bri.polarbear.data.model.EcgRecord
import dev.bri.polarbear.data.model.HrSample
import dev.bri.polarbear.data.model.HrZone
import dev.bri.polarbear.data.model.SessionPhaseRecord
import dev.bri.polarbear.data.model.TemplateSequenceItem
import dev.bri.polarbear.data.model.WorkoutSession
import dev.bri.polarbear.data.model.WorkoutTemplate
import dev.bri.polarbear.data.model.ZoneSnapshot

@Database(
    entities = [
        HrZone::class,
        WorkoutTemplate::class,
        TemplateSequenceItem::class,
        BlockPhase::class,
        WorkoutSession::class,
        ZoneSnapshot::class,
        HrSample::class,
        SessionPhaseRecord::class,
        EcgRecord::class,
    ],
    version = 10,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun hrZoneDao(): HrZoneDao
    abstract fun workoutTemplateDao(): WorkoutTemplateDao
    abstract fun workoutSessionDao(): WorkoutSessionDao
    abstract fun ecgRecordDao(): EcgRecordDao

    companion object {
        @Volatile private var INSTANCE: AppDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS workout_templates (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        name TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS template_sequence_items (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        templateId INTEGER NOT NULL,
                        sortOrder INTEGER NOT NULL,
                        itemType TEXT NOT NULL,
                        phaseName TEXT,
                        durationSeconds INTEGER,
                        zoneId INTEGER,
                        repeatCount INTEGER,
                        FOREIGN KEY(templateId) REFERENCES workout_templates(id) ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_template_sequence_items_templateId ON template_sequence_items(templateId)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS block_phases (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        sequenceItemId INTEGER NOT NULL,
                        sortOrder INTEGER NOT NULL,
                        phaseName TEXT NOT NULL,
                        durationSeconds INTEGER NOT NULL,
                        zoneId INTEGER NOT NULL,
                        FOREIGN KEY(sequenceItemId) REFERENCES template_sequence_items(id) ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_block_phases_sequenceItemId ON block_phases(sequenceItemId)"
                )
            }
        }

        // Rebuilds template_sequence_items and block_phases to replace zoneId (INTEGER) with
        // zoneIds (TEXT, comma-separated) so phases can reference multiple zones.
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE template_sequence_items_new (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        templateId INTEGER NOT NULL,
                        sortOrder INTEGER NOT NULL,
                        itemType TEXT NOT NULL,
                        phaseName TEXT,
                        durationSeconds INTEGER,
                        zoneIds TEXT,
                        repeatCount INTEGER,
                        FOREIGN KEY(templateId) REFERENCES workout_templates(id) ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO template_sequence_items_new
                        (id, templateId, sortOrder, itemType, phaseName, durationSeconds, zoneIds, repeatCount)
                    SELECT id, templateId, sortOrder, itemType, phaseName, durationSeconds,
                           CASE WHEN zoneId IS NOT NULL THEN CAST(zoneId AS TEXT) ELSE NULL END,
                           repeatCount
                    FROM template_sequence_items
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE template_sequence_items")
                db.execSQL("ALTER TABLE template_sequence_items_new RENAME TO template_sequence_items")
                db.execSQL(
                    "CREATE INDEX index_template_sequence_items_templateId ON template_sequence_items(templateId)"
                )

                db.execSQL(
                    """
                    CREATE TABLE block_phases_new (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        sequenceItemId INTEGER NOT NULL,
                        sortOrder INTEGER NOT NULL,
                        phaseName TEXT NOT NULL,
                        durationSeconds INTEGER NOT NULL,
                        zoneIds TEXT NOT NULL,
                        FOREIGN KEY(sequenceItemId) REFERENCES template_sequence_items(id) ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO block_phases_new
                        (id, sequenceItemId, sortOrder, phaseName, durationSeconds, zoneIds)
                    SELECT id, sequenceItemId, sortOrder, phaseName, durationSeconds, CAST(zoneId AS TEXT)
                    FROM block_phases
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE block_phases")
                db.execSQL("ALTER TABLE block_phases_new RENAME TO block_phases")
                db.execSQL(
                    "CREATE INDEX index_block_phases_sequenceItemId ON block_phases(sequenceItemId)"
                )
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS workout_sessions (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        templateName TEXT NOT NULL,
                        startedAt INTEGER NOT NULL,
                        endedAt INTEGER NOT NULL,
                        endReason TEXT NOT NULL,
                        totalPhasesPlanned INTEGER NOT NULL,
                        totalPhasesCompleted INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS zone_snapshots (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        sessionId INTEGER NOT NULL,
                        name TEXT NOT NULL,
                        colorArgb INTEGER NOT NULL,
                        bpmMin INTEGER NOT NULL,
                        bpmMax INTEGER NOT NULL,
                        sortOrder INTEGER NOT NULL,
                        FOREIGN KEY(sessionId) REFERENCES workout_sessions(id) ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_zone_snapshots_sessionId ON zone_snapshots(sessionId)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS hr_samples (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        sessionId INTEGER NOT NULL,
                        elapsedMs INTEGER NOT NULL,
                        bpm INTEGER NOT NULL,
                        FOREIGN KEY(sessionId) REFERENCES workout_sessions(id) ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_hr_samples_sessionId ON hr_samples(sessionId)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS session_phase_records (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        sessionId INTEGER NOT NULL,
                        sortOrder INTEGER NOT NULL,
                        phaseName TEXT NOT NULL,
                        plannedDurationSeconds INTEGER NOT NULL,
                        actualDurationSeconds INTEGER NOT NULL,
                        completionStatus TEXT NOT NULL,
                        blockId INTEGER,
                        blockRepIndex INTEGER,
                        blockTotalReps INTEGER,
                        FOREIGN KEY(sessionId) REFERENCES workout_sessions(id) ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_session_phase_records_sessionId ON session_phase_records(sessionId)"
                )
            }
        }

        // v5: summary stats on workout_sessions (duration, avg/max HR, rounds, high-intensity time)
        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE workout_sessions ADD COLUMN durationSeconds INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE workout_sessions ADD COLUMN avgHr INTEGER")
                db.execSQL("ALTER TABLE workout_sessions ADD COLUMN maxHr INTEGER")
                db.execSQL("ALTER TABLE workout_sessions ADD COLUMN maxHrUsed INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE workout_sessions ADD COLUMN completedRounds INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE workout_sessions ADD COLUMN totalRounds INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE workout_sessions ADD COLUMN highPlannedSeconds INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE workout_sessions ADD COLUMN highInZoneSeconds INTEGER NOT NULL DEFAULT 0")
            }
        }

        // v6: customizable zones -> snapshot pct ranges, per-phase zone key, template summary
        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE zone_snapshots ADD COLUMN lowPct INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE zone_snapshots ADD COLUMN highPct INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE session_phase_records ADD COLUMN zoneKey TEXT")
                db.execSQL("ALTER TABLE workout_sessions ADD COLUMN templateSummary TEXT NOT NULL DEFAULT ''")
            }
        }

        // v7: smart mode metadata on sessions and effective seconds per phase
        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE workout_sessions ADD COLUMN mode TEXT NOT NULL DEFAULT 'STANDARD'")
                db.execSQL("ALTER TABLE workout_sessions ADD COLUMN smartTargetPct INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE workout_sessions ADD COLUMN smartThresholdPct INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    "ALTER TABLE session_phase_records ADD COLUMN effectiveSeconds INTEGER NOT NULL DEFAULT 0"
                )
            }
        }

        // v8: AI follow mode per-phase target / adjustment / source / peak heart rate
        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE session_phase_records ADD COLUMN targetEffectiveSeconds INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    "ALTER TABLE session_phase_records ADD COLUMN aiAdjustSeconds INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL("ALTER TABLE session_phase_records ADD COLUMN aiSource TEXT")
                db.execSQL("ALTER TABLE session_phase_records ADD COLUMN peakBpm INTEGER")
            }
        }

        // v9: backfill legacy durationSeconds (v5 rows defaulted to 0 and were hidden from the
        // history list) and store the effective zone thresholds used by each phase.
        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE session_phase_records ADD COLUMN zoneLowPct INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    "ALTER TABLE session_phase_records ADD COLUMN zoneHighPct INTEGER NOT NULL DEFAULT 0"
                )
                // Prefer the sum of recorded phase durations; fall back to wall-clock elapsed
                // when a legacy row has no phase records at all.
                db.execSQL(
                    """
                    UPDATE workout_sessions
                    SET durationSeconds = CASE
                        WHEN COALESCE((SELECT SUM(actualDurationSeconds) FROM session_phase_records
                                       WHERE sessionId = workout_sessions.id), 0) > 0
                            THEN (SELECT SUM(actualDurationSeconds) FROM session_phase_records
                                  WHERE sessionId = workout_sessions.id)
                        WHEN endedAt > startedAt THEN (endedAt - startedAt) / 1000
                        ELSE durationSeconds
                    END
                    WHERE durationSeconds = 0
                    """.trimIndent()
                )
            }
        }

        // v10: experimental ECG recordings (metadata only; raw waveform stored in a file)
        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS ecg_records (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        startedAt INTEGER NOT NULL,
                        durationMs INTEGER NOT NULL,
                        sampleRate INTEGER NOT NULL,
                        sampleCount INTEGER NOT NULL,
                        beatCount INTEGER NOT NULL DEFAULT 0,
                        avgHr INTEGER,
                        minHr INTEGER,
                        maxHr INTEGER,
                        rmssdMs REAL,
                        sdnnMs REAL,
                        noisePct REAL,
                        irregularPct REAL,
                        quality TEXT NOT NULL,
                        filePath TEXT NOT NULL,
                        aiStatus TEXT NOT NULL,
                        aiTitle TEXT,
                        aiBody TEXT,
                        aiBasis TEXT,
                        aiError TEXT
                    )
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): AppDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "polar_phases.db",
                )
                    .addMigrations(
                        MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
                        MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10,
                    )
                    .build()
                    .also { INSTANCE = it }
            }
    }
}
