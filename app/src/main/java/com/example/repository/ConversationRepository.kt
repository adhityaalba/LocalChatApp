package com.example.repository

import android.content.Context
import android.util.Log
import com.example.data.ChatMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class ConversationRepository(private val context: Context) {

    private companion object {
        const val TAG = "ConversationRepository"
        const val HISTORY_FILE_NAME = "offline_chat_history.json"
    }

    private val historyFile = File(context.filesDir, HISTORY_FILE_NAME)
    private val _messagesState = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messagesFlow: StateFlow<List<ChatMessage>> = _messagesState.asStateFlow()

    init {
        loadHistorySync()
    }

    private fun loadHistorySync() {
        try {
            if (!historyFile.exists()) {
                _messagesState.value = emptyList()
                return
            }
            val content = historyFile.readText()
            val array = JSONArray(content)
            val list = mutableListOf<ChatMessage>()
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                list.add(
                    ChatMessage(
                        id = obj.getString("id"),
                        role = obj.getString("role"),
                        content = obj.getString("content"),
                        timestamp = obj.getLong("timestamp"),
                        isToolCall = obj.optBoolean("isToolCall", false),
                        isToolResponse = obj.optBoolean("isToolResponse", false)
                    )
                )
            }
            _messagesState.value = list
            Log.d(TAG, "Loaded ${list.size} historical chat messages successfully.")
        } catch (e: Exception) {
            Log.e(TAG, "Error loading offline history", e)
            _messagesState.value = emptyList()
        }
    }

    suspend fun saveMessage(message: ChatMessage) = withContext(Dispatchers.IO) {
        val currentList = _messagesState.value.toMutableList()
        currentList.removeAll { it.id == message.id }
        currentList.add(message)
        _messagesState.value = currentList
        persistToFile(currentList)
    }

    suspend fun deleteMessage(id: String) = withContext(Dispatchers.IO) {
        val currentList = _messagesState.value.toMutableList()
        currentList.removeAll { it.id == id }
        _messagesState.value = currentList
        persistToFile(currentList)
    }

    suspend fun clearHistory() = withContext(Dispatchers.IO) {
        _messagesState.value = emptyList()
        if (historyFile.exists()) {
            historyFile.delete()
        }
        Log.i(TAG, "Cleared offline conversation history successfully.")
    }

    private fun persistToFile(list: List<ChatMessage>) {
        try {
            val array = JSONArray()
            for (msg in list) {
                val obj = JSONObject().apply {
                    put("id", msg.id)
                    put("role", msg.role)
                    put("content", msg.content)
                    put("timestamp", msg.timestamp)
                    put("isToolCall", msg.isToolCall)
                    put("isToolResponse", msg.isToolResponse)
                }
                array.put(obj)
            }
            historyFile.writeText(array.toString(2))
        } catch (e: Exception) {
            Log.e(TAG, "Failed to persist chat messages to JSON file", e)
        }
    }
}
