package com.example

import com.example.model.AppLanguage
import com.example.model.FileCategory
import com.example.processing.DocumentAndSubtitleParser
import com.example.processing.FileTypeClassifier
import com.example.processing.formatTimeMs
import com.example.ui.i18n.stringsFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ExampleUnitTest {

    @Test
    fun `localization defaults to bengali and switches to english`() {
        val bn = stringsFor(AppLanguage.BN)
        val en = stringsFor(AppLanguage.EN)
        assertTrue(bn.uploadZipButton.contains("ZIP"))
        assertEquals("Upload ZIP Files", en.uploadZipButton)
    }

    @Test
    fun `file classifier categorizes video docs audio image subtitle and unsupported`() {
        assertEquals(FileCategory.VIDEO, FileTypeClassifier.classify("lecture.mkv").first)
        assertEquals(FileCategory.DOCUMENT, FileTypeClassifier.classify("notes.pptx").first)
        assertEquals(FileCategory.AUDIO, FileTypeClassifier.classify("voice.flac").first)
        assertEquals(FileCategory.IMAGE, FileTypeClassifier.classify("diagram.png").first)
        assertEquals(FileCategory.SUBTITLE, FileTypeClassifier.classify("captions.vtt").first)
        assertEquals(FileCategory.UNSUPPORTED, FileTypeClassifier.classify("binary.exe").first)
    }

    @Test
    fun `timestamp formatting handles multi-hour durations cleanly`() {
        assertEquals("00:00", formatTimeMs(0L))
        assertEquals("10:00:00", formatTimeMs(10L * 3600_000L))
        assertEquals("12:34:56", formatTimeMs(((12L * 3600L) + (34L * 60L) + 56L) * 1000L))
    }

    @Test
    fun `txt csv rtf and subtitle parsers work on pure jvm`() {
        val dir = Files.createTempDirectory("superlearning_jvm_test").toFile()
        try {
            val csv = File(dir, "data.csv")
            csv.writeText("Topic,Score\nOptics,95\n")
            val parsedCsv = DocumentAndSubtitleParser.parseDocument(csv, "csv")
            assertTrue(parsedCsv.extractedText.contains("Optics"))

            val rtf = File(dir, "notes.rtf")
            rtf.writeText("""{\rtf1\ansi {\b Hello Physics}\par Second line}""")
            val parsedRtf = DocumentAndSubtitleParser.parseDocument(rtf, "rtf")
            assertTrue(parsedRtf.extractedText.contains("Hello Physics"))

            val srt = File(dir, "sub.srt")
            srt.writeText("1\n00:01:02,000 --> 00:01:08,500\nEnergy conservation\n")
            val cues = DocumentAndSubtitleParser.parseSubtitles(srt, "srt", "u1", "f1", "sub.srt")
            assertEquals(1, cues.size)
            assertEquals(62_000L, cues.first().startMs)
            assertEquals("Energy conservation", cues.first().textOriginal)

            val ass = File(dir, "sub.ass")
            ass.writeText("Dialogue: 0,0:00:10.00,0:00:15.50,Default,Teacher,0,0,0,,Quantum state\n")
            val assCues = DocumentAndSubtitleParser.parseSubtitles(ass, "ass", "u1", "f2", "sub.ass")
            assertEquals(1, assCues.size)
            assertEquals("Teacher", assCues.first().speaker)
            assertEquals("Quantum state", assCues.first().textOriginal)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `file intelligence engine detects cleaner junk, duplicates, course modules, dependencies, and ask all files snippets`() {
        val files = listOf(
            com.example.model.ProjectFileRecord(
                id = "f1",
                fileName = "lesson1.mp4",
                relativePath = "Physics_Course/Module_01/lesson1.mp4",
                fileCategory = FileCategory.VIDEO.name,
                extension = "mp4",
                sizeBytes = 5_000_000L,
                extractionStatus = com.example.model.ExtractionStatus.EXTRACTED.name
            ),
            com.example.model.ProjectFileRecord(
                id = "f2",
                fileName = "lesson1.srt",
                relativePath = "Physics_Course/Module_01/lesson1.srt",
                fileCategory = FileCategory.SUBTITLE.name,
                extension = "srt",
                sizeBytes = 4_000L,
                extractionStatus = com.example.model.ExtractionStatus.EXTRACTED.name,
                extractedPreview = "Newton second law force equals mass times acceleration"
            ),
            com.example.model.ProjectFileRecord(
                id = "f3",
                fileName = ".DS_Store",
                relativePath = "__MACOSX/Physics_Course/._lesson1.mp4",
                fileCategory = FileCategory.UNSUPPORTED.name,
                extension = "ds_store",
                sizeBytes = 6_144L,
                extractionStatus = com.example.model.ExtractionStatus.EXTRACTED.name
            ),
            com.example.model.ProjectFileRecord(
                id = "f4",
                fileName = "lesson1_copy.mp4",
                relativePath = "Physics_Course/Backup/lesson1_copy.mp4",
                fileCategory = FileCategory.VIDEO.name,
                extension = "mp4",
                sizeBytes = 5_000_000L,
                extractionStatus = com.example.model.ExtractionStatus.DUPLICATE.name,
                isDuplicate = true,
                duplicateOfPath = "Physics_Course/Module_01/lesson1.mp4"
            ),
            com.example.model.ProjectFileRecord(
                id = "f5",
                fileName = "empty_note.txt",
                relativePath = "Physics_Course/empty_note.txt",
                fileCategory = FileCategory.DOCUMENT.name,
                extension = "txt",
                sizeBytes = 0L,
                extractionStatus = com.example.model.ExtractionStatus.EXTRACTED.name
            )
        )

        val scan = com.example.processing.FileIntelligenceEngine.scanAndEnrich("Upload1", files)
        assertEquals(3, scan.pendingReviewCount)
        assertEquals(5_006_144L, scan.suggestedSaveBytes)
        assertEquals("Physics Course", scan.courseReport.detectedCourseTitle)
        assertTrue(scan.courseReport.hasMediaAndSubtitles)

        val lesson1 = scan.enrichedFiles.first { it.id == "f1" }
        assertEquals(com.example.model.CleanerDecision.KEEP.name, lesson1.cleanerDecision)
        assertTrue(lesson1.dependencyGroup.contains("lesson1.mp4"))
        assertTrue(lesson1.dependencyGroup.contains("lesson1.srt"))

        val project = com.example.model.LearningProject(id = "p1", name = "Physics Course")
        val transcript = com.example.model.TranscriptSegment(
            id = "t1",
            fileId = "f1",
            fileName = "lesson1.mp4",
            startMs = 12_000L,
            endMs = 24_000L,
            topicHeading = "Newton Law",
            textOriginal = "Force equals mass times acceleration",
            textBengali = "বল সমান ভর গুণ ত্বরণ।",
            available = true
        )
        val snippets = com.example.processing.FileIntelligenceEngine.retrieveRelevantSnippets(
            query = "mass acceleration Newton",
            projectsById = mapOf("p1" to project),
            transcripts = listOf(transcript),
            scenes = emptyList(),
            chapters = emptyList(),
            files = scan.enrichedFiles,
            projectIdByEntityLookup = mapOf("t1" to "p1")
        )
        assertTrue(snippets.isNotEmpty())
        assertTrue(snippets.first().sourceRef.contains("lesson1.mp4"))
        assertEquals("Physics Course", snippets.first().projectName)
    }

    @Test
    fun `secure storage helper falls back gracefully without keystore on pure jvm`() {
        val sample = "গোপন শিক্ষামূলক নোট"
        val encrypted = com.example.data.SecureStorageHelper.encryptString(sample)
        val decrypted = com.example.data.SecureStorageHelper.decryptString(encrypted)
        assertEquals(sample, decrypted)
    }
}

