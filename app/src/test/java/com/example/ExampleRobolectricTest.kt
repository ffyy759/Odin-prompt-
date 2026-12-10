package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.LocalStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("Odin Prompt", appName)
  }

  @Test
  fun `free vision rolling 24 hour limit allows 1 use then blocks`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val localStore = LocalStore(context)

    // Initially can generate and 0 used
    assertTrue(localStore.canFreeUserGenerateVision())
    assertEquals(0, localStore.getFreeVisionGenerationsCount())

    // 1st generation
    localStore.recordSuccessfulVisionGeneration()
    assertEquals(1, localStore.getFreeVisionGenerationsCount())
    assertFalse(localStore.canFreeUserGenerateVision())
    assertTrue(localStore.getVisionResetRemainingMillis() > 0)
  }

  @Test
  fun `update detection records timestamp and calculates days correctly`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val localStore = LocalStore(context)

    // Initially no update detected
    localStore.clearUpdateDetected()
    assertEquals(0, localStore.getDaysSinceUpdateDetected())

    // Record an update version 20
    localStore.recordUpdateDetected(20)
    assertEquals(0, localStore.getDaysSinceUpdateDetected())

    // Clear update
    localStore.clearUpdateDetected()
    assertEquals(0, localStore.getDaysSinceUpdateDetected())
  }
}
