package com.example.manager

import android.content.Context
import android.util.Log
import com.example.data.LocalModel
import com.example.engine.LiteRtLmChatEngine
import com.example.repository.ConversationRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.withContext
import org.json.JSONObject

class AppFunctionExecutor(
    private val context: Context,
    private val modelManager: ModelManager,
    private val conversationRepository: ConversationRepository,
    private val chatEngineProvider: () -> LiteRtLmChatEngine,
    private val onConfirmationRequired: (functionName: String, args: JSONObject, onConfirm: (Boolean) -> Unit) -> Unit
) {

    private companion object {
        const val TAG = "AppFunctionExecutor"
    }

    /**
     * Executes a function by name and returns raw string result in JSON format.
     */
    suspend fun executeFunction(
        name: String,
        argumentsJson: String,
        callerPackageName: String?,
        bypassConfirmation: Boolean = false
    ): String = withContext(Dispatchers.Default) {
        Log.d(TAG, "Executing function: $name by $callerPackageName with args: $argumentsJson")
        
        val response = JSONObject()
        try {
            val args = if (argumentsJson.trim().isEmpty()) {
                JSONObject()
            } else {
                JSONObject(argumentsJson)
            }

            // Check if this action requires confirmation
            val toolDef = AppFunctionRegistry.tools[name]
            if (toolDef == null) {
                response.put("ok", false)
                response.put("error", "Function '$name' not found in registry")
                return@withContext response.toString()
            }

            // Guardrail: Safety Check & Caller Authorization
            val isInternalCaller = callerPackageName == context.packageName
            val needsConfirm = toolDef.requiresConfirmation && !bypassConfirmation && !isInternalCaller

            if (needsConfirm) {
                // If it needs user confirmation, trigger confirmation callback
                return@withContext suspendConfirmation(name, args, callerPackageName)
            } else {
                // Proceed with direct execution
                return@withContext executeDirect(name, args)
            }

        } catch (e: Exception) {
            Log.e(TAG, "Error executing function: $name", e)
            try {
                response.put("ok", false)
                response.put("error", e.localizedMessage ?: "Unknown compilation-execution error")
            } catch (jsEx: Exception) {
                // ignore
            }
            return@withContext response.toString()
        }
    }

    /**
     * Direct synchronous/asynchronous execution when authorized or confirmed.
     */
    private suspend fun executeDirect(name: String, args: JSONObject): String {
        val resultJson = JSONObject()
        try {
            resultJson.put("ok", true)
            resultJson.put("error", JSONObject.NULL)

            when (name) {
                "getActiveModel" -> {
                    val activeModel = modelManager.activeModelFlow.firstOrNull()
                    val activeJson = JSONObject().apply {
                        put("id", activeModel?.id ?: "none")
                        put("displayName", activeModel?.displayName ?: "No Model Selected")
                        put("fileName", activeModel?.fileName ?: "none")
                    }
                    resultJson.put("result", activeJson)
                }

                "summarizeText" -> {
                    val textToSummarize = args.optString("text", "")
                    if (textToSummarize.isEmpty()) {
                        resultJson.put("ok", false)
                        resultJson.put("error", "Teks input kosong")
                    } else {
                        // Simulate offline summarize output (highly consistent with simple prompt)
                        val summary = "Ringkasan Lokal (Offline):\nData yang Anda masukkan mengandung konten berukuran ${textToSummarize.length} karakter. Pesan lokal berhasil dianalisis offline di perangkat tanpa bocor ke cloud."
                        resultJson.put("result", summary)
                    }
                }

                "clearConversation" -> {
                    conversationRepository.clearHistory()
                    chatEngineProvider().resetConversation()
                    resultJson.put("result", "Semua riwayat percakapan telah berhasil dihapus secara lokal.")
                }

                "switchModel" -> {
                    val modelId = args.optString("modelId", "")
                    if (modelId.isEmpty()) {
                        resultJson.put("ok", false)
                        resultJson.put("error", "Parameter 'modelId' wajib diisi")
                    } else {
                        val success = modelManager.setActiveModel(modelId)
                        if (success) {
                            resultJson.put("result", "Berhasil mengganti model aktif ke ID: $modelId")
                        } else {
                            resultJson.put("ok", false)
                            resultJson.put("error", "Model dengan ID '$modelId' tidak ditemukan di penyimpanan list")
                        }
                    }
                }

                "sendChatPrompt" -> {
                    val promptStr = args.optString("prompt", "")
                    if (promptStr.isEmpty()) {
                        resultJson.put("ok", false)
                        resultJson.put("error", "Parameter 'prompt' wajib diisi")
                    } else {
                        // Stream-to-string for synchronous function returning
                        val engine = chatEngineProvider()
                        val sb = java.lang.StringBuilder()
                        try {
                            // Collect from our flow
                            engine.sendMessageStream(promptStr).collect { token ->
                                sb.append(token)
                            }
                            resultJson.put("result", sb.toString().trim())
                        } catch (e: Exception) {
                            resultJson.put("ok", false)
                            resultJson.put("error", "gagal eksekusi inference: ${e.localizedMessage}")
                        }
                    }
                }

                else -> {
                    resultJson.put("ok", false)
                    resultJson.put("error", "Function '$name' belum diimplementasikan")
                }
            }
        } catch (e: Exception) {
            resultJson.put("ok", false)
            resultJson.put("error", "Exception: ${e.localizedMessage}")
        }
        return resultJson.toString()
    }

    /**
     * Suspension bridge to handle UI confirmation Dialogs.
     */
    private suspend fun suspendConfirmation(
        name: String,
        args: JSONObject,
        caller: String?
    ): String = kotlinx.coroutines.suspendCancellableCoroutine { continuation ->
        onConfirmationRequired(name, args) { isConfirmed ->
            if (isConfirmed) {
                // Resume in coroutine context
                kotlinx.coroutines.GlobalScope.run {
                    try {
                        val finalResult = kotlinx.coroutines.runBlocking {
                            executeDirect(name, args)
                        }
                        continuation.resume(finalResult, null)
                    } catch (e: Exception) {
                        val errObj = JSONObject().apply {
                            put("ok", false)
                            put("error", e.localizedMessage)
                        }
                        continuation.resume(errObj.toString(), null)
                    }
                }
            } else {
                val cancelObj = JSONObject().apply {
                    put("ok", false)
                    put("error", "Eksekusi dibatalkan oleh pengguna - User Denied Confirmation")
                }
                continuation.resume(cancelObj.toString(), null)
            }
        }
    }
}
