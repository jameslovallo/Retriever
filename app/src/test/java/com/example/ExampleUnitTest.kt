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
import com.example.rclone.LocalTunnelProxy
import com.example.rclone.RcloneEngine
import com.example.transfer.ActiveTransferInfo
import com.example.transfer.ActiveTransferTracker
import com.example.transfer.formatTransferEndpointLabel
import com.example.transfer.resolveDirectorySubfolder
import com.example.transfer.resolveOriginStorageAndSubfolder
import com.example.ui.components.calculateEdgeAutoScrollDeltaPx
import com.example.ui.components.canDropEntriesIntoDirectory
import com.example.ui.components.computeStorageUsageFraction
import com.example.ui.components.filterDroppableEntries
import com.example.ui.components.formatStorageCompactGb
import com.example.ui.components.formatStorageUsageLine
import com.example.ui.computeNavigationDrawerState
import com.example.ui.screens.shouldUsePersistentSidebar
import com.example.viewer.ViewerContentKind
import com.example.viewer.ViewerFormatDetector
import org.junit.Assert.*
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID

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

  @Test
  fun transferEndpointFormattingOmitsSlashAtRootAndIncludesSubfolder() {
    assertEquals("Internal storage", formatTransferEndpointLabel("Internal storage", ""))
    assertEquals("Internal storage", formatTransferEndpointLabel("Internal storage", "/"))
    assertEquals("Internal storage/Docs", formatTransferEndpointLabel("Internal storage", "Docs"))
    assertEquals("Drive/Work/2026", formatTransferEndpointLabel("Drive", "/Work/2026/"))

    val internal = StorageVolumeInfo(
      id = "internal",
      name = "Internal storage",
      kind = StorageKind.INTERNAL,
      rootPath = "/storage/emulated/0"
    )
    val remote = StorageVolumeInfo(
      id = "remote:drive",
      name = "Drive",
      kind = StorageKind.REMOTE,
      remoteId = "drive"
    )
    val safDrive = StorageVolumeInfo(
      id = "drive_saf",
      name = "Google Drive",
      kind = StorageKind.SAF_TREE
    )

    val rootFile = BrowserEntry(
      id = "1",
      name = "readme.txt",
      path = "/storage/emulated/0/readme.txt",
      isDirectory = false,
      sizeBytes = 10L,
      createdAtMs = 1L,
      lastModifiedMs = 1L,
      lastAccessedMs = 1L,
      mimeType = "text/plain",
      extension = "txt",
      storageId = "internal",
      storageKind = StorageKind.INTERNAL
    )
    val nestedRemoteFile = rootFile.copy(
      id = "2",
      name = "slides.pdf",
      path = "Projects/Q4/slides.pdf",
      storageId = "remote:drive",
      storageKind = StorageKind.REMOTE,
      remoteId = "drive"
    )

    assertEquals(internal to "", resolveOriginStorageAndSubfolder(rootFile, listOf(internal, remote), BrowserLocation.Home))
    assertEquals(remote to "Projects/Q4", resolveOriginStorageAndSubfolder(nestedRemoteFile, listOf(internal, remote), BrowserLocation.Home))
    assertEquals("Invoices/2026", resolveDirectorySubfolder(BrowserLocation.Directory(safDrive, safTrail = listOf("d1" to "Invoices", "d2" to "2026"))))
  }

  @Test
  fun activeTransferTrackerTracksProgressLabelsAndCancellation() {
    val internal = StorageVolumeInfo(id = "internal", name = "Internal storage", kind = StorageKind.INTERNAL)
    val remote = StorageVolumeInfo(id = "remote:box", name = "Box", kind = StorageKind.REMOTE, remoteId = "box")
    val entries = listOf(
      BrowserEntry("e1", "first.jpg", "/first.jpg", false, 10L, 1L, 1L, 1L, "image/jpeg", "jpg", "internal", StorageKind.INTERNAL),
      BrowserEntry("e2", "second.jpg", "/second.jpg", false, 10L, 1L, 1L, 1L, "image/jpeg", "jpg", "internal", StorageKind.INTERNAL)
    )
    val workId = UUID.randomUUID()
    val info = ActiveTransferInfo(
      id = workId.toString(),
      workId = workId,
      entries = entries,
      originStorage = internal,
      originSubfolder = "Camera",
      destination = BrowserLocation.Directory(remote, "Backup"),
      isMove = false
    )

    val tracker = ActiveTransferTracker()
    tracker.register(info)
    assertEquals("first.jpg (+1)", tracker.transfers.value.single().primaryLabel)
    assertEquals("Internal storage/Camera", tracker.transfers.value.single().originLabel)
    assertEquals("Box/Backup", tracker.transfers.value.single().destinationLabel)
    assertNull(tracker.transfers.value.single().progressFraction)

    tracker.updateProgress(workId, completed = 1, total = 2, currentEntryIndex = 1)
    assertEquals("second.jpg (+1)", tracker.transfers.value.single().primaryLabel)
    assertEquals(0.5f, tracker.transfers.value.single().progressFraction!!, 0.001f)

    tracker.remove(workId)
    assertTrue(tracker.transfers.value.isEmpty())
  }

  @Test
  fun activeTransferTrackerFormatsArchiveOperations() {
    val internal = StorageVolumeInfo(id = "internal", name = "Internal storage", kind = StorageKind.INTERNAL)
    val entries = listOf(
      BrowserEntry("e1", "first.jpg", "/first.jpg", false, 10L, 1L, 1L, 1L, "image/jpeg", "jpg", "internal", StorageKind.INTERNAL),
      BrowserEntry("e2", "second.jpg", "/second.jpg", false, 10L, 1L, 1L, 1L, "image/jpeg", "jpg", "internal", StorageKind.INTERNAL)
    )
    val workId = UUID.randomUUID()
    val tracker = ActiveTransferTracker()
    tracker.register(
      ActiveTransferInfo(
        id = workId.toString(),
        workId = workId,
        entries = entries,
        originStorage = internal,
        originSubfolder = "Photos",
        destination = BrowserLocation.Directory(internal, "Photos"),
        isMove = false,
        archiveName = "Trip.zip"
      )
    )

    val active = tracker.transfers.value.single()
    assertTrue(active.isArchive)
    assertEquals("Trip.zip", active.primaryLabel)
    assertEquals("Internal storage/Photos", active.originLabel)
    assertEquals("Internal storage/Photos", active.destinationLabel)
    assertNull(active.progressFraction)

    tracker.updateProgress(workId, completed = 1, total = 2, currentEntryIndex = 0)
    assertEquals("Trip.zip", tracker.transfers.value.single().primaryLabel)
    assertEquals(0.5f, tracker.transfers.value.single().progressFraction!!, 0.001f)
  }

  @Test
  fun missingStorageMetricsDoNotProducePlaceholderTextOrProgress() {
    val storage = StorageVolumeInfo(
      id = "remote:unknown-quota",
      name = "Unknown quota",
      kind = StorageKind.REMOTE
    )

    assertNull(formatStorageUsageLine(storage))
    assertNull(formatStorageCompactGb(storage))
    assertNull(computeStorageUsageFraction(storage))
  }

  @Test
  fun rcloneAuthUrlExtractorSkipsRedirectNoticeAndCapturesAuthEndpoint() {
    val redirectNotice =
      "2026/11/28 16:03:40 NOTICE: Make sure your Redirect URL is set to \"http://127.0.0.1:53682/\" in your custom config."
    val authLinkLine =
      "2026/11/28 16:03:40 NOTICE: If your browser doesn't open automatically go to the following link: http://127.0.0.1:53682/auth?state=abc_123-XYZ"

    assertNull(RcloneEngine.extractAuthorizeLaunchUrl(redirectNotice))
    assertEquals(
      "http://127.0.0.1:53682/auth?state=abc_123-XYZ",
      RcloneEngine.extractAuthorizeLaunchUrl(authLinkLine)
    )
  }

  @Test
  fun localTunnelProxyRelaysConnectTraffic() {
    val echoServer = ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"))
    val echoThread = Thread {
      echoServer.accept().use { sock ->
        val buf = ByteArray(64)
        val n = sock.getInputStream().read(buf)
        if (n > 0) {
          sock.getOutputStream().write(buf, 0, n)
          sock.getOutputStream().flush()
        }
      }
    }.apply { isDaemon = true; start() }

    val proxy = LocalTunnelProxy()
    try {
      val proxyPort = proxy.ensureStarted()
      Socket("127.0.0.1", proxyPort).use { client ->
        client.soTimeout = 5_000
        val out = client.getOutputStream()
        val input = client.getInputStream()
        val req = "CONNECT 127.0.0.1:${echoServer.localPort} HTTP/1.1\r\nHost: 127.0.0.1:${echoServer.localPort}\r\n\r\n"
        out.write(req.toByteArray(Charsets.US_ASCII))
        out.flush()

        val statusBuf = ByteArray(128)
        val statusLen = input.read(statusBuf)
        val statusStr = String(statusBuf, 0, statusLen, Charsets.US_ASCII)
        assertTrue(statusStr.startsWith("HTTP/1.1 200"))

        val payload = "box-oauth-payload".toByteArray(Charsets.UTF_8)
        out.write(payload)
        out.flush()

        val replyBuf = ByteArray(64)
        val replyLen = input.read(replyBuf)
        assertEquals("box-oauth-payload", String(replyBuf, 0, replyLen, Charsets.UTF_8))
      }
    } finally {
      proxy.stop()
      runCatching { echoServer.close() }
      echoThread.join(1000)
    }
  }

  @Test
  fun viewerFormatDetectorClassifiesMediaDocumentsArchivesAndFallback() {
    fun entry(name: String, mime: String = "*/*", ext: String = name.substringAfterLast('.', "")) =
      BrowserEntry(
        id = "local:/tmp/$name",
        name = name,
        path = "/tmp/$name",
        isDirectory = false,
        sizeBytes = 128L,
        createdAtMs = 1L,
        lastModifiedMs = 1L,
        lastAccessedMs = 1L,
        mimeType = mime,
        extension = ext,
        storageId = "local_internal",
        storageKind = StorageKind.INTERNAL
      )

    assertEquals(ViewerContentKind.IMAGE, ViewerFormatDetector.classify(entry("photo.jpg", "image/jpeg")))
    assertEquals(ViewerContentKind.IMAGE, ViewerFormatDetector.classify(entry("poster.webp")))
    assertEquals(ViewerContentKind.VIDEO, ViewerFormatDetector.classify(entry("clip.mp4", "video/mp4")))
    assertEquals(ViewerContentKind.AUDIO, ViewerFormatDetector.classify(entry("track.flac", "audio/flac")))
    assertEquals(ViewerContentKind.PDF, ViewerFormatDetector.classify(entry("manual.pdf", "application/pdf")))
    assertEquals(ViewerContentKind.TEXT, ViewerFormatDetector.classify(entry("config.json")))
    assertEquals(ViewerContentKind.TEXT, ViewerFormatDetector.classify(entry("README", "application/octet-stream", "")))
    assertEquals(ViewerContentKind.ARCHIVE, ViewerFormatDetector.classify(entry("bundle.zip")))
    assertEquals(ViewerContentKind.ARCHIVE, ViewerFormatDetector.classify(entry("backup.tar.gz", "application/octet-stream", "gz")))
    assertEquals(ViewerContentKind.UNSUPPORTED, ViewerFormatDetector.classify(entry("blueprint.dwg", "application/octet-stream")))
  }
}
