package com.example.service

import androidx.appfunctions.AppFunction
import com.example.ServiceLocator
import kotlinx.coroutines.runBlocking
import org.json.JSONObject

/**
 * Android Jetpack AppFunctions integration showcase.
 * 
 * TODO: Once "androidx.appfunctions:appfunctions-compiler" is stable in the public repository,
 * uncomment the actual build.gradle.kts lines and let the annotation processor auto-registry these.
 *
 * For now, this class references the core AppFunctionExecutor to guarantee aligned business logic
 * across different IPC channels.
 */
class JetpackAppFunctionsDeclaration {

    @AppFunction
    fun sendChatPrompt(prompt: String): String {
        return runBlocking {
            try {
                val args = JSONObject().apply { put("prompt", prompt) }
                val responseStr = ServiceLocator.appFunctionExecutor.executeFunction(
                    name = "sendChatPrompt",
                    argumentsJson = args.toString(),
                    callerPackageName = "androidx.appfunctions.ipc",
                    bypassConfirmation = false
                )
                val responseObj = JSONObject(responseStr)
                if (responseObj.optBoolean("ok", false)) {
                    responseObj.getString("result")
                } else {
                    "Error: " + responseObj.optString("error", "gagal")
                }
            } catch (e: Exception) {
                "Error: ${e.localizedMessage}"
            }
        }
    }

    @AppFunction
    fun summarizeText(text: String): String {
        return runBlocking {
            try {
                val args = JSONObject().apply { put("text", text) }
                val responseStr = ServiceLocator.appFunctionExecutor.executeFunction(
                    name = "summarizeText",
                    argumentsJson = args.toString(),
                    callerPackageName = "androidx.appfunctions.ipc",
                    bypassConfirmation = false
                )
                val responseObj = JSONObject(responseStr)
                if (responseObj.optBoolean("ok", false)) {
                    responseObj.getString("result")
                } else {
                    "Error: " + responseObj.optString("error", "gagal")
                }
            } catch (e: Exception) {
                "Error: ${e.localizedMessage}"
            }
        }
    }

    @AppFunction
    fun getActiveModel(): String {
        return runBlocking {
            try {
                val responseStr = ServiceLocator.appFunctionExecutor.executeFunction(
                    name = "getActiveModel",
                    argumentsJson = "{}",
                    callerPackageName = "androidx.appfunctions.ipc",
                    bypassConfirmation = false
                )
                val responseObj = JSONObject(responseStr)
                if (responseObj.optBoolean("ok", false)) {
                    val result = responseObj.getJSONObject("result")
                    result.optString("displayName", "No Active Model")
                } else {
                    "Error: " + responseObj.optString("error", "gagal")
                }
            } catch (e: Exception) {
                "Error: ${e.localizedMessage}"
            }
        }
    }

    @AppFunction
    fun switchModel(modelId: String): Boolean {
        return runBlocking {
            try {
                val args = JSONObject().apply { put("modelId", modelId) }
                val responseStr = ServiceLocator.appFunctionExecutor.executeFunction(
                    name = "switchModel",
                    argumentsJson = args.toString(),
                    callerPackageName = "androidx.appfunctions.ipc",
                    bypassConfirmation = false
                )
                val responseObj = JSONObject(responseStr)
                responseObj.optBoolean("ok", false)
            } catch (e: Exception) {
                false
            }
        }
    }

    @AppFunction
    fun clearConversation(): Boolean {
         return runBlocking {
            try {
                val responseStr = ServiceLocator.appFunctionExecutor.executeFunction(
                    name = "clearConversation",
                    argumentsJson = "{}",
                    callerPackageName = "androidx.appfunctions.ipc",
                    bypassConfirmation = false
                )
                val responseObj = JSONObject(responseStr)
                responseObj.optBoolean("ok", false)
            } catch (e: Exception) {
                false
            }
        }
    }
}
