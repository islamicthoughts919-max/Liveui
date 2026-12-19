package com.example

import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StartupCrashTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun mainActivity_completesInitialLoadAndRendersWithoutCrash() {
        val caught = java.util.concurrent.atomic.AtomicReference<Throwable?>(null)
        val prevHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, e -> caught.set(e) }
        try {
            val loaded = runBlocking {
                withTimeout(25_000L) {
                    val app = composeRule.activity.application as LiveTvApplication
                    app.container.addonRepository.addons.first()
                    true
                }
            }
            val err = caught.get()
            if (err != null) throw AssertionError("Uncaught background crash on startup!", err)
            assertTrue("Expected initial load to complete", loaded)
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(prevHandler)
        }
    }
}
