package com.example.data

import java.io.Serializable

enum class EngineStatus {
    BELUM_DIPILIH,
    LOADING,
    READY,
    GENERATING,
    ERROR
}

enum class BackendType {
    CPU,
    GPU
}

data class ChatMessage(
    val id: String,
    val role: String, // "user", "assistant" (or "tool", "system")
    val content: String,
    val timestamp: Long = System.currentTimeMillis(),
    val isToolCall: Boolean = false,
    val isToolResponse: Boolean = false
) : Serializable

data class LocalModel(
    val id: String,
    val displayName: String,
    val uriString: String,
    val fileName: String,
    val sizeBytes: Long,
    val addedAt: Long = System.currentTimeMillis()
) : Serializable

data class ChatUiState(
    val messages: List<ChatMessage> = emptyList(),
    val activeModel: LocalModel? = null,
    val status: EngineStatus = EngineStatus.BELUM_DIPILIH,
    val error: String? = null,
    val isGenerating: Boolean = false,
    val selectedBackend: BackendType = BackendType.CPU,
    val temperature: Float = 0.7f,
    val topK: Int = 40,
    val topP: Float = 0.9f
) : Serializable
