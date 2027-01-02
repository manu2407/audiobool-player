package org.wddp.server

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class WddpClient(private val baseUrl: String = "http://127.0.0.1:8765") {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun getCapabilities(): Result<String> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder().url("$baseUrl/v1/capabilities").get().build()
            val response = httpClient.newCall(request).execute()
            val body = response.body?.string() ?: ""
            if (response.isSuccessful) Result.success(body)
            else Result.failure(Exception("HTTP ${response.code}: $body"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getProviders(): Result<String> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder().url("$baseUrl/v1/providers").get().build()
            val response = httpClient.newCall(request).execute()
            val body = response.body?.string() ?: ""
            if (response.isSuccessful) Result.success(body)
            else Result.failure(Exception("HTTP ${response.code}: $body"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getStatus(): Result<String> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder().url("$baseUrl/v1/status").get().build()
            val response = httpClient.newCall(request).execute()
            val body = response.body?.string() ?: ""
            if (response.isSuccessful) Result.success(body)
            else Result.failure(Exception("HTTP ${response.code}: $body"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun search(query: String, mediaType: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val payload = JSONObject().apply {
                put("protocol", "WDDP/1.0")
                put("query", JSONObject().apply {
                    put("text", query)
                    put("media_type", mediaType)
                })
                put("options", JSONObject().apply {
                    put("max_results", 10)
                })
            }
            val body = payload.toString().toRequestBody(jsonMediaType)
            val request = Request.Builder().url("$baseUrl/v1/search").post(body).build()
            val response = httpClient.newCall(request).execute()
            val respBody = response.body?.string() ?: ""
            if (response.isSuccessful) Result.success(respBody)
            else Result.failure(Exception("HTTP ${response.code}: $respBody"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun listApiKeys(): Result<String> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder().url("$baseUrl/v1/auth/keys").get().build()
            val response = httpClient.newCall(request).execute()
            val body = response.body?.string() ?: ""
            if (response.isSuccessful) Result.success(body)
            else Result.failure(Exception("HTTP ${response.code}: $body"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun createApiKey(label: String): Result<Pair<String, String>> = withContext(Dispatchers.IO) {
        try {
            val payload = JSONObject().apply {
                put("label", label)
                put("user_id", "admin")
            }
            val body = payload.toString().toRequestBody(jsonMediaType)
            val request = Request.Builder().url("$baseUrl/v1/auth/keys").post(body).build()
            val response = httpClient.newCall(request).execute()
            val respBody = response.body?.string() ?: ""
            if (response.isSuccessful) {
                val json = JSONObject(respBody)
                val id = json.getString("id")
                val key = json.getString("key")
                Result.success(Pair(id, key))
            } else {
                Result.failure(Exception("HTTP ${response.code}: $respBody"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun revokeApiKey(id: String): Result<Boolean> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder().url("$baseUrl/v1/auth/keys/$id").delete().build()
            val response = httpClient.newCall(request).execute()
            Result.success(response.isSuccessful)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getSettings(): Result<String> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder().url("$baseUrl/v1/settings").get().build()
            val response = httpClient.newCall(request).execute()
            val body = response.body?.string() ?: ""
            if (response.isSuccessful) Result.success(body)
            else Result.failure(Exception("HTTP ${response.code}: $body"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun updateSettings(accessMode: String): Result<Boolean> = withContext(Dispatchers.IO) {
        try {
            val payload = JSONObject().apply {
                put("access_mode", accessMode)
            }
            val body = payload.toString().toRequestBody(jsonMediaType)
            val request = Request.Builder().url("$baseUrl/v1/settings").patch(body).build()
            val response = httpClient.newCall(request).execute()
            Result.success(response.isSuccessful)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
