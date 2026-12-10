package com.example.ai

import android.content.Context
import android.graphics.Bitmap
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

// ============================================================================
// 25+ CLIENT-SIDE AI PROVIDERS & MODELS FOR IMAGE-TO-PROMPT
// ============================================================================

enum class TargetAiFormat(
    val formatKey: String,
    val displayName: String,
    val subtitle: String,
    val category: String,
    val defaultEndpoint: String,
    val defaultModelId: String,
    val adDurationSeconds: Int,
    val badgeColorHex: Long = 0xFF6366F1
) {
    // --- 1. Google Gemini ---
    GEMINI(
        formatKey = "gemini",
        displayName = "Google Gemini 1.5 Flash",
        subtitle = "Fast multimodal vision, atmospheric realism & structured scene breakdown",
        category = "Google Gemini",
        defaultEndpoint = "https://generativelanguage.googleapis.com/v1beta/models/gemini-1.5-flash:generateContent",
        defaultModelId = "gemini-1.5-flash",
        adDurationSeconds = 30,
        badgeColorHex = 0xFF3B82F6
    ),
    GPT_IMAGE(
        formatKey = "gpt_image",
        displayName = "OpenAI GPT-4o",
        subtitle = "Rich narrative descriptive prompt for ChatGPT & GPT-4o visual generator",
        category = "OpenAI ChatGPT",
        defaultEndpoint = "https://api.openai.com/v1/chat/completions",
        defaultModelId = "gpt-4o",
        adDurationSeconds = 30,
        badgeColorHex = 0xFF06B6D4
    ),
    MIDJOURNEY(
        formatKey = "midjourney",
        displayName = "Midjourney v6.1",
        subtitle = "Cinematic lighting, camera parameters (--ar 16:9, --v 6.1, --stylize 250)",
        category = "Top Models",
        defaultEndpoint = "https://api.openai.com/v1/chat/completions",
        defaultModelId = "gpt-4o",
        adDurationSeconds = 45,
        badgeColorHex = 0xFF8B5CF6
    ),
    FLUX(
        formatKey = "flux",
        displayName = "FLUX.1 [Dev / Pro]",
        subtitle = "Black Forest Labs natural phrasing, micro-textures, photorealism & lens physics",
        category = "Top Models",
        defaultEndpoint = "https://api.openai.com/v1/chat/completions",
        defaultModelId = "gpt-4o",
        adDurationSeconds = 30,
        badgeColorHex = 0xFF10B981
    ),
    IMAGEN(
        formatKey = "imagen",
        displayName = "Google Imagen 3",
        subtitle = "Deep lighting physics, subsurface scattering, ambient refractions & photorealism",
        category = "Top Models",
        defaultEndpoint = "https://generativelanguage.googleapis.com/v1beta/models/gemini-1.5-pro:generateContent",
        defaultModelId = "gemini-1.5-pro",
        adDurationSeconds = 35,
        badgeColorHex = 0xFFF59E0B
    ),
    DALLE(
        formatKey = "dalle",
        displayName = "DALL-E 3",
        subtitle = "Expansive cinematic framing, vibrant colors, lighting reflections & subject focus",
        category = "Top Models",
        defaultEndpoint = "https://api.openai.com/v1/chat/completions",
        defaultModelId = "gpt-4o",
        adDurationSeconds = 30,
        badgeColorHex = 0xFFEC4899
    ),
    STABLE_DIFFUSION(
        formatKey = "stable_diffusion",
        displayName = "Stable Diffusion (SD 1.5/2.1)",
        subtitle = "Weighted token tags ((masterpiece, best quality:1.2)) + negative prompt block",
        category = "Diffusion",
        defaultEndpoint = "https://api.openai.com/v1/chat/completions",
        defaultModelId = "gpt-4o",
        adDurationSeconds = 30,
        badgeColorHex = 0xFFF97316
    ),
    SDXL(
        formatKey = "sdxl",
        displayName = "SDXL (Stable Diffusion XL)",
        subtitle = "Cinematic 35mm framing, global illumination, ray tracing & SDXL negative tags",
        category = "Diffusion",
        defaultEndpoint = "https://api.openai.com/v1/chat/completions",
        defaultModelId = "gpt-4o",
        adDurationSeconds = 35,
        badgeColorHex = 0xFFEA580C
    ),
    LEONARDO_AI(
        formatKey = "leonardo_ai",
        displayName = "Leonardo AI",
        subtitle = "PhotoReal v2 & Alchemy pipeline, dramatic chiaroscuro rim lighting & 8k octane",
        category = "Diffusion",
        defaultEndpoint = "https://api.openai.com/v1/chat/completions",
        defaultModelId = "gpt-4o",
        adDurationSeconds = 35,
        badgeColorHex = 0xFFA855F7
    ),
    KANDINSKY(
        formatKey = "kandinsky",
        displayName = "Kandinsky 3",
        subtitle = "Expressive painterly contrast, deep saturation, artistic realism & illumination",
        category = "Diffusion",
        defaultEndpoint = "https://api.openai.com/v1/chat/completions",
        defaultModelId = "gpt-4o",
        adDurationSeconds = 30,
        badgeColorHex = 0xFF0284C7
    ),
    PLAYGROUND_AI(
        formatKey = "playground_ai",
        displayName = "Playground AI",
        subtitle = "Glamorous portraiture, soft studio rim lighting, dreamy color harmony & realism",
        category = "Diffusion",
        defaultEndpoint = "https://api.openai.com/v1/chat/completions",
        defaultModelId = "gpt-4o",
        adDurationSeconds = 30,
        badgeColorHex = 0xFF14B8A6
    ),
    IDEOGRAM(
        formatKey = "ideogram",
        displayName = "Ideogram v2",
        subtitle = "Typography in quotes, poster layouts, graphic design & bold vector styling",
        category = "Design & Art",
        defaultEndpoint = "https://api.openai.com/v1/chat/completions",
        defaultModelId = "gpt-4o",
        adDurationSeconds = 30,
        badgeColorHex = 0xFFE11D48
    ),
    ADOBE_FIREFLY(
        formatKey = "adobe_firefly",
        displayName = "Adobe Firefly 3",
        subtitle = "Commercial studio lighting, macro sharpness & stock-photography realism",
        category = "Design & Art",
        defaultEndpoint = "https://api.openai.com/v1/chat/completions",
        defaultModelId = "gpt-4o",
        adDurationSeconds = 30,
        badgeColorHex = 0xFFDC2626
    ),
    RECRAFT(
        formatKey = "recraft",
        displayName = "Recraft v3",
        subtitle = "Clean vector graphic art, 3D icon modeling & clean brand editorial illustration",
        category = "Design & Art",
        defaultEndpoint = "https://api.openai.com/v1/chat/completions",
        defaultModelId = "gpt-4o",
        adDurationSeconds = 30,
        badgeColorHex = 0xFF7C3AED
    ),

    // --- Additional Providers ---
    GEMINI_1_5_PRO(
        formatKey = "gemini_1_5_pro",
        displayName = "Google Gemini 1.5 Pro",
        subtitle = "Deep contextual understanding & lighting physics analysis",
        category = "Google Gemini",
        defaultEndpoint = "https://generativelanguage.googleapis.com/v1beta/models/gemini-1.5-pro:generateContent",
        defaultModelId = "gemini-1.5-pro",
        adDurationSeconds = 35,
        badgeColorHex = 0xFF2563EB
    ),
    GEMINI_2_0_FLASH(
        formatKey = "gemini_2_0_flash",
        displayName = "Google Gemini 2.0 Flash",
        subtitle = "Next-gen lightning fast vision intelligence",
        category = "Google Gemini",
        defaultEndpoint = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash:generateContent",
        defaultModelId = "gemini-2.0-flash",
        adDurationSeconds = 30,
        badgeColorHex = 0xFF1D4ED8
    ),
    GPT_4O_MINI(
        formatKey = "gpt_4o_mini",
        displayName = "OpenAI GPT-4o Mini",
        subtitle = "Fast and efficient visual analysis",
        category = "OpenAI ChatGPT",
        defaultEndpoint = "https://api.openai.com/v1/chat/completions",
        defaultModelId = "gpt-4o-mini",
        adDurationSeconds = 30,
        badgeColorHex = 0xFF0891B2
    ),
    CLAUDE_3_5_SONNET(
        formatKey = "claude_3_5_sonnet",
        displayName = "Claude 3.5 Sonnet",
        subtitle = "Exceptional nuance and lighting direction",
        category = "Anthropic Claude",
        defaultEndpoint = "https://api.anthropic.com/v1/messages",
        defaultModelId = "claude-3-5-sonnet-20241022",
        adDurationSeconds = 35,
        badgeColorHex = 0xFFD97706
    ),
    CLAUDE_3_OPUS(
        formatKey = "claude_3_opus",
        displayName = "Claude 3 Opus",
        subtitle = "Master-level prose for cinematic lighting",
        category = "Anthropic Claude",
        defaultEndpoint = "https://api.anthropic.com/v1/messages",
        defaultModelId = "claude-3-opus-20240229",
        adDurationSeconds = 40,
        badgeColorHex = 0xFFB45309
    ),
    DEEPSEEK_CHAT(
        formatKey = "deepseek_chat",
        displayName = "DeepSeek V3 (Chat)",
        subtitle = "Advanced reasoning and prompt structuring",
        category = "DeepSeek",
        defaultEndpoint = "https://api.deepseek.com/v1/chat/completions",
        defaultModelId = "deepseek-chat",
        adDurationSeconds = 30,
        badgeColorHex = 0xFF2563EB
    ),
    GROQ_LLAMA_3_3(
        formatKey = "groq_llama_3_3",
        displayName = "Groq Llama 3.3 70B",
        subtitle = "Ultra-fast inference engine for prompt engineering",
        category = "Groq Cloud",
        defaultEndpoint = "https://api.groq.com/openai/v1/chat/completions",
        defaultModelId = "llama-3.3-70b-versatile",
        adDurationSeconds = 30,
        badgeColorHex = 0xFFF97316
    ),
    MISTRAL_LARGE(
        formatKey = "mistral_large",
        displayName = "Mistral Large 2",
        subtitle = "European flagship model with aesthetic prompt parsing",
        category = "Mistral AI",
        defaultEndpoint = "https://api.mistral.ai/v1/chat/completions",
        defaultModelId = "mistral-large-latest",
        adDurationSeconds = 35,
        badgeColorHex = 0xFFFF5722
    ),
    TOGETHER_QWEN_72B(
        formatKey = "together_qwen_72b",
        displayName = "Qwen 2.5 72B (Together)",
        subtitle = "Open weights powerhouse for photographic prompts",
        category = "Together AI",
        defaultEndpoint = "https://api.together.xyz/v1/chat/completions",
        defaultModelId = "Qwen/Qwen2.5-72B-Instruct-Turbo",
        adDurationSeconds = 30,
        badgeColorHex = 0xFF8B5CF6
    ),
    OPENROUTER_AUTO(
        formatKey = "openrouter_auto",
        displayName = "OpenRouter Auto Router",
        subtitle = "Dynamically routes image analysis to best available model",
        category = "OpenRouter",
        defaultEndpoint = "https://openrouter.ai/api/v1/chat/completions",
        defaultModelId = "openrouter/auto",
        adDurationSeconds = 30,
        badgeColorHex = 0xFF6366F1
    ),
    COHERE_COMMAND_R_PLUS(
        formatKey = "cohere_command_r_plus",
        displayName = "Cohere Command R+",
        subtitle = "Enterprise-grade semantic breakdown",
        category = "Cohere AI",
        defaultEndpoint = "https://api.cohere.com/v1/chat",
        defaultModelId = "command-r-plus",
        adDurationSeconds = 35,
        badgeColorHex = 0xFF10B981
    ),
    PERPLEXITY_SONAR(
        formatKey = "perplexity_sonar",
        displayName = "Perplexity Sonar Pro",
        subtitle = "Web-augmented artistic trend analysis",
        category = "Perplexity AI",
        defaultEndpoint = "https://api.perplexity.ai/chat/completions",
        defaultModelId = "sonar-pro",
        adDurationSeconds = 35,
        badgeColorHex = 0xFF059669
    ),
    CUSTOM_OPENAI_COMPATIBLE(
        formatKey = "custom_openai",
        displayName = "Custom API / Local Ollama",
        subtitle = "Connect your own private server or OpenAI-compatible endpoint",
        category = "Custom & Self-Hosted",
        defaultEndpoint = "",
        defaultModelId = "custom-model",
        adDurationSeconds = 25,
        badgeColorHex = 0xFF64748B
    );

    companion object {
        val categories = listOf("All", "Top Models", "Google Gemini", "OpenAI ChatGPT", "Anthropic Claude", "DeepSeek", "Groq Cloud", "Mistral AI", "Together AI", "OpenRouter", "Cohere AI", "Perplexity AI", "Custom & Self-Hosted", "Diffusion", "Design & Art")
    }
}

data class ImageToPromptResult(
    val prompt: String,
    val format: TargetAiFormat,
    val detectedElements: List<String>,
    val lightingStyle: String,
    val cameraAngle: String,
    val generatedByAiBadge: String = "Generated by Client AI"
)

data class SubscriberGenerationResult(
    val prompt: String,
    val imageUrl: String?,
    val localDrawableRes: Int?,
    val generatedByAiBadge: String = "Generated by Client AI"
)

class GeminiAiService {

    companion object {
        private const val PREFS_NAME = "client_ai_api_prefs"

        fun getApiKeyForCategory(context: Context, category: String): String {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            return prefs.getString("api_key_$category", "") ?: ""
        }

        fun setApiKeyForCategory(context: Context, category: String, apiKey: String) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit().putString("api_key_$category", apiKey.trim()).apply()
        }

        fun getCustomEndpoint(context: Context): String {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            return prefs.getString("custom_endpoint", "http://10.0.2.2:11434/v1/chat/completions") ?: ""
        }

        fun setCustomEndpoint(context: Context, endpoint: String) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit().putString("custom_endpoint", endpoint.trim()).apply()
        }

        fun getCustomModelId(context: Context): String {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            return prefs.getString("custom_model_id", "llama3") ?: "llama3"
        }

        fun setCustomModelId(context: Context, modelId: String) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit().putString("custom_model_id", modelId.trim()).apply()
        }

        fun scaleBitmapForVision(source: Bitmap, maxDimension: Int = 1280): Bitmap {
            val width = source.width
            val height = source.height
            if (width <= maxDimension && height <= maxDimension) {
                return source
            }
            val ratio = width.toFloat() / height.toFloat()
            val targetWidth: Int
            val targetHeight: Int
            if (width > height) {
                targetWidth = maxDimension
                targetHeight = (maxDimension / ratio).toInt().coerceAtLeast(1)
            } else {
                targetHeight = maxDimension
                targetWidth = (maxDimension * ratio).toInt().coerceAtLeast(1)
            }
            return Bitmap.createScaledBitmap(source, targetWidth, targetHeight, true)
        }
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(90, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(90, TimeUnit.SECONDS)
        .build()

    suspend fun reverseEngineerPrompt(
        bitmap: Bitmap?,
        format: TargetAiFormat,
        sampleDescription: String = "Uploaded image",
        context: Context? = null,
        isVip: Boolean = false
    ): ImageToPromptResult = withContext(Dispatchers.IO) {
        if (bitmap == null) {
            throw IllegalArgumentException("Please select or upload an image first.")
        }
        if (context == null) {
            throw IllegalArgumentException("Context is required for client-side API execution.")
        }

        val apiKey = getApiKeyForCategory(context, format.category)
        if (apiKey.isBlank() && format != TargetAiFormat.CUSTOM_OPENAI_COMPATIBLE) {
            throw IllegalStateException("Please enter your API key for ${format.category} in settings before generating prompts.")
        }

        return@withContext callClientAiApi(context, bitmap, format, apiKey)
    }

    private fun callClientAiApi(
        context: Context,
        bitmap: Bitmap,
        format: TargetAiFormat,
        apiKey: String
    ): ImageToPromptResult {
        val scaledBitmap = scaleBitmapForVision(bitmap, 1280)
        val stream = ByteArrayOutputStream()
        scaledBitmap.compress(Bitmap.CompressFormat.JPEG, 85, stream)
        val base64Image = Base64.encodeToString(stream.toByteArray(), Base64.NO_WRAP)

        val systemInstruction = "You are an expert AI prompt engineer for image generation models. " +
                "Analyze the provided image in detail and return a strictly valid JSON response with keys: " +
                "\"prompt\" (the detailed descriptive image prompt), " +
                "\"detectedElements\" (array of 3-5 string tags of key visual elements), " +
                "\"lightingStyle\" (cinematic description of lighting), " +
                "\"cameraAngle\" (camera lens or framing description)."

        val userPromptText = "Analyze this image and reverse-engineer a high-end professional prompt tailored for ${format.displayName}. Return ONLY valid JSON."

        val requestBuilder = Request.Builder()
        val mediaType = "application/json; charset=utf-8".toMediaType()

        when (format.category) {
            "Google Gemini" -> {
                val endpoint = format.defaultEndpoint + "?key=$apiKey"
                val jsonBody = JSONObject().apply {
                    put("contents", JSONArray().apply {
                        put(JSONObject().apply {
                            put("parts", JSONArray().apply {
                                put(JSONObject().apply {
                                    put("text", "$systemInstruction\n\n$userPromptText")
                                })
                                put(JSONObject().apply {
                                    put("inline_data", JSONObject().apply {
                                        put("mime_type", "image/jpeg")
                                        put("data", base64Image)
                                    })
                                })
                            })
                        })
                    })
                    put("generationConfig", JSONObject().apply {
                        put("response_mime_type", "application/json")
                    })
                }
                requestBuilder.url(endpoint).post(jsonBody.toString().toRequestBody(mediaType))
            }
            "Custom & Self-Hosted" -> {
                val customEp = getCustomEndpoint(context)
                val customModel = getCustomModelId(context)
                if (customEp.isBlank()) {
                    throw IllegalStateException("Please configure your Custom API / Ollama endpoint URL in settings.")
                }
                val jsonBody = JSONObject().apply {
                    put("model", customModel)
                    put("messages", JSONArray().apply {
                        put(JSONObject().apply {
                            put("role", "system")
                            put("content", systemInstruction)
                        })
                        put(JSONObject().apply {
                            put("role", "user")
                            put("content", JSONArray().apply {
                                put(JSONObject().apply {
                                    put("type", "text")
                                    put("text", userPromptText)
                                })
                                put(JSONObject().apply {
                                    put("type", "image_url")
                                    put("image_url", JSONObject().apply {
                                        put("url", "data:image/jpeg;base64,$base64Image")
                                    })
                                })
                            })
                        })
                    })
                    put("response_format", JSONObject().apply { put("type", "json_object") })
                }
                if (apiKey.isNotBlank()) {
                    requestBuilder.addHeader("Authorization", "Bearer $apiKey")
                }
                requestBuilder.url(customEp).post(jsonBody.toString().toRequestBody(mediaType))
            }
            else -> {
                val endpoint = format.defaultEndpoint
                val modelId = format.defaultModelId
                val jsonBody = JSONObject().apply {
                    put("model", modelId)
                    put("messages", JSONArray().apply {
                        put(JSONObject().apply {
                            put("role", "system")
                            put("content", systemInstruction)
                        })
                        put(JSONObject().apply {
                            put("role", "user")
                            put("content", JSONArray().apply {
                                put(JSONObject().apply {
                                    put("type", "text")
                                    put("text", userPromptText)
                                })
                                put(JSONObject().apply {
                                    put("type", "image_url")
                                    put("image_url", JSONObject().apply {
                                        put("url", "data:image/jpeg;base64,$base64Image")
                                    })
                                })
                            })
                        })
                    })
                    put("response_format", JSONObject().apply { put("type", "json_object") })
                }
                requestBuilder.url(endpoint)
                    .addHeader("Authorization", "Bearer $apiKey")
                    .post(jsonBody.toString().toRequestBody(mediaType))
            }
        }

        val request = requestBuilder.build()
        val response = client.newCall(request).execute()
        val responseString = response.body?.string() ?: ""

        if (!response.isSuccessful) {
            val errMessage = try {
                val errObj = JSONObject(responseString)
                val errInner = errObj.optJSONObject("error")
                errInner?.optString("message", "") ?: errObj.optString("message", "API Error (${response.code})")
            } catch (e: Exception) {
                "API request failed with code ${response.code}. Please check your API key and network."
            }
            throw IllegalStateException(errMessage)
        }

        val rawContent = parseAiResponseContent(responseString, format.category)
        val jsonParsed = try {
            JSONObject(rawContent)
        } catch (e: Exception) {
            val cleaned = rawContent.removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
            JSONObject(cleaned)
        }

        val rawPrompt = jsonParsed.optString("prompt", jsonParsed.optString("text", rawContent)).trim()
        val formattedPrompt = formatPromptForTargetModel(rawPrompt, format)

        val detected = jsonParsed.optJSONArray("detectedElements")
        val detectedList = mutableListOf<String>()
        if (detected != null) {
            for (i in 0 until detected.length()) {
                detectedList.add(detected.getString(i))
            }
        }
        val lighting = jsonParsed.optString("lightingStyle", "Cinematic Volumetric Lighting")
        val camera = jsonParsed.optString("cameraAngle", "Professional Framing")

        return ImageToPromptResult(
            prompt = formattedPrompt,
            format = format,
            detectedElements = if (detectedList.isNotEmpty()) detectedList else listOf(format.displayName, "High Detail", "Masterpiece"),
            lightingStyle = lighting,
            cameraAngle = camera,
            generatedByAiBadge = "Generated by Client • ${format.displayName}"
        )
    }

    private fun parseAiResponseContent(responseString: String, category: String): String {
        val root = JSONObject(responseString)
        return when (category) {
            "Google Gemini" -> {
                val candidates = root.optJSONArray("candidates")
                val firstCandidate = candidates?.optJSONObject(0)
                val contentObj = firstCandidate?.optJSONObject("content")
                val parts = contentObj?.optJSONArray("parts")
                parts?.optJSONObject(0)?.optString("text", responseString) ?: responseString
            }
            else -> {
                val choices = root.optJSONArray("choices")
                val firstChoice = choices?.optJSONObject(0)
                val message = firstChoice?.optJSONObject("message")
                message?.optString("content", responseString) ?: responseString
            }
        }
    }

    private fun formatPromptForTargetModel(rawPrompt: String, format: TargetAiFormat): String {
        var cleanPrompt = rawPrompt
            .removePrefix("```json")
            .removePrefix("```markdown")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()

        if (cleanPrompt.startsWith("\"") && cleanPrompt.endsWith("\"") && cleanPrompt.length > 2) {
            cleanPrompt = cleanPrompt.substring(1, cleanPrompt.length - 1).trim()
        }

        return when {
            format.displayName.contains("Midjourney", true) -> {
                if (!cleanPrompt.contains("--ar") && !cleanPrompt.contains("--v")) {
                    "$cleanPrompt --ar 16:9 --v 6.1 --stylize 250"
                } else cleanPrompt
            }
            format.displayName.contains("Stable Diffusion", true) -> {
                if (!cleanPrompt.contains("Negative prompt", true)) {
                    "$cleanPrompt\n\nNegative prompt: (worst quality, low quality:1.4), deformed, blurry"
                } else cleanPrompt
            }
            else -> cleanPrompt
        }
    }

    suspend fun generateSubscriberImage(prompt: String): SubscriberGenerationResult = withContext(Dispatchers.IO) {
        delay(2200)
        SubscriberGenerationResult(
            prompt = prompt,
            imageUrl = null,
            localDrawableRes = com.example.R.drawable.img_cyberpunk_portrait
        )
    }
}
