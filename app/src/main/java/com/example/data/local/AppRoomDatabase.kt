package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray

class StringListConverters {
    @TypeConverter
    fun fromList(list: List<String>?): String {
        if (list.isNullOrEmpty()) return "[]"
        return JSONArray(list).toString()
    }

    @TypeConverter
    fun toList(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { idx -> arr.optString(idx, "") }.filter { it.isNotEmpty() }
        }.getOrDefault(emptyList())
    }
}

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val name: String,
    val status: String,
    val stageMessage: String,
    val totalZips: Long,
    val extractedZips: Long,
    val totalFiles: Long,
    val supportedFiles: Long,
    val analyzedFiles: Long,
    val failedFiles: Long,
    val unsupportedFiles: Long,
    val totalBytes: Long,
    val totalVideoDurationMs: Long,
    val analyzedAudioMs: Long,
    val visualCoverageMs: Long,
    val missingVideoRanges: String,
    val remainingWork: String,
    val knowledgeOverviewBn: String,
    val finalSummaryBn: String,
    val zipNames: List<String>,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val isPreliminaryReady: Boolean = false,
    val detectedCourseTitle: String = "",
    val cachedHits: Long = 0L,
    val duplicateFiles: Long = 0L,
    val excludedFiles: Long = 0L,
    val savedBytesByCleaner: Long = 0L,
    val visualSampledFramesCount: Long = 0L,
    val transcriptCoveragePct: Int = 0,
    val overview5MinBn: String = "",
    val originalZipUris: List<String> = emptyList()
)

@Entity(
    tableName = "project_files",
    foreignKeys = [
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("projectId")]
)
data class ProjectFileEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val userId: String,
    val fileName: String,
    val relativePath: String,
    val sourceZipName: String,
    val fileCategory: String,
    val extension: String,
    val sizeBytes: Long,
    val sha256: String,
    val localPath: String,
    val extractionStatus: String,
    val analysisStatus: String,
    val errorReason: String,
    val durationMs: Long,
    val audioProcessedMs: Long,
    val visualCoveredMs: Long,
    val completedSegments: Long,
    val failedSegments: Long,
    val missingRangesText: String,
    val extractedPreview: String,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val cleanerSuggestedExclude: Boolean = false,
    val cleanerReason: String = "",
    val cleanerDecision: String = "KEEP",
    val isDuplicate: Boolean = false,
    val duplicateOfPath: String = "",
    val qualityWarning: String = "",
    val dependencyGroup: String = "",
    val fromFingerprintCache: Boolean = false,
    val sampledFramesCount: Long = 0L
)

@Entity(
    tableName = "transcripts",
    foreignKeys = [
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("projectId")]
)
data class TranscriptEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val userId: String,
    val fileId: String,
    val fileName: String,
    val startMs: Long,
    val endMs: Long,
    val speaker: String,
    val topicHeading: String,
    val textOriginal: String,
    val textBengali: String,
    val importantTerms: List<String>,
    val available: Boolean,
    val createdAtMs: Long,
    val updatedAtMs: Long
)

@Entity(
    tableName = "scenes",
    foreignKeys = [
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("projectId")]
)
data class SceneEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val userId: String,
    val fileId: String,
    val fileName: String,
    val startMs: Long,
    val endMs: Long,
    val title: String,
    val visualDescription: String,
    val spokenExplanation: String,
    val onScreenText: String,
    val keyPoints: List<String>,
    val relatedTranscriptRef: String,
    val createdAtMs: Long,
    val updatedAtMs: Long
)

@Entity(
    tableName = "chapters",
    foreignKeys = [
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("projectId")]
)
data class ChapterEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val userId: String,
    val orderIndex: Long,
    val title: String,
    val explanationBn: String,
    val concepts: List<String>,
    val definitions: List<String>,
    val keyFacts: List<String>,
    val examples: List<String>,
    val stepByStep: List<String>,
    val formulas: List<String>,
    val diagramDescriptions: List<String>,
    val practicalApps: List<String>,
    val faqs: List<String>,
    val sourceReferences: List<String>,
    val epistemicLabel: String,
    val createdAtMs: Long,
    val updatedAtMs: Long
)

@Entity(
    tableName = "lessons",
    foreignKeys = [
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("projectId")]
)
data class LessonEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val userId: String,
    val orderIndex: Long,
    val priority: Long,
    val mode: String,
    val title: String,
    val explanationBn: String,
    val practicalExample: String,
    val essentialFacts: List<String>,
    val checkQuestion: String,
    val checkAnswer: String,
    val mnemonic: String,
    val feynmanPrompt: String,
    val storyHook: String,
    val memoryPalaceCue: String,
    val masteryStatus: String,
    val reviewCount: Long,
    val nextReviewAtMs: Long,
    val createdAtMs: Long,
    val updatedAtMs: Long
)

@Entity(
    tableName = "flashcards",
    foreignKeys = [
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("projectId")]
)
data class FlashcardEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val userId: String,
    val topic: String,
    val front: String,
    val backBn: String,
    val sourceRef: String,
    val intervalDays: Long,
    val correctCount: Long,
    val incorrectCount: Long,
    val nextReviewAtMs: Long,
    val createdAtMs: Long,
    val updatedAtMs: Long
)

@Entity(
    tableName = "quizzes",
    foreignKeys = [
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("projectId")]
)
data class QuizEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val userId: String,
    val topic: String,
    val questionType: String,
    val question: String,
    val options: List<String>,
    val correctAnswer: String,
    val explanationBn: String,
    val userAnswer: String,
    val attempted: Boolean,
    val answeredCorrectly: Boolean,
    val createdAtMs: Long,
    val updatedAtMs: Long
)

@Entity(
    tableName = "tutor_messages",
    foreignKeys = [
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("projectId")]
)
data class TutorMessageEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val userId: String,
    val role: String,
    val text: String,
    val sourceRefs: List<String>,
    val difficulty: String,
    val createdAtMs: Long,
    val updatedAtMs: Long
)

@Entity(tableName = "file_fingerprint_cache")
data class FileFingerprintCacheEntity(
    @PrimaryKey val cacheKey: String,
    val sha256: String,
    val processingVersion: Int,
    val fileCategory: String,
    val extractedPreview: String,
    val durationMs: Long,
    val transcriptJson: String,
    val sceneJson: String,
    val updatedAtMs: Long
)

@Entity(
    tableName = "exclusion_audit",
    foreignKeys = [
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("projectId")]
)
data class ExclusionAuditEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val fileId: String,
    val fileName: String,
    val fileCategory: String,
    val sizeBytes: Long,
    val decision: String,
    val reason: String,
    val duplicateOf: String,
    val approvedAtMs: Long
)

@Entity(
    tableName = "media_chunk_checkpoints",
    foreignKeys = [
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("projectId")]
)
data class MediaChunkCheckpointEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val fileId: String,
    val segmentIndex: Int,
    val startMs: Long,
    val endMs: Long,
    val status: String,
    val audioDone: Boolean,
    val visualFramesSampled: Int,
    val summaryNote: String,
    val errorReason: String,
    val updatedAtMs: Long
)

@Entity(
    tableName = "generated_artifacts",
    foreignKeys = [
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("projectId")]
)
data class GeneratedArtifactEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val artifactType: String,
    val title: String,
    val contentText: String,
    val imagePath: String,
    val sourceRefs: List<String>,
    val createdAtMs: Long,
    val updatedAtMs: Long
)

@Entity(
    tableName = "study_plan_tasks",
    foreignKeys = [
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("projectId")]
)
data class StudyPlanTaskEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val dayNumber: Int,
    val titleBn: String,
    val focusTopic: String,
    val estimatedMinutes: Int,
    val completed: Boolean,
    val dueAtMs: Long
)

@Dao
interface LearningDao {
    @Query("SELECT * FROM projects ORDER BY updatedAtMs DESC")
    fun observeProjects(): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE id = :projectId LIMIT 1")
    fun observeProject(projectId: String): Flow<ProjectEntity?>

    @Query("SELECT * FROM projects WHERE id = :projectId LIMIT 1")
    suspend fun getProjectOnce(projectId: String): ProjectEntity?

    @Query(
        """
        SELECT * FROM projects
        WHERE status IN (
            'UPLOADING', 'EXTRACTING', 'SCANNING', 'READING_DOCS', 'PROCESSING_AUDIO',
            'ANALYZING_VIDEO', 'GENERATING_TRANSCRIPT', 'INDEXING', 'BUILDING_KNOWLEDGE_BOOK', 'PREPARING_LESSONS'
        )
        ORDER BY updatedAtMs DESC
        """
    )
    suspend fun getInterruptedProjects(): List<ProjectEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProject(entity: ProjectEntity)

    @Query("UPDATE projects SET name = :name, updatedAtMs = :updatedAtMs WHERE id = :projectId")
    suspend fun renameProject(projectId: String, name: String, updatedAtMs: Long)

    @Query("DELETE FROM projects WHERE id = :projectId")
    suspend fun deleteProject(projectId: String)

    @Query("SELECT * FROM project_files WHERE projectId = :projectId ORDER BY relativePath ASC")
    fun observeFiles(projectId: String): Flow<List<ProjectFileEntity>>

    @Query("SELECT * FROM project_files WHERE projectId = :projectId ORDER BY relativePath ASC")
    suspend fun getFilesOnce(projectId: String): List<ProjectFileEntity>

    @Query("SELECT * FROM project_files WHERE id = :fileId LIMIT 1")
    suspend fun getFileOnce(fileId: String): ProjectFileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFile(entity: ProjectFileEntity)

    @Query("SELECT * FROM transcripts WHERE projectId = :projectId ORDER BY fileName ASC, startMs ASC")
    fun observeTranscripts(projectId: String): Flow<List<TranscriptEntity>>

    @Query("SELECT * FROM transcripts ORDER BY fileName ASC, startMs ASC")
    suspend fun getAllTranscriptsOnce(): List<TranscriptEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTranscript(entity: TranscriptEntity)

    @Query("SELECT * FROM scenes WHERE projectId = :projectId ORDER BY fileName ASC, startMs ASC")
    fun observeScenes(projectId: String): Flow<List<SceneEntity>>

    @Query("SELECT * FROM scenes ORDER BY fileName ASC, startMs ASC")
    suspend fun getAllScenesOnce(): List<SceneEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertScene(entity: SceneEntity)

    @Query("SELECT * FROM chapters WHERE projectId = :projectId ORDER BY orderIndex ASC")
    fun observeChapters(projectId: String): Flow<List<ChapterEntity>>

    @Query("SELECT * FROM chapters ORDER BY orderIndex ASC")
    suspend fun getAllChaptersOnce(): List<ChapterEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChapter(entity: ChapterEntity)

    @Query("SELECT * FROM lessons WHERE projectId = :projectId ORDER BY priority ASC, orderIndex ASC")
    fun observeLessons(projectId: String): Flow<List<LessonEntity>>

    @Query("UPDATE lessons SET masteryStatus = :status, reviewCount = :reviewCount, nextReviewAtMs = :nextReviewAtMs, updatedAtMs = :updatedAtMs WHERE id = :lessonId")
    suspend fun updateLessonMastery(
        lessonId: String,
        status: String,
        reviewCount: Long,
        nextReviewAtMs: Long,
        updatedAtMs: Long
    )

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLesson(entity: LessonEntity)

    @Query("SELECT * FROM flashcards WHERE projectId = :projectId ORDER BY nextReviewAtMs ASC")
    fun observeFlashcards(projectId: String): Flow<List<FlashcardEntity>>

    @Query("UPDATE flashcards SET intervalDays = :intervalDays, correctCount = :correctCount, incorrectCount = :incorrectCount, nextReviewAtMs = :nextReviewAtMs, updatedAtMs = :updatedAtMs WHERE id = :cardId")
    suspend fun updateFlashcardReview(
        cardId: String,
        intervalDays: Long,
        correctCount: Long,
        incorrectCount: Long,
        nextReviewAtMs: Long,
        updatedAtMs: Long
    )

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFlashcard(entity: FlashcardEntity)

    @Query("SELECT * FROM quizzes WHERE projectId = :projectId ORDER BY createdAtMs ASC")
    fun observeQuizzes(projectId: String): Flow<List<QuizEntity>>

    @Query("UPDATE quizzes SET userAnswer = :userAnswer, attempted = 1, answeredCorrectly = :answeredCorrectly, updatedAtMs = :updatedAtMs WHERE id = :quizId")
    suspend fun submitQuizAnswer(
        quizId: String,
        userAnswer: String,
        answeredCorrectly: Boolean,
        updatedAtMs: Long
    )

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertQuiz(entity: QuizEntity)

    @Query("SELECT * FROM tutor_messages WHERE projectId = :projectId ORDER BY createdAtMs ASC")
    fun observeTutorMessages(projectId: String): Flow<List<TutorMessageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTutorMessage(entity: TutorMessageEntity)

    @Query("SELECT * FROM file_fingerprint_cache WHERE cacheKey = :cacheKey LIMIT 1")
    suspend fun getFingerprintCache(cacheKey: String): FileFingerprintCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFingerprintCache(entity: FileFingerprintCacheEntity)

    @Query("SELECT * FROM exclusion_audit WHERE projectId = :projectId ORDER BY approvedAtMs DESC")
    fun observeExclusionAudit(projectId: String): Flow<List<ExclusionAuditEntity>>

    @Query("SELECT * FROM exclusion_audit WHERE projectId = :projectId ORDER BY approvedAtMs DESC")
    suspend fun getExclusionAuditOnce(projectId: String): List<ExclusionAuditEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertExclusionAudit(entity: ExclusionAuditEntity)

    @Query("SELECT * FROM media_chunk_checkpoints WHERE projectId = :projectId AND fileId = :fileId ORDER BY segmentIndex ASC")
    suspend fun getChunkCheckpointsOnce(projectId: String, fileId: String): List<MediaChunkCheckpointEntity>

    @Query("SELECT * FROM media_chunk_checkpoints WHERE projectId = :projectId ORDER BY fileId ASC, segmentIndex ASC")
    fun observeProjectCheckpoints(projectId: String): Flow<List<MediaChunkCheckpointEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChunkCheckpoint(entity: MediaChunkCheckpointEntity)

    @Query("SELECT * FROM generated_artifacts WHERE projectId = :projectId ORDER BY updatedAtMs DESC")
    fun observeArtifacts(projectId: String): Flow<List<GeneratedArtifactEntity>>

    @Query("SELECT * FROM generated_artifacts WHERE projectId = :projectId ORDER BY updatedAtMs DESC")
    suspend fun getArtifactsOnce(projectId: String): List<GeneratedArtifactEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertArtifact(entity: GeneratedArtifactEntity)

    @Query("SELECT * FROM study_plan_tasks WHERE projectId = :projectId ORDER BY dayNumber ASC, dueAtMs ASC")
    fun observeStudyPlan(projectId: String): Flow<List<StudyPlanTaskEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStudyPlanTask(entity: StudyPlanTaskEntity)

    @Query("UPDATE study_plan_tasks SET completed = :completed WHERE id = :taskId")
    suspend fun toggleStudyPlanTask(taskId: String, completed: Boolean)
}

@Database(
    entities = [
        ProjectEntity::class,
        ProjectFileEntity::class,
        TranscriptEntity::class,
        SceneEntity::class,
        ChapterEntity::class,
        LessonEntity::class,
        FlashcardEntity::class,
        QuizEntity::class,
        TutorMessageEntity::class,
        FileFingerprintCacheEntity::class,
        ExclusionAuditEntity::class,
        MediaChunkCheckpointEntity::class,
        GeneratedArtifactEntity::class,
        StudyPlanTaskEntity::class
    ],
    version = 2,
    exportSchema = false
)
@TypeConverters(StringListConverters::class)
abstract class AppRoomDatabase : RoomDatabase() {
    abstract fun learningDao(): LearningDao

    companion object {
        @Volatile
        private var INSTANCE: AppRoomDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE projects ADD COLUMN isPreliminaryReady INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE projects ADD COLUMN detectedCourseTitle TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE projects ADD COLUMN cachedHits INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE projects ADD COLUMN duplicateFiles INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE projects ADD COLUMN excludedFiles INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE projects ADD COLUMN savedBytesByCleaner INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE projects ADD COLUMN visualSampledFramesCount INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE projects ADD COLUMN transcriptCoveragePct INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE projects ADD COLUMN overview5MinBn TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE projects ADD COLUMN originalZipUris TEXT NOT NULL DEFAULT '[]'")

                db.execSQL("ALTER TABLE project_files ADD COLUMN cleanerSuggestedExclude INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE project_files ADD COLUMN cleanerReason TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE project_files ADD COLUMN cleanerDecision TEXT NOT NULL DEFAULT 'KEEP'")
                db.execSQL("ALTER TABLE project_files ADD COLUMN isDuplicate INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE project_files ADD COLUMN duplicateOfPath TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE project_files ADD COLUMN qualityWarning TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE project_files ADD COLUMN dependencyGroup TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE project_files ADD COLUMN fromFingerprintCache INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE project_files ADD COLUMN sampledFramesCount INTEGER NOT NULL DEFAULT 0")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS file_fingerprint_cache (
                        cacheKey TEXT NOT NULL PRIMARY KEY,
                        sha256 TEXT NOT NULL,
                        processingVersion INTEGER NOT NULL,
                        fileCategory TEXT NOT NULL,
                        extractedPreview TEXT NOT NULL,
                        durationMs INTEGER NOT NULL,
                        transcriptJson TEXT NOT NULL,
                        sceneJson TEXT NOT NULL,
                        updatedAtMs INTEGER NOT NULL
                    )
                    """.trimIndent()
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS exclusion_audit (
                        id TEXT NOT NULL PRIMARY KEY,
                        projectId TEXT NOT NULL,
                        fileId TEXT NOT NULL,
                        fileName TEXT NOT NULL,
                        fileCategory TEXT NOT NULL,
                        sizeBytes INTEGER NOT NULL,
                        decision TEXT NOT NULL,
                        reason TEXT NOT NULL,
                        duplicateOf TEXT NOT NULL,
                        approvedAtMs INTEGER NOT NULL,
                        FOREIGN KEY(projectId) REFERENCES projects(id) ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_exclusion_audit_projectId ON exclusion_audit(projectId)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS media_chunk_checkpoints (
                        id TEXT NOT NULL PRIMARY KEY,
                        projectId TEXT NOT NULL,
                        fileId TEXT NOT NULL,
                        segmentIndex INTEGER NOT NULL,
                        startMs INTEGER NOT NULL,
                        endMs INTEGER NOT NULL,
                        status TEXT NOT NULL,
                        audioDone INTEGER NOT NULL,
                        visualFramesSampled INTEGER NOT NULL,
                        summaryNote TEXT NOT NULL,
                        errorReason TEXT NOT NULL,
                        updatedAtMs INTEGER NOT NULL,
                        FOREIGN KEY(projectId) REFERENCES projects(id) ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_media_chunk_checkpoints_projectId ON media_chunk_checkpoints(projectId)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS generated_artifacts (
                        id TEXT NOT NULL PRIMARY KEY,
                        projectId TEXT NOT NULL,
                        artifactType TEXT NOT NULL,
                        title TEXT NOT NULL,
                        contentText TEXT NOT NULL,
                        imagePath TEXT NOT NULL,
                        sourceRefs TEXT NOT NULL,
                        createdAtMs INTEGER NOT NULL,
                        updatedAtMs INTEGER NOT NULL,
                        FOREIGN KEY(projectId) REFERENCES projects(id) ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_generated_artifacts_projectId ON generated_artifacts(projectId)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS study_plan_tasks (
                        id TEXT NOT NULL PRIMARY KEY,
                        projectId TEXT NOT NULL,
                        dayNumber INTEGER NOT NULL,
                        titleBn TEXT NOT NULL,
                        focusTopic TEXT NOT NULL,
                        estimatedMinutes INTEGER NOT NULL,
                        completed INTEGER NOT NULL,
                        dueAtMs INTEGER NOT NULL,
                        FOREIGN KEY(projectId) REFERENCES projects(id) ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_study_plan_tasks_projectId ON study_plan_tasks(projectId)")
            }
        }

        fun getInstance(context: Context): AppRoomDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppRoomDatabase::class.java,
                    "ai_super_learning_db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
