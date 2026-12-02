package com.example

import androidx.compose.ui.unit.dp
import com.example.model.StorageKind
import com.example.model.StorageVolumeInfo
import com.example.ui.components.computeStorageUsageFraction
import com.example.ui.components.formatStorageCompactGb
import com.example.ui.computeNavigationDrawerState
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

  @Test
  fun globalDrawerStateFlagsReflectWindowSizeOrientationAndModalVisibility() {
    val phonePortrait = computeNavigationDrawerState(400.dp, 900.dp)
    assertFalse(phonePortrait.isDrawerOpen)
    assertFalse(phonePortrait.isModalDrawerOpen)
    assertFalse(phonePortrait.isDrawerOpenByDefaultInLandscape)
    assertFalse(phonePortrait.isDrawerPinnedNextToFiles)
    assertFalse(phonePortrait.isLandscapeWindow)

    val phoneLandscape = computeNavigationDrawerState(900.dp, 400.dp)
    assertFalse(phoneLandscape.isDrawerOpen)
    assertFalse(phoneLandscape.isModalDrawerOpen)
    assertFalse(phoneLandscape.isDrawerOpenByDefaultInLandscape)
    assertFalse(phoneLandscape.isDrawerPinnedNextToFiles)
    assertTrue(phoneLandscape.isLandscapeWindow)

    val phoneLandscapeOpened = computeNavigationDrawerState(900.dp, 400.dp, isModalDrawerOpen = true)
    assertTrue(phoneLandscapeOpened.isDrawerOpen)
    assertTrue(phoneLandscapeOpened.isModalDrawerOpen)
    assertFalse(phoneLandscapeOpened.isDrawerOpenByDefaultInLandscape)
    assertFalse(phoneLandscapeOpened.isDrawerPinnedNextToFiles)
    assertTrue(phoneLandscapeOpened.isLandscapeWindow)

    val tabletLandscape = computeNavigationDrawerState(1024.dp, 600.dp, isModalDrawerOpen = true)
    assertTrue(tabletLandscape.isDrawerOpen)
    assertFalse(tabletLandscape.isModalDrawerOpen)
    assertTrue(tabletLandscape.isDrawerOpenByDefaultInLandscape)
    assertTrue(tabletLandscape.isDrawerPinnedNextToFiles)
    assertTrue(tabletLandscape.isLandscapeWindow)
  }

  @Test
  fun computeStorageUsageFractionHandlesUsedFreeAndTotalBytes() {
    val withTotal = StorageVolumeInfo(
      id = "internal",
      name = "Internal storage",
      kind = StorageKind.INTERNAL,
      usedBytes = 75L,
      freeBytes = 25L,
      totalBytes = 100L
    )
    assertEquals(0.75f, computeStorageUsageFraction(withTotal)!!, 0.001f)

    val fromUsedAndFree = StorageVolumeInfo(
      id = "box",
      name = "Box",
      kind = StorageKind.REMOTE,
      usedBytes = 20L,
      freeBytes = 80L,
      totalBytes = null
    )
    assertEquals(0.20f, computeStorageUsageFraction(fromUsedAndFree)!!, 0.001f)

    val unlinkedSaf = StorageVolumeInfo(
      id = "drive_saf",
      name = "Google Drive (SAF)",
      kind = StorageKind.SAF_TREE,
      isLinkedSaf = false,
      usedBytes = 50L,
      totalBytes = 100L
    )
    assertNull(computeStorageUsageFraction(unlinkedSaf))

    val unknown = StorageVolumeInfo(
      id = "sftp",
      name = "SFTP",
      kind = StorageKind.REMOTE
    )
    assertNull(computeStorageUsageFraction(unknown))
  }

  @Test
  fun formatStorageCompactGbRoundsUsedAndTotalToWholeNumbers() {
    val gib = 1024L * 1024L * 1024L
    val rounded = StorageVolumeInfo(
      id = "internal",
      name = "Internal storage",
      kind = StorageKind.INTERNAL,
      usedBytes = (41.6 * gib).toLong(),
      freeBytes = (86.4 * gib).toLong(),
      totalBytes = 128L * gib
    )
    assertEquals("42/128GB", formatStorageCompactGb(rounded))

    val fromUsedAndFree = StorageVolumeInfo(
      id = "drive",
      name = "Drive",
      kind = StorageKind.REMOTE,
      usedBytes = (14.4 * gib).toLong(),
      freeBytes = (85.6 * gib).toLong(),
      totalBytes = null
    )
    assertEquals("14/100GB", formatStorageCompactGb(fromUsedAndFree))

    val unlinkedSaf = StorageVolumeInfo(
      id = "drive_saf",
      name = "Google Drive (SAF)",
      kind = StorageKind.SAF_TREE,
      isLinkedSaf = false,
      usedBytes = 10L * gib,
      totalBytes = 15L * gib
    )
    assertNull(formatStorageCompactGb(unlinkedSaf))
  }
}
