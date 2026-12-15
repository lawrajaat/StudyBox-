package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.model.FlashcardItem
import com.example.model.KnowledgeChapter
import com.example.model.LearningLesson
import com.example.model.LearningMode
import com.example.model.LearningSpeed
import com.example.model.MasteryStatus
import com.example.model.QuestionType
import com.example.model.QuizQuestionItem
import com.example.model.SceneIndexItem
import com.example.model.StudyPlanTask
import com.example.model.TranscriptSegment
import com.example.model.TutorDifficulty
import com.example.processing.IndexedSnippet
import com.example.processing.TimestampedFrame
import com.example.processing.formatTimeMs
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

private const val TAG = "GeminiLearningEngine"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val IMAGE_GEN_TIMEOUT_MS = 60_000L
private const val MAX_INLINE_MEDIA_BYTES = 18 * 1024 * 1024

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable", "overloaded", "high demand", "resource exhausted",
    "resource_exhausted", "quota", "rate limit", "too many requests", "deadline exceeded"
)

data class GeneratedKnowledgeBookResult(
    val overviewBn: String,
    val finalSummaryBn: String,
    val chapters: List<KnowledgeChapter>
)

data class GeneratedLessonsAndCards(
    val lessons: List<LearningLesson>,
    val flashcards: List<FlashcardItem>
)

data class VideoSegmentAiResult(
    val transcripts: List<TranscriptSegment>,
    val scenes: List<SceneIndexItem>,
    val summaryNote: String
)

class GeminiLearningEngine {

    private fun createTextModel(modelName: String, level: ThinkingLevel, maxTokens: Int = 4096): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                maxOutputTokens = maxTokens
                thinkingConfig = thinkingConfig { thinkingLevel = level }
            }
        )

    private fun createJsonModel(
        modelName: String,
        level: ThinkingLevel,
        schema: Schema,
        maxTokens: Int = 8192
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        generationConfig = generationConfig {
            responseMimeType = "application/json"
            responseSchema = schema
            maxOutputTokens = maxTokens
            thinkingConfig = thinkingConfig { thinkingLevel = level }
        }
    )

    private val primaryTextModel by lazy {
        createTextModel("gemini-4-hydrogen", ThinkingLevel.LOW, 4096)
    }

    private val fallbackTextModel by lazy {
        createTextModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, 4096)
    }

    private val infographicImageModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-nano-banana-2.1",
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.IMAGE)
            }
        )
    }

    private val mediaSegmentSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "summaryNote" to Schema.string("Concise Bengali summary of this media segment"),
                "transcriptSegments" to Schema.array(
                    Schema.obj(
                        properties = mapOf(
                            "startOffsetSec" to Schema.integer("Offset seconds from segment start"),
                            "endOffsetSec" to Schema.integer("Offset seconds from segment start"),
                            "speaker" to Schema.string("Detected speaker label or Unknown"),
                            "topicHeading" to Schema.string("Short topic heading in Bengali"),
                            "textOriginal" to Schema.string("Exact spoken words in original language"),
                            "textBengali" to Schema.string("Clear simple Bengali translation"),
                            "importantTerms" to Schema.array(Schema.string())
                        )
                    )
                ),
                "scenes" to Schema.array(
                    Schema.obj(
                        properties = mapOf(
                            "startOffsetSec" to Schema.integer(),
                            "endOffsetSec" to Schema.integer(),
                            "title" to Schema.string("Short scene title in Bengali"),
                            "visualDescription" to Schema.string("Objects, actions, diagrams, slides seen"),
                            "spokenExplanation" to Schema.string("How speech connects to visuals in Bengali"),
                            "onScreenText" to Schema.string("Visible on-screen text or OCR"),
                            "keyPoints" to Schema.array(Schema.string())
                        )
                    )
                )
            )
        )
    }

    private val primaryMediaModel by lazy {
        createJsonModel("gemini-4-hydrogen", ThinkingLevel.LOW, mediaSegmentSchema, 8192)
    }
    private val fallbackMediaModel by lazy {
        createJsonModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, mediaSegmentSchema, 8192)
    }

    private val knowledgeBookSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "overviewBn" to Schema.string("Complete topic overview in simple Bengali"),
                "finalSummaryBn" to Schema.string("Comprehensive final summary in simple Bengali"),
                "chapters" to Schema.array(
                    Schema.obj(
                        properties = mapOf(
                            "title" to Schema.string("Chapter title in Bengali"),
                            "explanationBn" to Schema.string("Rich chapter explanation in simple Bengali preserving important details"),
                            "concepts" to Schema.array(Schema.string()),
                            "definitions" to Schema.array(Schema.string()),
                            "keyFacts" to Schema.array(Schema.string()),
                            "examples" to Schema.array(Schema.string()),
                            "stepByStep" to Schema.array(Schema.string()),
                            "formulas" to Schema.array(Schema.string()),
                            "diagramDescriptions" to Schema.array(Schema.string()),
                            "practicalApps" to Schema.array(Schema.string()),
                            "faqs" to Schema.array(Schema.string()),
                            "sourceReferences" to Schema.array(Schema.string()),
                            "epistemicLabel" to Schema.string("Distinguish direct source facts vs AI explanation vs inference")
                        )
                    )
                )
            )
        )
    }

    private val primaryBookModel by lazy {
        createJsonModel("gemini-4-hydrogen", ThinkingLevel.LOW, knowledgeBookSchema, 8192)
    }
    private val fallbackBookModel by lazy {
        createJsonModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, knowledgeBookSchema, 8192)
    }

    private val teachAndCardsSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "lessons" to Schema.array(
                    Schema.obj(
                        properties = mapOf(
                            "priority" to Schema.integer("1 is highest priority"),
                            "mode" to Schema.enumeration(listOf("QUICK", "COMPLETE", "DEEP", "REVISION")),
                            "title" to Schema.string("Lesson title in Bengali"),
                            "explanationBn" to Schema.string("Clear Bengali explanation"),
                            "practicalExample" to Schema.string("Practical real-world example in Bengali"),
                            "essentialFacts" to Schema.array(Schema.string()),
                            "checkQuestion" to Schema.string("Short check question in Bengali"),
                            "checkAnswer" to Schema.string("Direct answer in Bengali"),
                            "mnemonic" to Schema.string("Memory mnemonic in Bengali"),
                            "feynmanPrompt" to Schema.string("Feynman self-explanation prompt in Bengali"),
                            "storyHook" to Schema.string("Short memorable story association in Bengali"),
                            "memoryPalaceCue" to Schema.string("Memory palace spatial cue in Bengali")
                        )
                    )
                ),
                "flashcards" to Schema.array(
                    Schema.obj(
                        properties = mapOf(
                            "topic" to Schema.string(),
                            "front" to Schema.string("Active recall prompt"),
                            "backBn" to Schema.string("Concise Bengali answer"),
                            "sourceRef" to Schema.string()
                        )
                    )
                )
            )
        )
    }

    private val primaryLessonsModel by lazy {
        createJsonModel("gemini-4-hydrogen", ThinkingLevel.LOW, teachAndCardsSchema, 8192)
    }
    private val fallbackLessonsModel by lazy {
        createJsonModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, teachAndCardsSchema, 8192)
    }

    private val quizSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "questions" to Schema.array(
                    Schema.obj(
                        properties = mapOf(
                            "topic" to Schema.string(),
                            "questionType" to Schema.enumeration(
                                listOf("MCQ", "TRUE_FALSE", "SHORT_ANSWER", "FILL_BLANK", "EXPLAIN_OWN_WORDS")
                            ),
                            "question" to Schema.string("Question in simple Bengali"),
                            "options" to Schema.array(Schema.string()),
                            "correctAnswer" to Schema.string(),
                            "explanationBn" to Schema.string("Explanation in simple Bengali")
                        )
                    )
                )
            )
        )
    }

    private val primaryQuizModel by lazy {
        createJsonModel("gemini-4-hydrogen", ThinkingLevel.LOW, quizSchema, 8192)
    }
    private val fallbackQuizModel by lazy {
        createJsonModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, quizSchema, 8192)
    }

    private val studyPlanSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "tasks" to Schema.array(
                    Schema.obj(
                        properties = mapOf(
                            "dayNumber" to Schema.integer("1 to 7"),
                            "titleBn" to Schema.string("Clear Bengali study task title"),
                            "focusTopic" to Schema.string("Focus concept or weak area"),
                            "estimatedMinutes" to Schema.integer("10 to 60")
                        )
                    )
                )
            )
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel = primaryTextModel,
        fallback: GenerativeModel = fallbackTextModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    private suspend fun streamText(model: GenerativeModel, input: Content): String {
        val sb = StringBuilder()
        model.generateContentStream(input).collect { chunk ->
            val delta = chunk.text
            if (!delta.isNullOrEmpty()) sb.append(delta)
        }
        return sb.toString()
    }

    suspend fun generate5MinOverview(projectName: String, initialCorpus: String): String {
        val prompt = content {
            text(
                """
                Create a crisp, practical "5-Minute Course Overview" in simple Bengali for "$projectName" based ONLY on these initial docs/subtitles/file structure.
                Label clearly that video deep-analysis may still be running if applicable, and DO NOT invent unanalyzed content.
                Include:
                1. মূল লক্ষ্য (What this course teaches)
                2. প্রধান টপিকগুলোর রোডম্যাপ (Bullet points)
                3. এখনই শেখা শুরু করার ৩টি মূল সূত্র
                
                Initial content:
                ${initialCorpus.take(12000)}
                """.trimIndent()
            )
        }
        return runWithFallback { model -> streamText(model, prompt) }
    }

    suspend fun analyzeDocumentAndPages(
        fileName: String,
        relativePath: String,
        extractedText: String,
        pageBitmaps: List<Bitmap>
    ): String {
        val promptContent = content {
            text(
                """
                Analyze this uploaded study file accurately without fabricating any unseen details.
                File: $fileName (path: $relativePath)
                Instructions:
                1. Extract all key concepts, definitions, formulas, tables, slide takeaways, and diagrams.
                2. Clearly separate [DIRECT SOURCE] facts from [AI EXPLANATION].
                3. Provide a thorough knowledge summary in simple Bengali, preserving source references (page/slide/sheet numbers).
                
                Extracted text / structure:
                ${extractedText.take(18000)}
                """.trimIndent()
            )
            pageBitmaps.take(8).forEachIndexed { idx, bmp ->
                text("Rendered Page/Slide ${idx + 1}:")
                image(bmp)
            }
        }
        return runWithFallback { model -> streamText(model, promptContent) }
    }

    suspend fun analyzeImage(fileName: String, relativePath: String, bitmap: Bitmap): String {
        val promptContent = content {
            text(
                """
                Perform OCR and visual educational analysis on this image.
                File: $fileName (path: $relativePath)
                1. Transcribe all visible text (OCR) verbatim.
                2. Describe diagrams, charts, tables, formulas, and visual labels.
                3. Explain what this image teaches in simple Bengali, keeping [DIRECT SOURCE] vs [AI EXPLANATION] clear.
                """.trimIndent()
            )
            image(bitmap)
        }
        return runWithFallback { model -> streamText(model, promptContent) }
    }

    suspend fun analyzeMediaSegment(
        userId: String,
        fileId: String,
        fileName: String,
        segmentStartMs: Long,
        segmentEndMs: Long,
        audioFile: File?,
        audioMimeType: String,
        frames: List<TimestampedFrame>
    ): VideoSegmentAiResult {
        val audioBytes = if (audioFile != null && audioFile.exists() && audioFile.length() in 1L..MAX_INLINE_MEDIA_BYTES) {
            audioFile.readBytes()
        } else null

        if (audioBytes == null && frames.isEmpty()) {
            throw IllegalStateException("No audio slice (<=18MB) or video frames extracted for ${formatTimeMs(segmentStartMs)}-${formatTimeMs(segmentEndMs)}.")
        }

        val durationSec = ((segmentEndMs - segmentStartMs) / 1000L).coerceAtLeast(1L)
        val prompt = content {
            text(
                """
                Analyze this media segment strictly based on the attached audio and/or video frames.
                Never invent spoken words or visuals not present in the media.
                File: $fileName
                Segment Window: ${formatTimeMs(segmentStartMs)} to ${formatTimeMs(segmentEndMs)} (duration ${durationSec}s).
                Offsets (startOffsetSec, endOffsetSec) must be relative to 0..$durationSec.
                Provide:
                1. Timestamped transcript segments with speaker label, topic heading in Bengali, original spoken text, simple Bengali translation, and key terms.
                2. Chronological scene entries connecting visible objects, slides, diagrams, on-screen OCR text, and spoken explanation.
                """.trimIndent()
            )
            if (audioBytes != null) {
                inlineData(audioBytes, audioMimeType)
            }
            frames.forEach { frame ->
                val relSec = ((frame.timestampMs - segmentStartMs) / 1000L).coerceAtLeast(0L)
                text("Video frame at +${relSec}s (${formatTimeMs(frame.timestampMs)}):")
                image(frame.bitmap)
            }
        }

        val jsonStr = runWithFallback(primaryMediaModel, fallbackMediaModel) { model ->
            streamText(model, prompt)
        }
        val json = JSONObject(jsonStr)
        val summaryNote = json.optString("summaryNote", "")

        val transcripts = mutableListOf<TranscriptSegment>()
        val tArr = json.optJSONArray("transcriptSegments") ?: JSONArray()
        for (i in 0 until tArr.length()) {
            val obj = tArr.optJSONObject(i) ?: continue
            val startOff = obj.optLong("startOffsetSec", 0L).coerceIn(0L, durationSec)
            val endOff = obj.optLong("endOffsetSec", startOff + 10L).coerceIn(startOff, durationSec)
            val orig = obj.optString("textOriginal", "")
            val bn = obj.optString("textBengali", "")
            if (orig.isBlank() && bn.isBlank()) continue
            transcripts.add(
                TranscriptSegment(
                    userId = userId,
                    fileId = fileId,
                    fileName = fileName,
                    startMs = segmentStartMs + startOff * 1000L,
                    endMs = segmentStartMs + endOff * 1000L,
                    speaker = obj.optString("speaker", ""),
                    topicHeading = obj.optString("topicHeading", ""),
                    textOriginal = orig,
                    textBengali = bn,
                    importantTerms = jsonStringList(obj.optJSONArray("importantTerms")),
                    available = true
                )
            )
        }

        val scenes = mutableListOf<SceneIndexItem>()
        val sArr = json.optJSONArray("scenes") ?: JSONArray()
        for (i in 0 until sArr.length()) {
            val obj = sArr.optJSONObject(i) ?: continue
            val startOff = obj.optLong("startOffsetSec", 0L).coerceIn(0L, durationSec)
            val endOff = obj.optLong("endOffsetSec", startOff + 15L).coerceIn(startOff, durationSec)
            val title = obj.optString("title", "দৃশ্য ${i + 1}")
            scenes.add(
                SceneIndexItem(
                    userId = userId,
                    fileId = fileId,
                    fileName = fileName,
                    startMs = segmentStartMs + startOff * 1000L,
                    endMs = segmentStartMs + endOff * 1000L,
                    title = title,
                    visualDescription = obj.optString("visualDescription", ""),
                    spokenExplanation = obj.optString("spokenExplanation", ""),
                    onScreenText = obj.optString("onScreenText", ""),
                    keyPoints = jsonStringList(obj.optJSONArray("keyPoints")),
                    relatedTranscriptRef = "$fileName @ ${formatTimeMs(segmentStartMs + startOff * 1000L)}"
                )
            )
        }
        return VideoSegmentAiResult(transcripts, scenes, summaryNote)
    }

    suspend fun generateKnowledgeBook(
        userId: String,
        projectName: String,
        corpusSummary: String
    ): GeneratedKnowledgeBookResult {
        val prompt = content {
            text(
                """
                Create a comprehensive, structured Knowledge Book in simple, natural Bengali for project "$projectName".
                Use ONLY the extracted source knowledge below. Do not fabricate facts outside the corpus.
                Preserve important details (concepts, definitions, key facts, examples, step-by-step instructions, formulas, diagram descriptions, practical applications, FAQs, and exact source references).
                Clearly label epistemic certainty (e.g., সরাসরি উৎস থেকে / AI ব্যাখ্যা / অনুমান).
                
                Corpus:
                ${corpusSummary.take(28000)}
                """.trimIndent()
            )
        }
        val jsonStr = runWithFallback(primaryBookModel, fallbackBookModel) { model ->
            streamText(model, prompt)
        }
        val root = JSONObject(jsonStr)
        val overviewBn = root.optString("overviewBn", "")
        val finalSummaryBn = root.optString("finalSummaryBn", "")
        val chaptersArr = root.optJSONArray("chapters") ?: JSONArray()
        val chapters = mutableListOf<KnowledgeChapter>()
        for (i in 0 until chaptersArr.length()) {
            val obj = chaptersArr.optJSONObject(i) ?: continue
            chapters.add(
                KnowledgeChapter(
                    userId = userId,
                    orderIndex = i.toLong(),
                    title = obj.optString("title", "অধ্যায় ${i + 1}"),
                    explanationBn = obj.optString("explanationBn", ""),
                    concepts = jsonStringList(obj.optJSONArray("concepts")),
                    definitions = jsonStringList(obj.optJSONArray("definitions")),
                    keyFacts = jsonStringList(obj.optJSONArray("keyFacts")),
                    examples = jsonStringList(obj.optJSONArray("examples")),
                    stepByStep = jsonStringList(obj.optJSONArray("stepByStep")),
                    formulas = jsonStringList(obj.optJSONArray("formulas")),
                    diagramDescriptions = jsonStringList(obj.optJSONArray("diagramDescriptions")),
                    practicalApps = jsonStringList(obj.optJSONArray("practicalApps")),
                    faqs = jsonStringList(obj.optJSONArray("faqs")),
                    sourceReferences = jsonStringList(obj.optJSONArray("sourceReferences")),
                    epistemicLabel = obj.optString("epistemicLabel", "সরাসরি উৎস + সহজ বাংলা ব্যাখ্যা")
                )
            )
        }
        return GeneratedKnowledgeBookResult(overviewBn, finalSummaryBn, chapters)
    }

    suspend fun generateLessonsAndFlashcards(
        userId: String,
        projectName: String,
        corpusSummary: String
    ): GeneratedLessonsAndCards {
        val prompt = content {
            text(
                """
                Create prioritized "Teach Me Fast" lessons AND spaced-repetition flashcards in simple Bengali from "$projectName".
                Include lessons across modes: QUICK, COMPLETE, DEEP, and REVISION.
                Each lesson must include: practical example, essential facts, short check question & answer, mnemonic, Feynman explanation prompt, story hook, and memory palace spatial cue.
                Do not invent unsupported claims.
                
                Source knowledge:
                ${corpusSummary.take(26000)}
                """.trimIndent()
            )
        }
        val jsonStr = runWithFallback(primaryLessonsModel, fallbackLessonsModel) { model ->
            streamText(model, prompt)
        }
        val root = JSONObject(jsonStr)
        val lessonsArr = root.optJSONArray("lessons") ?: JSONArray()
        val lessons = mutableListOf<LearningLesson>()
        for (i in 0 until lessonsArr.length()) {
            val obj = lessonsArr.optJSONObject(i) ?: continue
            val modeRaw = obj.optString("mode", "QUICK")
            val validMode = LearningMode.entries.firstOrNull { it.name == modeRaw }?.name ?: LearningMode.QUICK.name
            lessons.add(
                LearningLesson(
                    userId = userId,
                    orderIndex = i.toLong(),
                    priority = obj.optLong("priority", (i + 1).toLong()).coerceIn(1L, 10L),
                    mode = validMode,
                    title = obj.optString("title", "পাঠ ${i + 1}"),
                    explanationBn = obj.optString("explanationBn", ""),
                    practicalExample = obj.optString("practicalExample", ""),
                    essentialFacts = jsonStringList(obj.optJSONArray("essentialFacts")),
                    checkQuestion = obj.optString("checkQuestion", ""),
                    checkAnswer = obj.optString("checkAnswer", ""),
                    mnemonic = obj.optString("mnemonic", ""),
                    feynmanPrompt = obj.optString("feynmanPrompt", ""),
                    storyHook = obj.optString("storyHook", ""),
                    memoryPalaceCue = obj.optString("memoryPalaceCue", ""),
                    masteryStatus = MasteryStatus.PENDING.name
                )
            )
        }

        val cardsArr = root.optJSONArray("flashcards") ?: JSONArray()
        val cards = mutableListOf<FlashcardItem>()
        for (i in 0 until cardsArr.length()) {
            val obj = cardsArr.optJSONObject(i) ?: continue
            val front = obj.optString("front", "")
            val back = obj.optString("backBn", "")
            if (front.isBlank() || back.isBlank()) continue
            cards.add(
                FlashcardItem(
                    userId = userId,
                    topic = obj.optString("topic", "General"),
                    front = front,
                    backBn = back,
                    sourceRef = obj.optString("sourceRef", ""),
                    intervalDays = 1L
                )
            )
        }
        return GeneratedLessonsAndCards(lessons, cards)
    }

    suspend fun generateQuizzes(
        userId: String,
        projectName: String,
        corpusSummary: String
    ): List<QuizQuestionItem> {
        val prompt = content {
            text(
                """
                Generate 8-10 high-quality quiz questions in simple Bengali strictly from "$projectName".
                Include all 5 question types: MCQ (4 options), TRUE_FALSE (options: ["সত্য", "মিথ্যা"]), SHORT_ANSWER, FILL_BLANK, and EXPLAIN_OWN_WORDS.
                Include accurate correctAnswer and helpful Bengali explanationBn for every question.
                
                Source knowledge:
                ${corpusSummary.take(24000)}
                """.trimIndent()
            )
        }
        val jsonStr = runWithFallback(primaryQuizModel, fallbackQuizModel) { model ->
            streamText(model, prompt)
        }
        val root = JSONObject(jsonStr)
        val arr = root.optJSONArray("questions") ?: JSONArray()
        val out = mutableListOf<QuizQuestionItem>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val qTypeRaw = obj.optString("questionType", "MCQ")
            val validType = QuestionType.entries.firstOrNull { it.name == qTypeRaw }?.name ?: QuestionType.MCQ.name
            val qText = obj.optString("question", "")
            val ans = obj.optString("correctAnswer", "")
            if (qText.isBlank() || ans.isBlank()) continue
            out.add(
                QuizQuestionItem(
                    userId = userId,
                    topic = obj.optString("topic", "General"),
                    questionType = validType,
                    question = qText,
                    options = jsonStringList(obj.optJSONArray("options")),
                    correctAnswer = ans,
                    explanationBn = obj.optString("explanationBn", ""),
                    attempted = false,
                    answeredCorrectly = false
                )
            )
        }
        return out
    }

    suspend fun evaluateOpenAnswer(
        question: String,
        expectedAnswer: String,
        userAnswer: String
    ): Pair<Boolean, String> {
        val evalSchema = Schema.obj(
            properties = mapOf(
                "correct" to Schema.boolean(),
                "feedbackBn" to Schema.string("Honest constructive feedback in simple Bengali")
            )
        )
        val pModel = createJsonModel("gemini-4-hydrogen", ThinkingLevel.LOW, evalSchema, 1024)
        val fModel = createJsonModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, evalSchema, 1024)
        val prompt = content {
            text(
                """
                Evaluate this student's answer honestly.
                Question: $question
                Expected Answer: $expectedAnswer
                Student Answer: $userAnswer
                Return whether the student captured the core meaning accurately (correct: true/false) and give clear Bengali feedback.
                """.trimIndent()
            )
        }
        val jsonStr = runWithFallback(pModel, fModel) { model -> streamText(model, prompt) }
        val obj = JSONObject(jsonStr)
        return obj.optBoolean("correct", false) to obj.optString("feedbackBn", "")
    }

    suspend fun askPersonalTutorStream(
        question: String,
        difficulty: TutorDifficulty,
        learningSpeed: LearningSpeed = LearningSpeed.NORMAL,
        weakTopics: List<String> = emptyList(),
        indexedSnippets: List<IndexedSnippet> = emptyList(),
        projectContext: String,
        recentHistory: List<Pair<String, String>>,
        onChunk: (String) -> Unit
    ): String {
        val levelInstruction = when (difficulty) {
            TutorDifficulty.EASY -> "খুব সহজ বাংলায়, দৈনন্দিন উদাহরণ ও গল্পের মতো উপমা দিয়ে বোঝান।"
            TutorDifficulty.MEDIUM -> "সহজ ও স্পষ্ট বাংলায় ধাপে ধাপে মূল ধারণা ও উদাহরণসহ বোঝান।"
            TutorDifficulty.DEEP -> "গভীর ও বিস্তারিত বাংলায় সব টেকনিক্যাল টার্ম, যুক্তি ও সোর্স রেফারেন্সসহ ব্যাখ্যা করুন।"
        }
        val speedNote = when (learningSpeed) {
            LearningSpeed.SLOW -> "শিক্ষার্থীর গতি ধীরে—প্রতিটি ধাপ ছোট ছোট করে এবং পুনরায় চেক প্রশ্নসহ বোঝান।"
            LearningSpeed.NORMAL -> "স্বাভাবিক ও ভারসাম্যপূর্ণ গতি।"
            LearningSpeed.FAST -> "দ্রুতগতির শিক্ষার্থী—মূল পয়েন্ট, সূত্র এবং শর্টকাট ফোকাস করুন।"
        }
        val weakNote = if (weakTopics.isNotEmpty()) {
            "দুর্বল টপিক (বিশেষ গুরুত্ব দিন): ${weakTopics.joinToString(", ")}"
        } else ""

        val retrievedBlock = if (indexedSnippets.isNotEmpty()) {
            indexedSnippets.joinToString("\n") { s ->
                val projPrefix = if (s.projectName.isNotBlank()) "[Project: ${s.projectName}] " else ""
                "- $projPrefix[Source: ${s.sourceRef}]: ${s.snippetText}"
            }
        } else ""

        val systemText = """
            You are an Adaptive Personal Bengali AI Tutor for AI Super Learning.
            Teaching style: $levelInstruction
            Speed adaptation: $speedNote
            $weakNote
            Rules:
            - Answer strictly using ONLY the grounded sources below.
            - Always cite exact filenames, timestamps, or chapters in your reply (e.g., [lecture1.mp4 @ 03:15]).
            - If something is NOT covered in the uploaded materials, explicitly say so instead of guessing.
            - Explain unfamiliar technical terms in easy Bengali.
            
            Ranked Retrieved Snippets:
            ${retrievedBlock.take(12000)}
            
            Uploaded Project Context:
            ${projectContext.take(18000)}
        """.trimIndent()

        val historyContents = recentHistory.takeLast(8).map { (role, msg) ->
            content(role) { text(msg) }
        }

        return runWithFallback { model ->
            val chat = model.startChat(
                history = listOf(
                    content("user") { text(systemText) },
                    content("model") { text("আমি আপনার আপলোড করা উপাদান ও সোর্স রেফারেন্সের ভিত্তিতে সহজ বাংলায় শেখাতে প্রস্তুত।") }
                ) + historyContents
            )
            val sb = StringBuilder()
            chat.sendMessageStream(question).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    sb.append(delta)
                    onChunk(sb.toString())
                }
            }
            sb.toString()
        }
    }

    suspend fun generateStudyPlan(
        projectId: String,
        projectName: String,
        weakTopics: List<String>,
        corpusSummary: String
    ): List<StudyPlanTask> {
        val pModel = createJsonModel("gemini-4-hydrogen", ThinkingLevel.LOW, studyPlanSchema, 4096)
        val fModel = createJsonModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, studyPlanSchema, 4096)
        val prompt = content {
            text(
                """
                Create a realistic 5-to-7 day Bengali Study Plan for "$projectName".
                Prioritize weak/difficult topics first: ${weakTopics.joinToString(", ").ifBlank { "Core foundations" }}.
                Source outline:
                ${corpusSummary.take(12000)}
                """.trimIndent()
            )
        }
        val jsonStr = runWithFallback(pModel, fModel) { model -> streamText(model, prompt) }
        val arr = JSONObject(jsonStr).optJSONArray("tasks") ?: JSONArray()
        val now = System.currentTimeMillis()
        val tasks = mutableListOf<StudyPlanTask>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val day = obj.optInt("dayNumber", i + 1).coerceIn(1, 14)
            tasks.add(
                StudyPlanTask(
                    projectId = projectId,
                    dayNumber = day,
                    titleBn = obj.optString("titleBn", "দিন $day অনুশীলন"),
                    focusTopic = obj.optString("focusTopic", "General"),
                    estimatedMinutes = obj.optInt("estimatedMinutes", 20).coerceIn(5, 120),
                    completed = false,
                    dueAtMs = now + day * 86_400_000L
                )
            )
        }
        return tasks
    }

    suspend fun generateCoursePodcastScript(projectName: String, corpusSummary: String): String {
        val prompt = content {
            text(
                """
                Transform this uploaded course "$projectName" into an engaging, original 4-minute Bengali audio-podcast narration script.
                Rules:
                - Create original educational commentary explaining the uploaded concepts clearly for listening without reading.
                - Use conversational spoken Bengali suitable for Text-to-Speech (short clear sentences, smooth transitions).
                - Cite section/file references naturally and do not fabricate unverified claims.
                
                Source Knowledge:
                ${corpusSummary.take(16000)}
                """.trimIndent()
            )
        }
        return runWithFallback { model -> streamText(model, prompt) }
    }

    suspend fun generateMindMapAndGraph(projectName: String, corpusSummary: String): String {
        val prompt = content {
            text(
                """
                Create a structured Mind Map & Concept Knowledge Graph in simple Bengali for "$projectName".
                Format clearly with:
                1. কেন্দ্রীয় ধারণা (Root Concept)
                2. শাখা ও উপ-শাখা (Hierarchical Indented Mind Map Tree)
                3. সম্পর্ক তালিকা (Knowledge Graph Connections: [Concept A] --(relation)--> [Concept B])
                Use ONLY uploaded source concepts.
                
                Source Knowledge:
                ${corpusSummary.take(16000)}
                """.trimIndent()
            )
        }
        return runWithFallback { model -> streamText(model, prompt) }
    }

    suspend fun generateExamPaper(projectName: String, corpusSummary: String): String {
        val prompt = content {
            text(
                """
                Generate a complete printable Model Exam Paper + Answer Key in simple Bengali for "$projectName".
                Structure:
                - সেকশন ক: ৫টি MCQ (উত্তরসহ আলাদা শেষে)
                - সেকশন খ: ৩টি সংক্ষিপ্ত প্রশ্ন (নম্বর ২ করে)
                - সেকশন গ: ২টি বিশ্লেষণমূলক প্রশ্ন (নম্বর ৫ করে)
                - সম্পূর্ণ উত্তরপত্র ও মূল্যায়ন নির্দেশিকা (Marking Guide)
                Strictly from uploaded course knowledge:
                ${corpusSummary.take(16000)}
                """.trimIndent()
            )
        }
        return runWithFallback { model -> streamText(model, prompt) }
    }

    suspend fun generateNotesAndLanguageBridge(projectName: String, corpusSummary: String): String {
        val prompt = content {
            text(
                """
                Create structured AI Study Notes + Smart Language Bridge Glossary (Technical English/Source Term -> সহজ বাংলা অর্থ -> বাস্তব উদাহরণ) for "$projectName".
                Make it concise, scannable, and exam-ready using ONLY the uploaded content:
                ${corpusSummary.take(16000)}
                """.trimIndent()
            )
        }
        return runWithFallback { model -> streamText(model, prompt) }
    }

    suspend fun generatePracticalTrainer(projectName: String, corpusSummary: String): String {
        val prompt = content {
            text(
                """
                Create a Hands-On Practical Skill Trainer in simple Bengali for "$projectName".
                Include:
                1. ৩টি বাস্তব প্রজেক্ট / হাতে-কলমে অনুশীলন টাস্ক (ধাপে ধাপে)
                2. সাধারণ ভুল ও সমাধান (Common Pitfalls)
                3. নিজে যাচাই করার চেকলিস্ট
                Ground strictly in uploaded materials:
                ${corpusSummary.take(16000)}
                """.trimIndent()
            )
        }
        return runWithFallback { model -> streamText(model, prompt) }
    }

    /**
     * Runtime visual infographic generation using Gemini `gemini-nano-banana-2.1` per Firebase AI Logic specs.
     * Propagates real errors instead of drawing fake mocks.
     */
    suspend fun generateInfographicBitmap(projectName: String, keyConceptsSummary: String): Bitmap {
        val promptText = """
            Clean modern educational visual infographic diagram summarizing "$projectName":
            Key concepts: ${keyConceptsSummary.take(500)}.
            Minimal flat vector aesthetic, crisp visual hierarchy, connected flow blocks and clear icons, light background, easy to study on mobile screen.
        """.trimIndent()

        return withTimeout(IMAGE_GEN_TIMEOUT_MS) {
            val response = infographicImageModel.generateContent(promptText)
            val imagePart = response.candidates.firstOrNull()
                ?.content?.parts?.filterIsInstance<ImagePart>()
                ?.firstOrNull()
            imagePart?.image ?: throw IllegalStateException("মডেল থেকে কোনো ইনফোগ্রাফিক ছবি ফিরে আসেনি।")
        }
    }

    private fun jsonStringList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val out = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val s = arr.optString(i, "").trim()
            if (s.isNotEmpty()) out.add(s)
        }
        return out
    }
}
