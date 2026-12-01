package com.example

import androidx.compose.ui.unit.dp
import com.example.ui.screens.shouldUsePersistentSidebar
import org.junit.Assert.*
import org.junit.Test

/**
 * Example local unit test, which will execute on the development machine (host).
 *
 * See [testing documentation](http://d.android.com/tools/testing).
 */
class ExampleUnitTest {
  @Test
  fun addition_isCorrect() {
    assertEquals(4, 2 + 2)
  }

  @Test
  fun persistentSidebarRequiresALargeLandscapeWindow() {
    assertTrue(shouldUsePersistentSidebar(1024.dp, 600.dp))
    assertTrue(shouldUsePersistentSidebar(960.dp, 600.dp))
    assertTrue(shouldUsePersistentSidebar(840.dp, 520.dp))
    assertFalse(shouldUsePersistentSidebar(840.dp, 499.dp))
    assertFalse(shouldUsePersistentSidebar(1200.dp, 1600.dp))
    assertFalse(shouldUsePersistentSidebar(900.dp, 400.dp))
  }
}
