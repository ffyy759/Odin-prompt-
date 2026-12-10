package com.example.data

import android.content.Context
import android.util.Log
import com.example.model.Prompt
import com.example.model.PromptCategory
import com.example.util.FirebaseManager
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.UUID

class PromptRepository(private val localStore: LocalStore) {

    private val repositoryScope = CoroutineScope(Dispatchers.IO)

    // Library only ever displays prompts synced from cloud (Firestore / Realtime Database)
    private val _prompts = MutableStateFlow<List<Prompt>>(emptyList())
    val prompts: StateFlow<List<Prompt>> = _prompts.asStateFlow()

    private val _isFirestoreConnected = MutableStateFlow(false)
    val isFirestoreConnected: StateFlow<Boolean> = _isFirestoreConnected.asStateFlow()

    private var firestoreListener: ListenerRegistration? = null

    private val firestore: FirebaseFirestore?
        get() = FirebaseManager.getFirestore(localStore.context)

    private val realtimeDb: FirebaseDatabase?
        get() = FirebaseManager.getRealtimeDatabase(localStore.context)

    private fun sanitizeImageUrl(url: String?): String {
        if (url.isNullOrBlank()) return ""
        val trimmed = url.trim()
        if (trimmed.contains("pub-r2.promptvault.ai")) return ""
        return trimmed
    }

    init {
        initFirestoreListener()
        // Purge any legacy seed prompts stored in Realtime Database cloud node so they can never resurface
        purgeLegacyRealtimeDbNode()
    }

    private fun purgeLegacyRealtimeDbNode() {
        try {
            realtimeDb?.getReference("prompts")?.removeValue()
        } catch (e: Exception) {
            Log.w("PromptRepository", "Legacy RTDB cleanup note: ${e.message}")
        }
    }

    private fun initFirestoreListener() {
        val db = firestore ?: return
        try {
            firestoreListener?.remove()
            firestoreListener = db.collection("prompts")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        Log.w("PromptRepository", "Firestore listen error: ${error.message}")
                        return@addSnapshotListener
                    }

                    val deletedIds = localStore.getDeletedPromptIds()

                    if (snapshot != null && !snapshot.isEmpty) {
                        val liveList = snapshot.documents.mapNotNull { doc ->
                            try {
                                val id = doc.getString("id") ?: doc.id
                                if (id in deletedIds) return@mapNotNull null

                                val title = doc.getString("title") ?: ""
                                val promptText = doc.getString("promptText") ?: ""
                                val category = doc.getString("category") ?: "Aesthetic"
                                val sampleImageUrl = sanitizeImageUrl(doc.getString("sampleImageUrl"))
                                val imageKitFileId = doc.getString("imageKitFileId") ?: ""
                                val createdAt = doc.getLong("createdAt") ?: System.currentTimeMillis()
                                val trendingScore = doc.getLong("trendingScore")?.toInt() ?: 0
                                val targetModel = doc.getString("targetModel") ?: ""

                                Prompt(
                                    id = id,
                                    title = title,
                                    promptText = promptText,
                                    category = category,
                                    sampleImageUrl = sampleImageUrl,
                                    imageKitFileId = imageKitFileId,
                                    createdAt = createdAt,
                                    trendingScore = trendingScore,
                                    localDrawableRes = null,
                                    targetModel = targetModel
                                )
                            } catch (e: Exception) {
                                Log.e("PromptRepository", "Error parsing prompt doc: ${e.message}")
                                null
                            }
                        }

                        _prompts.value = liveList
                        _isFirestoreConnected.value = true
                        Log.d("PromptRepository", "Loaded ${liveList.size} live prompts from Firestore")
                    } else if (snapshot != null && snapshot.isEmpty) {
                        // If Firestore collection is explicitly empty (all deleted), reflect empty or non-deleted items
                        _prompts.value = emptyList()
                        _isFirestoreConnected.value = true
                        Log.d("PromptRepository", "Firestore prompts collection is currently empty")
                    }
                }
        } catch (e: Exception) {
            Log.e("PromptRepository", "Failed to start Firestore snapshot listener: ${e.message}")
        }
    }

    fun getTrendingPrompts(): List<Prompt> {
        return _prompts.value.sortedByDescending { it.trendingScore }
    }

    fun getPromptsByCategory(category: String): List<Prompt> {
        if (category == PromptCategory.ALL.label) {
            return _prompts.value
        }
        return _prompts.value.filter { it.category.equals(category, ignoreCase = true) }
    }

    fun unlockPrompt(promptId: String) {
        localStore.unlockPromptFor12Hours(promptId)
        // Increment trending score locally for immediate UI update
        _prompts.value = _prompts.value.map {
            if (it.id == promptId) {
                it.copy(trendingScore = it.trendingScore + 1)
            } else {
                it
            }
        }

        // Increment in Firestore
        repositoryScope.launch {
            try {
                firestore?.collection("prompts")
                    ?.document(promptId)
                    ?.update("trendingScore", FieldValue.increment(1))
                    ?.await()
            } catch (e: Exception) {
                Log.w("PromptRepository", "Failed to increment trendingScore in Firestore: ${e.message}")
            }
        }
    }

    // Admin capabilities: Live Firestore Read/Write & Dual ImageKit Deletion
    suspend fun addPrompt(
        title: String,
        promptText: String,
        category: String,
        sampleImageUrl: String,
        imageKitFileId: String = "",
        targetModel: String = ""
    ): Result<Prompt> {
        val newId = "prompt_${UUID.randomUUID().toString().take(8)}"
        val newPrompt = Prompt(
            id = newId,
            title = title,
            promptText = promptText,
            category = category,
            sampleImageUrl = sampleImageUrl,
            imageKitFileId = imageKitFileId,
            createdAt = System.currentTimeMillis(),
            trendingScore = 1,
            localDrawableRes = null,
            targetModel = targetModel
        )

        // Optimistically update local state
        _prompts.value = listOf(newPrompt) + _prompts.value

        // Sync to Firestore & Realtime Database
        return try {
            firestore?.collection("prompts")
                ?.document(newId)
                ?.set(newPrompt.toFirestoreMap())
                ?.await()

            realtimeDb?.getReference("prompts")?.child(newId)?.setValue(newPrompt.toFirestoreMap())

            Result.success(newPrompt)
        } catch (e: Exception) {
            Log.e("PromptRepository", "Failed to save prompt to Firestore: ${e.message}")
            try {
                realtimeDb?.getReference("prompts")?.child(newId)?.setValue(newPrompt.toFirestoreMap())
            } catch (_: Exception) {}
            Result.failure(e)
        }
    }

    fun addPromptSync(
        title: String,
        promptText: String,
        category: String,
        sampleImageUrl: String,
        imageKitFileId: String = "",
        targetModel: String = ""
    ): Prompt {
        val newId = "prompt_${UUID.randomUUID().toString().take(8)}"
        val newPrompt = Prompt(
            id = newId,
            title = title,
            promptText = promptText,
            category = category,
            sampleImageUrl = sampleImageUrl,
            imageKitFileId = imageKitFileId,
            createdAt = System.currentTimeMillis(),
            trendingScore = 1,
            localDrawableRes = null,
            targetModel = targetModel
        )
        _prompts.value = listOf(newPrompt) + _prompts.value

        repositoryScope.launch {
            try {
                firestore?.collection("prompts")
                    ?.document(newId)
                    ?.set(newPrompt.toFirestoreMap())
                    ?.await()
            } catch (e: Exception) {
                Log.e("PromptRepository", "Background save to Firestore failed: ${e.message}")
            }
            try {
                realtimeDb?.getReference("prompts")?.child(newId)?.setValue(newPrompt.toFirestoreMap())
            } catch (e: Exception) {
                Log.e("PromptRepository", "Background save to RTDB failed: ${e.message}")
            }
        }
        return newPrompt
    }

    suspend fun updatePrompt(updatedPrompt: Prompt): Result<Unit> {
        _prompts.value = _prompts.value.map {
            if (it.id == updatedPrompt.id) updatedPrompt else it
        }

        return try {
            firestore?.collection("prompts")
                ?.document(updatedPrompt.id)
                ?.set(updatedPrompt.toFirestoreMap())
                ?.await()
            realtimeDb?.getReference("prompts")?.child(updatedPrompt.id)?.setValue(updatedPrompt.toFirestoreMap())
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e("PromptRepository", "Failed to update prompt in Firestore: ${e.message}")
            try {
                realtimeDb?.getReference("prompts")?.child(updatedPrompt.id)?.setValue(updatedPrompt.toFirestoreMap())
            } catch (_: Exception) {}
            Result.failure(e)
        }
    }

    fun updatePromptSync(updatedPrompt: Prompt) {
        _prompts.value = _prompts.value.map {
            if (it.id == updatedPrompt.id) updatedPrompt else it
        }
        repositoryScope.launch {
            try {
                firestore?.collection("prompts")
                    ?.document(updatedPrompt.id)
                    ?.set(updatedPrompt.toFirestoreMap())
                    ?.await()
            } catch (e: Exception) {
                Log.e("PromptRepository", "Background update to Firestore failed: ${e.message}")
            }
            try {
                realtimeDb?.getReference("prompts")?.child(updatedPrompt.id)?.setValue(updatedPrompt.toFirestoreMap())
            } catch (e: Exception) {
                Log.e("PromptRepository", "Background update to RTDB failed: ${e.message}")
            }
        }
    }

    /**
     * Deletes prompt from Firestore and Realtime Database, AND automatically
     * deletes the associated image from ImageKit via Cloudflare Worker if applicable.
     */
    suspend fun deletePromptWithImage(
        context: Context,
        prompt: Prompt
    ): Result<Unit> {
        localStore.markPromptDeleted(prompt.id)
        _prompts.value = _prompts.value.filter { it.id != prompt.id }

        // 1. Delete associated image from ImageKit
        if (prompt.imageKitFileId.isNotBlank() || prompt.sampleImageUrl.contains("imagekit") || prompt.sampleImageUrl.contains("ik.") || prompt.sampleImageUrl.startsWith("http")) {
            try {
                ImageKitUploadService.deleteImage(
                    context = context,
                    fileId = prompt.imageKitFileId.takeIf { it.isNotBlank() },
                    imageUrl = prompt.sampleImageUrl.takeIf { it.isNotBlank() }
                )
            } catch (e: Exception) {
                Log.w("PromptRepository", "ImageKit image deletion warning: ${e.message}")
            }
        }

        // 2. Delete document from Firestore & RTDB
        return try {
            firestore?.collection("prompts")
                ?.document(prompt.id)
                ?.delete()
                ?.await()
            realtimeDb?.getReference("prompts")?.child(prompt.id)?.removeValue()
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e("PromptRepository", "Failed to delete prompt from Firestore: ${e.message}")
            try {
                realtimeDb?.getReference("prompts")?.child(prompt.id)?.removeValue()
            } catch (_: Exception) {}
            Result.failure(e)
        }
    }

    fun deletePromptWithImageSync(
        context: Context,
        prompt: Prompt,
        onComplete: ((Boolean, String?) -> Unit)? = null
    ) {
        try {
            // Update in-memory state and persistent deleted IDs immediately
            localStore.markPromptDeleted(prompt.id)
            _prompts.value = _prompts.value.filter { it.id != prompt.id }

            repositoryScope.launch {
                var imageErr: String? = null
                var firestoreSuccess = true

                try {
                    // 1. Delete image from ImageKit
                    if (prompt.imageKitFileId.isNotBlank() || prompt.sampleImageUrl.contains("imagekit") || prompt.sampleImageUrl.contains("ik.") || prompt.sampleImageUrl.startsWith("http")) {
                        try {
                            val deleteResult = ImageKitUploadService.deleteImage(
                                context = context,
                                fileId = prompt.imageKitFileId.takeIf { it.isNotBlank() },
                                imageUrl = prompt.sampleImageUrl.takeIf { it.isNotBlank() }
                            )
                            deleteResult.onFailure { err ->
                                imageErr = err.localizedMessage
                                Log.w("PromptRepository", "ImageKit deletion note: ${err.message}")
                            }
                        } catch (e: Exception) {
                            imageErr = e.localizedMessage
                            Log.w("PromptRepository", "ImageKit deletion warning: ${e.message}")
                        }
                    }

                    // 2. Delete from Firestore & RTDB
                    try {
                        firestore?.collection("prompts")
                            ?.document(prompt.id)
                            ?.delete()
                            ?.await()
                    } catch (e: Exception) {
                        firestoreSuccess = false
                        Log.e("PromptRepository", "Background delete from Firestore failed: ${e.message}")
                    }

                    try {
                        realtimeDb?.getReference("prompts")?.child(prompt.id)?.removeValue()
                    } catch (e: Exception) {
                        Log.e("PromptRepository", "Background delete from RTDB failed: ${e.message}")
                    }
                } catch (e: Exception) {
                    Log.e("PromptRepository", "Unexpected error during prompt deletion: ${e.message}")
                } finally {
                    // Ensure completion callback is always invoked safely on the Main dispatcher
                    withContext(Dispatchers.Main) {
                        try {
                            onComplete?.invoke(firestoreSuccess, imageErr)
                        } catch (e: Exception) {
                            Log.e("PromptRepository", "Error in delete onComplete callback: ${e.message}")
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e("PromptRepository", "Failed to initiate prompt deletion: ${e.message}")
            onComplete?.invoke(false, e.localizedMessage)
        }
    }

    suspend fun deletePrompt(promptId: String): Result<Unit> {
        val prompt = _prompts.value.find { it.id == promptId }
        localStore.markPromptDeleted(promptId)
        _prompts.value = _prompts.value.filter { it.id != promptId }

        // If prompt has ImageKit image, attempt deletion in background
        if (prompt != null && (prompt.imageKitFileId.isNotBlank() || prompt.sampleImageUrl.contains("imagekit") || prompt.sampleImageUrl.contains("ik.") || prompt.sampleImageUrl.startsWith("http"))) {
            try {
                ImageKitUploadService.deleteImage(
                    context = localStore.context,
                    fileId = prompt.imageKitFileId.takeIf { it.isNotBlank() },
                    imageUrl = prompt.sampleImageUrl.takeIf { it.isNotBlank() }
                )
            } catch (e: Exception) {
                Log.w("PromptRepository", "ImageKit delete error: ${e.message}")
            }
        }

        return try {
            firestore?.collection("prompts")
                ?.document(promptId)
                ?.delete()
                ?.await()
            realtimeDb?.getReference("prompts")?.child(promptId)?.removeValue()
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e("PromptRepository", "Failed to delete prompt from Firestore: ${e.message}")
            try {
                realtimeDb?.getReference("prompts")?.child(promptId)?.removeValue()
            } catch (_: Exception) {}
            Result.failure(e)
        }
    }

    fun deletePromptSync(promptId: String) {
        val prompt = _prompts.value.find { it.id == promptId }
        localStore.markPromptDeleted(promptId)
        _prompts.value = _prompts.value.filter { it.id != promptId }

        repositoryScope.launch {
            if (prompt != null && (prompt.imageKitFileId.isNotBlank() || prompt.sampleImageUrl.contains("imagekit") || prompt.sampleImageUrl.contains("ik.") || prompt.sampleImageUrl.startsWith("http"))) {
                try {
                    ImageKitUploadService.deleteImage(
                        context = localStore.context,
                        fileId = prompt.imageKitFileId.takeIf { it.isNotBlank() },
                        imageUrl = prompt.sampleImageUrl.takeIf { it.isNotBlank() }
                    )
                } catch (e: Exception) {
                    Log.w("PromptRepository", "ImageKit delete error: ${e.message}")
                }
            }
            try {
                firestore?.collection("prompts")
                    ?.document(promptId)
                    ?.delete()
                    ?.await()
            } catch (e: Exception) {
                Log.e("PromptRepository", "Background delete from Firestore failed: ${e.message}")
            }
            try {
                realtimeDb?.getReference("prompts")?.child(promptId)?.removeValue()
            } catch (e: Exception) {
                Log.e("PromptRepository", "Background delete from RTDB failed: ${e.message}")
            }
        }
    }

    suspend fun refreshFromCloud(): Result<Int> {
        val deletedIds = localStore.getDeletedPromptIds()
        return try {
            val db = firestore
            if (db != null) {
                // Fetch directly from live Firestore server to prevent stale offline cache
                val snapshot = try {
                    db.collection("prompts")
                        .orderBy("createdAt", Query.Direction.DESCENDING)
                        .get(com.google.firebase.firestore.Source.SERVER)
                        .await()
                } catch (e: Exception) {
                    db.collection("prompts")
                        .orderBy("createdAt", Query.Direction.DESCENDING)
                        .get()
                        .await()
                }

                if (!snapshot.isEmpty) {
                    val list = snapshot.documents.mapNotNull { doc ->
                        val id = doc.getString("id") ?: doc.id
                        if (id in deletedIds) return@mapNotNull null
                        val itemImageUrl = sanitizeImageUrl(doc.getString("sampleImageUrl"))
                        val cat = doc.getString("category") ?: "Aesthetic"
                        Prompt(
                            id = id,
                            title = doc.getString("title") ?: "",
                            promptText = doc.getString("promptText") ?: "",
                            category = cat,
                            sampleImageUrl = itemImageUrl,
                            imageKitFileId = doc.getString("imageKitFileId") ?: "",
                            createdAt = doc.getLong("createdAt") ?: System.currentTimeMillis(),
                            trendingScore = doc.getLong("trendingScore")?.toInt() ?: 0,
                            localDrawableRes = null,
                            targetModel = doc.getString("targetModel") ?: ""
                        )
                    }
                    _prompts.value = list
                    _isFirestoreConnected.value = true
                    Result.success(list.size)
                } else {
                    _prompts.value = emptyList()
                    _isFirestoreConnected.value = true
                    Result.success(0)
                }
            } else {
                _prompts.value = emptyList()
                Result.success(0)
            }
        } catch (e: Exception) {
            Log.e("PromptRepository", "refreshFromCloud failed: ${e.message}")
            Result.failure(e)
        }
    }
}
