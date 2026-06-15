package com.example.service

import android.app.Service
import android.content.Intent
import android.os.*
import android.util.Log
import com.example.ServiceLocator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject

class ChatFunctionService : Service() {

    companion object {
        private const val TAG = "ChatFunctionService"
        
        // Key constants for Bundle extras
        const val KEY_JSON_REQUEST = "json_request"
        const val KEY_JSON_RESPONSE = "json_response"
        
        // Message WHAT constants
        const val MSG_EXECUTE_FUNCTION = 100
    }

    private val serviceScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private lateinit var messenger: Messenger

    override fun onCreate() {
        super.onCreate()
        Log.i(TAG, "ChatFunctionService created.")
        ServiceLocator.initialize(applicationContext)
        messenger = Messenger(IncomingHandler(this))
    }

    override fun onBind(intent: Intent?): IBinder? {
        Log.i(TAG, "Client bound to ChatFunctionService.")
        return messenger.binder
    }

    override fun onDestroy() {
        super.onDestroy()
        Log.i(TAG, "ChatFunctionService destroyed.")
    }

    /**
     * Handler to process incoming messenger IPC queries safely.
     */
    private class IncomingHandler(private val service: ChatFunctionService) : Handler(Looper.getMainLooper()) {
        override fun handleMessage(msg: Message) {
            if (msg.what == MSG_EXECUTE_FUNCTION) {
                val dataBundle = msg.data ?: return
                val requestJson = dataBundle.getString(KEY_JSON_REQUEST) ?: ""
                val replyTo = msg.replyTo

                if (requestJson.isEmpty()) {
                    sendErrorReply(replyTo, "Request JSON string is empty")
                    return
                }

                // Resolve caller package name for security validation
                val callingUid = msg.sendingUid
                val callerPackage = service.packageManager.getNameForUid(callingUid)
                Log.d(TAG, "Incoming IPC call from UID: $callingUid ($callerPackage)")

                // Run execution in the service's coroutine scope
                service.serviceScope.launch {
                    try {
                        val reqObj = JSONObject(requestJson)
                        val functionName = reqObj.getString("function")
                        val argsObj = reqObj.optJSONObject("arguments")
                        val argsStr = argsObj?.toString() ?: "{}"

                        val executor = ServiceLocator.appFunctionExecutor
                        val responseJson = executor.executeFunction(
                            name = functionName,
                            argumentsJson = argsStr,
                            callerPackageName = callerPackage,
                            bypassConfirmation = false
                        )

                        sendResponseReply(replyTo, responseJson)

                    } catch (e: Exception) {
                        Log.e(TAG, "Error parsing incoming IPC request", e)
                        sendErrorReply(replyTo, "Error parsing JSON: ${e.localizedMessage}")
                    }
                }
            } else {
                super.handleMessage(msg)
            }
        }

        private fun sendResponseReply(replyTo: Messenger?, jsonResponse: String) {
            if (replyTo == null) return
            try {
                val bundle = Bundle().apply {
                    putString(KEY_JSON_RESPONSE, jsonResponse)
                }
                val msg = Message.obtain(null, MSG_EXECUTE_FUNCTION).apply {
                    data = bundle
                }
                replyTo.send(msg)
            } catch (e: RemoteException) {
                Log.e(TAG, "Failed replying to client", e)
            }
        }

        private fun sendErrorReply(replyTo: Messenger?, errorMessage: String) {
            val errObj = JSONObject().apply {
                put("ok", false)
                put("result", JSONObject.NULL)
                put("error", errorMessage)
            }
            sendResponseReply(replyTo, errObj.toString())
        }
    }
}
