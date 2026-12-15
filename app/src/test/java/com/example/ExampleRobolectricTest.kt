package com.example

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.model.AppLanguage
import com.example.model.ExtractionStatus
import com.example.model.FileCategory
import com.example.model.LearningProject
import com.example.model.ProjectFileRecord
import com.example.model.SelectedZipItem
import com.example.model.TranscriptSegment
import com.example.processing.DocumentAndSubtitleParser
import com.example.processing.ExportEngine
import com.example.processing.ExportType
import com.example.processing.FileTypeClassifier
import com.example.processing.MediaSegmentationEngine
import com.example.processing.ZipExtractionConfig
import com.example.processing.ZipExtractionEngine
import com.example.processing.formatTimeMs
import com.example.ui.i18n.stringsFor
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    companion object {
        init {
            if (System.getProperty("robolectric.dependency.repo.url").isNullOrBlank()) {
                System.setProperty(
                    "robolectric.dependency.repo.url",
                    "https://maven-central.storage-download.googleapis.com/maven2"
                )
            }
        }
    }

    @Test
    fun `app name and bengali default localization`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("AI Super Learning", context.getString(R.string.app_name))
        val bn = stringsFor(AppLanguage.BN)
        assertTrue(bn.uploadZipButton.contains("ZIP"))
    }

    @Test
    fun `multi zip extraction handles nested folders, duplicates, path traversal, and nested zip`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tempDir = File(context.cacheDir, "test_zips").apply { mkdirs() }

        // Build inner nested ZIP
        val nestedBytes = ByteArrayOutputStream().use { baos ->
            ZipOutputStream(baos).use { zos ->
                zos.putNextEntry(ZipEntry("inner/note.txt"))
                zos.write("Nested note content".toByteArray())
                zos.closeEntry()
            }
            baos.toByteArray()
        }

        val zip1 = File(tempDir, "archive1.zip")
        ZipOutputStream(FileOutputStream(zip1)).use { zos ->
            zos.putNextEntry(ZipEntry("folder/lesson.txt"))
            zos.write("Same exact content".toByteArray())
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("folder/duplicate.txt"))
            zos.write("Same exact content".toByteArray())
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("../../evil.txt"))
            zos.write("Traversal".toByteArray())
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("nested.zip"))
            zos.write(nestedBytes)
            zos.closeEntry()
        }

        val corruptedZip = File(tempDir, "broken.zip")
        corruptedZip.writeText("NOT A VALID ZIP ARCHIVE")

        val engine = ZipExtractionEngine(context)
        val summary = engine.extractAll(
            projectId = "test_proj_1",
            userId = "user_1",
            zips = listOf(
                SelectedZipItem(Uri.fromFile(zip1).toString(), "archive1.zip", zip1.length()),
                SelectedZipItem(Uri.fromFile(corruptedZip).toString(), "broken.zip", corruptedZip.length())
            ),
            config = ZipExtractionConfig(maxNestedDepth = 2),
            onProgress = { _, _, _ -> }
        )

        assertEquals(2, summary.totalZips)
        assertEquals(1, summary.extractedZips)
        assertEquals(1, summary.failedZips)
        assertTrue(summary.discoveredFiles.any { it.relativePath == "folder/lesson.txt" && it.extractionStatus == ExtractionStatus.EXTRACTED.name })
        assertTrue(summary.discoveredFiles.any { it.relativePath == "folder/duplicate.txt" && it.extractionStatus == ExtractionStatus.DUPLICATE.name })
        assertTrue(summary.discoveredFiles.any { it.extractionStatus == ExtractionStatus.UNSAFE_PATH.name })
        assertTrue(summary.discoveredFiles.any { it.relativePath == "inner/note.txt" && it.extractionStatus == ExtractionStatus.EXTRACTED.name })
        assertTrue(summary.discoveredFiles.any { it.fileName == "broken.zip" && it.extractionStatus == ExtractionStatus.CORRUPTED.name })
    }

    @Test
    fun `docx pptx xlsx and srt parsers extract real structured text`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dir = File(context.cacheDir, "test_docs").apply { mkdirs() }

        // DOCX
        val docx = File(dir, "sample.docx")
        ZipOutputStream(FileOutputStream(docx)).use { zos ->
            zos.putNextEntry(ZipEntry("word/document.xml"))
            zos.write("""<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body><w:p><w:r><w:t>Hello Physics</w:t></w:r></w:p></w:body></w:document>""".toByteArray())
            zos.closeEntry()
        }
        val parsedDocx = DocumentAndSubtitleParser.parseDocument(docx, "docx")
        assertTrue(parsedDocx.extractedText.contains("Hello Physics"))

        // PPTX
        val pptx = File(dir, "slides.pptx")
        ZipOutputStream(FileOutputStream(pptx)).use { zos ->
            zos.putNextEntry(ZipEntry("ppt/slides/slide1.xml"))
            zos.write("""<p:sld xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"><p:cSld><p:spTree><p:sp><p:txBody><a:p><a:r><a:t>Slide One Title</a:t></a:r></a:p></p:txBody></p:sp></p:spTree></p:cSld></p:sld>""".toByteArray())
            zos.closeEntry()
        }
        val parsedPptx = DocumentAndSubtitleParser.parseDocument(pptx, "pptx")
        assertTrue(parsedPptx.extractedText.contains("Slide One Title"))
        assertEquals(1, parsedPptx.pageCount)

        // XLSX
        val xlsx = File(dir, "sheet.xlsx")
        ZipOutputStream(FileOutputStream(xlsx)).use { zos ->
            zos.putNextEntry(ZipEntry("xl/sharedStrings.xml"))
            zos.write("""<sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><si><t>Revenue</t></si></sst>""".toByteArray())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
            zos.write("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData><row><c r="A1" t="s"><v>0</v></c><c r="B1"><f>SUM(B2:B5)</f><v>420</v></c></row></sheetData></worksheet>""".toByteArray())
            zos.closeEntry()
        }
        val parsedXlsx = DocumentAndSubtitleParser.parseDocument(xlsx, "xlsx")
        assertTrue(parsedXlsx.extractedText.contains("Revenue"))
        assertTrue(parsedXlsx.extractedText.contains("SUM(B2:B5)"))

        // SRT
        val srt = File(dir, "lecture.srt")
        srt.writeText(
            """
            1
            00:00:01,000 --> 00:00:05,500
            Welcome to optics.
            """.trimIndent()
        )
        val cues = DocumentAndSubtitleParser.parseSubtitles(srt, "srt", "u1", "f1", "lecture.srt")
        assertEquals(1, cues.size)
        assertEquals(1000L, cues.first().startMs)
        assertEquals("Welcome to optics.", cues.first().textOriginal)
    }

    @Test
    fun `ten hour video segmentation covers full timeline accurately`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = MediaSegmentationEngine(context)
        val tenHoursMs = 10L * 3600_000L
        val exactSegments = engine.buildSegments(tenHoursMs, chunkDurationSec = 240, overlapSec = 0)
        assertEquals(150, exactSegments.size)
        assertEquals(0L, exactSegments.first().startMs)
        assertEquals(tenHoursMs, exactSegments.last().endMs)

        val overlapSegments = engine.buildSegments(tenHoursMs, chunkDurationSec = 240, overlapSec = 5)
        assertTrue(overlapSegments.size > 150)
        assertEquals(0L, overlapSegments.first().startMs)
        assertEquals(tenHoursMs, overlapSegments.last().endMs)
        assertEquals("10:00:00", formatTimeMs(tenHoursMs))
        assertEquals(FileCategory.VIDEO, FileTypeClassifier.classify("movie.mkv").first)
    }

    @Test
    fun `export engine creates real transcript txt, pdf, and json coverage report`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val exportEngine = ExportEngine(context)
        val project = LearningProject(
            id = "p1",
            userId = "u1",
            name = "Science Pack",
            status = "FULL_ANALYSIS_COMPLETE",
            totalZips = 1,
            extractedZips = 1,
            totalFiles = 2,
            supportedFiles = 2,
            analyzedFiles = 2
        )
        val transcripts = listOf(
            TranscriptSegment(
                id = "t1",
                userId = "u1",
                fileId = "f1",
                fileName = "intro.mp4",
                startMs = 0L,
                endMs = 15000L,
                textOriginal = "Energy is conserved.",
                textBengali = "শক্তি সংরক্ষিত থাকে।",
                available = true
            )
        )
        val files = listOf(
            ProjectFileRecord(
                id = "f1",
                userId = "u1",
                fileName = "intro.mp4",
                relativePath = "intro.mp4",
                fileCategory = "VIDEO",
                extractionStatus = "EXTRACTED",
                analysisStatus = "COMPLETED"
            )
        )

        val txtRes = exportEngine.generateExport(
            ExportType.TRANSCRIPT_TXT, project, files, transcripts, emptyList(), emptyList(), emptyList(), emptyList(), emptyList()
        )
        assertTrue(txtRes.isSuccess)
        assertTrue(txtRes.getOrThrow().readText().contains("শক্তি সংরক্ষিত থাকে"))

        val jsonRes = exportEngine.generateExport(
            ExportType.COVERAGE_REPORT_JSON, project, files, transcripts, emptyList(), emptyList(), emptyList(), emptyList(), emptyList()
        )
        assertTrue(jsonRes.isSuccess)
        assertTrue(jsonRes.getOrThrow().readText().contains("Science Pack"))

        val csvRes = exportEngine.generateExport(
            ExportType.COVERAGE_REPORT_CSV, project, files, transcripts, emptyList(), emptyList(), emptyList(), emptyList(), emptyList()
        )
        assertTrue(csvRes.isSuccess)
        assertTrue(csvRes.getOrThrow().readText().contains("intro.mp4"))

        val flashcardsCsvRes = exportEngine.generateExport(
            ExportType.FLASHCARDS_CSV,
            project,
            files,
            transcripts,
            emptyList(),
            emptyList(),
            emptyList(),
            listOf(
                com.example.model.FlashcardItem(
                    id = "fc1",
                    userId = "u1",
                    topic = "Physics",
                    front = "What is conserved?",
                    backBn = "শক্তি সংরক্ষিত থাকে।"
                )
            ),
            emptyList()
        )
        assertTrue(flashcardsCsvRes.isSuccess)
        assertTrue(flashcardsCsvRes.getOrThrow().readText().contains("শক্তি সংরক্ষিত থাকে"))
    }

    @Test
    fun `local room repository persists projects, detects interrupted jobs, and cascades deletion`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = androidx.room.Room.inMemoryDatabaseBuilder(
            context,
            com.example.data.local.AppRoomDatabase::class.java
        ).allowMainThreadQueries().build()

        try {
            val repo = com.example.data.LocalProjectRepository(db.learningDao())
            val createRes = repo.createProject(
                userId = "local_user",
                projectId = "proj_room_1",
                name = "Bengali Physics",
                zipNames = listOf("physics.zip"),
                totalBytes = 1024L
            )
            assertTrue(createRes.isSuccess)

            repo.updateProjectFields(
                userId = "local_user",
                projectId = "proj_room_1",
                updates = mapOf("status" to com.example.model.ProjectStatus.ANALYZING_VIDEO.name)
            )
            repo.upsertFileRecord(
                userId = "local_user",
                projectId = "proj_room_1",
                record = ProjectFileRecord(
                    id = "file_1",
                    userId = "local_user",
                    fileName = "lecture.mp4",
                    relativePath = "lecture.mp4",
                    fileCategory = "VIDEO",
                    extractionStatus = "EXTRACTED",
                    analysisStatus = "PENDING"
                )
            )
            repo.addFlashcard(
                userId = "local_user",
                projectId = "proj_room_1",
                card = com.example.model.FlashcardItem(
                    id = "fc_room_1",
                    topic = "Optics",
                    front = "What is refraction?",
                    backBn = "আলোর প্রতিসরণ হলো এক মাধ্যম থেকে অন্য মাধ্যমে যাওয়ার সময় দিক পরিবর্তন।"
                )
            )

            val interrupted = repo.getInterruptedProjects()
            assertEquals(1, interrupted.size)
            assertEquals("proj_room_1", interrupted.first().id)
            assertEquals(1, repo.getFilesOnce("proj_room_1").size)

            repo.renameProject("local_user", "proj_room_1", "Bengali Optics")
            val renamed = repo.getInterruptedProjects().first()
            assertEquals("Bengali Optics", renamed.name)

            repo.deleteProjectCompletely(context, "local_user", "proj_room_1")
            assertTrue(repo.getInterruptedProjects().isEmpty())
            assertTrue(repo.getFilesOnce("proj_room_1").isEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun `overlapping long video chunks preserve 5 second continuity`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = MediaSegmentationEngine(context)
        val oneHourMs = 3_600_000L
        val segments = engine.buildSegments(oneHourMs, chunkDurationSec = 240, overlapSec = 5)
        assertTrue(segments.size >= 15)
        assertEquals(0L, segments.first().startMs)
        assertEquals(oneHourMs, segments.last().endMs)
        assertEquals(segments[0].endMs - 5_000L, segments[1].startMs)
    }

    @Test
    fun `original zip files remain completely untouched after extraction and cleaner cleanup`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val srcDir = File(context.cacheDir, "immutable_zip_src").apply { mkdirs() }
        val originalZip = File(srcDir, "course_original.zip")
        ZipOutputStream(FileOutputStream(originalZip)).use { zos ->
            zos.putNextEntry(ZipEntry("notes/summary.txt"))
            zos.write("Important physics formulas".toByteArray())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("__MACOSX/._summary.txt"))
            zos.write(byteArrayOf(1, 2, 3))
            zos.closeEntry()
        }
        val origLength = originalZip.length()
        val origModified = originalZip.lastModified()

        val engine = ZipExtractionEngine(context)
        val summary = engine.extractZipFiles(
            projectId = "proj_immutable",
            userId = "u1",
            zipFiles = listOf(originalZip),
            config = ZipExtractionConfig()
        )
        assertEquals(1, summary.extractedZips)
        val scratchSeg = File(context.cacheDir, "seg_test_0_100.m4a").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
        val freed = engine.cleanupScratchFiles()
        assertTrue(freed >= 4L)
        assertTrue(!scratchSeg.exists())

        assertTrue(originalZip.exists())
        assertEquals(origLength, originalZip.length())
        assertEquals(origModified, originalZip.lastModified())
    }

    @Test
    fun `room migration 1 to 2 preserves existing projects and creates new upgraded tables`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration_test_v1_v2.db"
        context.deleteDatabase(dbName)

        val callback = object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(1) {
            override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE projects (
                        id TEXT NOT NULL PRIMARY KEY,
                        userId TEXT NOT NULL,
                        name TEXT NOT NULL,
                        status TEXT NOT NULL,
                        stageMessage TEXT NOT NULL,
                        totalZips INTEGER NOT NULL,
                        extractedZips INTEGER NOT NULL,
                        totalFiles INTEGER NOT NULL,
                        supportedFiles INTEGER NOT NULL,
                        analyzedFiles INTEGER NOT NULL,
                        failedFiles INTEGER NOT NULL,
                        unsupportedFiles INTEGER NOT NULL,
                        totalBytes INTEGER NOT NULL,
                        totalVideoDurationMs INTEGER NOT NULL,
                        analyzedAudioMs INTEGER NOT NULL,
                        visualCoverageMs INTEGER NOT NULL,
                        missingVideoRanges TEXT NOT NULL,
                        remainingWork TEXT NOT NULL,
                        knowledgeOverviewBn TEXT NOT NULL,
                        finalSummaryBn TEXT NOT NULL,
                        zipNames TEXT NOT NULL,
                        createdAtMs INTEGER NOT NULL,
                        updatedAtMs INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE project_files (
                        id TEXT NOT NULL PRIMARY KEY,
                        projectId TEXT NOT NULL,
                        userId TEXT NOT NULL,
                        fileName TEXT NOT NULL,
                        relativePath TEXT NOT NULL,
                        sourceZipName TEXT NOT NULL,
                        fileCategory TEXT NOT NULL,
                        extension TEXT NOT NULL,
                        sizeBytes INTEGER NOT NULL,
                        sha256 TEXT NOT NULL,
                        localPath TEXT NOT NULL,
                        extractionStatus TEXT NOT NULL,
                        analysisStatus TEXT NOT NULL,
                        errorReason TEXT NOT NULL,
                        durationMs INTEGER NOT NULL,
                        audioProcessedMs INTEGER NOT NULL,
                        visualCoveredMs INTEGER NOT NULL,
                        completedSegments INTEGER NOT NULL,
                        failedSegments INTEGER NOT NULL,
                        missingRangesText TEXT NOT NULL,
                        extractedPreview TEXT NOT NULL,
                        createdAtMs INTEGER NOT NULL,
                        updatedAtMs INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO projects VALUES (
                        'legacy_1', 'u1', 'Old Course', 'COMPLETED', 'Done',
                        1, 1, 2, 2, 2, 0, 0, 2048, 0, 0, 0, '', '', 'Old overview', 'Old summary', '["old.zip"]', 100, 200
                    )
                    """.trimIndent()
                )
            }

            override fun onUpgrade(db: androidx.sqlite.db.SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
        }

        val helper = androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory().create(
            androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(callback)
                .build()
        )
        val sqliteDb = helper.writableDatabase
        com.example.data.local.AppRoomDatabase.MIGRATION_1_2.migrate(sqliteDb)

        sqliteDb.query("SELECT id, name, overview5MinBn, transcriptCoveragePct FROM projects WHERE id = 'legacy_1'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("Old Course", c.getString(1))
            assertEquals("", c.getString(2))
            assertEquals(0, c.getInt(3))
        }
        val expectedTables = listOf(
            "file_fingerprint_cache",
            "exclusion_audit",
            "media_chunk_checkpoints",
            "generated_artifacts",
            "study_plan_tasks"
        )
        for (tbl in expectedTables) {
            sqliteDb.query("SELECT name FROM sqlite_master WHERE type='table' AND name='$tbl'").use { c ->
                assertTrue("Missing migrated table $tbl", c.moveToFirst())
            }
        }
        helper.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun `upgraded repository, exports, checkpoints, fingerprint cache, and gamification preferences work end to end`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = androidx.room.Room.inMemoryDatabaseBuilder(
            context,
            com.example.data.local.AppRoomDatabase::class.java
        ).allowMainThreadQueries().build()

        try {
            val repo = com.example.data.LocalProjectRepository(db.learningDao(), context)
            repo.createProject("u1", "proj_v2", "AI Course", listOf("ai.zip"), 4096L)

            repo.saveFingerprintCache(
                com.example.data.local.FileFingerprintCacheEntity(
                    cacheKey = "abc123:2",
                    sha256 = "abc123",
                    processingVersion = 2,
                    fileCategory = "DOCUMENT",
                    extractedPreview = "Cached summary",
                    durationMs = 0L,
                    transcriptJson = "[]",
                    sceneJson = "[]",
                    updatedAtMs = 1000L
                )
            )
            val cached = repo.getFingerprintCache("abc123", 2)
            assertEquals("Cached summary", cached?.extractedPreview)

            val audit = com.example.model.ExclusionAuditRecord(
                id = "aud_1",
                projectId = "proj_v2",
                fileId = "f_junk",
                fileName = ".DS_Store",
                fileCategory = "UNSUPPORTED",
                sizeBytes = 4096L,
                decision = com.example.model.CleanerDecision.EXCLUDE_FROM_ANALYSIS.name,
                reason = "macOS system junk"
            )
            repo.addExclusionAudit(audit)
            assertEquals(1, repo.getExclusionAuditOnce("proj_v2").size)

            repo.upsertChunkCheckpoint(
                com.example.model.MediaChunkCheckpoint(
                    id = "cp_0",
                    projectId = "proj_v2",
                    fileId = "vid_1",
                    segmentIndex = 0,
                    startMs = 0L,
                    endMs = 240_000L,
                    status = "COMPLETED",
                    audioDone = true,
                    visualFramesSampled = 8
                )
            )
            assertEquals(1, repo.getChunkCheckpointsOnce("proj_v2", "vid_1").size)

            val art = com.example.model.GeneratedArtifactItem(
                id = "art_1",
                projectId = "proj_v2",
                artifactType = com.example.model.ArtifactType.PODCAST_SCRIPT.name,
                title = "Course Podcast",
                contentText = "বাংলায় পডকাস্ট স্ক্রিপ্ট।"
            )
            repo.saveGeneratedArtifact(art)
            val loadedArtifacts = repo.getArtifactsOnce("proj_v2")
            assertEquals(1, loadedArtifacts.size)
            assertEquals("বাংলায় পডকাস্ট স্ক্রিপ্ট।", loadedArtifacts.first().contentText)

            repo.replaceStudyPlanTasks(
                "proj_v2",
                listOf(
                    com.example.model.StudyPlanTask(
                        id = "sp_1",
                        projectId = "proj_v2",
                        dayNumber = 1,
                        titleBn = "অধ্যায় ১ পড়ুন",
                        focusTopic = "Basics",
                        estimatedMinutes = 25
                    )
                )
            )
            repo.toggleStudyPlanTask("sp_1", true)

            val exportEngine = ExportEngine(context)
            val proj = LearningProject(
                id = "proj_v2",
                name = "AI Course",
                visualSampledFramesCount = 24,
                cachedHits = 1,
                duplicateFiles = 1,
                excludedFiles = 1,
                savedBytesByCleaner = 4096L,
                transcriptCoveragePct = 100
            )
            val auditCsv = exportEngine.generateExport(
                ExportType.EXCLUSION_AUDIT_CSV, proj, emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(),
                exclusionAudits = listOf(audit)
            )
            assertTrue(auditCsv.isSuccess)
            assertTrue(auditCsv.getOrThrow().readText().contains("macOS system junk"))

            val notesTxt = exportEngine.generateExport(
                ExportType.ARTIFACTS_NOTES_TXT, proj, emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(),
                artifacts = loadedArtifacts
            )
            assertTrue(notesTxt.isSuccess)
            assertTrue(notesTxt.getOrThrow().readText().contains("বাংলায় পডকাস্ট স্ক্রিপ্ট"))

            val covJson = exportEngine.generateExport(
                ExportType.COVERAGE_REPORT_JSON, proj, emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList()
            )
            assertTrue(covJson.isSuccess)
            assertTrue(covJson.getOrThrow().readText().contains("\"visualSampledFramesCount\": 24"))

            val prefs = com.example.data.UserPreferencesStore(context)
            prefs.setLearningSpeed(com.example.model.LearningSpeed.FAST)
            prefs.recordLearningActivity(xpDelta = 25, lessonMasteredDelta = 1, quizCorrectDelta = 1)
        } finally {
            db.close()
        }
    }
}


