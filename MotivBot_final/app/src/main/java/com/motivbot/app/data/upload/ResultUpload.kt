package com.motivbot.app.data.upload

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.motivbot.app.BuildConfig
import com.motivbot.app.data.remote.HttpRequest
import com.motivbot.app.data.remote.HttpTransport
import com.motivbot.app.data.remote.OkHttpTransport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Sends finished results to the study's Google Sheet (google-sheets/Code.gs). */
interface ResultUploader {
    /** Queues one row for upload. It is kept on disk until the sheet has stored it. */
    fun enqueue(record: JsonObject)

    /** Queues again every upload still on disk, such as one the sheet refused before its setup was fixed. */
    fun retryPending()

    /** For builds without MOTIVBOT_RESULTS_URL, and for tests. */
    object Disabled : ResultUploader {
        override fun enqueue(record: JsonObject) = Unit
        override fun retryPending() = Unit
    }
}

/** Posts one row to the sheet's Apps Script web app. */
class ResultSheetClient(
    private val url: String,
    private val token: String,
    private val transport: HttpTransport,
) {
    enum class Outcome {
        Stored,

        /** Offline, a server error, or a reply that is not the script's (Google's error pages). */
        RetryLater,

        /** The script answered and refused the row: a wrong token or a malformed row. */
        Rejected,
    }

    suspend fun send(record: JsonObject): Outcome {
        val body = buildJsonObject {
            put("token", token)
            put("record", record)
        }.toString().toByteArray(Charsets.UTF_8)
        val response = try {
            // Apps Script answers a POST with a redirect to the reply; OkHttp follows it with a GET.
            transport.data(
                HttpRequest(
                    url = url,
                    method = "POST",
                    headers = mapOf("Content-Type" to "application/json; charset=utf-8"),
                    body = body,
                    timeoutMillis = TIMEOUT_MILLIS,
                ),
            )
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            return Outcome.RetryLater
        }
        if (response.status !in 200..299) return Outcome.RetryLater
        val ok = runCatching {
            json.parseToJsonElement(response.body.toString(Charsets.UTF_8)).jsonObject["ok"]?.jsonPrimitive?.booleanOrNull
        }.getOrNull()
        return when (ok) {
            true -> Outcome.Stored
            false -> Outcome.Rejected
            null -> Outcome.RetryLater
        }
    }

    /** Sends the row saved in [file] and deletes the file once the sheet has stored it. */
    suspend fun sendFile(file: File): Outcome {
        val record = try {
            Json.parseToJsonElement(file.readText(Charsets.UTF_8)).jsonObject
        } catch (_: java.io.FileNotFoundException) {
            return Outcome.Stored // Already sent and deleted by the other attempt.
        } catch (_: Exception) {
            file.delete()
            return Outcome.Rejected
        }
        return send(record).also { if (it == Outcome.Stored) file.delete() }
    }

    companion object {
        const val TIMEOUT_MILLIS = 60_000L
        private val json = Json { ignoreUnknownKeys = true }

        // No cache: the rows hold health data.
        private val transport by lazy { OkHttpTransport(OkHttpClient()) }

        fun fromBuildConfig() = ResultSheetClient(BuildConfig.MOTIVBOT_RESULTS_URL, BuildConfig.MOTIVBOT_RESULTS_TOKEN, transport)
    }
}

/**
 * Writes each row to [directory] and sends it right away. If that fails (offline, Google busy, the
 * app closed), WorkManager sends it later: once the phone is online, with backoff, across restarts.
 * The file is deleted once the sheet has stored it.
 */
class WorkManagerResultUploader(
    private val context: Context,
    private val directory: File,
    private val scope: CoroutineScope,
    private val client: ResultSheetClient = ResultSheetClient.fromBuildConfig(),
) : ResultUploader {

    override fun enqueue(record: JsonObject) {
        val file = File(directory, "${UUID.randomUUID()}.json")
        val written = runCatching {
            directory.mkdirs()
            val temporary = File(directory, "${file.name}.tmp")
            temporary.writeText(record.toString(), Charsets.UTF_8)
            check(temporary.renameTo(file))
        }.isSuccess
        if (!written) return
        // Scheduled first, so the row is not lost if the app is closed during the attempt below.
        schedule(file, initialDelaySeconds = FALLBACK_DELAY_SECONDS)
        scope.launch { client.sendFile(file) }
    }

    override fun retryPending() {
        directory.listFiles { file -> file.extension == "json" }?.forEach { schedule(it, initialDelaySeconds = 0) }
    }

    private fun schedule(file: File, initialDelaySeconds: Long) {
        val request = OneTimeWorkRequestBuilder<ResultUploadWorker>()
            .setInputData(workDataOf(ResultUploadWorker.KEY_FILE to file.absolutePath))
            .setInitialDelay(initialDelaySeconds, TimeUnit.SECONDS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
            .build()
        // KEEP: a file already waiting or uploading is not queued twice.
        WorkManager.getInstance(context).enqueueUniqueWork("result-upload-${file.name}", ExistingWorkPolicy.KEEP, request)
    }

    private companion object {
        /** Long enough for the direct attempt to finish, so the worker usually finds nothing left to send. */
        const val FALLBACK_DELAY_SECONDS = 60L
    }
}

class ResultUploadWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {

    override suspend fun doWork(): Result {
        val file = inputData.getString(KEY_FILE)?.let(::File) ?: return Result.failure()
        if (!file.exists()) return Result.success()
        return when (ResultSheetClient.fromBuildConfig().sendFile(file)) {
            ResultSheetClient.Outcome.Stored -> Result.success()
            ResultSheetClient.Outcome.RetryLater -> Result.retry()
            // Kept on disk: retryPending() sends it again at the next launch.
            ResultSheetClient.Outcome.Rejected -> Result.failure()
        }
    }

    companion object {
        const val KEY_FILE = "file"
    }
}
