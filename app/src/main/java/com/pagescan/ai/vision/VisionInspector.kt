package com.pagescan.ai.vision

import android.util.Base64
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

data class InspectionResult(val passed: Boolean, val details: String, val firstPage: Int? = null, val secondPage: Int? = null)

class VisionInspector {
    private val client = OkHttpClient.Builder().callTimeout(45, TimeUnit.SECONDS).build()

    fun inspect(apiKey: String, image: File, expectedPage: Int): InspectionResult {
        val encoded = Base64.encodeToString(image.readBytes(), Base64.NO_WRAP)
        val prompt = "Inspect this open book spread for a scanner quality check. Read both printed page numbers if visible. " +
            "Expected pages are $expectedPage and ${expectedPage + 1}. Report page order, upside-down orientation, torn/folded/obstructed pages, and blur/readability. " +
            "Return ONLY JSON: {\"left_page\":number|null,\"right_page\":number|null,\"orientation_ok\":boolean,\"damage\":string,\"readable\":boolean,\"summary\":string}. Do not guess unreadable page numbers."
        val content = JSONArray()
            .put(JSONObject().put("type", "text").put("text", prompt))
            .put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$encoded")))
        val body = JSONObject().put("model", "gpt-4o-mini")
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", content)))
            .put("max_tokens", 300)
        val request = Request.Builder().url("https://api.openai.com/v1/chat/completions")
            .header("Authorization", "Bearer $apiKey")
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return InspectionResult(false, "OpenAI error ${response.code}: ${response.body?.string()?.take(240)}")
            val raw = JSONObject(response.body?.string().orEmpty()).getJSONArray("choices").getJSONObject(0)
                .getJSONObject("message").getString("content")
            val parsed = JSONObject(raw.replace("```json", "").replace("```", "").trim())
            val left = parsed.optInt("left_page", -1).takeIf { it >= 0 }
            val right = parsed.optInt("right_page", -1).takeIf { it >= 0 }
            val summary = parsed.optString("summary", "Inspección completada") + " · " + parsed.optString("damage", "Sin daño reportado")
            val sequenceOk = left == expectedPage && right == expectedPage + 1
            val damage = parsed.optString("damage", "unknown").trim()
            val noDamage = damage.isBlank() || damage.equals("none", true) || damage.equals("no", true) || damage.equals("no visible damage", true)
            val passed = sequenceOk && parsed.optBoolean("orientation_ok", false) && parsed.optBoolean("readable", false) && noDamage
            return InspectionResult(passed, summary, left, right)
        }
    }
}
