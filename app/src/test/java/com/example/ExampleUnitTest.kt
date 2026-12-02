package com.example

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.dp
import com.example.model.BrowserEntry
import com.example.model.BrowserLocation
import com.example.model.HiddenItem
import com.example.model.StorageKind
import com.example.model.StorageVolumeInfo
import com.example.model.isSystemUtilityFileName
import com.example.ui.components.calculateEdgeAutoScrollDeltaPx
import com.example.ui.components.canDropEntriesIntoDirectory
import com.example.ui.components.computeStorageUsageFraction
import com.example.ui.components.filterDroppableEntries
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
  fun hiddenFolderHidesOnlyItsOwnStorageSubtree() {
    val hiddenFolder = HiddenItem(
      storageId = "remote:box",
      storageKind = StorageKind.REMOTE,
      path = "Photos/Private",
      isDirectory = true
    )

    assertTrue(hiddenFolder.hides("remote:box", StorageKind.REMOTE, "Photos/Private"))
    assertTrue(hiddenFolder.hides("remote:box", StorageKind.REMOTE, "Photos/Private/trip.jpg"))
    assertFalse(hiddenFolder.hides("remote:box", StorageKind.REMOTE, "Photos/Private2/trip.jpg"))
    assertFalse(hiddenFolder.hides("remote:drive", StorageKind.REMOTE, "Photos/Private/trip.jpg"))

    val safFolder = hiddenFolder.copy(
      storageId = "drive_saf",
      storageKind = StorageKind.SAF_TREE,
      path = "folder-document-id"
    )
    assertFalse(safFolder.hides("drive_saf", StorageKind.SAF_TREE, "folder-document-id-child"))
  }

  @Test
  fun commonSystemUtilityFilesAreRecognizedRegardlessOfCase() {
    assertTrue(isSystemUtilityFileName(".DS_Store", isDirectory = false))
    assertTrue(isSystemUtilityFileName("desktop.INI", isDirectory = false))
    assertTrue(isSystemUtilityFileName("Thumbs.db", isDirectory = false))
    assertTrue(isSystemUtilityFileName("._photo.jpg", isDirectory = false))
    assertFalse(isSystemUtilityFileName("desktop.ini", isDirectory = true))
    assertFalse(isSystemUtilityFileName("desktop.ini.backup", isDirectory = false))
  }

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
    assertEquals("42/128 GB", formatStorageCompactGb(rounded))

    val fromUsedAndFree = StorageVolumeInfo(
      id = "drive",
      name = "Drive",
      kind = StorageKind.REMOTE,
      usedBytes = (14.4 * gib).toLong(),
      freeBytes = (85.6 * gib).toLong(),
      totalBytes = null
    )
    assertEquals("14/100 GB", formatStorageCompactGb(fromUsedAndFree))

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

  @Test
  fun dragDropValidationPreventsSelfDescendantAndSameParentMoves() {
    val internal = StorageVolumeInfo(
      id = "internal",
      name = "Internal storage",
      kind = StorageKind.INTERNAL,
      rootPath = "/tmp/rover_unit_root"
    )
    val remote = StorageVolumeInfo(
      id = "remote:box",
      name = "Box",
      kind = StorageKind.REMOTE,
      rootPath = "box:",
      remoteId = "box"
    )
    val unlinkedSaf = StorageVolumeInfo(
      id = "drive_saf",
      name = "Google Drive",
      kind = StorageKind.SAF_TREE,
      isLinkedSaf = false
    )

    val noteFile = BrowserEntry(
      id = "f1",
      name = "note.txt",
      path = "/tmp/rover_unit_root/Docs/note.txt",
      isDirectory = false,
      sizeBytes = 10L,
      createdAtMs = 1L,
      lastModifiedMs = 1L,
      lastAccessedMs = 1L,
      mimeType = "text/plain",
      extension = "txt",
      storageId = internal.id,
      storageKind = StorageKind.INTERNAL
    )
    val docsDir = BrowserEntry(
      id = "d1",
      name = "Docs",
      path = "/tmp/rover_unit_root/Docs",
      isDirectory = true,
      sizeBytes = 0L,
      createdAtMs = 1L,
      lastModifiedMs = 1L,
      lastAccessedMs = 1L,
      mimeType = "vnd.android.document/directory",
      extension = "",
      storageId = internal.id,
      storageKind = StorageKind.INTERNAL
    )

    val sameParent = BrowserLocation.Directory(internal, "Docs")
    val nestedChild = BrowserLocation.Directory(internal, "Docs/Sub")
    val siblingArchive = BrowserLocation.Directory(internal, "Archive")
    val remoteRoot = BrowserLocation.Directory(remote, "")
    val unlinkedDest = BrowserLocation.Directory(unlinkedSaf, "")

    assertFalse(canDropEntriesIntoDirectory(listOf(noteFile), sameParent))
    assertFalse(canDropEntriesIntoDirectory(listOf(docsDir), sameParent))
    assertFalse(canDropEntriesIntoDirectory(listOf(docsDir), nestedChild))
    assertEquals(listOf(noteFile), filterDroppableEntries(listOf(noteFile, docsDir), nestedChild))

    assertTrue(canDropEntriesIntoDirectory(listOf(noteFile, docsDir), siblingArchive))
    assertEquals(listOf(noteFile, docsDir), filterDroppableEntries(listOf(noteFile, docsDir), siblingArchive))
    assertTrue(canDropEntriesIntoDirectory(listOf(noteFile), remoteRoot))
    assertFalse(canDropEntriesIntoDirectory(listOf(noteFile), unlinkedDest))
  }

  @Test
  fun edgeAutoScrollDeltaScalesGraduallyNearTopAndBottomEdges() {
    val viewport = Rect(left = 0f, top = 100f, right = 500f, bottom = 900f)
    val edgeZone = 100f
    val minStep = 4f
    val maxStep = 20f

    // Middle of viewport -> 0
    assertEquals(
      0f,
      calculateEdgeAutoScrollDeltaPx(Offset(250f, 500f), viewport, edgeZone, minStep, maxStep),
      0.001f
    )
    // Above top edge / in cancel zone (y < topReservedPx) -> 0
    assertEquals(
      0f,
      calculateEdgeAutoScrollDeltaPx(
        Offset(250f, 120f),
        viewport,
        edgeZone,
        minStep,
        maxStep,
        topReservedPx = 150f
      ),
      0.001f
    )
    // Closer to top scrolls faster negatively than near edge threshold
    val gentleUp = calculateEdgeAutoScrollDeltaPx(Offset(250f, 175f), viewport, edgeZone, minStep, maxStep)
    val strongUp = calculateEdgeAutoScrollDeltaPx(Offset(250f, 110f), viewport, edgeZone, minStep, maxStep)
    assertTrue(gentleUp < 0f)
    assertTrue(strongUp < gentleUp)

    // Closer to bottom scrolls faster positively than near edge threshold
    val gentleDown = calculateEdgeAutoScrollDeltaPx(Offset(250f, 825f), viewport, edgeZone, minStep, maxStep)
    val strongDown = calculateEdgeAutoScrollDeltaPx(Offset(250f, 890f), viewport, edgeZone, minStep, maxStep)
    assertTrue(gentleDown > 0f)
    assertTrue(strongDown > gentleDown)
  }
}
