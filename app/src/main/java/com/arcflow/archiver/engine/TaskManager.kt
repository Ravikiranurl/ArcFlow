package com.arcflow.archiver.engine

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

enum class TaskKind(val label: String) {
    EXTRACT("Extracting"),
    COMPRESS("Compressing"),
    TEST("Testing"),
    COPY("Copying"),
    MOVE("Moving")
}

enum class TaskStatus {
    RUNNING,
    COMPLETED,
    FAILED,
    CANCELLED
}

data class OperationTask(
    val id: String = UUID.randomUUID().toString(),
    val kind: TaskKind,
    val title: String,
    val subtitle: String,
    val destinationPath: String? = null,
    val currentFile: String = "",
    val bytesProcessed: Long = 0L,
    val totalBytes: Long = 0L,
    val entriesProcessed: Int = 0,
    val totalEntries: Int = 0,
    val speedMbPerSec: Double = 0.0,
    val peakSpeedMbPerSec: Double = 0.0,
    val etaSeconds: Long = 0L,
    val speedSamples: List<Float> = emptyList(),
    val status: TaskStatus = TaskStatus.RUNNING,
    val errorMessage: String? = null,
    val resultMessage: String? = null,
    val startedAtMs: Long = System.currentTimeMillis(),
    val finishedAtMs: Long? = null
) {
    val progressFraction: Float
        get() = if (totalBytes <= 0L) 0f else (bytesProcessed.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)

    val durationMs: Long
        get() = ((finishedAtMs ?: System.currentTimeMillis()) - startedAtMs).coerceAtLeast(1L)
}

/**
 * Coordinates background file & archive jobs with live throughput telemetry,
 * rolling sparkline samples, ETA estimation, and instant cancellation.
 */
class TaskManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = ConcurrentHashMap<String, Job>()

    private val _tasks = MutableStateFlow<List<OperationTask>>(emptyList())
    val tasks: StateFlow<List<OperationTask>> = _tasks.asStateFlow()

    fun launchTask(
        kind: TaskKind,
        title: String,
        subtitle: String,
        destinationPath: String? = null,
        onPasswordRequired: ((String?) -> Unit)? = null,
        onCompleted: ((OperationTask) -> Unit)? = null,
        block: suspend (onProgress: (ProgressSnapshot) -> Unit) -> String
    ): String {
        val task = OperationTask(
            kind = kind,
            title = title,
            subtitle = subtitle,
            destinationPath = destinationPath
        )
        _tasks.update { listOf(task) + it.take(39) }

        val startedNs = System.nanoTime()
        val job = scope.launch {
            try {
                val resultMsg = block { snap ->
                    val elapsedSec = ((System.nanoTime() - startedNs) / 1_000_000_000.0).coerceAtLeast(0.05)
                    val speedMb = (snap.bytesProcessed / (1024.0 * 1024.0)) / elapsedSec
                    val remainingBytes = (snap.totalBytes - snap.bytesProcessed).coerceAtLeast(0L)
                    val bytesPerSec = (snap.bytesProcessed / elapsedSec).coerceAtLeast(1.0)
                    val etaSec = (remainingBytes / bytesPerSec).toLong().coerceAtLeast(0L)

                    _tasks.update { list ->
                        list.map { item ->
                            if (item.id != task.id) item
                            else {
                                val nextSamples = (item.speedSamples + speedMb.toFloat()).takeLast(28)
                                item.copy(
                                    currentFile = snap.currentFile,
                                    bytesProcessed = snap.bytesProcessed,
                                    totalBytes = snap.totalBytes,
                                    entriesProcessed = snap.entriesProcessed,
                                    totalEntries = snap.totalEntries,
                                    speedMbPerSec = speedMb,
                                    peakSpeedMbPerSec = maxOf(item.peakSpeedMbPerSec, speedMb),
                                    etaSeconds = etaSec,
                                    speedSamples = nextSamples
                                )
                            }
                        }
                    }
                }

                var completedTask: OperationTask? = null
                _tasks.update { list ->
                    list.map { item ->
                        if (item.id != task.id) item
                        else item.copy(
                            status = TaskStatus.COMPLETED,
                            bytesProcessed = maxOf(item.bytesProcessed, item.totalBytes),
                            etaSeconds = 0L,
                            resultMessage = resultMsg,
                            finishedAtMs = System.currentTimeMillis()
                        ).also { completedTask = it }
                    }
                }
                completedTask?.let { onCompleted?.invoke(it) }
            } catch (_: CancellationException) {
                _tasks.update { list ->
                    list.map { item ->
                        if (item.id != task.id) item
                        else item.copy(
                            status = TaskStatus.CANCELLED,
                            errorMessage = "Cancelled",
                            finishedAtMs = System.currentTimeMillis()
                        )
                    }
                }
            } catch (e: PasswordRequiredException) {
                _tasks.update { list ->
                    list.map { item ->
                        if (item.id != task.id) item
                        else item.copy(
                            status = TaskStatus.FAILED,
                            errorMessage = e.message,
                            finishedAtMs = System.currentTimeMillis()
                        )
                    }
                }
                onPasswordRequired?.invoke(null)
            } catch (e: InvalidPasswordException) {
                _tasks.update { list ->
                    list.map { item ->
                        if (item.id != task.id) item
                        else item.copy(
                            status = TaskStatus.FAILED,
                            errorMessage = e.message,
                            finishedAtMs = System.currentTimeMillis()
                        )
                    }
                }
                onPasswordRequired?.invoke("Wrong password. Please try again.")
            } catch (e: Exception) {
                _tasks.update { list ->
                    list.map { item ->
                        if (item.id != task.id) item
                        else item.copy(
                            status = TaskStatus.FAILED,
                            errorMessage = e.message ?: "Operation failed",
                            finishedAtMs = System.currentTimeMillis()
                        )
                    }
                }
            } finally {
                jobs.remove(task.id)
            }
        }
        jobs[task.id] = job
        return task.id
    }

    fun cancel(taskId: String) {
        jobs[taskId]?.cancel()
    }

    fun clearCompleted() {
        _tasks.update { list -> list.filter { it.status == TaskStatus.RUNNING } }
    }
}
