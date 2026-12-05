package com.pagescan.ai.vision

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class LibraryAssistant {
    private val client = OkHttpClient.Builder().callTimeout(30, TimeUnit.SECONDS).build()
    fun answer(apiKey: String, question: String, retrievedContext: String): String {
        val system = "Answer only from the supplied local library records. The records are the only source of truth. " +
            "If they do not contain the answer, say that the local library has no matching information. Do not add outside facts."
        val body = JSONObject().put("model", "gpt-4o-mini").put("messages", JSONArray()
            .put(JSONObject().put("role", "system").put("content", system))
            .put(JSONObject().put("role", "user").put("content", "LOCAL LIBRARY CONTEXT:\n$retrievedContext\n\nQUESTION:\n$question")))
            .put("max_tokens", 240)
        val request = Request.Builder().url("https://api.openai.com/v1/chat/completions")
            .header("Authorization", "Bearer $apiKey").post(body.toString().toRequestBody("application/json".toMediaType())).build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return "Consulta IA no disponible (${response.code}). Registros locales:\n$retrievedContext"
            return JSONObject(response.body?.string().orEmpty()).getJSONArray("choices").getJSONObject(0)
                .getJSONObject("message").getString("content").trim()
        }
    }
}
