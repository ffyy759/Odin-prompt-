package com.example.model

data class Prompt(
    val id: String = "",
    val title: String = "",
    val promptText: String = "",
    val category: String = "",
    val sampleImageUrl: String = "",
    val imageKitFileId: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val trendingScore: Int = 0,
    val localDrawableRes: Int? = null,
    val targetModel: String = ""
) {
    fun toFirestoreMap(): Map<String, Any> {
        val map = mutableMapOf<String, Any>(
            "id" to id,
            "title" to title,
            "promptText" to promptText,
            "category" to category,
            "sampleImageUrl" to sampleImageUrl,
            "imageKitFileId" to imageKitFileId,
            "createdAt" to createdAt,
            "trendingScore" to trendingScore
        )
        if (targetModel.isNotBlank()) {
            map["targetModel"] = targetModel
        }
        return map
    }
}

enum class PromptCategory(val label: String, val icon: String) {
    ALL("All", "✨"),
    AESTHETIC("Aesthetic", "🌸"),
    WEDDING("Wedding", "💍"),
    SELFIE("Selfie", "🤳"),
    FANTASY("Fantasy", "🐉"),
    PORTRAIT("Portrait", "👤"),
    CINEMATIC("Cinematic", "🎬"),
    ANIME("Anime", "⚡"),
    PRODUCT("Product", "📦"),
    ARCHITECTURE("Architecture", "🏛️")
}

val TARGET_AI_MODELS = listOf(
    "Google Gemini",
    "Midjourney v6.1",
    "FLUX.1",
    "GPT Image",
    "Google Imagen 3",
    "DALL-E 3",
    "Stable Diffusion",
    "SDXL",
    "Leonardo AI",
    "Kandinsky 3",
    "Playground AI",
    "Ideogram v2",
    "Adobe Firefly 3",
    "Recraft v3"
)

data class UnlockRecord(
    val promptId: String,
    val unlockedAt: Long,
    val expiresAt: Long
) {
    fun isExpired(): Boolean = System.currentTimeMillis() >= expiresAt

    fun remainingTimeFormatted(): String {
        val remainingMillis = expiresAt - System.currentTimeMillis()
        if (remainingMillis <= 0) return "Expired"
        val hours = remainingMillis / (1000 * 60 * 60)
        val minutes = (remainingMillis % (1000 * 60 * 60)) / (1000 * 60)
        val seconds = (remainingMillis % (1000 * 60)) / 1000
        return when {
            hours > 0 -> "${hours}h ${minutes}m"
            minutes > 0 -> "${minutes}m ${seconds}s"
            else -> "${seconds}s"
        }
    }
}
