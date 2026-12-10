package com.example.util

import android.content.Context
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

object FirebaseManager {
    private const val TAG = "FirebaseManager"

    // Project Info from google-services.json as explicit fallback
    private const val PROJECT_ID = "turbo-b5df0"
    private const val APPLICATION_ID = "1:741885655138:android:43ff4df0d38c012012b93b"
    private const val API_KEY = "AIzaSyAazD1biot1SGr6xuSurb5tQH7N5jC_D38"
    private const val DATABASE_URL = "https://turbo-b5df0-default-rtdb.asia-southeast1.firebasedatabase.app"
    private const val STORAGE_BUCKET = "turbo-b5df0.firebasestorage.app"

    @Volatile
    private var isInitialized = false

    fun initialize(context: Context): FirebaseApp? {
        if (isInitialized && FirebaseApp.getApps(context).isNotEmpty()) {
            return FirebaseApp.getInstance()
        }

        synchronized(this) {
            val existingApps = FirebaseApp.getApps(context)
            if (existingApps.isNotEmpty()) {
                isInitialized = true
                Log.i(TAG, "FirebaseApp already initialized: ${existingApps.first().name}")
                return existingApps.first()
            }

            // Attempt default initializeApp first (uses google-services.json generated values)
            try {
                val app = FirebaseApp.initializeApp(context)
                if (app != null) {
                    isInitialized = true
                    Log.i(TAG, "FirebaseApp default initializeApp succeeded: ${app.name}")
                    return app
                }
            } catch (e: Exception) {
                Log.w(TAG, "Standard FirebaseApp.initializeApp failed (${e.message}), trying manual FirebaseOptions...")
            }

            // Explicit FirebaseOptions fallback if google-services plugin or resources didn't inject values
            try {
                val options = FirebaseOptions.Builder()
                    .setProjectId(PROJECT_ID)
                    .setApplicationId(APPLICATION_ID)
                    .setApiKey(API_KEY)
                    .setDatabaseUrl(DATABASE_URL)
                    .setStorageBucket(STORAGE_BUCKET)
                    .build()

                val app = FirebaseApp.initializeApp(context.applicationContext, options)
                isInitialized = true
                Log.i(TAG, "FirebaseApp manual initialization succeeded with project $PROJECT_ID")
                return app
            } catch (e: Exception) {
                Log.e(TAG, "Failed manual FirebaseApp initialization: ${e.message}", e)
                return null
            }
        }
    }

    fun getAuth(context: Context): FirebaseAuth? {
        initialize(context)
        return try {
            val auth = FirebaseAuth.getInstance()
            Log.d(TAG, "FirebaseAuth instance retrieved successfully")
            auth
        } catch (e: Exception) {
            Log.e(TAG, "Failed to get FirebaseAuth: ${e.message}", e)
            null
        }
    }

    fun getFirestore(context: Context): FirebaseFirestore? {
        initialize(context)
        return try {
            val firestore = FirebaseFirestore.getInstance()
            val settings = FirebaseFirestoreSettings.Builder()
                .setPersistenceEnabled(true)
                .build()
            firestore.firestoreSettings = settings
            firestore
        } catch (e: Exception) {
            Log.e(TAG, "Failed to get FirebaseFirestore: ${e.message}", e)
            null
        }
    }

    fun getRealtimeDatabase(context: Context): FirebaseDatabase? {
        initialize(context)
        return try {
            val db = FirebaseDatabase.getInstance(DATABASE_URL)
            try {
                db.setPersistenceEnabled(true)
            } catch (_: Exception) {
                // Ignore if already set
            }
            db
        } catch (e: Exception) {
            Log.e(TAG, "Failed to get FirebaseDatabase: ${e.message}", e)
            null
        }
    }

    /**
     * Silently signs in anonymously if no authenticated user exists,
     * ensuring anonymous users have a valid Firebase UID and ID token for protected Worker APIs.
     */
    fun ensureAuthenticated(context: Context, onComplete: ((Boolean) -> Unit)? = null) {
        val auth = getAuth(context) ?: run {
            onComplete?.invoke(false)
            return
        }
        val current = auth.currentUser
        if (current != null) {
            Log.d(TAG, "User already authenticated with UID: ${current.uid}, isAnonymous: ${current.isAnonymous}")
            onComplete?.invoke(true)
            return
        }

        auth.signInAnonymously()
            .addOnSuccessListener { result ->
                Log.i(TAG, "Silently authenticated anonymously with UID: ${result.user?.uid}")
                onComplete?.invoke(true)
            }
            .addOnFailureListener { e ->
                Log.e(TAG, "Failed anonymous authentication: ${e.message}", e)
                onComplete?.invoke(false)
            }
    }

    /**
     * Retrieves a valid Firebase ID Token for the current user (admin or anonymous).
     * If no user is signed in, it performs silent anonymous authentication and returns the token.
     */
    suspend fun getFreshIdToken(context: Context, forceRefresh: Boolean = false): String? =
        suspendCancellableCoroutine { continuation ->
            val auth = getAuth(context)
            if (auth == null) {
                if (continuation.isActive) continuation.resume(null)
                return@suspendCancellableCoroutine
            }

            val currentUser = auth.currentUser
            if (currentUser != null) {
                currentUser.getIdToken(forceRefresh)
                    .addOnSuccessListener { tokenResult ->
                        if (continuation.isActive) continuation.resume(tokenResult.token)
                    }
                    .addOnFailureListener { e ->
                        Log.w(TAG, "Failed to refresh token from existing session: ${e.message}, falling back to anonymous sign-in")
                        auth.signInAnonymously()
                            .addOnSuccessListener { signInResult ->
                                signInResult.user?.getIdToken(forceRefresh)
                                    ?.addOnSuccessListener { tokenRes ->
                                        if (continuation.isActive) continuation.resume(tokenRes.token)
                                    }
                                    ?.addOnFailureListener {
                                        if (continuation.isActive) continuation.resume(null)
                                    } ?: run { if (continuation.isActive) continuation.resume(null) }
                            }
                            .addOnFailureListener {
                                if (continuation.isActive) continuation.resume(null)
                            }
                    }
            } else {
                auth.signInAnonymously()
                    .addOnSuccessListener { signInResult ->
                        Log.i(TAG, "Silently signed in anonymously with UID: ${signInResult.user?.uid}")
                        signInResult.user?.getIdToken(forceRefresh)
                            ?.addOnSuccessListener { tokenResult ->
                                if (continuation.isActive) continuation.resume(tokenResult.token)
                            }
                            ?.addOnFailureListener {
                                if (continuation.isActive) continuation.resume(null)
                            } ?: run { if (continuation.isActive) continuation.resume(null) }
                    }
                    .addOnFailureListener { e ->
                        Log.e(TAG, "Anonymous sign-in failed: ${e.message}", e)
                        if (continuation.isActive) continuation.resume(null)
                    }
            }
        }
}
