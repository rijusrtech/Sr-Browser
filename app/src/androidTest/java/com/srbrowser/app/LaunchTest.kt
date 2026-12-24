package com.srbrowser.app

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.srbrowser.app.data.BookmarkManager
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LaunchTest {
    @Test fun appLaunches() {
        ActivityScenario.launch(MainActivity::class.java).use { s -> s.onActivity { assertTrue(!it.isFinishing) } }
    }

    @Test fun bookmarkPersists() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        BookmarkManager(context).add("Test", "https://example.com/test")
        assertTrue(BookmarkManager(context).all().any { it.url == "https://example.com/test" })
    }
}
