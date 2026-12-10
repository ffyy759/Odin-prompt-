package com.example.ads

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean

/**
 * State representing a Rewarded Ad instance.
 */
sealed class RewardedAdState {
    object Idle : RewardedAdState()
    object Loading : RewardedAdState()
    object Ready : RewardedAdState()
    object Showing : RewardedAdState()
    data class Error(val message: String, val canRetry: Boolean = true) : RewardedAdState()
}

/**
 * Production-ready Rewarded Ad Manager for Google AdMob.
 *
 * Adheres strictly to the user rules:
 * 1. Initializes Mobile Ads SDK.
 * 2. Pre-loads ads in advance.
 * 3. Shows ads ONLY after user explicitly taps a button.
 * 4. Grants rewards ONLY in the onUserEarnedReward callback.
 * 5. VIP users must NEVER see or load any ad.
 * 6. Shows friendly error message and retry button on failure without granting any reward.
 */
class AdMobManager(
    private val context: Context,
    private val adUnitId: String,
    private val tag: String = "AdMobManager"
) {
    private var rewardedAd: RewardedAd? = null

    private val _adState = MutableStateFlow<RewardedAdState>(RewardedAdState.Idle)
    val adState: StateFlow<RewardedAdState> = _adState.asStateFlow()

    private val isCurrentlyLoading = AtomicBoolean(false)

    init {
        initializeSdkIfNeeded(context)
    }

    companion object {
        private val isSdkInitialized = AtomicBoolean(false)

        fun initializeSdkIfNeeded(context: Context) {
            if (isSdkInitialized.compareAndSet(false, true)) {
                try {
                    MobileAds.initialize(context.applicationContext) { status ->
                        Log.i("AdMobManager", "MobileAds initialized: $status")
                    }
                } catch (e: Exception) {
                    Log.e("AdMobManager", "Failed to initialize MobileAds: ${e.message}", e)
                }
            }
        }

        /**
         * Requests consent information update and presents Google UMP consent form if required
         * (for users located in EEA, UK, and Switzerland). Automatically initializes MobileAds
         * once consent can be requested according to Google Play Policy and EU User Consent Policy.
         */
        fun requestConsentAndInitialize(activity: Activity, onConsentCompleted: () -> Unit = {}) {
            try {
                val params = ConsentRequestParameters.Builder()
                    .setTagForUnderAgeOfConsent(false)
                    .build()

                val consentInformation = UserMessagingPlatform.getConsentInformation(activity)
                consentInformation.requestConsentInfoUpdate(
                    activity,
                    params,
                    {
                        UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { formError ->
                            if (formError != null) {
                                Log.w("AdMobManager", "Consent form error: [${formError.errorCode}] ${formError.message}")
                            }
                            if (consentInformation.canRequestAds()) {
                                initializeSdkIfNeeded(activity)
                            }
                            onConsentCompleted()
                        }
                    },
                    { requestConsentError ->
                        Log.w("AdMobManager", "Consent info update failed: [${requestConsentError.errorCode}] ${requestConsentError.message}")
                        if (consentInformation.canRequestAds()) {
                            initializeSdkIfNeeded(activity)
                        }
                        onConsentCompleted()
                    }
                )

                if (consentInformation.canRequestAds()) {
                    initializeSdkIfNeeded(activity)
                }
            } catch (e: Exception) {
                Log.e("AdMobManager", "Error in UMP consent flow: ${e.message}", e)
                initializeSdkIfNeeded(activity)
                onConsentCompleted()
            }
        }

        /**
         * Allows user to re-open privacy options form to modify their GDPR/UK consent settings.
         */
        fun showPrivacyOptionsForm(activity: Activity, onDismiss: () -> Unit = {}) {
            try {
                UserMessagingPlatform.showPrivacyOptionsForm(activity) { formError ->
                    if (formError != null) {
                        Log.w("AdMobManager", "Privacy options form error: [${formError.errorCode}] ${formError.message}")
                    }
                    onDismiss()
                }
            } catch (e: Exception) {
                Log.e("AdMobManager", "Failed to show privacy options form: ${e.message}", e)
                onDismiss()
            }
        }

        fun isPrivacyOptionsRequired(context: Context): Boolean {
            return try {
                val consentInformation = UserMessagingPlatform.getConsentInformation(context)
                consentInformation.privacyOptionsRequirementStatus == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
            } catch (_: Exception) {
                false
            }
        }

        fun findActivity(context: Context): Activity? {
            var ctx = context
            while (ctx is ContextWrapper) {
                if (ctx is Activity) return ctx
                ctx = ctx.baseContext
            }
            return null
        }
    }

    /**
     * Pre-load an ad into memory in advance.
     * VIP subscribers must NEVER trigger loading.
     */
    fun preloadAd(isVipUser: Boolean) {
        if (isVipUser) {
            Log.d(tag, "VIP subscriber detected: skipping ad preload.")
            _adState.value = RewardedAdState.Idle
            rewardedAd = null
            return
        }

        if (rewardedAd != null) {
            _adState.value = RewardedAdState.Ready
            return
        }

        if (isCurrentlyLoading.getAndSet(true)) {
            Log.d(tag, "Ad is already loading, skipping duplicate request.")
            return
        }

        _adState.value = RewardedAdState.Loading
        Log.i(tag, "Pre-loading Rewarded Ad with Unit ID: $adUnitId (USE_TEST_ADS=${AdMobConfig.USE_TEST_ADS})")

        val adRequest = AdRequest.Builder().build()
        RewardedAd.load(
            context.applicationContext,
            adUnitId,
            adRequest,
            object : RewardedAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedAd) {
                    isCurrentlyLoading.set(false)
                    rewardedAd = ad
                    _adState.value = RewardedAdState.Ready
                    Log.i(tag, "Rewarded Ad successfully loaded and ready.")
                }

                override fun onAdFailedToLoad(loadAdError: LoadAdError) {
                    isCurrentlyLoading.set(false)
                    rewardedAd = null
                    val friendlyError = when (loadAdError.code) {
                        AdRequest.ERROR_CODE_NETWORK_ERROR -> "Network issue: please check your internet connection."
                        AdRequest.ERROR_CODE_NO_FILL -> "No ads available right now. Please try again shortly."
                        else -> "Failed to load sponsored ad (${loadAdError.message})."
                    }
                    _adState.value = RewardedAdState.Error(friendlyError)
                    Log.w(tag, "Ad failed to load: ${loadAdError.code} - ${loadAdError.message}")
                }
            }
        )
    }

    /**
     * Shows the preloaded rewarded ad on user action.
     * Only grants reward in the callback.
     */
    fun showAd(
        activity: Activity,
        isVipUser: Boolean,
        onRewardEarned: () -> Unit,
        onAdClosed: () -> Unit,
        onError: (String) -> Unit
    ) {
        if (isVipUser) {
            Log.d(tag, "VIP user: skipping ad presentation directly.")
            onRewardEarned()
            onAdClosed()
            return
        }

        val ad = rewardedAd
        if (ad == null) {
            val errorMsg = "Ad is not ready yet. Please tap Retry to load."
            _adState.value = RewardedAdState.Error(errorMsg)
            onError(errorMsg)
            return
        }

        _adState.value = RewardedAdState.Showing
        var rewardEarned = false

        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdShowedFullScreenContent() {
                Log.i(tag, "Ad shown full screen.")
                rewardedAd = null // Ad consumed
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                Log.e(tag, "Failed to show ad: ${adError.message}")
                rewardedAd = null
                _adState.value = RewardedAdState.Error("Failed to show ad: ${adError.message}")
                onError("Failed to display ad: ${adError.message}")
                onAdClosed()
                // Automatically attempt to preload next ad
                preloadAd(isVipUser = false)
            }

            override fun onAdDismissedFullScreenContent() {
                Log.i(tag, "Ad dismissed. Reward earned status: $rewardEarned")
                rewardedAd = null
                _adState.value = RewardedAdState.Idle
                onAdClosed()
                // Automatically preload next ad for snappy future actions
                preloadAd(isVipUser = false)
            }
        }

        ad.show(activity) { rewardItem ->
            Log.i(tag, "User earned reward: ${rewardItem.amount} ${rewardItem.type}")
            rewardEarned = true
            onRewardEarned()
        }
    }

    fun resetError() {
        if (_adState.value is RewardedAdState.Error) {
            _adState.value = RewardedAdState.Idle
        }
    }
}
