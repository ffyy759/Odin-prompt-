package com.example.ads

/**
 * Configuration for Google AdMob Ads.
 *
 * Rules:
 * - USE_TEST_ADS: Set to true during development/testing (uses Google's official test ad unit IDs).
 *   Set to false before release to serve real ads.
 * - Real AdMob App ID: ca-app-pub-3854034212307944~1576281406 (configured in AndroidManifest.xml)
 */
object AdMobConfig {

    /**
     * Flag to switch between Google's official TEST ad unit IDs and real production ad unit IDs.
     * Switch to false when publishing/releasing the application.
     */
    const val USE_TEST_ADS = true

    // Real Ad Unit IDs provided by the user
    private const val REAL_DAILY_PROMPT_UNLOCK_AD_UNIT_ID = "ca-app-pub-3854034212307944/2498480838"
    private const val REAL_IMAGE_TO_PROMPT_AD_UNIT_ID = "ca-app-pub-3854034212307944/6299134207"

    // Google's official Rewarded Video Test Ad Unit ID
    // https://developers.google.com/admob/android/test-ads
    private const val TEST_REWARDED_AD_UNIT_ID = "ca-app-pub-3940256099942544/5224354917"

    /**
     * Ad Unit ID for Daily Prompt Unlock.
     */
    val dailyPromptUnlockAdUnitId: String
        get() = if (USE_TEST_ADS) TEST_REWARDED_AD_UNIT_ID else REAL_DAILY_PROMPT_UNLOCK_AD_UNIT_ID

    /**
     * Ad Unit ID for Image to Prompt reverse-engineering unlock.
     */
    val imageToPromptAdUnitId: String
        get() = if (USE_TEST_ADS) TEST_REWARDED_AD_UNIT_ID else REAL_IMAGE_TO_PROMPT_AD_UNIT_ID
}
