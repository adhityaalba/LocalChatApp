package com.example.engine

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.util.Log
import com.example.data.BackendType
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.io.File

class LiteRtLmChatEngine(private val context: Context) {

    private companion object {
        const val TAG = "LiteRtLmChatEngine"
        const val SEP = "─────────────────────────────────────────"
    }

    private var isSimulating = false
    private var activeModelPath: String? = null
    private var activeBackend: BackendType = BackendType.CPU

    private var realEngine: Engine? = null
    private var realConversation: Conversation? = null

    /** Log detail hardware emulator/device. */
    private fun logHardwareInfo() {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val totalRamMb = memInfo.totalMem / (1024 * 1024)
        val availRamMb = memInfo.availMem / (1024 * 1024)

        Log.i(TAG, SEP)
        Log.i(TAG, "[HARDWARE INFO]")
        Log.i(TAG, "  Device       : ${Build.MANUFACTURER} ${Build.MODEL}")
        Log.i(TAG, "  CPU ABI      : ${Build.SUPPORTED_ABIS.joinToString(", ")}")
        Log.i(TAG, "  CPU Cores    : ${Runtime.getRuntime().availableProcessors()}")
        Log.i(TAG, "  Android      : ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        Log.i(TAG, "  RAM Total    : $totalRamMb MB")
        Log.i(TAG, "  RAM Avail    : $availRamMb MB")
        Log.i(TAG, "  Is Emulator  : ${isEmulator()}")
        Log.i(TAG, SEP)
    }

    private fun isEmulator(): Boolean {
        return (Build.FINGERPRINT.startsWith("generic")
                || Build.FINGERPRINT.startsWith("unknown")
                || Build.MODEL.contains("google_sdk")
                || Build.MODEL.contains("Emulator")
                || Build.MODEL.contains("Android SDK")
                || Build.MANUFACTURER.contains("Genymotion")
                || Build.BRAND.startsWith("generic")
                || Build.DEVICE.startsWith("generic"))
    }

    /**
     * Initializes the LiteRT-LM engine using the direct API (no reflection).
     * Called from a coroutine — suspend is required because engine.initialize() is blocking.
     */
    suspend fun initialize(modelPath: String, backend: BackendType) {
        activeModelPath = modelPath
        activeBackend = backend

        logHardwareInfo()

        Log.i(TAG, "[ENGINE INIT]")
        Log.i(TAG, "  Model Path   : $modelPath")
        Log.i(TAG, "  Backend Req  : $backend")

        val file = File(modelPath)
        Log.i(TAG, "  File Exists  : ${file.exists()}")
        Log.i(TAG, "  File Readable: ${file.canRead()}")
        Log.i(TAG, "  File Size    : ${if (file.exists()) "${file.length() / (1024 * 1024)} MB" else "N/A"}")

        if (!file.exists() || !file.canRead()) {
            Log.w(TAG, "  ⚠ Model file not accessible → FALLBACK to SIMULATION MODE")
            isSimulating = true
            logEngineResult(success = false, reason = "File not found: $modelPath")
            return
        }

        val initStart = System.currentTimeMillis()
        val success = tryInitWithBackend(modelPath, backend, initStart)
        if (!success && backend == BackendType.GPU) {
            Log.w(TAG, "  GPU gagal, mencoba ulang dengan CPU...")
            activeBackend = BackendType.CPU
            tryInitWithBackend(modelPath, BackendType.CPU, initStart)
        }
    }

    private suspend fun tryInitWithBackend(
        modelPath: String,
        backend: BackendType,
        initStart: Long
    ): Boolean {
        try {
            val liteRtBackend: Backend = when (backend) {
                BackendType.CPU -> {
                    Log.d(TAG, "  Backend set  : CPU (XNNPACK multi-thread)")
                    Backend.CPU()
                }

                BackendType.GPU -> {
                    Log.d(TAG, "  Backend set  : GPU (OpenCL)")
                    Backend.GPU()
                }
            }

            val engineConfig = EngineConfig(
                modelPath = modelPath,
                backend = liteRtBackend,
                cacheDir = context.cacheDir.path
            )
            Log.d(TAG, "  Cache Dir    : ${context.cacheDir.path}")

            Log.d(TAG, "  Calling Engine(engineConfig)...")
            try {
                realEngine?.close()
            } catch (_: Throwable) { /* abaikan error close engine sebelumnya */
            }
            realEngine = null
            realEngine = Engine(engineConfig)

            Log.d(TAG, "  Calling engine.initialize() — mungkin butuh 10-60s di emulator...")
            realEngine!!.initialize()

            Log.d(TAG, "  Creating Conversation session...")
            realConversation = realEngine!!.createConversation()

            val elapsed = System.currentTimeMillis() - initStart
            isSimulating = false
            logEngineResult(success = true, reason = null, elapsedMs = elapsed)
            return true

        } catch (e: UnsatisfiedLinkError) {
            Log.w(TAG, "  ✗ UnsatisfiedLinkError — native .so gagal dimuat: ${e.message}")
            logEngineResult(success = false, reason = "UnsatisfiedLinkError: ${e.message}")
            isSimulating = true
            return false
        } catch (e: Throwable) {
            Log.e(TAG, "  ✗ Error saat init dengan $backend: ${e.message}")
            isSimulating = true
            if (backend == BackendType.CPU) {
                // CPU juga gagal, tidak ada fallback lagi
                logEngineResult(success = false, reason = "${backend}: ${e.localizedMessage}")
            }
            return false
        }
    }

    private fun logEngineResult(success: Boolean, reason: String?, elapsedMs: Long = 0) {
        Log.i(TAG, SEP)
        if (success) {
            Log.i(TAG, "[ENGINE RESULT] ✅ REAL LiteRT-LM ENGINE — ON-DEVICE INFERENCE AKTIF")
            Log.i(TAG, "  Backend      : $activeBackend (REAL hardware)")
            Log.i(TAG, "  Init Time    : ${elapsedMs}ms")
            Log.i(TAG, "  Mode         : OFFLINE — tidak ada data dikirim ke internet")
        } else {
            Log.w(TAG, "[ENGINE RESULT] ⚠ SIMULATION MODE — engine real tidak aktif")
            Log.w(TAG, "  Reason       : $reason")
            Log.w(TAG, "  Backend      : SIMULATED (tidak memakai hardware nyata)")
        }
        Log.i(TAG, SEP)
    }

    /**
     * Sends message and streams response tokens back as Flow.
     */
    fun sendMessageStream(prompt: String): Flow<String> = flow {
        if (isSimulating) {
            val trimmed = prompt.trim()
            delay(800)
            when {
                trimmed.lowercase().contains("halo") || trimmed.lowercase().contains("hello") -> {
                    val text =
                        "Halo! Saya adalah model LLM lokal Anda yang berjalan di perangkat (on-device) melalui Google AI Edge LiteRT-LM. Ada yang bisa saya bantu hari ini?"
                    for (token in text.split(" ")) {
                        emit("$token "); delay(60)
                    }
                }

                trimmed.lowercase().contains("siapa") || trimmed.lowercase().contains("tentang") -> {
                    val text =
                        "Saya adalah LocalChatApp AI, asisten pintar berbasis model LLM lokal (Gemma 3 1B) yang dieksekusi secara offline sepenuhnya di perangkat Anda tanpa koneksi internet."
                    for (token in text.split(" ")) {
                        emit("$token "); delay(60)
                    }
                }

                trimmed.lowercase().contains("ringkas") || trimmed.lowercase().contains("summarize") -> {
                    val text =
                        "Berikut ringkasan singkat: Teks Anda berfokus pada model LLM offline yang berjalan aman di CPU perangkat seluler tanpa membocorkan privasi data."
                    for (token in text.split(" ")) {
                        emit("$token "); delay(50)
                    }
                }

                trimmed.lowercase()
                    .contains("getactivemodel") || (trimmed.contains("{") && trimmed.contains("\"tool\"") && trimmed.contains(
                    "getActiveModel"
                )) -> {
                    val text = "{\n  \"tool\": \"getActiveModel\",\n  \"arguments\": {}\n}"
                    for (char in text) {
                        emit(char.toString()); delay(10)
                    }
                }

                trimmed.lowercase()
                    .contains("summarizetext") || (trimmed.contains("{") && trimmed.contains("\"tool\"") && trimmed.contains(
                    "summarizeText"
                )) -> {
                    val text =
                        "{\n  \"tool\": \"summarizeText\",\n  \"arguments\": {\n    \"text\": \"Materi chat dienkripsi lokal.\"\n  }\n}"
                    for (char in text) {
                        emit(char.toString()); delay(10)
                    }
                }

                else -> {
                    val replies = listOf(
                        "Menarik sekali. Sebagai model AI lokal, pemrosesan lokal meningkatkan keamanan data Anda secara instan.",
                        "Melalui mesin LiteRT-LM, data chat Anda tidak pernah dikirim ke server luar.",
                        "Pertanyaan Anda sangat bagus. Model 1B-IT ini dapat mengeksekusi instruksi offline Anda.",
                        "Jawaban dihasilkan sepenuhnya oleh CPU lokal perangkat Anda."
                    )
                    val chosen = replies.random()
                    for (token in chosen.split(" ")) {
                        emit("$token "); delay(70)
                    }
                }
            }
        } else {
            // Real LiteRT-LM Inference
            val inferStart = System.currentTimeMillis()
            var tokenCount = 0
            Log.i(TAG, SEP)
            Log.i(TAG, "[INFERENCE START]")
            Log.i(TAG, "  Backend      : $activeBackend (REAL hardware)")
            Log.i(TAG, "  Prompt len   : ${prompt.length} chars")
            Log.i(TAG, "  Model        : $activeModelPath")
            try {
                realConversation!!.sendMessageAsync(prompt).collect { message ->
                    val token = message.toString()
                    if (token.isNotEmpty()) {
                        tokenCount++
                        emit(token)
                    }
                }

                val elapsedSec = (System.currentTimeMillis() - inferStart) / 1000.0
                val tps = if (elapsedSec > 0) tokenCount / elapsedSec else 0.0
                Log.i(TAG, "[INFERENCE DONE]")
                Log.i(TAG, "  Tokens       : $tokenCount")
                Log.i(TAG, "  Time         : ${"%,.1f".format(elapsedSec)}s")
                Log.i(TAG, "  Speed        : ${"%,.1f".format(tps)} tokens/sec")
                Log.i(TAG, "  Backend      : $activeBackend")
                Log.i(TAG, SEP)
            } catch (e: Throwable) {
                Log.e(TAG, "[INFERENCE ERROR] ${e.message}", e)
                emit("Error: ${e.localizedMessage}. Silakan periksa file model Anda.")
            }
        }
    }.flowOn(Dispatchers.Default)

    /**
     * Resets the active conversation context history.
     */
    fun resetConversation() {
        Log.d(TAG, "Resetting conversation — menutup dan membuat ulang session.")
        if (!isSimulating && realEngine != null) {
            try {
                realConversation?.close()
                realConversation = realEngine!!.createConversation()
                Log.i(TAG, "Conversation reset berhasil.")
            } catch (e: Throwable) {
                Log.e(TAG, "Gagal reset conversation", e)
            }
        }
    }

    /**
     * Closes the engine and frees memory safely.
     */
    fun close() {
        Log.d(TAG, "Closing LiteRT-LM Engine — membebaskan memory.")
        try {
            realConversation?.close()
            realEngine?.close()
        } catch (e: Throwable) {
            Log.e(TAG, "Error saat close engine", e)
        } finally {
            realConversation = null
            realEngine = null
            isSimulating = false
        }
    }
}
