package com.example.processing

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.StatFs
import com.example.model.CleanerDecision
import com.example.model.ExtractionStatus
import com.example.model.FileCategory
import com.example.model.ProjectFileRecord
import com.example.model.SelectedZipItem
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipInputStream

data class ZipExtractionConfig(
    val maxNestedDepth: Int = 3,
    val maxEntriesPerArchive: Int = 15_000,
    val maxTotalExtractedBytes: Long = 12L * 1024L * 1024L * 1024L, // Supports 10-12 GB combined workloads bounded by disk free space
    val maxCompressionRatio: Double = 150.0
)

data class ZipExtractionSummary(
    val totalZips: Int,
    val extractedZips: Int,
    val failedZips: Int,
    val zipErrors: List<String>,
    val discoveredFiles: List<ProjectFileRecord>
)

object FileTypeClassifier {
    private val videoExts = setOf("mp4", "mov", "mkv", "webm", "avi", "m4v", "3gp", "mpeg", "mpg")
    private val docExts = setOf("pdf", "docx", "doc", "txt", "rtf", "pptx", "xlsx", "csv", "md")
    private val imageExts = setOf("jpg", "jpeg", "png", "webp", "gif")
    private val audioExts = setOf("mp3", "wav", "m4a", "aac", "ogg", "flac")
    private val subtitleExts = setOf("srt", "vtt", "ass", "ssa")

    fun classify(fileName: String): Pair<FileCategory, String> {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        val category = when {
            ext in videoExts -> FileCategory.VIDEO
            ext in docExts -> FileCategory.DOCUMENT
            ext in imageExts -> FileCategory.IMAGE
            ext in audioExts -> FileCategory.AUDIO
            ext in subtitleExts -> FileCategory.SUBTITLE
            ext == "zip" -> FileCategory.ARCHIVE
            else -> FileCategory.UNSUPPORTED
        }
        return category to ext
    }
}

class ZipExtractionEngine(private val context: Context) {

    fun availableStorageBytes(): Long {
        return try {
            val stat = StatFs(context.filesDir.absolutePath)
            stat.availableBytes
        } catch (_: Exception) {
            4L * 1024L * 1024L * 1024L
        }
    }

    /**
     * Streams multiple user-selected ZIP archives from SAF URIs without modifying or deleting the original ZIP files.
     */
    suspend fun extractAll(
        projectId: String,
        userId: String,
        zips: List<SelectedZipItem>,
        config: ZipExtractionConfig = ZipExtractionConfig(),
        onProgress: suspend (zipIndex: Int, zipTotal: Int, message: String) -> Unit
    ): ZipExtractionSummary {
        val projectRoot = File(context.filesDir, "projects/$projectId/extracted").apply { mkdirs() }
        val effectiveBudgetBytes = minOf(
            config.maxTotalExtractedBytes,
            (availableStorageBytes() * 0.85).toLong().coerceAtLeast(64L * 1024L * 1024L)
        )
        val seenHashes = mutableMapOf<String, String>()
        val records = mutableListOf<ProjectFileRecord>()
        var extractedZips = 0
        var failedZips = 0
        val zipErrors = mutableListOf<String>()
        var cumulativeBytes = 0L

        for ((idx, zipItem) in zips.withIndex()) {
            currentCoroutineContext().ensureActive()
            onProgress(idx + 1, zips.size, zipItem.displayName)
            val uri = Uri.parse(zipItem.uriString)
            // Persist read-only reference safely if supported; original ZIP file is NEVER written or deleted
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            val zipSubDir = File(projectRoot, "zip_${idx + 1}_${sanitizeSegment(zipItem.displayName.removeSuffix(".zip"))}")
                .apply { mkdirs() }

            val result = runCatching {
                context.contentResolver.openInputStream(uri)?.use { raw ->
                    extractStream(
                        inputStream = raw,
                        sourceZipName = zipItem.displayName,
                        destRoot = zipSubDir,
                        userId = userId,
                        depth = 0,
                        config = config,
                        effectiveBudgetBytes = effectiveBudgetBytes,
                        seenHashes = seenHashes,
                        records = records,
                        getCumulativeBytes = { cumulativeBytes },
                        addCumulativeBytes = { delta -> cumulativeBytes += delta }
                    )
                } ?: throw IllegalStateException("Cannot open URI stream for ${zipItem.displayName}")
            }

            if (result.isSuccess) {
                extractedZips++
            } else {
                failedZips++
                val err = result.exceptionOrNull()
                val reason = classifyZipError(err)
                zipErrors.add("${zipItem.displayName}: $reason")
                records.add(
                    ProjectFileRecord(
                        id = newFileId(),
                        userId = userId,
                        fileName = zipItem.displayName,
                        relativePath = zipItem.displayName,
                        sourceZipName = zipItem.displayName,
                        fileCategory = FileCategory.ARCHIVE.name,
                        extension = "zip",
                        sizeBytes = zipItem.sizeBytes,
                        extractionStatus = if (reason.contains("encrypted", ignoreCase = true) ||
                            reason.contains("password", ignoreCase = true)
                        ) ExtractionStatus.ENCRYPTED.name else ExtractionStatus.CORRUPTED.name,
                        analysisStatus = "FAILED",
                        cleanerSuggestedExclude = true,
                        cleanerReason = reason,
                        cleanerDecision = CleanerDecision.EXCLUDE_FROM_ANALYSIS.name,
                        errorReason = reason
                    )
                )
            }
        }

        return ZipExtractionSummary(
            totalZips = zips.size,
            extractedZips = extractedZips,
            failedZips = failedZips,
            zipErrors = zipErrors,
            discoveredFiles = records
        )
    }

    /**
     * Direct File-based multi-ZIP extraction helper (used in tests and local archive pipelines).
     * Never deletes or modifies [zipFiles].
     */
    suspend fun extractZipFiles(
        projectId: String,
        userId: String,
        zipFiles: List<File>,
        config: ZipExtractionConfig = ZipExtractionConfig()
    ): ZipExtractionSummary {
        val projectRoot = File(context.filesDir, "projects/$projectId/extracted").apply { mkdirs() }
        val effectiveBudgetBytes = minOf(
            config.maxTotalExtractedBytes,
            (availableStorageBytes() * 0.85).toLong().coerceAtLeast(64L * 1024L * 1024L)
        )
        val seenHashes = mutableMapOf<String, String>()
        val records = mutableListOf<ProjectFileRecord>()
        var extractedZips = 0
        var failedZips = 0
        val zipErrors = mutableListOf<String>()
        var cumulativeBytes = 0L

        for ((idx, zipFile) in zipFiles.withIndex()) {
            currentCoroutineContext().ensureActive()
            val zipSubDir = File(projectRoot, "zip_${idx + 1}_${sanitizeSegment(zipFile.nameWithoutExtension)}")
                .apply { mkdirs() }

            val result = runCatching {
                FileInputStream(zipFile).use { fis ->
                    extractStream(
                        inputStream = fis,
                        sourceZipName = zipFile.name,
                        destRoot = zipSubDir,
                        userId = userId,
                        depth = 0,
                        config = config,
                        effectiveBudgetBytes = effectiveBudgetBytes,
                        seenHashes = seenHashes,
                        records = records,
                        getCumulativeBytes = { cumulativeBytes },
                        addCumulativeBytes = { delta -> cumulativeBytes += delta }
                    )
                }
            }

            if (result.isSuccess) {
                extractedZips++
            } else {
                failedZips++
                val reason = classifyZipError(result.exceptionOrNull())
                zipErrors.add("${zipFile.name}: $reason")
                records.add(
                    ProjectFileRecord(
                        id = newFileId(),
                        userId = userId,
                        fileName = zipFile.name,
                        relativePath = zipFile.name,
                        sourceZipName = zipFile.name,
                        fileCategory = FileCategory.ARCHIVE.name,
                        extension = "zip",
                        sizeBytes = zipFile.length(),
                        extractionStatus = if (reason.contains("encrypted", ignoreCase = true) ||
                            reason.contains("password", ignoreCase = true)
                        ) ExtractionStatus.ENCRYPTED.name else ExtractionStatus.CORRUPTED.name,
                        analysisStatus = "FAILED",
                        cleanerSuggestedExclude = true,
                        cleanerReason = reason,
                        cleanerDecision = CleanerDecision.EXCLUDE_FROM_ANALYSIS.name,
                        errorReason = reason
                    )
                )
            }
        }
        return ZipExtractionSummary(
            totalZips = zipFiles.size,
            extractedZips = extractedZips,
            failedZips = failedZips,
            zipErrors = zipErrors,
            discoveredFiles = records
        )
    }

    /**
     * Smart Storage Optimizer: deletes ONLY temporary audio chunk scratch files inside cacheDir,
     * never touching original user ZIP files or active project outputs.
     */
    fun cleanupScratchFiles(): Long {
        var freed = 0L
        context.cacheDir.listFiles()?.forEach { file ->
            if (file.isFile && (file.name.startsWith("seg_") && file.name.endsWith(".m4a"))) {
                val len = file.length()
                if (file.delete()) freed += len
            }
        }
        return freed
    }

    private suspend fun extractStream(
        inputStream: InputStream,
        sourceZipName: String,
        destRoot: File,
        userId: String,
        depth: Int,
        config: ZipExtractionConfig,
        effectiveBudgetBytes: Long,
        seenHashes: MutableMap<String, String>,
        records: MutableList<ProjectFileRecord>,
        getCumulativeBytes: () -> Long,
        addCumulativeBytes: (Long) -> Unit
    ) {
        val canonicalRoot = destRoot.canonicalPath
        val zis = ZipInputStream(BufferedInputStream(inputStream, 64 * 1024))
        var sawAnyZipEntry = false
        var entryCount = 0
        val buffer = ByteArray(64 * 1024)

        while (true) {
            currentCoroutineContext().ensureActive()
            val entry: ZipEntry = try {
                zis.nextEntry ?: break
            } catch (ze: ZipException) {
                throw ze
            }
            sawAnyZipEntry = true

            if (entry.isDirectory) {
                zis.closeEntry()
                continue
            }

            entryCount++
            if (entryCount > config.maxEntriesPerArchive) {
                throw ZipException("ZIP entry limit exceeded (${config.maxEntriesPerArchive}) — possible ZIP bomb.")
            }

            val cleanRelPath = entry.name.replace('\\', '/').trimStart('/')
            if (cleanRelPath.isBlank()) {
                zis.closeEntry()
                continue
            }
            val fileName = cleanRelPath.substringAfterLast('/')
            val (category, ext) = FileTypeClassifier.classify(fileName)
            val targetFile = File(destRoot, cleanRelPath)
            val canonicalTarget = targetFile.canonicalPath

            if (!canonicalTarget.startsWith(canonicalRoot + File.separator)) {
                records.add(
                    ProjectFileRecord(
                        id = newFileId(),
                        userId = userId,
                        fileName = fileName,
                        relativePath = cleanRelPath,
                        sourceZipName = sourceZipName,
                        fileCategory = category.name,
                        extension = ext,
                        sizeBytes = entry.size.coerceAtLeast(0L),
                        extractionStatus = ExtractionStatus.UNSAFE_PATH.name,
                        analysisStatus = "FAILED",
                        cleanerSuggestedExclude = true,
                        cleanerReason = "নিরাপত্তা ঝুঁকি: অবৈধ পাথ (${entry.name})",
                        cleanerDecision = CleanerDecision.EXCLUDE_FROM_ANALYSIS.name,
                        errorReason = "Blocked unsafe path traversal entry: ${entry.name}"
                    )
                )
                zis.closeEntry()
                continue
            }

            if (entry.compressedSize > 0 && entry.size > 20L * 1024L * 1024L) {
                val ratio = entry.size.toDouble() / entry.compressedSize.toDouble()
                if (ratio > config.maxCompressionRatio) {
                    records.add(
                        ProjectFileRecord(
                            id = newFileId(),
                            userId = userId,
                            fileName = fileName,
                            relativePath = cleanRelPath,
                            sourceZipName = sourceZipName,
                            fileCategory = category.name,
                            extension = ext,
                            sizeBytes = entry.size,
                            extractionStatus = ExtractionStatus.SKIPPED_LIMIT.name,
                            analysisStatus = "FAILED",
                            cleanerSuggestedExclude = true,
                            cleanerReason = "সন্দেহজনক ZIP অনুপাত (${ratio.toInt()}x)",
                            cleanerDecision = CleanerDecision.EXCLUDE_FROM_ANALYSIS.name,
                            errorReason = "Suspicious compression ratio (${ratio.toInt()}x) blocked for safety."
                        )
                    )
                    zis.closeEntry()
                    continue
                }
            }

            targetFile.parentFile?.mkdirs()
            val digest = MessageDigest.getInstance("SHA-256")
            var writtenBytes = 0L
            var bombAborted = false
            var entryError: String? = null
            var isEncrypted = false

            try {
                FileOutputStream(targetFile).use { fos ->
                    while (true) {
                        val read = zis.read(buffer)
                        if (read == -1) break
                        writtenBytes += read
                        if (getCumulativeBytes() + writtenBytes > effectiveBudgetBytes) {
                            bombAborted = true
                            entryError = "Storage / extraction size limit reached (${effectiveBudgetBytes / (1024 * 1024)} MB)."
                            break
                        }
                        if (entry.compressedSize > 0 && writtenBytes > 25L * 1024L * 1024L) {
                            val liveRatio = writtenBytes.toDouble() / entry.compressedSize.toDouble()
                            if (liveRatio > config.maxCompressionRatio) {
                                bombAborted = true
                                entryError = "ZIP bomb protection triggered (expanded > ${config.maxCompressionRatio.toInt()}x)."
                                break
                            }
                        }
                        fos.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                    }
                }
            } catch (ze: ZipException) {
                val msg = ze.message.orEmpty()
                if (msg.contains("encrypted", ignoreCase = true) || msg.contains("password", ignoreCase = true)) {
                    isEncrypted = true
                    entryError = "Password-protected / encrypted ZIP entry."
                } else {
                    entryError = "Corrupted ZIP entry: $msg"
                }
            } catch (e: Exception) {
                entryError = e.localizedMessage ?: "Extraction failed"
            }

            if (bombAborted || entryError != null) {
                targetFile.delete()
                records.add(
                    ProjectFileRecord(
                        id = newFileId(),
                        userId = userId,
                        fileName = fileName,
                        relativePath = cleanRelPath,
                        sourceZipName = sourceZipName,
                        fileCategory = category.name,
                        extension = ext,
                        sizeBytes = writtenBytes,
                        extractionStatus = when {
                            isEncrypted -> ExtractionStatus.ENCRYPTED.name
                            bombAborted -> ExtractionStatus.SKIPPED_LIMIT.name
                            else -> ExtractionStatus.CORRUPTED.name
                        },
                        analysisStatus = "FAILED",
                        cleanerSuggestedExclude = true,
                        cleanerReason = entryError ?: "Corrupted entry",
                        cleanerDecision = CleanerDecision.EXCLUDE_FROM_ANALYSIS.name,
                        errorReason = entryError ?: "Extraction aborted"
                    )
                )
                zis.closeEntry()
                continue
            }

            addCumulativeBytes(writtenBytes)
            val shaHex = digest.digest().joinToString("") { "%02x".format(it) }
            val duplicateOf = seenHashes[shaHex]
            if (duplicateOf != null && category != FileCategory.ARCHIVE) {
                targetFile.delete()
                records.add(
                    ProjectFileRecord(
                        id = newFileId(),
                        userId = userId,
                        fileName = fileName,
                        relativePath = cleanRelPath,
                        sourceZipName = sourceZipName,
                        fileCategory = category.name,
                        extension = ext,
                        sizeBytes = writtenBytes,
                        sha256 = shaHex,
                        extractionStatus = ExtractionStatus.DUPLICATE.name,
                        analysisStatus = "EXCLUDED_BY_USER",
                        cleanerSuggestedExclude = true,
                        cleanerReason = "হুবহু ডুপ্লিকেট ফাইল (SHA-256 মিল: $duplicateOf)",
                        cleanerDecision = CleanerDecision.PENDING_REVIEW.name,
                        isDuplicate = true,
                        duplicateOfPath = duplicateOf,
                        errorReason = "Duplicate of $duplicateOf"
                    )
                )
                zis.closeEntry()
                continue
            }
            if (category != FileCategory.ARCHIVE) {
                seenHashes[shaHex] = cleanRelPath
            }

            // Nested ZIP handling
            if (category == FileCategory.ARCHIVE) {
                if (depth >= config.maxNestedDepth) {
                    records.add(
                        ProjectFileRecord(
                            id = newFileId(),
                            userId = userId,
                            fileName = fileName,
                            relativePath = cleanRelPath,
                            sourceZipName = sourceZipName,
                            fileCategory = category.name,
                            extension = ext,
                            sizeBytes = writtenBytes,
                            sha256 = shaHex,
                            localPath = targetFile.absolutePath,
                            extractionStatus = ExtractionStatus.SKIPPED_LIMIT.name,
                            analysisStatus = "FAILED",
                            cleanerSuggestedExclude = true,
                            cleanerReason = "নেস্টেড ZIP সীমা (${config.maxNestedDepth}) অতিক্রম করেছে",
                            cleanerDecision = CleanerDecision.EXCLUDE_FROM_ANALYSIS.name,
                            errorReason = "Nested ZIP depth limit (${config.maxNestedDepth}) reached."
                        )
                    )
                } else {
                    val nestedDir = File(targetFile.parentFile, "${sanitizeSegment(fileName)}_nested")
                        .apply { mkdirs() }
                    val nestedResult = runCatching {
                        FileInputStream(targetFile).use { fis ->
                            extractStream(
                                inputStream = fis,
                                sourceZipName = "$sourceZipName -> $cleanRelPath",
                                destRoot = nestedDir,
                                userId = userId,
                                depth = depth + 1,
                                config = config,
                                effectiveBudgetBytes = effectiveBudgetBytes,
                                seenHashes = seenHashes,
                                records = records,
                                getCumulativeBytes = getCumulativeBytes,
                                addCumulativeBytes = addCumulativeBytes
                            )
                        }
                    }
                    // Delete extracted copy of nested archive file once unpacked to save local scratch space
                    targetFile.delete()
                    if (nestedResult.isSuccess) {
                        records.add(
                            ProjectFileRecord(
                                id = newFileId(),
                                userId = userId,
                                fileName = fileName,
                                relativePath = cleanRelPath,
                                sourceZipName = sourceZipName,
                                fileCategory = category.name,
                                extension = ext,
                                sizeBytes = writtenBytes,
                                sha256 = shaHex,
                                localPath = nestedDir.absolutePath,
                                extractionStatus = ExtractionStatus.EXTRACTED.name,
                                analysisStatus = "COMPLETED"
                            )
                        )
                    } else {
                        val reason = classifyZipError(nestedResult.exceptionOrNull())
                        records.add(
                            ProjectFileRecord(
                                id = newFileId(),
                                userId = userId,
                                fileName = fileName,
                                relativePath = cleanRelPath,
                                sourceZipName = sourceZipName,
                                fileCategory = category.name,
                                extension = ext,
                                sizeBytes = writtenBytes,
                                sha256 = shaHex,
                                localPath = nestedDir.absolutePath,
                                extractionStatus = if (reason.contains("encrypted", true)) {
                                    ExtractionStatus.ENCRYPTED.name
                                } else {
                                    ExtractionStatus.CORRUPTED.name
                                },
                                analysisStatus = "FAILED",
                                cleanerSuggestedExclude = true,
                                cleanerReason = reason,
                                cleanerDecision = CleanerDecision.EXCLUDE_FROM_ANALYSIS.name,
                                errorReason = reason
                            )
                        )
                    }
                }
                zis.closeEntry()
                continue
            }

            records.add(
                ProjectFileRecord(
                    id = newFileId(),
                    userId = userId,
                    fileName = fileName,
                    relativePath = cleanRelPath,
                    sourceZipName = sourceZipName,
                    fileCategory = category.name,
                    extension = ext,
                    sizeBytes = writtenBytes,
                    sha256 = shaHex,
                    localPath = targetFile.absolutePath,
                    extractionStatus = ExtractionStatus.EXTRACTED.name,
                    analysisStatus = if (category == FileCategory.UNSUPPORTED) "UNSUPPORTED" else "PENDING",
                    errorReason = if (category == FileCategory.UNSUPPORTED) {
                        "Unsupported file type: .$ext"
                    } else ""
                )
            )
            zis.closeEntry()
        }
        if (!sawAnyZipEntry) {
            throw ZipException("Corrupted or invalid ZIP archive (no ZIP entries found).")
        }
    }

    private fun classifyZipError(err: Throwable?): String {
        val msg = err?.message.orEmpty()
        return when {
            msg.contains("encrypted", ignoreCase = true) || msg.contains("password", ignoreCase = true) ->
                "Encrypted or password-protected ZIP archive."
            err is ZipException -> "Corrupted or invalid ZIP archive: $msg"
            else -> msg.ifBlank { "Failed to extract ZIP archive." }
        }
    }

    private fun newFileId(): String =
        "file_${UUID.randomUUID().toString().replace("-", "").take(16)}"

    private fun sanitizeSegment(raw: String): String =
        raw.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(40).ifBlank { "archive" }
}
