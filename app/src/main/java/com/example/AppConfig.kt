package com.example

/**
 * Central configuration constants for Future Drop.
 * Change model names, exam duration, or pause limits in one place here.
 */
object AppConfig {
    // Verified active Google AI Studio Gemini free-tier model identifiers
    const val GEMINI_PRIMARY_MODEL = "gemini-3.5-flash-lite"
    const val GEMINI_FALLBACK_MODEL = "gemini-3.8-flash"

    // Rate limiting & failover timeouts
    const val MIN_AI_REQUEST_INTERVAL_MS = 2_000L
    const val PRIMARY_TIMEOUT_MS = 30_000L
    const val FALLBACK_TIMEOUT_MS = 45_000L
    const val MAX_RATE_LIMIT_RETRIES = 2
    const val MAX_OMR_CHANGES_PER_QUESTION = 1
    const val NOTEBOOK_BATCH_SIZE = 3

    // Upload validation limits (kept under Gemini's 20 MB inline limit)
    const val MAX_UPLOAD_BYTES = 18L * 1024L * 1024L
    const val DEFAULT_QUESTION_COUNT = 20

    // Welcome splash delay
    const val WELCOME_AUTO_ADVANCE_MS = 3_000L

    // Timed exam rules
    const val EXAM_TOTAL_SECONDS = (3 * 60 + 20) * 60 // 3 hours 20 minutes
    const val EXAM_WARNING_ELAPSED_SECONDS = (3 * 60 + 15) * 60 // 3 hours 15 minutes
    const val MAX_EMERGENCY_PAUSES = 3
    const val MAX_PAUSE_DURATION_SECONDS = 5 * 60 // 5 minutes per pause

    // Auto-scanner sharpness threshold (variance of Laplacian on downsampled luma)
    const val MIN_SHARPNESS_SCORE = 58.0
    const val AUTO_SCAN_POLL_INTERVAL_MS = 2_200L

    // Certificate identity
    const val CERTIFICATE_FOOTER_EMAIL = "pnshment@gmail.com"
}
