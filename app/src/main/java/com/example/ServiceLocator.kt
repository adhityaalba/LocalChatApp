package com.example

import android.content.Context
import com.example.engine.LiteRtLmChatEngine
import com.example.manager.AppFunctionExecutor
import com.example.manager.ModelManager
import com.example.repository.ConversationRepository
import org.json.JSONObject

object ServiceLocator {

    private var initialized = false
    
    lateinit var modelManager: ModelManager
        private set
        
    lateinit var conversationRepository: ConversationRepository
        private set
        
    lateinit var chatEngine: LiteRtLmChatEngine
        private set
        
    lateinit var appFunctionExecutor: AppFunctionExecutor
        private set

    // Simple confirmation routing holder to let VM receive external state-changing requests
    var externalConfirmationCallback: ((functionName: String, args: JSONObject, onConfirm: (Boolean) -> Unit) -> Unit)? = null

    fun initialize(context: Context) {
        if (initialized) return
        val appContext = context.applicationContext
        
        modelManager = ModelManager(appContext)
        conversationRepository = ConversationRepository(appContext)
        chatEngine = LiteRtLmChatEngine(appContext)
        
        appFunctionExecutor = AppFunctionExecutor(
            context = appContext,
            modelManager = modelManager,
            conversationRepository = conversationRepository,
            chatEngineProvider = { chatEngine },
            onConfirmationRequired = { name, args, onConfirm ->
                val callback = externalConfirmationCallback
                if (callback != null) {
                    callback(name, args, onConfirm)
                } else {
                    // Fallback auto-reject if there is no UI listener bound currently
                    LogW("ServiceLocator", "No active confirmation callback found. Auto-rejecting external action: $name")
                    onConfirm(false)
                }
            }
        )
        
        initialized = true
    }

    private fun LogW(tag: String, msg: String) {
        android.util.Log.w(tag, msg)
    }
}
