package com.example

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.ai.GeminiAiService
import com.example.data.LocalStore
import com.example.data.PromptRepository
import com.example.ui.PromptVaultApp
import com.example.ui.theme.MyApplicationTheme
import com.example.update.UpdateManager
import com.example.util.FirebaseManager

class MainActivity : ComponentActivity() {
  private lateinit var updateManager: UpdateManager

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()

    try {
      FirebaseManager.initialize(applicationContext)
      FirebaseManager.ensureAuthenticated(applicationContext)
      Log.i("MainActivity", "Firebase initialized and authenticated via FirebaseManager")
    } catch (e: Exception) {
      Log.e("MainActivity", "Error initializing Firebase: ${e.message}", e)
    }

    val localStore = LocalStore(applicationContext)
    val promptRepository = PromptRepository(localStore)
    val geminiAiService = GeminiAiService()
    updateManager = UpdateManager(applicationContext, localStore)

    // Check for app updates on launch and handle staleness/feature gating
    updateManager.checkForUpdates(activity = this)

    // Initialize MobileAds SDK with Google UMP consent for EEA/UK compliance
    com.example.ads.AdMobManager.requestConsentAndInitialize(this)

    setContent {
      MyApplicationTheme(darkTheme = true) {
        PromptVaultApp(
          repository = promptRepository,
          localStore = localStore,
          geminiService = geminiAiService,
          updateManager = updateManager
        )
      }
    }
  }

  override fun onResume() {
    super.onResume()
    if (::updateManager.isInitialized) {
      updateManager.resumeIfInProgress(this)
    }
  }

  override fun onDestroy() {
    super.onDestroy()
    if (::updateManager.isInitialized) {
      updateManager.onDestroy()
    }
  }
}
