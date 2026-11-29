package com.example

import android.Manifest
import android.content.Context
import android.content.pm.ProviderInfo
import android.provider.DocumentsContract
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.files.FileBrowserRepository
import com.example.files.LocalStorageEngine
import com.example.model.BrowserEntry
import com.example.model.FileSortField
import com.example.model.RcloneProviderCatalog
import com.example.model.RenameToken
import com.example.model.ShortcutType
import com.example.model.SortConfig
import com.example.model.StorageKind
import com.example.rclone.LocalTunnelProxy
import com.example.rclone.RcloneEngine
import com.example.saf.RoverDocumentsProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = RoverApplication::class)
class ExampleRobolectricTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    @Test
    fun appNameAndSemanticVersionAreConfigured() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Rover", context.getString(R.string.app_name))
        assertTrue(Regex("^\\d+\\.\\d+\\.\\d+$").matches(BuildConfig.VERSION_NAME))
        assertTrue(BuildConfig.VERSION_CODE >= 1)
    }

    @Test
    @Config(sdk = [29])
    fun permissionsGateShownUntilGrantedThenShowsBottomNavAndCustomFilesHome() {
        val app = ApplicationProvider.getApplicationContext<RoverApplication>()
        val shadowApp = shadowOf(app)
        shadowApp.denyPermissions(
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        )

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("grant_permissions_button")
                .performScrollTo()
                .assertIsDisplayed()

            shadowApp.grantPermissions(
                Manifest.permission.READ_EXTERNAL_STORAGE,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            )
            scenario.recreate()
            composeRule.waitForIdle()

            // Bottom navigation bar & custom Files Home screen with Favorites header
            composeRule.onNodeWithTag("tab_files").assertIsDisplayed()
            composeRule.onNodeWithTag("tab_remotes").assertIsDisplayed()
            composeRule.onNodeWithTag("files_home_view").assertIsDisplayed()
            composeRule.onNodeWithTag("favorites_header").assertIsDisplayed().assertTextEquals("Favorites")
            composeRule.onNodeWithTag("shortcut_card_documents").assertIsDisplayed()
            composeRule.onNodeWithTag("shortcut_card_downloads").assertIsDisplayed()
            composeRule.onNodeWithTag("shortcut_card_images").assertIsDisplayed()
            composeRule.onNodeWithTag("shortcut_card_videos").assertIsDisplayed()
            composeRule.onNodeWithTag("storage_card_internal").assertIsDisplayed()

            // Switching to Remotes tab reveals providers grid
            composeRule.onNodeWithTag("tab_remotes").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("providers_grid").assertIsDisplayed()
        }
    }

    @Test
    fun multiAccountMountingEnforcesUniqueNamesAndExposesSafRoots(): Unit = runBlocking {
        val app = ApplicationProvider.getApplicationContext<RoverApplication>()
        val repo = app.repository
        val driveProvider = RcloneProviderCatalog.findById("drive")!!

        val first = repo.mountNewRemote(
            provider = driveProvider,
            volumeName = "Personal Drive",
            accountLabel = "personal@example.com",
            configFields = mapOf("token" to "{\"access_token\":\"abc\"}")
        )
        assertTrue(first.isSuccess)

        val duplicate = repo.mountNewRemote(
            provider = driveProvider,
            volumeName = "personal drive",
            accountLabel = "other@example.com",
            configFields = mapOf("token" to "{\"access_token\":\"def\"}")
        )
        assertTrue(duplicate.isFailure)

        val second = repo.mountNewRemote(
            provider = driveProvider,
            volumeName = "Work Drive",
            accountLabel = "work@example.com",
            configFields = mapOf("token" to "{\"access_token\":\"ghi\"}")
        )
        assertTrue(second.isSuccess)

        val providerInfo = ProviderInfo().apply {
            authority = "${app.packageName}.documents"
            readPermission = Manifest.permission.MANAGE_DOCUMENTS
            writePermission = Manifest.permission.MANAGE_DOCUMENTS
            exported = true
            grantUriPermissions = true
        }
        val safProvider = Robolectric.buildContentProvider(RoverDocumentsProvider::class.java)
            .create(providerInfo)
            .get()

        safProvider.queryRoots(null).use { cursor ->
            assertEquals(2, cursor.count)
            val titles = mutableListOf<String>()
            val titleIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Root.COLUMN_TITLE)
            while (cursor.moveToNext()) {
                titles.add(cursor.getString(titleIdx))
            }
            assertTrue(titles.contains("Personal Drive"))
            assertTrue(titles.contains("Work Drive"))
        }

        val rootDocId = "${first.getOrThrow().id}:"
        val createdDocId = safProvider.createDocument(rootDocId, "text/plain", "notes.txt")
        assertNotNull(createdDocId)
        assertFalse(createdDocId.isBlank())

        safProvider.queryChildDocuments(rootDocId, null, null as String?).use { children ->
            assertEquals(1, children.count)
            children.moveToFirst()
            val nameIdx = children.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val flagsIdx = children.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_FLAGS)
            assertEquals("notes.txt", children.getString(nameIdx))
            val flags = children.getInt(flagsIdx)
            assertTrue(flags and DocumentsContract.Document.FLAG_SUPPORTS_COPY != 0)
            assertTrue(flags and DocumentsContract.Document.FLAG_SUPPORTS_MOVE != 0)
        }

        val workRootDocId = "${second.getOrThrow().id}:"
        val copiedDocId = safProvider.copyDocument(createdDocId, workRootDocId)
        assertNotNull(copiedDocId)
        safProvider.queryChildDocuments(workRootDocId, null, null as String?).use { workChildren ->
            assertEquals(1, workChildren.count)
        }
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
    fun localStorageEngineRespectsNoMediaArchivesAndExtracts() {
        val app = ApplicationProvider.getApplicationContext<RoverApplication>()
        val tempRoot = File(app.cacheDir, "engine_test_${System.currentTimeMillis()}").apply {
            deleteRecursively()
            mkdirs()
        }
        try {
            val engine = LocalStorageEngine(app, internalRootOverride = tempRoot)
            val storages = engine.listLocalStorages()
            assertEquals(1, storages.size)
            assertEquals(StorageKind.INTERNAL, storages.first().kind)
            assertEquals("Internal storage", storages.first().name)

            val visibleDir = File(tempRoot, "DCIM").apply { mkdirs() }
            val visiblePhoto = File(visibleDir, "vacation.jpg").apply { writeText("jpg-bytes") }
            val hiddenDir = File(visibleDir, "Private").apply { mkdirs() }
            File(hiddenDir, ".nomedia").writeText("")
            File(hiddenDir, "hidden.jpg").writeText("hidden-bytes")

            val images = engine.scanCategoryInternal(ShortcutType.IMAGES)
            assertEquals(listOf("vacation.jpg"), images.map { it.name })

            // Folder creation, rename, archive and extract
            val createdFolder = engine.createFolder(tempRoot, "WorkDocs").getOrThrow()
            assertTrue(createdFolder.isDirectory)

            val renamedPhoto = engine.renameFile(visiblePhoto, "beach.jpg").getOrThrow()
            assertEquals("beach.jpg", renamedPhoto.name)

            val zipFile = File(tempRoot, "bundle.zip")
            val archivedCount = engine.createZipArchive(listOf(renamedPhoto), zipFile).getOrThrow()
            assertEquals(1, archivedCount)
            assertTrue(zipFile.exists() && zipFile.length() > 0L)

            val extractedDir = File(tempRoot, "extracted")
            val extractedCount = engine.extractZipArchive(zipFile, extractedDir).getOrThrow()
            assertEquals(1, extractedCount)
            assertTrue(File(extractedDir, "beach.jpg").exists())
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun fileBrowserRepositorySortsFoldersFirstAndBuildsBatchRenamePreview() {
        val app = ApplicationProvider.getApplicationContext<RoverApplication>()
        val repo = app.fileBrowserRepository

        val entries = listOf(
            BrowserEntry(
                id = "f1",
                name = "alpha.jpg",
                path = "/storage/emulated/0/Trips/alpha.jpg",
                isDirectory = false,
                sizeBytes = 2048L,
                createdAtMs = 1_700_000_000_000L,
                lastModifiedMs = 1_700_000_000_000L,
                lastAccessedMs = 1_700_000_000_000L,
                mimeType = "image/jpeg",
                extension = "jpg",
                storageId = "internal",
                storageKind = StorageKind.INTERNAL
            ),
            BrowserEntry(
                id = "d1",
                name = "ZetaFolder",
                path = "/storage/emulated/0/Trips/ZetaFolder",
                isDirectory = true,
                sizeBytes = 0L,
                createdAtMs = 1_700_000_500_000L,
                lastModifiedMs = 1_700_000_500_000L,
                lastAccessedMs = 1_700_000_500_000L,
                mimeType = DocumentsContract.Document.MIME_TYPE_DIR,
                extension = "",
                storageId = "internal",
                storageKind = StorageKind.INTERNAL
            ),
            BrowserEntry(
                id = "f2",
                name = "beta.jpg",
                path = "/storage/emulated/0/Trips/beta.jpg",
                isDirectory = false,
                sizeBytes = 4096L,
                createdAtMs = 1_700_100_000_000L,
                lastModifiedMs = 1_700_100_000_000L,
                lastAccessedMs = 1_700_100_000_000L,
                mimeType = "image/jpeg",
                extension = "jpg",
                storageId = "internal",
                storageKind = StorageKind.INTERNAL
            )
        )

        val sortedDescSize = repo.sortEntries(
            entries = entries,
            sortConfig = SortConfig(FileSortField.SIZE, ascending = false),
            foldersFirst = true
        )
        assertEquals(listOf("ZetaFolder", "beta.jpg", "alpha.jpg"), sortedDescSize.map { it.name })

        val filesOnly = entries.filter { !it.isDirectory }
        val renamed = FileBrowserRepository.buildBatchRenamePreview(
            entries = filesOnly,
            tokens = listOf(
                RenameToken.FolderName,
                RenameToken.CustomText("-"),
                RenameToken.Counter(startAt = 1, padding = 2)
            )
        )
        assertEquals(listOf("Trips-01.jpg", "Trips-02.jpg"), renamed)

        val deduped = FileBrowserRepository.buildBatchRenamePreview(
            entries = filesOnly,
            tokens = listOf(RenameToken.CustomText("Same"))
        )
        assertEquals(listOf("Same.jpg", "Same (2).jpg"), deduped)
    }

    @Test
    fun listStoragesShowsInternalFirstThenRemotesAlphabeticallyIncludingGoogleDriveSaf() {
        val app = ApplicationProvider.getApplicationContext<RoverApplication>()
        val repo = app.fileBrowserRepository
        val remotes = listOf(
            com.example.model.MountedRemote(
                id = "zeta",
                volumeName = "Zeta Bucket",
                rcloneSectionName = "rover_zeta",
                providerId = "s3",
                providerDisplayName = "Amazon S3",
                accountLabel = "zeta",
                isMounted = true,
                syncStatus = com.example.model.VolumeSyncStatus.MOUNTED,
                lastSyncedAt = 0L,
                createdAt = 1L
            ),
            com.example.model.MountedRemote(
                id = "alpha",
                volumeName = "Alpha Box",
                rcloneSectionName = "rover_alpha",
                providerId = "dropbox",
                providerDisplayName = "Dropbox",
                accountLabel = "alpha",
                isMounted = true,
                syncStatus = com.example.model.VolumeSyncStatus.MOUNTED,
                lastSyncedAt = 0L,
                createdAt = 2L
            )
        )
        val safStatus = com.example.model.GoogleDriveSafStatus(
            isAvailable = true,
            authority = "com.google.android.apps.docs.storage"
        )

        val ordered = repo.listStorages(remotes, safStatus)
        assertEquals(StorageKind.INTERNAL, ordered.first().kind)
        assertEquals("Internal storage", ordered.first().name)

        val remoteNames = ordered.dropWhile {
            it.kind == StorageKind.INTERNAL || it.kind == StorageKind.EXTERNAL
        }.map { it.name }
        assertEquals(listOf("Alpha Box", "Google Drive (SAF)", "Zeta Bucket"), remoteNames)
    }

    @Test
    fun safDriveBridgeDetectsGoogleDriveProviderWhenInstalled() {
        val app = ApplicationProvider.getApplicationContext<RoverApplication>()
        val shadowPm = shadowOf(app.packageManager)
        val pkgInfo = android.content.pm.PackageInfo().apply {
            packageName = "com.google.android.apps.docs"
        }
        shadowPm.installPackage(pkgInfo)

        val status = com.example.files.SafDriveBridge.detectGoogleDriveSaf(app)
        assertTrue(status.isAvailable)
        assertEquals("Google Drive (SAF)", status.label)
    }

    @Test
    @Config(sdk = [29], qualifiers = "w960dp-h600dp-land")
    fun persistentSidebarShownOnSmallTabletLandscape() {
        val app = ApplicationProvider.getApplicationContext<RoverApplication>()
        shadowOf(app).grantPermissions(
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        )

        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("home_slide_drawer").assertIsDisplayed()
            composeRule.onNodeWithTag("drawer_shortcut_card_documents").assertIsDisplayed()
            composeRule.onNodeWithTag("drawer_storage_card_internal").assertIsDisplayed()

            composeRule.onNodeWithTag("drawer_storage_card_internal").performClick()
            composeRule.waitUntil(timeoutMillis = 3_000) {
                composeRule.onAllNodesWithTag("empty_folder_state").fetchSemanticsNodes().isNotEmpty() ||
                    composeRule.onAllNodesWithTag("file_list_view").fetchSemanticsNodes().isNotEmpty() ||
                    composeRule.onAllNodesWithTag("file_grid_view").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("drawer_menu_button").assertDoesNotExist()
            composeRule.onNodeWithTag("home_slide_drawer").assertIsDisplayed()
        }
    }

    @Test
    @Config(sdk = [29], qualifiers = "w600dp-h960dp-port")
    fun modalDrawerUsedOnSmallTabletPortrait() {
        val app = ApplicationProvider.getApplicationContext<RoverApplication>()
        shadowOf(app).grantPermissions(
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        )

        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("storage_card_internal").performClick()
            composeRule.waitUntil(timeoutMillis = 3_000) {
                composeRule.onAllNodesWithTag("drawer_menu_button").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("drawer_menu_button").assertIsDisplayed()
        }
    }
}
