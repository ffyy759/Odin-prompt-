package com.example.data

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.util.Log
import com.example.util.FirebaseManager
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

data class ImageKitUploadResult(
    val url: String,
    val fileId: String,
    val name: String = ""
)

object ImageKitUploadService {

    private const val TAG = "ImageKitUploadService"
    private const val PREFS_NAME = "imagekit_worker_prefs"
    private const val KEY_WORKER_URL = "cloudflare_worker_url"

    // Default Cloudflare Worker URL deployed by user
    const val DEFAULT_WORKER_URL = "https://wandering-band-9048.singharman57863.workers.dev"
    const val IMAGEKIT_URL_ENDPOINT = "https://ik.imagekit.io/2hflzwteu"

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(60, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private fun getPrefs(context: Context): SharedPreferences {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun getWorkerUrl(context: Context): String {
        val saved = getPrefs(context).getString(KEY_WORKER_URL, null)
        return if (saved.isNullOrBlank() || saved.contains("promptvault-imagekit-proxy.workers.dev")) {
            DEFAULT_WORKER_URL
        } else {
            saved
        }
    }

    fun setWorkerUrl(context: Context, url: String) {
        getPrefs(context).edit().putString(KEY_WORKER_URL, url.trim()).apply()
    }

    /**
     * Retrieves the current administrator's Firebase ID token for authenticating requests
     * to the ImageKit Cloudflare Worker proxy.
     */
    private suspend fun getAdminAuthToken(context: Context): String? {
        val user = FirebaseAuth.getInstance().currentUser
        return if (user != null) {
            suspendCancellableCoroutine { continuation ->
                user.getIdToken(false)
                    .addOnSuccessListener { tokenResult ->
                        if (continuation.isActive) continuation.resume(tokenResult.token)
                    }
                    .addOnFailureListener {
                        if (continuation.isActive) continuation.resume(null)
                    }
            }
        } else {
            FirebaseManager.getFreshIdToken(context, false)
        }
    }

    /**
     * Compresses the selected image URI and uploads it via the Cloudflare Worker proxy,
     * which securely forwards it to ImageKit.io REST API without exposing secrets.
     * Returns the resulting ImageKit public URL and fileId.
     */
    suspend fun uploadImageDetailed(
        context: Context,
        imageUri: Uri,
        customFileName: String? = null,
        targetWorkerUrl: String? = null
    ): Result<ImageKitUploadResult> = withContext(Dispatchers.IO) {
        try {
            val workerEndpoint = (targetWorkerUrl ?: getWorkerUrl(context)).trim()

            if (workerEndpoint.isBlank() || workerEndpoint == "https://") {
                return@withContext Result.failure(
                    Exception("Cloudflare Worker URL is not configured.")
                )
            }

            // 1. Convert Uri to compressed Base64 string
            val base64Data = uriToBase64(context, imageUri)
                ?: return@withContext Result.failure(Exception("Failed to read and process image from device."))

            val fileName = customFileName ?: "prompt_${System.currentTimeMillis()}.jpg"

            // 2. Prepare JSON body for Cloudflare Worker
            val jsonPayload = JSONObject().apply {
                put("imageBase64", base64Data)
                put("fileName", fileName)
            }

            val mediaType = "application/json; charset=utf-8".toMediaType()
            val requestBody = jsonPayload.toString().toRequestBody(mediaType)

            // 3. Attach Firebase ID token as Bearer authorization
            val idToken = getAdminAuthToken(context)
            val requestBuilder = Request.Builder()
                .url(workerEndpoint)
                .post(requestBody)

            if (!idToken.isNullOrBlank()) {
                requestBuilder.addHeader("Authorization", "Bearer $idToken")
            }

            val request = requestBuilder.build()

            // 4. Execute HTTP call to Cloudflare Worker
            val response = httpClient.newCall(request).execute()
            val responseString = response.body?.string() ?: ""

            if (!response.isSuccessful) {
                val errorMsg = try {
                    val errorJson = JSONObject(responseString)
                    errorJson.optString("error", "HTTP ${response.code}: ${response.message}")
                } catch (e: Exception) {
                    "HTTP ${response.code}: ${response.message}"
                }
                return@withContext Result.failure(Exception(errorMsg))
            }

            // 4. Parse ImageKit public URL and fileId from Worker response
            val responseJson = JSONObject(responseString)
            val publicUrl = responseJson.optString("url")
            val fileId = responseJson.optString("fileId")
            val name = responseJson.optString("name")

            if (publicUrl.isNotBlank()) {
                Result.success(ImageKitUploadResult(url = publicUrl, fileId = fileId, name = name))
            } else {
                val err = responseJson.optString("error", "Worker did not return a valid ImageKit public URL.")
                Result.failure(Exception(err))
            }

        } catch (e: Exception) {
            Log.e(TAG, "Cloudflare Worker upload failed", e)
            Result.failure(Exception(e.localizedMessage ?: "Failed to connect to Cloudflare Worker."))
        }
    }

    suspend fun uploadImage(
        context: Context,
        imageUri: Uri,
        customFileName: String? = null,
        targetWorkerUrl: String? = null
    ): Result<String> {
        val result = uploadImageDetailed(context, imageUri, customFileName, targetWorkerUrl)
        return result.map { it.url }
    }

    /**
     * Deletes an image from ImageKit via the Cloudflare Worker proxy.
     * Takes either the ImageKit fileId or the public ImageKit URL.
     */
    suspend fun deleteImage(
        context: Context,
        fileId: String? = null,
        imageUrl: String? = null,
        targetWorkerUrl: String? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val workerEndpoint = (targetWorkerUrl ?: getWorkerUrl(context)).trim()

            if (workerEndpoint.isBlank() || workerEndpoint == "https://") {
                return@withContext Result.failure(Exception("Cloudflare Worker URL is not configured."))
            }

            if (fileId.isNullOrBlank() && imageUrl.isNullOrBlank()) {
                return@withContext Result.failure(Exception("Neither fileId nor imageUrl was provided for deletion."))
            }

            val jsonPayload = JSONObject().apply {
                put("action", "deleteImage")
                put("deleteImage", true)
                if (!fileId.isNullOrBlank()) put("fileId", fileId)
                if (!imageUrl.isNullOrBlank()) {
                    put("url", imageUrl)
                    put("fileUrl", imageUrl)
                    put("imageUrl", imageUrl)
                }
            }

            val mediaType = "application/json; charset=utf-8".toMediaType()
            val requestBody = jsonPayload.toString().toRequestBody(mediaType)

            val idToken = getAdminAuthToken(context)
            val requestBuilder = Request.Builder()
                .url(workerEndpoint)
                .post(requestBody)

            if (!idToken.isNullOrBlank()) {
                requestBuilder.addHeader("Authorization", "Bearer $idToken")
            }

            val request = requestBuilder.build()

            val response = httpClient.newCall(request).execute()
            val responseString = response.body?.string() ?: ""

            if (!response.isSuccessful) {
                val errorMsg = try {
                    val errorJson = JSONObject(responseString)
                    errorJson.optString("error", "HTTP ${response.code}: ${response.message}")
                } catch (e: Exception) {
                    "HTTP ${response.code}: ${response.message}"
                }
                return@withContext Result.failure(Exception(errorMsg))
            }

            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "Cloudflare Worker image delete failed", e)
            Result.failure(Exception(e.localizedMessage ?: "Failed to delete image via Cloudflare Worker."))
        }
    }

    /**
     * Reads image from device URI, downsamples if larger than 1280px,
     * and compresses to JPEG Base64 for fast and lightweight network transfer.
     */
    private fun uriToBase64(context: Context, uri: Uri): String? {
        return try {
            val inputStream: InputStream? = context.contentResolver.openInputStream(uri)
            val originalBitmap = BitmapFactory.decodeStream(inputStream)
            inputStream?.close()

            if (originalBitmap == null) return null

            val maxDimension = 1280
            val width = originalBitmap.width
            val height = originalBitmap.height
            val scaledBitmap = if (width > maxDimension || height > maxDimension) {
                val ratio = width.toFloat() / height.toFloat()
                val targetW = if (ratio > 1) maxDimension else (maxDimension * ratio).toInt()
                val targetH = if (ratio > 1) (maxDimension / ratio).toInt() else maxDimension
                Bitmap.createScaledBitmap(originalBitmap, targetW, targetH, true)
            } else {
                originalBitmap
            }

            val outputStream = ByteArrayOutputStream()
            scaledBitmap.compress(Bitmap.CompressFormat.JPEG, 85, outputStream)
            val byteArray = outputStream.toByteArray()
            outputStream.close()

            Base64.encodeToString(byteArray, Base64.NO_WRAP)
        } catch (e: Exception) {
            Log.e(TAG, "Error encoding image to base64", e)
            null
        }
    }
}
