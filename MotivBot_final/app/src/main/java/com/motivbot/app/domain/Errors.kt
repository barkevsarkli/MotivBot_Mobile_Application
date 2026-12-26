package com.motivbot.app.domain

/** Errors of the pipeline client. Port of `MotivBotAPIError`. */
sealed interface MotivBotApiError {
    /** No network at all. */
    data object Offline : MotivBotApiError
    data class Network(val kind: NetworkKind) : MotivBotApiError

    /** 502/503/504 while the Space boots. */
    data object SpaceStarting : MotivBotApiError
    data object RateLimited : MotivBotApiError

    /**
     * The Space runs on Hugging Face ZeroGPU, which gives each caller a daily GPU quota. The app calls it
     * without an account, so the smallest quota applies; once it is used up, calls fail until it resets.
     */
    data object QuotaExceeded : MotivBotApiError
    data class InvalidInput(val message: String) : MotivBotApiError

    /** The event stream closed before a result or an error. */
    data object StreamEnded : MotivBotApiError
    data object Decoding : MotivBotApiError
    data class Http(val code: Int) : MotivBotApiError
    data object DeadlineExceeded : MotivBotApiError

    enum class NetworkKind(val isTransient: Boolean) {
        TimedOut(true),
        ConnectionLost(true),
        CannotConnect(true),
        CannotFindHost(true),
        Unknown(false),
    }

    val isRetryable: Boolean
        get() = when (this) {
            is Network -> kind.isTransient
            SpaceStarting, RateLimited, StreamEnded -> true
            else -> false
        }

    /**
     * Why the backup messages are shown instead of an analysis, or null when they must not be: a request the
     * pipeline rejected or an answer the app cannot read is a bug to fix, so it stays visible as an error.
     */
    val backupReason: BackupReason?
        get() = when (this) {
            Offline -> BackupReason.Offline
            is Network -> BackupReason.Network
            SpaceStarting, DeadlineExceeded -> BackupReason.ServiceStarting
            RateLimited -> BackupReason.ServiceBusy
            QuotaExceeded -> BackupReason.Quota
            StreamEnded, is Http -> BackupReason.ServerError
            is InvalidInput, Decoding -> null
        }

    val analysisError: AnalysisError
        get() = when (this) {
            Offline, is Network -> AnalysisError.Offline
            SpaceStarting, DeadlineExceeded -> AnalysisError.ServiceWakingUp
            RateLimited -> AnalysisError.ServiceBusy
            QuotaExceeded -> AnalysisError.DailyQuotaReached
            is InvalidInput, StreamEnded, Decoding, is Http -> AnalysisError.Unexpected
        }
}

class MotivBotApiException(val error: MotivBotApiError) : Exception(error.toString())
