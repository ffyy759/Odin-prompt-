package com.example.update

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.util.Log
import com.example.data.LocalStore
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManager
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed class UpdateState {
    object Idle : UpdateState()
    object Checking : UpdateState()
    object UpToDate : UpdateState()
    data class UpdateAvailable(
        val availableVersionCode: Int,
        val stalenessDays: Int,
        val isOverdue: Boolean,
        val appUpdateInfo: AppUpdateInfo? = null
    ) : UpdateState()
    object Downloading : UpdateState()
    object Downloaded : UpdateState()
    data class Error(val message: String) : UpdateState()
}

class UpdateManager(
    private val context: Context,
    private val localStore: LocalStore
) {
    private val tag = "UpdateManager"
    private val appUpdateManager: AppUpdateManager = AppUpdateManagerFactory.create(context)

    private val _updateState = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val updateState: StateFlow<UpdateState> = _updateState.asStateFlow()

    private val _isFeatureBlocked = MutableStateFlow(false)
    val isFeatureBlocked: StateFlow<Boolean> = _isFeatureBlocked.asStateFlow()

    // Threshold in days after which un-updated apps have features blocked
    val overdueThresholdDays = 7

    private val installListener = InstallStateUpdatedListener { state ->
        when (state.installStatus()) {
            InstallStatus.DOWNLOADING -> {
                _updateState.value = UpdateState.Downloading
            }
            InstallStatus.DOWNLOADED -> {
                _updateState.value = UpdateState.Downloaded
            }
            InstallStatus.FAILED -> {
                _updateState.value = UpdateState.Error("Update download failed.")
            }
            else -> {}
        }
    }

    init {
        try {
            appUpdateManager.registerListener(installListener)
        } catch (e: Exception) {
            Log.w(tag, "Could not register Play install listener: ${e.message}")
        }
    }

    fun getCurrentVersionCode(): Int {
        return try {
            val pInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pInfo.longVersionCode.toInt()
            } else {
                @Suppress("DEPRECATION")
                pInfo.versionCode
            }
        } catch (e: Exception) {
            1
        }
    }

    fun getCurrentVersionName(): String {
        return try {
            val pInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
            pInfo.versionName ?: "1.0"
        } catch (e: Exception) {
            "1.0"
        }
    }

    /**
     * Checks for updates using Google Play AppUpdateManager.
     * Also inspects staleness days and blocks features if the update is overdue (> 7 days).
     */
    fun checkForUpdates(
        activity: Activity? = null,
        onResult: ((UpdateState) -> Unit)? = null
    ) {
        _updateState.value = UpdateState.Checking
        try {
            val appUpdateInfoTask = appUpdateManager.appUpdateInfo
            appUpdateInfoTask.addOnSuccessListener { info ->
                val availability = info.updateAvailability()
                if (availability == UpdateAvailability.UPDATE_AVAILABLE ||
                    availability == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS
                ) {
                    val availableVersion = info.availableVersionCode()
                    localStore.recordUpdateDetected(availableVersion)

                    // Calculate staleness: use Play Store staleness if available, else local days
                    val playStaleness = info.clientVersionStalenessDays() ?: 0
                    val localStaleness = localStore.getDaysSinceUpdateDetected()
                    val effectiveStaleness = maxOf(playStaleness, localStaleness)

                    val isOverdue = effectiveStaleness >= overdueThresholdDays
                    if (isOverdue) {
                        _isFeatureBlocked.value = true
                    }

                    val state = UpdateState.UpdateAvailable(
                        availableVersionCode = availableVersion,
                        stalenessDays = effectiveStaleness,
                        isOverdue = isOverdue,
                        appUpdateInfo = info
                    )
                    _updateState.value = state
                    onResult?.invoke(state)

                    // If overdue and activity provided, trigger immediate update flow if allowed
                    if (isOverdue && activity != null && info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE)) {
                        try {
                            val options = AppUpdateOptions.newBuilder(AppUpdateType.IMMEDIATE).build()
                            appUpdateManager.startUpdateFlowForResult(info, activity, options, REQUEST_CODE_IN_APP_UPDATE)
                        } catch (e: Exception) {
                            Log.w(tag, "Error starting immediate update flow: ${e.message}")
                        }
                    }
                } else if (info.installStatus() == InstallStatus.DOWNLOADED) {
                    _updateState.value = UpdateState.Downloaded
                    onResult?.invoke(UpdateState.Downloaded)
                } else {
                    localStore.clearUpdateDetected()
                    _isFeatureBlocked.value = false
                    _updateState.value = UpdateState.UpToDate
                    onResult?.invoke(UpdateState.UpToDate)
                }
            }.addOnFailureListener { e ->
                Log.w(tag, "Play in-app update check failed (e.g. sideloaded or dev build): ${e.message}")
                // If Play check fails (e.g., debug APK or offline), check if localStore has recorded overdue state
                val localStaleness = localStore.getDaysSinceUpdateDetected()
                if (localStaleness >= overdueThresholdDays) {
                    _isFeatureBlocked.value = true
                }
                _updateState.value = UpdateState.UpToDate
                onResult?.invoke(UpdateState.UpToDate)
            }
        } catch (e: Exception) {
            Log.e(tag, "Exception checking update: ${e.message}")
            _updateState.value = UpdateState.Error(e.message ?: "Update check error")
            onResult?.invoke(_updateState.value)
        }
    }

    /**
     * Resumes in-progress update if user backgrounded and returned.
     */
    fun resumeIfInProgress(activity: Activity) {
        try {
            appUpdateManager.appUpdateInfo.addOnSuccessListener { info ->
                if (info.updateAvailability() == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS) {
                    val options = AppUpdateOptions.newBuilder(AppUpdateType.IMMEDIATE).build()
                    appUpdateManager.startUpdateFlowForResult(info, activity, options, REQUEST_CODE_IN_APP_UPDATE)
                } else if (info.installStatus() == InstallStatus.DOWNLOADED) {
                    _updateState.value = UpdateState.Downloaded
                }
            }
        } catch (e: Exception) {
            Log.w(tag, "resumeIfInProgress error: ${e.message}")
        }
    }

    fun completeUpdate() {
        try {
            appUpdateManager.completeUpdate()
        } catch (e: Exception) {
            Log.w(tag, "completeUpdate error: ${e.message}")
        }
    }

    /**
     * Start the update flow: attempts Play in-app update first, falling back to Play Store market intent.
     */
    fun startUpdate(activity: Activity) {
        val currentState = _updateState.value
        if (currentState is UpdateState.UpdateAvailable && currentState.appUpdateInfo != null) {
            val info = currentState.appUpdateInfo
            val updateType = if (currentState.isOverdue) AppUpdateType.IMMEDIATE else AppUpdateType.FLEXIBLE
            if (info.isUpdateTypeAllowed(updateType)) {
                try {
                    val options = AppUpdateOptions.newBuilder(updateType).build()
                    appUpdateManager.startUpdateFlowForResult(info, activity, options, REQUEST_CODE_IN_APP_UPDATE)
                    return
                } catch (e: Exception) {
                    Log.w(tag, "startUpdateFlowForResult failed, falling back to store URL: ${e.message}")
                }
            }
        }
        openPlayStore(activity)
    }

    /**
     * Directly opens the Google Play Store listing for Odin Prompt.
     */
    fun openPlayStore(context: Context) {
        val packageName = context.packageName
        val marketUri = Uri.parse("market://details?id=$packageName")
        val webUri = Uri.parse("https://play.google.com/store/apps/details?id=$packageName")
        try {
            val intent = Intent(Intent.ACTION_VIEW, marketUri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
            val intent = Intent(Intent.ACTION_VIEW, webUri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    fun onDestroy() {
        try {
            appUpdateManager.unregisterListener(installListener)
        } catch (_: Exception) {}
    }

    companion object {
        const val REQUEST_CODE_IN_APP_UPDATE = 8492
    }
}
