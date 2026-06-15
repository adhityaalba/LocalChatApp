package com.example.viewmodel

import android.app.Application
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ServiceLocator
import com.example.data.*
import com.example.manager.AppFunctionExecutor
import com.example.manager.ModelManager
import com.example.repository.ConversationRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

data class PendingConfirmation(
    val id: String = UUID.randomUUID().toString(),
    val functionName: String,
    val description: String,
    val onResult: (Boolean) -> Unit
)

class ChatViewModel(application: Application) : AndroidViewModel(application) {

    private companion object {
        const val TAG = "ChatViewModel"
    }

    private val context: Context get() = getApplication<Application>().applicationContext

    val modelManager: ModelManager
    val conversationRepository: ConversationRepository

    private val _uiState = MutableStateFlow(ChatUiState())
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    // Hold the list of registered models
    private val _registeredModels = MutableStateFlow<List<LocalModel>>(emptyList())
    val registeredModels: StateFlow<List<LocalModel>> = _registeredModels.asStateFlow()

    // Hold active job references
    private var modelLoadJob: Job? = null
    private var inferenceJob: Job? = null

    // Handlers for tool calls
    private val _pendingConfirmation = MutableStateFlow<PendingConfirmation?>(null)
    val pendingConfirmation: StateFlow<PendingConfirmation?> = _pendingConfirmation.asStateFlow()

    init {
        // Initialize central database/engines
        ServiceLocator.initialize(context)
        modelManager = ServiceLocator.modelManager
        conversationRepository = ServiceLocator.conversationRepository

        // Bind incoming IPC confirmation listener back to our UI flow
        ServiceLocator.externalConfirmationCallback = { funcName, args, onConfirm ->
            requestUserConfirmation(funcName, args, onConfirm)
        }

        // 1. Observe registered models
        viewModelScope.launch {
            modelManager.modelsFlow.collect { list ->
                _registeredModels.value = list
            }
        }

        // Scan /data/local/tmp/llm/ dan register semua .litertlm yang ditemukan
        viewModelScope.launch {
            scanAndRegisterLocalModels()
        }

        // 2. Observe chat history
        viewModelScope.launch {
            conversationRepository.messagesFlow.collect { history ->
                _uiState.update { it.copy(messages = history) }
            }
        }

        // 3. Observe active model and trigger re-initialization
        viewModelScope.launch {
            combine(
                modelManager.activeModelFlow,
                modelManager.backendFlow,
                modelManager.temperatureFlow,
                modelManager.topKFlow,
                modelManager.topPFlow
            ) { activeModel, backend, temp, topK, topP ->
                InferenceParams(activeModel, backend, temp, topK, topP)
            }.collect { params ->
                _uiState.update {
                    it.copy(
                        activeModel = params.model,
                        selectedBackend = params.backend,
                        temperature = params.temp,
                        topK = params.topK,
                        topP = params.topP
                    )
                }

                if (params.model != null) {
                    reinitializeEngine(params.model, params.backend)
                } else {
                    _uiState.update { it.copy(status = EngineStatus.BELUM_DIPILIH) }
                }
            }
        }
    }

    private data class InferenceParams(
        val model: LocalModel?,
        val backend: BackendType,
        val temp: Float,
        val topK: Int,
        val topP: Float
    )

    /**
     * Scan /data/local/tmp/llm/ dan register semua .litertlm yang ditemukan.
     * Model baru ditambahkan, model yang sudah ada di-skip.
     */
    private suspend fun scanAndRegisterLocalModels() {
        val llmDir = File("/data/local/tmp/llm/")
        if (!llmDir.exists() || !llmDir.isDirectory) {
            Log.w(TAG, "Dir ${llmDir.path} tidak ditemukan.")
            return
        }

        val modelFiles = llmDir.listFiles { f -> f.extension == "litertlm" } ?: emptyArray()
        Log.i(TAG, "Ditemukan ${modelFiles.size} model di ${llmDir.path}")

        val existing = modelManager.modelsFlow.first()
        val existingPaths = existing.map { it.uriString }.toSet()

        for (file in modelFiles.sortedBy { it.name }) {
            if (file.absolutePath in existingPaths) continue
            val rawName = file.nameWithoutExtension
            val displayName = rawName
                .replace("_", " ")
                .replace("-", " ")
                .replace("  ", " ")
                .trim()
                .replaceFirstChar { it.uppercase() }
            val model = LocalModel(
                id = rawName,
                displayName = displayName,
                uriString = file.absolutePath,
                fileName = file.name,
                sizeBytes = file.length()
            )
            modelManager.addModel(model)
            Log.i(TAG, "Registered: ${displayName} (${file.length() / (1024 * 1024)} MB)")
        }
    }

    /** Refresh daftar model dari disk (bisa dipanggil manual). */
    fun refreshModels() {
        viewModelScope.launch { scanAndRegisterLocalModels() }
    }

    /**
     * Safely triggers reloading LiteRT-LM in the background.
     */
    private fun reinitializeEngine(model: LocalModel, backend: BackendType) {
        modelLoadJob?.cancel()
        modelLoadJob = viewModelScope.launch {
            _uiState.update { it.copy(status = EngineStatus.LOADING, error = null) }

            try {
                // Ensure SAF URI is copied to local private space to get an absolute path
                val localPath = resolveLocalFilePath(model)
                if (localPath == null) {
                    _uiState.update {
                        it.copy(
                            status = EngineStatus.ERROR,
                            error = "Gagal memproses path model offline (URI tidak valid atau kosong)"
                        )
                    }
                    return@launch
                }

                // Inisialisasi engine di background coroutine (initialize sekarang suspend)
                val engine = ServiceLocator.chatEngine
                engine.close()
                engine.initialize(localPath, backend) // suspend — aman dipanggil dari sini

                _uiState.update { it.copy(status = EngineStatus.READY) }
                Log.d(TAG, "LiteRT-LM load successfully resolved on background threads")
            } catch (e: Exception) {
                Log.e(TAG, "Error resolving LiteRT model loading", e)
                _uiState.update { it.copy(status = EngineStatus.ERROR, error = e.localizedMessage) }
            }
        }
    }

    /**
     * Copies selected SAF files to internal cache directory if they represent remote content:uri,
     * giving a highly reliable absolute path for LiteRT-LM binary inference.
     */
    private fun resolveLocalFilePath(model: LocalModel): String? {
        val uriStr = model.uriString
        if (uriStr.startsWith("/")) {
            return uriStr
        }

        try {
            val uri = Uri.parse(uriStr)
            val cacheDir = File(context.cacheDir, "offline_models")
            if (!cacheDir.exists()) cacheDir.mkdirs()

            val destFile = File(cacheDir, model.fileName)

            // If the local cached file exists and matches size, we can avoid re-copying
            if (destFile.exists() && destFile.length() > 0) {
                return destFile.absolutePath
            }

            // Copy streams
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output)
                }
            }
            return destFile.absolutePath
        } catch (e: Exception) {
            Log.e(TAG, "Error copying SAF URI to local cache directory file", e)
            return null
        }
    }

    /**
     * Sends message and handles token streaming logic.
     */
    fun sendMessage(userText: String) {
        if (userText.trim().isEmpty() || _uiState.value.isGenerating) return

        viewModelScope.launch {
            // 1. Save user chat message
            val userMsg = ChatMessage(
                id = UUID.randomUUID().toString(),
                role = "user",
                content = userText
            )
            conversationRepository.saveMessage(userMsg)

            // 2. Prepare Assistant visual bubble
            val assistantMsgId = UUID.randomUUID().toString()
            val assistantMsg = ChatMessage(
                id = assistantMsgId,
                role = "assistant",
                content = ""
            )
            conversationRepository.saveMessage(assistantMsg)

            _uiState.update { it.copy(isGenerating = true, status = EngineStatus.GENERATING) }

            inferenceJob = viewModelScope.launch {
                val fullResponse = StringBuilder()
                try {
                    val engine = ServiceLocator.chatEngine
                    engine.sendMessageStream(userText).collect { token ->
                        fullResponse.append(token)
                        val updatedMsg = assistantMsg.copy(content = fullResponse.toString())
                        conversationRepository.saveMessage(updatedMsg)
                    }

                    // Done with generation
                    _uiState.update { it.copy(isGenerating = false, status = EngineStatus.READY) }

                    // Trigger tool parsing check defensively
                    checkAndExecuteToolCalls(assistantMsgId, fullResponse.toString())

                } catch (e: Exception) {
                    _uiState.update {
                        it.copy(
                            isGenerating = false,
                            status = EngineStatus.READY,
                            error = "Error: ${e.localizedMessage}"
                        )
                    }
                }
            }
        }
    }

    /**
     * Dynamic Tool-call (Function Calling) Parser.
     * Checks if the AI generated response is indeed a tool call JSON schema.
     */
    private suspend fun checkAndExecuteToolCalls(msgId: String, text: String) {
        val trimmed = text.trim()
        if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
            try {
                val json = JSONObject(trimmed)
                if (json.has("tool")) {
                    val toolName = json.getString("tool")
                    val argumentsObj = json.optJSONObject("arguments") ?: JSONObject()

                    // Mark model's raw bubble as tool call representation
                    val currentHistory = _uiState.value.messages
                    val messageToUpdate = currentHistory.find { it.id == msgId }
                    if (messageToUpdate != null) {
                        conversationRepository.saveMessage(
                            messageToUpdate.copy(isToolCall = true)
                        )
                    }

                    // Guardrails validation:
                    // Only auto-execute: 'getActiveModel' and 'summarizeText'
                    val isAutoAllowed = toolName == "getActiveModel" || toolName == "summarizeText"

                    if (isAutoAllowed) {
                        executeToolDirectly(toolName, argumentsObj)
                    } else {
                        // Needs direct confirmation!
                        requestUserConfirmation(toolName, argumentsObj) { isApproved ->
                            if (isApproved) {
                                viewModelScope.launch {
                                    executeToolDirectly(toolName, argumentsObj)
                                }
                            } else {
                                viewModelScope.launch {
                                    val rejectMsg = ChatMessage(
                                        id = UUID.randomUUID().toString(),
                                        role = "assistant",
                                        content = "Eksekusi tool '$toolName' ditolak oleh pengguna.",
                                        isToolResponse = true
                                    )
                                    conversationRepository.saveMessage(rejectMsg)
                                }
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                // Defensive: not a valid JSON or tool format
                Log.d(TAG, "Parsing tool JSON skipped: text wasn't a valid action schema.")
            }
        }
    }

    private suspend fun executeToolDirectly(name: String, arguments: JSONObject) {
        // Save tool invocation text to conversation
        val toolResponseId = UUID.randomUUID().toString()
        val runningMsg = ChatMessage(
            id = toolResponseId,
            role = "assistant",
            content = "[Sistem] Menjalankan tool offline '$name'...",
            isToolResponse = true
        )
        conversationRepository.saveMessage(runningMsg)

        val executor = ServiceLocator.appFunctionExecutor
        val rawResultStr = executor.executeFunction(
            name = name,
            argumentsJson = arguments.toString(),
            callerPackageName = context.packageName,
            bypassConfirmation = true // Bypass as we already went through confirmation dialog or it's auto-allowed
        )

        // Parse result and feed back inline
        try {
            val resultObj = JSONObject(rawResultStr)
            val isSuccess = resultObj.optBoolean("ok", false)
            val content = if (isSuccess) {
                val resVal = resultObj.get("result")
                val formatted = if (resVal is JSONObject) {
                    resVal.toString(2)
                } else {
                    resVal.toString()
                }
                "Tool Call '$name' Berhasil!\nOutput: $formatted"
            } else {
                "Tool Call '$name' Gagal.\nError: ${resultObj.optString("error", "gagal")}"
            }

            conversationRepository.saveMessage(
                runningMsg.copy(content = content)
            )
        } catch (e: Exception) {
            conversationRepository.saveMessage(
                runningMsg.copy(content = "Gagal memproses output tool: ${e.localizedMessage}")
            )
        }
    }

    /**
     * Spawns an interactive confirmation dialog inside the application UI.
     */
    private fun requestUserConfirmation(funcName: String, args: JSONObject, onResult: (Boolean) -> Unit) {
        val description = when (funcName) {
            "clearConversation" -> "Aplikasi ingin menghapus seluruh riwayat obrolan/chat lokal Anda."
            "switchModel" -> {
                val targetId = args.optString("modelId", "unknown")
                "Aplikasi ingin mendiskoneksikan model lama dan mengaktifkan model baru dengan ID: '$targetId'."
            }

            else -> "Aplikasi ingin mengeksekusi fungsi sistem lokal '$funcName'."
        }

        _pendingConfirmation.value = PendingConfirmation(
            functionName = funcName,
            description = description,
            onResult = { confirmed ->
                _pendingConfirmation.value = null
                onResult(confirmed)
            }
        )
    }

    /**
     * Stop streaming generation.
     */
    fun stopGeneration() {
        Log.i(TAG, "Stopping active streaming inference.")
        inferenceJob?.cancel()
        _uiState.update { it.copy(isGenerating = false, status = EngineStatus.READY) }
    }

    /**
     * Clear all chat history.
     */
    fun clearChat() {
        viewModelScope.launch {
            conversationRepository.clearHistory()
            ServiceLocator.chatEngine.resetConversation()
            _uiState.update { it.copy(error = null) }
        }
    }

    /**
     * Add a selected model.
     */
    fun registerModel(displayName: String, uriStr: String, fileName: String, sizeBytes: Long) {
        viewModelScope.launch {
            val modelId = UUID.randomUUID().toString()
            val newModel = LocalModel(
                id = modelId,
                displayName = displayName,
                uriString = uriStr,
                fileName = fileName,
                sizeBytes = sizeBytes
            )
            modelManager.addModel(newModel)
            Log.i(TAG, "Registered model offline successfully: ${newModel.displayName}")
        }
    }

    /**
     * Remove a model.
     */
    fun removeModel(modelId: String) {
        viewModelScope.launch {
            modelManager.removeModel(modelId)
        }
    }

    /**
     * Activate active model.
     */
    fun selectActiveModel(modelId: String) {
        viewModelScope.launch {
            modelManager.setActiveModel(modelId)
        }
    }

    /**
     * Updates settings.
     */
    fun saveSettings(backend: BackendType, temp: Float, topK: Int, topP: Float) {
        viewModelScope.launch {
            modelManager.updateSettings(backend, temp, topK, topP)
        }
    }

    override fun onCleared() {
        super.onCleared()
        ServiceLocator.chatEngine.close()
    }
}
