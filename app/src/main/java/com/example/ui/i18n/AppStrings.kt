package com.example.ui.i18n

import com.example.model.AppLanguage
import com.example.model.ProjectStatus

data class AppStrings(
    val appName: String,
    val tagline: String,
    val navHome: String,
    val navLearn: String,
    val navResults: String,
    val navTutor: String,
    val uploadZipButton: String,
    val selectedFilesLabel: String,
    val totalSizeLabel: String,
    val startAnalysis: String,
    val recentProjects: String,
    val noProjectsYet: String,
    val noProjectsHint: String,
    val settingsTitle: String,
    val back: String,
    val languageLabel: String,
    val themeLabel: String,
    val themeSystem: String,
    val themeLight: String,
    val themeDark: String,
    val autoSystemBadge: String,
    val autoSystemSection: String,
    val autoAnalyzeSetting: String,
    val autoAnalyzeSubtitle: String,
    val autoRetrySetting: String,
    val autoRetrySubtitle: String,
    val storageLimitNote: String,
    val localStorageSection: String,
    val localStorageHint: String,
    val processingStatus: String,
    val pause: String,
    val resume: String,
    val cancel: String,
    val retryFailed: String,
    val coverageReport: String,
    val knowledgeBook: String,
    val transcript: String,
    val scenes: String,
    val files: String,
    val exports: String,
    val teachMeFast: String,
    val memoryTraining: String,
    val quizzes: String,
    val revision: String,
    val askTutorPlaceholder: String,
    val send: String,
    val deleteProject: String,
    val confirmDelete: String,
    val renameProject: String,
    val searchPlaceholder: String,
    val fullCompleteBadge: String,
    val partialBadge: String,
    val understoodBtn: String,
    val difficultBtn: String,
    val flipCard: String,
    val knewIt: String,
    val reviewAgain: String,
    val submitAnswer: String,
    val scoreLabel: String,
    val weakTopics: String,
    val noDataNotice: String
)

fun stringsFor(lang: AppLanguage): AppStrings = when (lang) {
    AppLanguage.BN -> AppStrings(
        appName = "AI Super Learning",
        tagline = "স্বয়ংক্রিয় বিশ্লেষণ • সহজ বাংলায় শিখুন",
        navHome = "হোম",
        navLearn = "শেখা",
        navResults = "ফলাফল",
        navTutor = "টিউটর",
        uploadZipButton = "ZIP ফাইল আপলোড করুন",
        selectedFilesLabel = "নির্বাচিত ফাইল",
        totalSizeLabel = "মোট আকার",
        startAnalysis = "বিশ্লেষণ শুরু করুন",
        recentProjects = "সাম্প্রতিক প্রজেক্ট",
        noProjectsYet = "এখনো কোনো প্রজেক্ট নেই",
        noProjectsHint = "ভিডিও, PDF, নোট, অডিও বা ছবির ZIP ফাইল বেছে নিন—কোনো লগইন ছাড়াই স্বয়ংক্রিয়ভাবে সহজ বাংলায় সব শিখুন।",
        settingsTitle = "সেটিংস",
        back = "পিছনে",
        languageLabel = "ভাষা",
        themeLabel = "থিম",
        themeSystem = "অটো",
        themeLight = "লাইট",
        themeDark = "ডার্ক",
        autoSystemBadge = "অটো-সিস্টেম সক্রিয় • লগইন প্রয়োজন নেই",
        autoSystemSection = "স্বয়ংক্রিয় সিস্টেম",
        autoAnalyzeSetting = "আপলোডের সাথে সাথে বিশ্লেষণ",
        autoAnalyzeSubtitle = "ZIP নির্বাচন করলেই স্বয়ংক্রিয়ভাবে এক্সট্র্যাক্ট ও AI বিশ্লেষণ শুরু হবে",
        autoRetrySetting = "স্বয়ংক্রিয় পুনরায় চেষ্টা",
        autoRetrySubtitle = "নেটওয়ার্ক ত্রুটি হলে নিজে থেকেই পুনরায় চেষ্টা ও রিজিউম করবে",
        storageLimitNote = "অ্যান্ড্রয়েড ডিভাইস অনুযায়ী স্ট্রিমিং প্রসেসিং (একাধিক বড় ZIP সমর্থিত)",
        localStorageSection = "অটোমেটিক ডিভাইস স্টোরেজ",
        localStorageHint = "সব প্রজেক্ট, নোট, ফ্ল্যাশকার্ড ও কুইজ কোনো অ্যাকাউন্ট ছাড়াই ডিভাইসে নিরাপদে সংরক্ষিত থাকে।",
        processingStatus = "প্রক্রিয়াকরণের অবস্থা",
        pause = "বিরতি",
        resume = "আবার শুরু",
        cancel = "বাতিল",
        retryFailed = "ব্যর্থ ফাইল পুনরায় চেষ্টা করুন",
        coverageReport = "কভারেজ রিপোর্ট",
        knowledgeBook = "জ্ঞান বই",
        transcript = "ট্রান্সক্রিপ্ট",
        scenes = "দৃশ্য সূচি",
        files = "ফাইলসমূহ",
        exports = "PDF ও এক্সপোর্ট",
        teachMeFast = "দ্রুত শিখুন",
        memoryTraining = "মেমরি",
        quizzes = "কুইজ",
        revision = "রিভিশন",
        askTutorPlaceholder = "সহজ বাংলায় প্রশ্ন লিখুন...",
        send = "পাঠান",
        deleteProject = "প্রজেক্ট মুছুন",
        confirmDelete = "আপনি কি নিশ্চিতভাবে এই প্রজেক্ট ও এর সব ডেটা মুছে ফেলতে চান?",
        renameProject = "নাম পরিবর্তন করুন",
        searchPlaceholder = "ফাইল, ট্রান্সক্রিপ্ট, দৃশ্য বা টপিক খুঁজুন...",
        fullCompleteBadge = "সম্পূর্ণ",
        partialBadge = "আংশিক",
        understoodBtn = "বুঝেছি",
        difficultBtn = "কঠিন",
        flipCard = "কার্ড উল্টান",
        knewIt = "মনে ছিল",
        reviewAgain = "আবার দেখব",
        submitAnswer = "উত্তর জমা দিন",
        scoreLabel = "প্রকৃত স্কোর",
        weakTopics = "দুর্বল টপিক (পুনরায় পড়ুন)",
        noDataNotice = "প্রথমে হোম থেকে ZIP ফাইল আপলোড করুন—কোনো লগইন ছাড়াই সাথে সাথে বিশ্লেষণ শুরু হবে।"
    )

    AppLanguage.EN -> AppStrings(
        appName = "AI Super Learning",
        tagline = "Automatic Pipeline • Learn in Simple Bengali",
        navHome = "Home",
        navLearn = "Learn",
        navResults = "Results",
        navTutor = "Tutor",
        uploadZipButton = "Upload ZIP Files",
        selectedFilesLabel = "Selected files",
        totalSizeLabel = "Combined size",
        startAnalysis = "Start Analysis",
        recentProjects = "Recent Projects",
        noProjectsYet = "No projects yet",
        noProjectsHint = "Pick one or more ZIP archives with videos, PDFs, slides, audio, or images—extraction and Bengali teaching start automatically with no login.",
        settingsTitle = "Settings",
        back = "Back",
        languageLabel = "Language",
        themeLabel = "Appearance",
        themeSystem = "Auto",
        themeLight = "Light",
        themeDark = "Dark",
        autoSystemBadge = "Auto-System Active • No Login Required",
        autoSystemSection = "Automatic System",
        autoAnalyzeSetting = "Auto-Analyze on Upload",
        autoAnalyzeSubtitle = "Automatically extract and analyze ZIPs immediately after picking",
        autoRetrySetting = "Auto-Retry & Auto-Resume",
        autoRetrySubtitle = "Automatically retries transient AI failures and resumes interrupted jobs",
        storageLimitNote = "Streaming chunked processing within device limits (multi-ZIP supported)",
        localStorageSection = "Automatic Local Storage",
        localStorageHint = "All projects, transcripts, flashcards, and quizzes save automatically on-device with zero sign-up.",
        processingStatus = "Processing Status",
        pause = "Pause",
        resume = "Resume",
        cancel = "Cancel",
        retryFailed = "Retry Failed Items",
        coverageReport = "Coverage Report",
        knowledgeBook = "Knowledge Book",
        transcript = "Transcript",
        scenes = "Scenes",
        files = "Files",
        exports = "PDF & Export",
        teachMeFast = "Teach Fast",
        memoryTraining = "Memory",
        quizzes = "Quizzes",
        revision = "Revision",
        askTutorPlaceholder = "Message AI Tutor...",
        send = "Send",
        deleteProject = "Delete Project",
        confirmDelete = "Are you sure you want to delete this project and all stored data?",
        renameProject = "Rename Project",
        searchPlaceholder = "Search files, transcripts, scenes, or topics...",
        fullCompleteBadge = "Complete",
        partialBadge = "Partial",
        understoodBtn = "Understood",
        difficultBtn = "Difficult",
        flipCard = "Flip Card",
        knewIt = "Got It",
        reviewAgain = "Review Again",
        submitAnswer = "Submit Answer",
        scoreLabel = "Actual Score",
        weakTopics = "Weak Topics (Recommended Revision)",
        noDataNotice = "Upload a ZIP archive from Home—analysis starts automatically with no sign-up."
    )
}

fun statusDisplayLabel(status: ProjectStatus, lang: AppLanguage): String = when (lang) {
    AppLanguage.BN -> when (status) {
        ProjectStatus.CREATED -> "প্রস্তুত"
        ProjectStatus.UPLOADING -> "আপলোড হচ্ছে"
        ProjectStatus.EXTRACTING -> "ZIP এক্সট্র্যাক্ট হচ্ছে"
        ProjectStatus.SCANNING -> "স্মার্ট ক্লিনার স্ক্যান"
        ProjectStatus.AWAITING_CLEANER_APPROVAL -> "ক্লিনার অনুমোদনের অপেক্ষায়"
        ProjectStatus.READING_DOCS -> "ডকুমেন্ট পড়া হচ্ছে"
        ProjectStatus.PROCESSING_AUDIO -> "অডিও প্রসেসিং"
        ProjectStatus.ANALYZING_VIDEO -> "ভিডিও বিশ্লেষণ চলছে"
        ProjectStatus.GENERATING_TRANSCRIPT -> "ট্রান্সক্রিপ্ট তৈরি হচ্ছে"
        ProjectStatus.INDEXING -> "ইনডেক্স তৈরি হচ্ছে"
        ProjectStatus.BUILDING_KNOWLEDGE_BOOK -> "জ্ঞান বই তৈরি হচ্ছে"
        ProjectStatus.PREPARING_LESSONS -> "লেসন ও কুইজ তৈরি হচ্ছে"
        ProjectStatus.FULL_ANALYSIS_COMPLETE -> "সম্পূর্ণ বিশ্লেষণ সম্পন্ন"
        ProjectStatus.PARTIAL_ANALYSIS -> "আংশিক বিশ্লেষণ"
        ProjectStatus.PAUSED -> "বিরতিতে আছে"
        ProjectStatus.FAILED -> "ব্যর্থ / মনোযোগ প্রয়োজন"
    }

    AppLanguage.EN -> when (status) {
        ProjectStatus.CREATED -> "Ready"
        ProjectStatus.UPLOADING -> "Uploading"
        ProjectStatus.EXTRACTING -> "Extracting ZIP"
        ProjectStatus.SCANNING -> "Smart Scanning"
        ProjectStatus.AWAITING_CLEANER_APPROVAL -> "Awaiting Cleaner Review"
        ProjectStatus.READING_DOCS -> "Reading Documents"
        ProjectStatus.PROCESSING_AUDIO -> "Processing Audio"
        ProjectStatus.ANALYZING_VIDEO -> "Analyzing Video"
        ProjectStatus.GENERATING_TRANSCRIPT -> "Generating Transcript"
        ProjectStatus.INDEXING -> "Indexing Knowledge"
        ProjectStatus.BUILDING_KNOWLEDGE_BOOK -> "Building Knowledge Book"
        ProjectStatus.PREPARING_LESSONS -> "Preparing Lessons & Quiz"
        ProjectStatus.FULL_ANALYSIS_COMPLETE -> "Full Analysis Complete"
        ProjectStatus.PARTIAL_ANALYSIS -> "Partial Analysis"
        ProjectStatus.PAUSED -> "Paused"
        ProjectStatus.FAILED -> "Needs Attention"
    }
}
