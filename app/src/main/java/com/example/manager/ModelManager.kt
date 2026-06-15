package com.example.manager

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.BackendType
import com.example.data.LocalModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.modelDataStore: DataStore<Preferences> by preferencesDataStore(name = "model_preferences")

class ModelManager(private val context: Context) {

    companion object {
        private val KEY_ACTIVE_MODEL_ID = stringPreferencesKey("active_model_id")
        private val KEY_MODELS_LIST_JSON = stringPreferencesKey("models_list_json")
        private val KEY_BACKEND_TYPE = stringPreferencesKey("backend_type")
        private val KEY_TEMPERATURE = floatPreferencesKey("temperature")
        private val KEY_TOP_K = intPreferencesKey("top_k")
        private val KEY_TOP_P = floatPreferencesKey("top_p")
    }

    // Get list of all registered models
    val modelsFlow: Flow<List<LocalModel>> = context.modelDataStore.data.map { preferences ->
        val jsonStr = preferences[KEY_MODELS_LIST_JSON] ?: "[]"
        parseModelsJson(jsonStr)
    }

    // Get active model ID
    val activeModelIdFlow: Flow<String?> = context.modelDataStore.data.map { preferences ->
        preferences[KEY_ACTIVE_MODEL_ID]
    }

    // Get active model
    val activeModelFlow: Flow<LocalModel?> = context.modelDataStore.data.map { preferences ->
        val activeId = preferences[KEY_ACTIVE_MODEL_ID] ?: return@map null
        val jsonStr = preferences[KEY_MODELS_LIST_JSON] ?: "[]"
        val list = parseModelsJson(jsonStr)
        list.find { it.id == activeId }
    }

    // Get backend type
    val backendFlow: Flow<BackendType> = context.modelDataStore.data.map { preferences ->
        val name = preferences[KEY_BACKEND_TYPE] ?: BackendType.CPU.name
        try {
            BackendType.valueOf(name)
        } catch (e: Exception) {
            BackendType.CPU
        }
    }

    // Get temperature
    val temperatureFlow: Flow<Float> = context.modelDataStore.data.map { preferences ->
        preferences[KEY_TEMPERATURE] ?: 0.7f
    }

    // Get topK
    val topKFlow: Flow<Int> = context.modelDataStore.data.map { preferences ->
        preferences[KEY_TOP_K] ?: 40
    }

    // Get topP
    val topPFlow: Flow<Float> = context.modelDataStore.data.map { preferences ->
        preferences[KEY_TOP_P] ?: 0.9f
    }

    // Add a new model
    suspend fun addModel(model: LocalModel) {
        context.modelDataStore.edit { preferences ->
            val jsonStr = preferences[KEY_MODELS_LIST_JSON] ?: "[]"
            val currentList = parseModelsJson(jsonStr).toMutableList()
            
            // Avoid duplicate URIs or IDs
            currentList.removeAll { it.uriString == model.uriString }
            currentList.add(model)
            
            preferences[KEY_MODELS_LIST_JSON] = serializeModelsJson(currentList)
            
            // If no active model, set this as active
            if (preferences[KEY_ACTIVE_MODEL_ID] == null) {
                preferences[KEY_ACTIVE_MODEL_ID] = model.id
            }
        }
    }

    // Delete a model
    suspend fun removeModel(modelId: String) {
        context.modelDataStore.edit { preferences ->
            val jsonStr = preferences[KEY_MODELS_LIST_JSON] ?: "[]"
            val currentList = parseModelsJson(jsonStr).toMutableList()
            currentList.removeAll { it.id == modelId }
            
            preferences[KEY_MODELS_LIST_JSON] = serializeModelsJson(currentList)
            
            if (preferences[KEY_ACTIVE_MODEL_ID] == modelId) {
                preferences[KEY_ACTIVE_MODEL_ID] = currentList.firstOrNull()?.id ?: ""
            }
        }
    }

    // Set active model by ID
    suspend fun setActiveModel(modelId: String): Boolean {
        var success = false
        context.modelDataStore.edit { preferences ->
            val jsonStr = preferences[KEY_MODELS_LIST_JSON] ?: "[]"
            val list = parseModelsJson(jsonStr)
            if (list.any { it.id == modelId }) {
                preferences[KEY_ACTIVE_MODEL_ID] = modelId
                success = true
            }
        }
        return success
    }

    // Update inference settings
    suspend fun updateSettings(backend: BackendType, temp: Float, topK: Int, topP: Float) {
        context.modelDataStore.edit { preferences ->
            preferences[KEY_BACKEND_TYPE] = backend.name
            preferences[KEY_TEMPERATURE] = temp
            preferences[KEY_TOP_K] = topK
            preferences[KEY_TOP_P] = topP
        }
    }

    private fun parseModelsJson(jsonStr: String): List<LocalModel> {
        val list = mutableListOf<LocalModel>()
        try {
            val array = JSONArray(jsonStr)
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                list.add(
                    LocalModel(
                        id = obj.getString("id"),
                        displayName = obj.getString("displayName"),
                        uriString = obj.getString("uriString"),
                        fileName = obj.getString("fileName"),
                        sizeBytes = obj.getLong("sizeBytes"),
                        addedAt = obj.optLong("addedAt", System.currentTimeMillis())
                    )
                )
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return list
    }

    private fun serializeModelsJson(list: List<LocalModel>): String {
        val array = JSONArray()
        for (model in list) {
            val obj = JSONObject().apply {
                put("id", model.id)
                put("displayName", model.displayName)
                put("uriString", model.uriString)
                put("fileName", model.fileName)
                put("sizeBytes", model.sizeBytes)
                put("addedAt", model.addedAt)
            }
            array.put(obj)
        }
        return array.toString()
    }
}
