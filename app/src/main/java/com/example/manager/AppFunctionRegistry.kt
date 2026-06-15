package com.example.manager

import org.json.JSONArray
import org.json.JSONObject

data class ToolDefinition(
    val name: String,
    val description: String,
    val parametersJson: String, // JSON Schema representation
    val requiresConfirmation: Boolean = false
)

object AppFunctionRegistry {

    // Pre-registered local tools
    val tools: Map<String, ToolDefinition> = mapOf(
        "getActiveModel" to ToolDefinition(
            name = "getActiveModel",
            description = "Mendapatkan nama dan ID model LLM lokal yang sedang aktif saat ini.",
            parametersJson = """
                {
                  "type": "object",
                  "properties": {}
                }
            """.trimIndent(),
            requiresConfirmation = false
        ),
        "summarizeText" to ToolDefinition(
            name = "summarizeText",
            description = "Meringkas teks panjang yang dimasukkan menjadi ringkasan singkat padat offline.",
            parametersJson = """
                {
                  "type": "object",
                  "properties": {
                    "text": {
                      "type": "string",
                      "description": "Teks panjang yang ingin diringkas"
                    }
                  },
                  "required": ["text"]
                }
            """.trimIndent(),
            requiresConfirmation = false
        ),
        "clearConversation" to ToolDefinition(
            name = "clearConversation",
            description = "Menghapus semua riwayat percakapan chat aktif saat ini secara permanen.",
            parametersJson = """
                {
                  "type": "object",
                  "properties": {}
                }
            """.trimIndent(),
            requiresConfirmation = true // Guardrail: needs authorization/confirmation
        ),
        "switchModel" to ToolDefinition(
            name = "switchModel",
            description = "Mengganti model AI aktif dengan model ID lainnya.",
            parametersJson = """
                {
                  "type": "object",
                  "properties": {
                    "modelId": {
                      "type": "string",
                      "description": "ID unik model baru yang ingin diaktifkan"
                    }
                  },
                  "required": ["modelId"]
                }
            """.trimIndent(),
            requiresConfirmation = true // Guardrail: needs confirmation
        ),
        "sendChatPrompt" to ToolDefinition(
            name = "sendChatPrompt",
            description = "Mengirimkan pesan prompt baru ke obrolan lokal dan mengembalikan hasilnya.",
            parametersJson = """
                {
                  "type": "object",
                  "properties": {
                    "prompt": {
                      "type": "string",
                      "description": "Pertanyaan atau prompt obrolan yang dikirim ke LLM"
                    }
                  },
                  "required": ["prompt"]
                }
            """.trimIndent(),
            requiresConfirmation = false
        )
    )

    /**
     * Returns the full listing of tools in standard JSON schema format for the LLM context.
     */
    fun getToolsJsonSchema(): String {
        try {
            val arr = JSONArray()
            for ((_, tool) in tools) {
                val obj = JSONObject().apply {
                    put("name", tool.name)
                    put("description", tool.description)
                    put("parameters", JSONObject(tool.parametersJson))
                }
                arr.put(obj)
            }
            return arr.toString(2)
        } catch (e: Exception) {
            return "[]"
        }
    }
}
