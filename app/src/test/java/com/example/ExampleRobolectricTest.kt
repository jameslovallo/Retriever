package com.example

import android.Manifest
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.ProviderInfo
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.setContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.work.testing.WorkManagerTestInitHelper
import com.example.data.RoverPreferences
import com.example.files.FileBrowserRepository
import com.example.files.LocalStorageEngine
import com.example.model.BrowserEntry
import com.example.model.BrowserLocation
import com.example.model.FileSortField
import com.example.model.HiddenItem
import com.example.model.HomeFavorite
import com.example.model.PinnedFavorite
import com.example.model.RcloneProviderCatalog
import com.example.model.RenameToken
import com.example.model.ShortcutType
import com.example.model.SortConfig
import com.example.model.StorageKind
import com.example.model.StorageVolumeInfo
import com.example.model.orderedHomeFavorites
import com.example.ui.components.providerIconResource
import com.example.transfer.ActiveTransferInfo
import com.example.transfer.PendingTransfer
import com.example.transfer.TransferRequestStore
import com.example.rclone.RcloneEngine
import com.example.saf.RoverDocumentsProvider
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.After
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

class TestRoverApplication : RoverApplication() {
    override fun initializeWorkManagerForApp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(this)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], application = TestRoverApplication::class)
class ExampleRobolectricTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    @After
    fun closeWorkManager() {
        ApplicationProvider.getApplicationContext<RoverApplication>().activeTransferTracker.clear()
        WorkManagerTestInitHelper.closeWorkDatabase()
        com.example.data.RoverDatabase.resetForTest()
    }

    @Test
    fun appNameAndSemanticVersionAreConfigured() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Retriever", context.getString(R.string.app_name))
        assertTrue(Regex("^\\d+\\.\\d+\\.\\d+$").matches(BuildConfig.VERSION_NAME))
    }

    @Test
    fun pinnedFavoritesAndPresetsSharePersistedOrder() = runBlocking {
        val preferences = RoverPreferences(ApplicationProvider.getApplicationContext())
        val originalShortcuts = preferences.homeShortcuts.first()
        val originalFavorites = preferences.pinnedFavorites.first()
        val originalOrder = preferences.favoriteOrder.first()
        val shortcuts = listOf(ShortcutType.DOWNLOADS, ShortcutType.IMAGES)
        val firstFavorite = PinnedFavorite(
            id = "favorite,one",
            label = "First folder",
            storageId = "storage",
            storageKind = StorageKind.INTERNAL,
            relativePath = "First"
        )
        val secondFavorite = firstFavorite.copy(id = "favorite/two", label = "Second folder")
        val expectedOrder = listOf(
            HomeFavorite.Pinned(firstFavorite).orderKey,
            HomeFavorite.Preset(ShortcutType.IMAGES).orderKey,
            HomeFavorite.Pinned(secondFavorite).orderKey,
            HomeFavorite.Preset(ShortcutType.DOWNLOADS).orderKey
        )

        try {
            preferences.setHomeShortcuts(shortcuts)
            preferences.setPinnedFavorites(listOf(firstFavorite, secondFavorite))
            preferences.setFavoriteOrder(expectedOrder)

            assertEquals(expectedOrder, preferences.favoriteOrder.first())
            assertEquals(
                expectedOrder,
                orderedHomeFavorites(shortcuts, listOf(firstFavorite, secondFavorite), expectedOrder)
                    .map { it.orderKey }
            )

            preferences.removePinnedFavorite(firstFavorite.id)
            assertEquals(listOf(secondFavorite), preferences.pinnedFavorites.first())
            assertFalse(firstFavorite.let { HomeFavorite.Pinned(it).orderKey } in preferences.favoriteOrder.first())
            assertEquals(
                listOf(
                    HomeFavorite.Preset(ShortcutType.IMAGES).orderKey,
                    HomeFavorite.Pinned(secondFavorite).orderKey,
                    HomeFavorite.Preset(ShortcutType.DOWNLOADS).orderKey
                ),
                orderedHomeFavorites(
                    shortcuts,
                    listOf(secondFavorite),
                    preferences.favoriteOrder.first()
                ).map { it.orderKey }
            )
        } finally {
            preferences.setHomeShortcuts(originalShortcuts)
            preferences.setPinnedFavorites(originalFavorites)
            preferences.setFavoriteOrder(originalOrder)
        }
    }

    @Test
    fun backgroundTransferRequestCanBeRestoredFromPersistentStorage() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val entry = BrowserEntry(
            id = "source-file",
            name = "notes.txt",
            path = "source/notes.txt",
            isDirectory = false,
            sizeBytes = 12L,
            createdAtMs = 1L,
            lastModifiedMs = 2L,
            lastAccessedMs = 3L,
            mimeType = "text/plain",
            extension = "txt",
            storageId = "internal",
            storageKind = StorageKind.INTERNAL
        )
        val destination = BrowserLocation.Directory(
            storage = StorageVolumeInfo(
                id = "internal",
                name = "Internal",
                kind = StorageKind.INTERNAL,
                rootPath = "/storage/emulated/0",
                isLinkedSaf = false
            ),
            relativePath = "destination",
            safTrail = listOf("document-id" to "Destination")
        )
        val expected = PendingTransfer(listOf(entry), destination, isMove = true, archiveName = "Notes.zip")
        val requestId = TransferRequestStore.save(
            context,
            expected.entries,
            destination,
            expected.isMove,
            expected.archiveName
        )
        val requestPath = TransferRequestStore.path(context, requestId)

        try {
            assertEquals(expected, TransferRequestStore.read(context, requestId, requestPath))
        } finally {
            TransferRequestStore.delete(context, requestId, requestPath)
        }
    }

    @Test
    fun providerTiersAndIconsMatchPublishedBackendData() {
        assertEquals(1, RcloneProviderCatalog.supportTierFor("box"))
        assertEquals(2, RcloneProviderCatalog.supportTierFor("azurefiles"))
        assertEquals(3, RcloneProviderCatalog.supportTierFor("fichier"))
        assertEquals(4, RcloneProviderCatalog.supportTierFor("iclouddrive"))
        assertEquals(5, RcloneProviderCatalog.supportTierFor("google photos"))
        assertEquals(
            listOf("oss"),
            RcloneProviderCatalog.allProviders
                .filter { RcloneProviderCatalog.supportTierFor(it.id) == null }
                .map { it.id }
                .sorted()
        )

        val brandedProviderIds = listOf(
            "box",
            "dropbox",
            "iclouddrive",
            "google cloud storage",
            "drive",
            "azureblob",
            "azurefiles",
            "onedrive",
            "pcloud",
            "mega",
            "protondrive",
            "google photos",
            "koofr",
            "yandex",
            "jottacloud",
            "mailru",
            "pikpak",
            "linkbox",
            "oracleobjectstorage",
            "webdav"
        )
        val iconResources = brandedProviderIds.map(::providerIconResource)
        assertEquals(20, iconResources.count { it != null })
        val distinctIconResources = iconResources.filterNotNull().distinct()
        assertEquals(19, distinctIconResources.size)
        val context = ApplicationProvider.getApplicationContext<Context>()
        distinctIconResources.forEach { assertNotNull(context.getDrawable(it)) }
        assertNull(providerIconResource("s3"))
        assertNull(providerIconResource("oss"))
    }

    @Test
    fun hiddenItemsPersistAndAreClearedWhenTheirStorageIsRemoved() = runBlocking {
        val preferences = RoverPreferences(ApplicationProvider.getApplicationContext())
        val storageId = "remote:hidden-item-test"
        val otherStorageId = "remote:hidden-item-test-other"
        val hiddenItem = HiddenItem(
            storageId = storageId,
            storageKind = StorageKind.REMOTE,
            path = "folder/file.txt",
            isDirectory = false
        )
        val otherHiddenItem = hiddenItem.copy(storageId = otherStorageId)

        try {
            preferences.setHiddenItem(hiddenItem, hidden = true)
            preferences.setHiddenItem(otherHiddenItem, hidden = true)
            assertTrue(hiddenItem in preferences.hiddenItems.first())

            preferences.clearHiddenItemsForStorage(storageId)
            val remaining = preferences.hiddenItems.first()
            assertFalse(hiddenItem in remaining)
            assertTrue(otherHiddenItem in remaining)
        } finally {
            preferences.clearHiddenItemsForStorage(storageId)
            preferences.clearHiddenItemsForStorage(otherStorageId)
        }
    }

    @Test
    fun permissionsGateShownUntilGrantedThenShowsUnifiedFilesHomeStorageSheetAndSearch() {
        val app = ApplicationProvider.getApplicationContext<RoverApplication>()
        val shadowApp = shadowOf(app)
        shadowApp.denyPermissions(
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        )

        org.robolectric.shadows.ShadowStatFs.registerStats(
            app.fileBrowserRepository.localEngine.getInternalRoot(),
            33_554_432,
            8_388_608,
            8_388_608
        )

        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                composeRule.waitForIdle()
                composeRule.onNodeWithTag("permission_storage_toggle")
                    .performScrollTo()
                    .assertIsDisplayed()
                composeRule.onNodeWithTag("permissions_continue_button")
                    .performScrollTo()
                    .assertIsDisplayed()

                shadowApp.grantPermissions(
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
                )
                scenario.recreate()
                composeRule.waitForIdle()

                // Bottom pager tabs removed; unified Home shows Favorites (2 cols) & Storage
                composeRule.onNodeWithTag("tab_files").assertDoesNotExist()
                composeRule.onNodeWithTag("tab_remotes").assertDoesNotExist()
                composeRule.onNodeWithTag("files_home_view").assertIsDisplayed()
                composeRule.onNodeWithTag("favorites_header").assertIsDisplayed().assertTextEquals("Favorites")
                composeRule.onNodeWithTag("remotes_header").assertIsDisplayed().assertTextEquals("Storage")
                composeRule.onNodeWithTag("shortcut_card_documents").assertIsDisplayed()
                composeRule.onNodeWithTag("shortcut_card_downloads").assertIsDisplayed()
                composeRule.onNodeWithTag("shortcut_card_images").assertIsDisplayed()
                composeRule.onNodeWithTag("shortcut_card_videos").assertIsDisplayed()
                composeRule.onNodeWithTag("storage_card_internal", useUnmergedTree = true).assertIsDisplayed()
                composeRule.onNodeWithTag("storage_usage_internal", useUnmergedTree = true)
                    .assertIsDisplayed()
                    .assertTextEquals("96/128 GB")
                composeRule.onNodeWithTag("storage_progress_internal", useUnmergedTree = true)
                    .assertIsDisplayed()
                    .assert(
                        androidx.compose.ui.test.hasProgressBarRangeInfo(
                            androidx.compose.ui.semantics.ProgressBarRangeInfo(0.75f, 0f..1f)
                        )
                    )
                val storageHeight = composeRule.onNodeWithTag("storage_card_internal").getBoundsInRoot().let {
                    it.bottom - it.top
                }
                assertTrue(storageHeight < 76.dp)

                composeRule.onNodeWithTag("home_search_button").assertTextContains("Search files")
                composeRule.onNodeWithTag("customize_shortcuts_button")
                    .assertIsDisplayed()
                    .assert(androidx.compose.ui.test.hasContentDescription("Edit favorites"))
                composeRule.onNodeWithTag("edit_remotes_button")
                    .assertIsDisplayed()
                    .assert(androidx.compose.ui.test.hasContentDescription("Add storage"))
                composeRule.onNodeWithText("Edit").assertDoesNotExist()
                composeRule.onNodeWithText("Add").assertDoesNotExist()

                // Tapping Add on Storage heading opens the simplified storage list.
                composeRule.onNodeWithTag("edit_remotes_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("storages_sheet_title").assertTextEquals("Storage")
            composeRule.onNodeWithTag("import_rclone_config_button").assertIsDisplayed()
            composeRule.onNodeWithTag("providers_grid").assertIsDisplayed()
            composeRule.onNodeWithTag("provider_tier_fichier", useUnmergedTree = true)
                .assertTextEquals("Tier 3")
            val firstProviderTop = composeRule.onNodeWithTag("provider_card_fichier").getBoundsInRoot().top
            val secondProviderTop = composeRule.onNodeWithTag("provider_card_netstorage").getBoundsInRoot().top
            assertTrue(firstProviderTop < secondProviderTop)
            composeRule.onNodeWithTag("providers_grid")
                .performScrollToNode(hasTestTag("provider_card_oss"))
            composeRule.onNodeWithTag("provider_tier_oss", useUnmergedTree = true)
                .assertTextEquals("Unrated")
            composeRule.onNodeWithTag("provider_search_input").assertDoesNotExist()
            composeRule.onNodeWithText("Add Remote").assertDoesNotExist()
            composeRule.onNodeWithText("Mounted").assertDoesNotExist()
            composeRule.onNodeWithTag("close_remotes_sheet_button").performClick()
            composeRule.waitUntil(timeoutMillis = 3_000) {
                composeRule.onAllNodesWithTag("storages_sheet_title").fetchSemanticsNodes().isEmpty()
            }

            // Tapping Search replaces Files title with inline Search input and shows results pane
            composeRule.onNodeWithTag("home_search_button").performClick()
            composeRule.waitUntil(timeoutMillis = 4_000) {
                composeRule.onAllNodesWithTag("global_search_input").fetchSemanticsNodes().isNotEmpty()
            }
                composeRule.onNodeWithTag("global_search_input").assertIsDisplayed()
                composeRule.onNodeWithTag("global_search_results").assertIsDisplayed()
            }
        } finally {
            org.robolectric.shadows.ShadowStatFs.reset()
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
    fun listStoragesShowsInternalFirstThenRemotesAlphabeticallyWithOnlyLinkedSaf() {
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
        val unlinkedSaf = com.example.model.GoogleDriveSafStatus(
            isAvailable = true,
            authority = "com.google.android.apps.docs.storage",
            linkedTreeUri = null
        )

        val orderedUnlinked = repo.listStorages(remotes, unlinkedSaf)
        assertEquals(StorageKind.INTERNAL, orderedUnlinked.first().kind)
        assertEquals("Internal storage", orderedUnlinked.first().name)
        val unlinkedNames = orderedUnlinked.dropWhile {
            it.kind == StorageKind.INTERNAL || it.kind == StorageKind.EXTERNAL
        }.map { it.name }
        assertEquals(listOf("Alpha Box", "Zeta Bucket"), unlinkedNames)

        val linkedSaf = unlinkedSaf.copy(linkedTreeUri = "content://com.google.android.apps.docs.storage/tree/root")
        val linkedNames = repo.listStorages(remotes, linkedSaf).dropWhile {
            it.kind == StorageKind.INTERNAL || it.kind == StorageKind.EXTERNAL
        }.map { it.name }
        assertEquals(listOf("Alpha Box", "Google Drive (SAF)", "Zeta Bucket"), linkedNames)
    }

    @Test
    fun googleDriveApiClientSupportsFullOperationsAndSilentTokenRefresh() {
        val app = ApplicationProvider.getApplicationContext<RoverApplication>()
        val server = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        val baseUrl = "http://127.0.0.1:${server.localPort}/drive/v3"
        val uploadBase = "http://127.0.0.1:${server.localPort}/upload/drive/v3"
        val requestsSeen = java.util.Collections.synchronizedList(mutableListOf<String>())
        val running = java.util.concurrent.atomic.AtomicBoolean(true)

        val serverThread = Thread {
            while (running.get()) {
                val sock = runCatching { server.accept() }.getOrNull() ?: break
                runCatching {
                    sock.use { s ->
                        val input = s.getInputStream().bufferedReader(Charsets.ISO_8859_1)
                        val requestLine = input.readLine() ?: return@use
                        var contentLen = 0
                        var authHeader = ""
                        while (true) {
                            val h = input.readLine() ?: break
                            if (h.isEmpty()) break
                            if (h.startsWith("Content-Length:", ignoreCase = true)) {
                                contentLen = h.substringAfter(':').trim().toIntOrNull() ?: 0
                            } else if (h.startsWith("Authorization:", ignoreCase = true)) {
                                authHeader = h.substringAfter(':').trim()
                            }
                        }
                        if (contentLen > 0) {
                            val buf = CharArray(contentLen)
                            var read = 0
                            while (read < contentLen) {
                                val r = input.read(buf, read, contentLen - read)
                                if (r <= 0) break
                                read += r
                            }
                        }

                        requestsSeen.add("$requestLine [$authHeader]")

                        fun writeHttp(status: String, contentType: String, bytes: ByteArray) {
                            val out = s.getOutputStream()
                            val headers = "HTTP/1.1 $status\r\nContent-Type: $contentType\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
                            out.write(headers.toByteArray(Charsets.ISO_8859_1))
                            out.write(bytes)
                            out.flush()
                        }

                        if (!requestLine.contains("/thumb/thumb1") && authHeader == "Bearer expired_tok") {
                            writeHttp("401 Unauthorized", "application/json", """{"error":{"code":401}}""".toByteArray())
                            return@use
                        }

                        val decodedReq = runCatching { java.net.URLDecoder.decode(requestLine, "UTF-8") }.getOrDefault(requestLine)
                        when {
                            requestLine.startsWith("GET /drive/v3/about") -> {
                                val json = """{"storageQuota":{"usage":"1024","limit":"16106127360"},"user":{"emailAddress":"alex@example.com"}}"""
                                writeHttp("200 OK", "application/json", json.toByteArray())
                            }
                            requestLine.startsWith("GET /drive/v3/files?") && decodedReq.contains("name = ") -> {
                                val json = if (decodedReq.contains("name = 'new.txt'") || decodedReq.contains("name = 'Exports'")) {
                                    """{"files":[]}"""
                                } else {
                                    """{"files":[{"id":"file_1","mimeType":"text/plain"}]}"""
                                }
                                writeHttp("200 OK", "application/json", json.toByteArray())
                            }
                            requestLine.startsWith("GET /drive/v3/files?") -> {
                                val json = """{"files":[{"id":"dir_1","name":"Photos","mimeType":"application/vnd.google-apps.folder","modifiedTime":"2026-11-29T10:00:00.000Z"},{"id":"file_1","name":"notes.txt","mimeType":"text/plain","size":"11","modifiedTime":"2026-11-29T10:01:00.000Z","thumbnailLink":"http://127.0.0.1:${server.localPort}/thumb/thumb1"}]}"""
                                writeHttp("200 OK", "application/json", json.toByteArray())
                            }
                            requestLine.startsWith("GET /drive/v3/files/file_1?alt=media") -> {
                                writeHttp("200 OK", "text/plain", "hello drive".toByteArray())
                            }
                            requestLine.startsWith("GET /thumb/thumb1") -> {
                                writeHttp("200 OK", "image/jpeg", byteArrayOf(1, 2, 3, 4))
                            }
                            requestLine.startsWith("POST /drive/v3/files?") -> {
                                writeHttp("200 OK", "application/json", """{"id":"dir_new"}""".toByteArray())
                            }
                            requestLine.startsWith("POST /upload/drive/v3/files?uploadType=multipart") -> {
                                writeHttp("200 OK", "application/json", """{"id":"file_uploaded","mimeType":"text/plain"}""".toByteArray())
                            }
                            requestLine.startsWith("PATCH /upload/drive/v3/files/") -> {
                                writeHttp("200 OK", "application/json", """{"id":"file_uploaded"}""".toByteArray())
                            }
                            requestLine.startsWith("POST /drive/v3/files/file_1/copy") -> {
                                writeHttp("200 OK", "application/json", """{"id":"file_copy"}""".toByteArray())
                            }
                            requestLine.startsWith("PATCH /drive/v3/files/") -> {
                                writeHttp("200 OK", "application/json", """{"id":"file_1"}""".toByteArray())
                            }
                            else -> writeHttp("404 Not Found", "text/plain", "missing".toByteArray())
                        }
                    }
                }
            }
        }.apply { isDaemon = true; start() }

        val updatedTokens = mutableListOf<Pair<String, String>>()
        try {
            val client = com.example.drive.GoogleDriveApiClient(
                context = app,
                driveApiBaseUrl = baseUrl,
                uploadApiBaseUrl = uploadBase,
                tokenRefresher = { email, stale ->
                    assertEquals("alex@example.com", email)
                    assertEquals("expired_tok", stale)
                    "fresh_tok"
                },
                onTokenUpdated = { remoteId, newToken ->
                    updatedTokens.add(remoteId to newToken)
                }
            )
            val cfg = mapOf(
                "auth_mode" to com.example.drive.GoogleDriveApiClient.AUTH_MODE_GOOGLE_IDENTITY,
                "access_token" to "expired_tok",
                "account_email" to "alex@example.com"
            )

            // 1. Triggers 401 -> silent refresh -> retries and returns quota
            val about = client.verifyAndAbout("drv1", cfg).getOrThrow()
            assertEquals(1024L, about.first)
            assertEquals(16106127360L, about.second)
            assertEquals(listOf("drv1" to "fresh_tok"), updatedTokens)

            // 2. Top-level Drive listing
            val rootItems = requireNotNull(client.listDirectorySync("drv1", cfg, ""))
            assertEquals(2, rootItems.size)
            assertTrue(rootItems[0].isDirectory)
            assertEquals("Photos", rootItems[0].name)
            assertEquals("notes.txt", rootItems[1].name)

            // 3. Download content & thumbnail
            val tempDir = File(app.cacheDir, "drv_test_${System.currentTimeMillis()}").apply { mkdirs() }
            try {
                val downloaded = File(tempDir, "notes.txt")
                assertTrue(client.downloadFileSync("drv1", cfg, "notes.txt", downloaded))
                assertEquals("hello drive", downloaded.readText())

                val thumb = File(tempDir, "thumb.jpg")
                assertTrue(client.downloadThumbnailSync("drv1", cfg, "notes.txt", thumb))
                assertTrue(thumb.length() == 4L)

                // 4. Mkdir, Upload, Rename/Move, Copy, Trash
                assertTrue(client.createDirectorySync("drv1", cfg, "Exports"))
                val uploadSrc = File(tempDir, "new.txt").apply { writeText("payload") }
                assertTrue(client.uploadFileSync("drv1", cfg, "new.txt", uploadSrc))
                assertTrue(client.copyItemSync("drv1", cfg, "notes.txt", "Photos", "notes_copy.txt"))
                assertTrue(client.renameOrMoveSync("drv1", cfg, "notes.txt", "Photos/notes_moved.txt"))
                assertTrue(client.deleteItemSync("drv1", cfg, "Photos/notes_moved.txt"))
            } finally {
                tempDir.deleteRecursively()
            }
        } finally {
            running.set(false)
            runCatching { server.close() }
            serverThread.join(1000)
        }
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
    @Config(qualifiers = "w1024dp-h600dp-land")
    fun persistentSidebarOpensInternalStorageByDefaultAndSupportsTreeBreadcrumbsAndSearch() {
        val app = ApplicationProvider.getApplicationContext<RoverApplication>()
        shadowOf(app).grantPermissions(
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        )
        val internalRoot = app.fileBrowserRepository.localEngine.getInternalRoot()
        val testFolder = File(internalRoot, "RoverTreeFolder_${System.currentTimeMillis()}.pdf").apply { mkdirs() }
        val testDocument = File(File(internalRoot, "Documents").apply { mkdirs() }, testFolder.name)
            .apply { writeText("test document") }

        org.robolectric.shadows.ShadowStatFs.registerStats(internalRoot, 33_554_432, 8_388_608, 8_388_608)

        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag("empty_folder_state").fetchSemanticsNodes().isNotEmpty() ||
                        composeRule.onAllNodesWithTag("file_list_view").fetchSemanticsNodes().isNotEmpty() ||
                        composeRule.onAllNodesWithTag("file_grid_view").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("home_slide_drawer").assertIsDisplayed()
                composeRule.onNodeWithTag("drawer_files_header_title").assertIsDisplayed()
                composeRule.onNodeWithTag("drawer_shortcut_card_documents").assertIsDisplayed()
                composeRule.onNodeWithTag("drawer_storage_card_internal").performScrollTo().assertIsDisplayed()
                composeRule.onNodeWithTag("drawer_storage_usage_internal", useUnmergedTree = true)
                    .assertIsDisplayed()
                    .assertTextEquals("96/128 GB")
                composeRule.onNodeWithTag("drawer_storage_progress_internal", useUnmergedTree = true)
                    .assertIsDisplayed()
                    .assert(
                        androidx.compose.ui.test.hasProgressBarRangeInfo(
                            androidx.compose.ui.semantics.ProgressBarRangeInfo(0.75f, 0f..1f)
                        )
                    )
                composeRule.onNodeWithTag("drawer_menu_button").assertDoesNotExist()

                // Open nested folder to verify expressive tree view breadcrumbs + long press actions
                composeRule.onNodeWithText(testFolder.name).performClick()
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag("empty_folder_state").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("drawer_home_grid")
                    .performScrollToNode(hasTestTag("drawer_tree_node_0"))
                composeRule.onNodeWithTag("drawer_breadcrumb_tree").performScrollTo().assertIsDisplayed()
                composeRule.onNodeWithTag("drawer_tree_node_0").performTouchInput { longClick() }
                composeRule.waitUntil(timeoutMillis = 2_000) {
                    composeRule.onAllNodesWithTag("action_header_title").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("action_header_thumbnail").assertIsDisplayed()
                composeRule.onNodeWithTag("action_header_title").performClick()
                composeRule.onNodeWithTag("action_title_input").assertIsDisplayed()
                composeRule.onNodeWithTag("action_title_cancel").performClick()
                composeRule.onNodeWithTag("action_header_modified_date").performClick()
                composeRule.onNodeWithTag("action_title_input").assertDoesNotExist()
                composeRule.onNodeWithTag("action_header_title").performClick()
                composeRule.onNodeWithTag("action_title_input").assertIsDisplayed()
                composeRule.onNodeWithTag("action_title_cancel").performClick()
                composeRule.onNodeWithTag("action_copy").assertIsDisplayed()
                composeRule.onNodeWithTag("action_move").assertIsDisplayed()
                composeRule.onNodeWithTag("action_compress").assertIsDisplayed()
                composeRule.onNodeWithContentDescription("Archive").assertIsDisplayed()
                composeRule.onNodeWithText("Zip").assertDoesNotExist()
                composeRule.onNodeWithText("Details").assertDoesNotExist()
                composeRule.onNodeWithTag("action_toggle_hidden").assertIsDisplayed()
                composeRule.onNodeWithTag("action_delete").performScrollTo().assertIsDisplayed()
                assertEquals(
                    composeRule.onNodeWithTag("action_copy").fetchSemanticsNode().boundsInRoot.top,
                    composeRule.onNodeWithTag("action_move").fetchSemanticsNode().boundsInRoot.top,
                    1f
                )
                assertEquals(
                    composeRule.onNodeWithTag("action_copy").fetchSemanticsNode().boundsInRoot.top,
                    composeRule.onNodeWithTag("action_share_button").fetchSemanticsNode().boundsInRoot.top,
                    1f
                )
                val actionButtonBounds = composeRule.onNodeWithTag("action_copy")
                    .fetchSemanticsNode().boundsInRoot
                assertTrue(
                    actionButtonBounds.height >= with(composeRule.density) { 56.dp.toPx() } - 1f
                )
                assertEquals(
                    composeRule.onNodeWithTag("action_compress").fetchSemanticsNode().boundsInRoot.top,
                    composeRule.onNodeWithTag("action_toggle_hidden").fetchSemanticsNode().boundsInRoot.top,
                    1f
                )
                assertEquals(
                    composeRule.onNodeWithTag("action_toggle_hidden").fetchSemanticsNode().boundsInRoot.top,
                    composeRule.onNodeWithTag("action_delete").fetchSemanticsNode().boundsInRoot.top,
                    1f
                )
                composeRule.onNodeWithTag("action_toggle_favorite")
                    .assertIsDisplayed()
                assertTrue(
                    composeRule.onNodeWithTag("action_toggle_favorite").fetchSemanticsNode().boundsInRoot.bottom <=
                        actionButtonBounds.top
                )
                composeRule.onNodeWithTag("action_open_with").assertDoesNotExist()
                composeRule.onNodeWithTag("action_share_button")
                    .assertIsDisplayed()
                    .assertTextContains("Zip & share")

                composeRule.onNodeWithTag("action_toggle_favorite").performClick()
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag("action_header_title").fetchSemanticsNodes().isEmpty()
                }
                runBlocking { RoverPreferences(app).setPinnedFavorites(emptyList()) }
                composeRule.onNodeWithTag("drawer_storage_card_internal")
                    .performScrollTo()
                    .performClick()
                composeRule.waitForIdle()

                // Opening a category then tapping Files header also replaces Home with internal storage root
                composeRule.onNodeWithTag("drawer_shortcut_card_documents").performClick()
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithText(testFolder.name).fetchSemanticsNodes().size == 1
                }
                composeRule.onNodeWithTag("drawer_files_header_title").performClick()
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithText(testFolder.name).fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("files_home_view").assertDoesNotExist()

                composeRule.onNodeWithTag("drawer_search_button").performClick()
                composeRule.waitUntil(timeoutMillis = 2_000) {
                    composeRule.onAllNodesWithTag("global_search_input").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("global_search_input").assertIsDisplayed()
                composeRule.onNodeWithTag("global_search_results").assertIsDisplayed()
                composeRule.onNodeWithTag("drawer_breadcrumb_tree").assertDoesNotExist()

                composeRule.onNodeWithTag("global_search_input").performTextInput("RoverTreeFolder")
                shadowOf(android.os.Looper.getMainLooper()).idleFor(
                    300L,
                    java.util.concurrent.TimeUnit.MILLISECONDS
                )
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag("search_group_internal").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("search_group_internal").assertIsDisplayed()
            }
        } finally {
            org.robolectric.shadows.ShadowStatFs.reset()
            testDocument.delete()
            testFolder.deleteRecursively()
        }
    }

    @Test
    @Config(qualifiers = "w400dp-h900dp-port")
    fun rotatingFromPortraitFolderToLandscapeKeepsModalDrawerClosed() {
        val app = ApplicationProvider.getApplicationContext<RoverApplication>()
        shadowOf(app).grantPermissions(
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        )
        val internalRoot = app.fileBrowserRepository.localEngine.getInternalRoot()
        val folder = File(internalRoot, "RotateFolder_${System.currentTimeMillis()}").apply { mkdirs() }

        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag("storage_card_internal").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("storage_card_internal").performClick()
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithText(folder.name).fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithText(folder.name).performClick()
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag("empty_folder_state").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("home_slide_drawer").assertDoesNotExist()

                org.robolectric.RuntimeEnvironment.setQualifiers("w900dp-h400dp-land")
                scenario.recreate()
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag("drawer_menu_button").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("drawer_menu_button").assertIsDisplayed()
                composeRule.onNodeWithTag("home_slide_drawer").assertDoesNotExist()
                composeRule.onNodeWithTag("drawer_files_header_title").assertDoesNotExist()

                // Open modal drawer in phone landscape, recreate again -> drawer resets closed
                composeRule.onNodeWithTag("drawer_menu_button").performClick()
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag("drawer_files_header_title").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("home_slide_drawer").assertIsDisplayed()
                scenario.recreate()
                composeRule.waitForIdle()
                composeRule.onNodeWithTag("home_slide_drawer").assertDoesNotExist()
                composeRule.onNodeWithTag("drawer_files_header_title").assertDoesNotExist()
            }
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    @Config(qualifiers = "w600dp-h960dp-port")
    fun longPressingStorageInModalSidebarOpensManageSheet(): Unit = runBlocking {
        val app = ApplicationProvider.getApplicationContext<RoverApplication>()
        shadowOf(app).grantPermissions(
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        )
        val repo = app.repository
        val remote = repo.mountNewRemote(
            provider = RcloneProviderCatalog.findById("s3")!!,
            volumeName = "Sidebar long press ${System.currentTimeMillis()}",
            accountLabel = "sidebar",
            configFields = mapOf("provider" to "AWS", "access_key_id" to "sidebar-test")
        ).getOrThrow()

        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag("home_grid").fetchSemanticsNodes().isNotEmpty()
                }
                val homeRemoteTag = "storage_card_remote:${remote.id}"
                composeRule.onNodeWithTag("home_grid")
                    .performScrollToNode(hasTestTag(homeRemoteTag))
                composeRule.onNodeWithTag(homeRemoteTag).assertIsDisplayed()
                composeRule.onNodeWithTag("home_grid")
                    .performScrollToNode(hasTestTag("storage_card_internal"))
                composeRule.onNodeWithTag("storage_card_internal").performClick()
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag("drawer_menu_button").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("drawer_menu_button").performClick()

                val remoteCardTag = "drawer_storage_card_remote:${remote.id}"
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag(remoteCardTag).fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag(remoteCardTag, useUnmergedTree = true)
                    .performScrollTo()
                    .assertIsDisplayed()
                    .assert(SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick))
                    .performTouchInput { longClick() }

                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag("volume_manage_sheet").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("volume_manage_sheet").assertIsDisplayed()
                composeRule.onNodeWithText("Last synced", substring = true).assertIsDisplayed()
                composeRule.onNodeWithText("Active").assertDoesNotExist()
                composeRule.onNodeWithTag("manage_remove_volume").assertIsDisplayed()
            }
        } finally {
            repo.unmountAndDeleteRemote(remote.id)
        }
    }

    @Test
    fun globalSearchGroupsMatchingFilesByStorage(): Unit = runBlocking {
        val app = ApplicationProvider.getApplicationContext<RoverApplication>()
        val tempRoot = File(app.cacheDir, "search_test_${System.currentTimeMillis()}").apply {
            deleteRecursively()
            mkdirs()
        }
        try {
            val sub = File(tempRoot, "Work").apply { mkdirs() }
            File(sub, "QuarterlyReport.pdf").writeText("pdf-data")
            File(sub, "Other.txt").writeText("other")

            val localEngine = LocalStorageEngine(app, internalRootOverride = tempRoot)
            val repo = FileBrowserRepository(app, app.repository, localEngine)
            val storages = repo.listStorages(emptyList())

            val groups = repo.globalSearch(
                query = "Quarterly",
                storages = storages,
                sortConfig = SortConfig(FileSortField.NAME, ascending = true)
            )
            assertEquals(1, groups.size)
            assertEquals("Internal storage", groups.first().storage.name)
            assertEquals(listOf("QuarterlyReport.pdf"), groups.first().entries.map { it.name })
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun hiddenFilesAndSystemThumbnailsAreHiddenByDefaultAndToggleable(): Unit = runBlocking {
        val app = ApplicationProvider.getApplicationContext<RoverApplication>()
        val tempRoot = File(app.cacheDir, "hidden_test_${System.currentTimeMillis()}").apply {
            deleteRecursively()
            mkdirs()
        }
        try {
            File(tempRoot, "Notes.txt").writeText("visible")
            File(tempRoot, ".env").writeText("secret=1")
            File(tempRoot, ".nomedia").writeText("")
            val thumbs = File(tempRoot, ".thumbnails").apply { mkdirs() }
            File(thumbs, "thumb_1.jpg").writeText("thumb")

            val engine = LocalStorageEngine(app, internalRootOverride = tempRoot)
            val repo = FileBrowserRepository(app, app.repository, engine)
            val internal = repo.listStorages(emptyList()).first()
            val dirLoc = com.example.model.BrowserLocation.Directory(internal, "")
            val sort = SortConfig(FileSortField.NAME, ascending = true)

            val defaultEntries = repo.loadEntries(dirLoc, sort, showHidden = false)
            assertEquals(listOf("Notes.txt"), defaultEntries.map { it.name })

            val defaultSearch = repo.globalSearch("thumb", listOf(internal), sort, showHidden = false)
            assertTrue(defaultSearch.isEmpty())

            val shownEntries = repo.loadEntries(dirLoc, sort, showHidden = true)
            assertEquals(
                listOf(".thumbnails", ".env", ".nomedia", "Notes.txt"),
                shownEntries.map { it.name }
            )

            val shownSearch = repo.globalSearch("thumb", listOf(internal), sort, showHidden = true)
            assertEquals(1, shownSearch.size)
            assertTrue(shownSearch.first().entries.any { it.name == "thumb_1.jpg" })
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun shareToPickerExtractsSendAndViewIntentsAndSavesViaDestinationSheet(): Unit = runBlocking {
        val app = ApplicationProvider.getApplicationContext<RoverApplication>()
        val sourceDir = File(app.cacheDir, "share_src_${System.currentTimeMillis()}").apply { mkdirs() }
        val destRoot = File(app.cacheDir, "share_dst_${System.currentTimeMillis()}").apply { mkdirs() }
        try {
            val fileA = File(sourceDir, "receipt.pdf").apply { writeText("pdf-bytes") }
            val fileB = File(sourceDir, "photo.jpg").apply { writeText("jpg-bytes") }

            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, Uri.fromFile(fileA))
            }
            val singleItems = com.example.share.ShareToPickerActivity.extractIncomingItems(
                sendIntent,
                app.contentResolver
            )
            assertEquals(1, singleItems.size)
            assertEquals("receipt.pdf", singleItems.first().displayName)

            val multiIntent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "*/*"
                putParcelableArrayListExtra(
                    Intent.EXTRA_STREAM,
                    arrayListOf(Uri.fromFile(fileA), Uri.fromFile(fileB))
                )
            }
            val multiItems = com.example.share.ShareToPickerActivity.extractIncomingItems(
                multiIntent,
                app.contentResolver
            )
            assertEquals(listOf("receipt.pdf", "photo.jpg"), multiItems.map { it.displayName })

            val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(Uri.fromFile(fileA), "application/pdf")
            }
            val viewItems = com.example.share.ShareToPickerActivity.extractIncomingItems(
                viewIntent,
                app.contentResolver
            )
            assertEquals(1, viewItems.size)
            assertEquals("receipt.pdf", viewItems.first().displayName)

            val engine = LocalStorageEngine(app, internalRootOverride = destRoot)
            val repo = FileBrowserRepository(app, app.repository, engine)
            val internal = repo.listStorages(emptyList()).first()
            val targetFolder = File(destRoot, "Inbox").apply { mkdirs() }
            val importedCount = repo.importSharedItems(
                items = multiItems,
                destination = com.example.model.BrowserLocation.Directory(internal, "Inbox")
            ).getOrThrow()
            assertEquals(2, importedCount)
            assertEquals("pdf-bytes", File(targetFolder, "receipt.pdf").readText())
            assertEquals("jpg-bytes", File(targetFolder, "photo.jpg").readText())

            // Launch ShareToPickerActivity and confirm it renders the shared FolderDestinationSheet UI
            ActivityScenario.launch<com.example.share.ShareToPickerActivity>(sendIntent).use {
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag("Internal storage").fetchSemanticsNodes().isNotEmpty() ||
                        runCatching {
                            composeRule.onNodeWithText("Save").assertExists()
                            true
                        }.getOrDefault(false)
                }
                composeRule.onNodeWithText("Save").assertIsDisplayed()
                composeRule.onNodeWithText("Internal storage").assertIsDisplayed()
                composeRule.onNodeWithText("Internal storage").performClick()
                composeRule.waitUntil(timeoutMillis = 2_000) {
                    runCatching {
                        composeRule.onNodeWithText("Save here").assertExists()
                        true
                    }.getOrDefault(false)
                }
                composeRule.onNodeWithText("Save here").assertIsDisplayed()
            }
        } finally {
            sourceDir.deleteRecursively()
            destRoot.deleteRecursively()
        }
    }

    @Test
    fun oauthBrowserDetectsRcloneSuccessPageAndClosesAutomatically() {
        val app = ApplicationProvider.getApplicationContext<RoverApplication>()
        assertFalse(
            com.example.rclone.OAuthBrowserActivity.isRcloneSuccessPage(
                url = "https://accounts.dropbox.com/oauth2/authorize",
                title = "Success",
                bodyText = "Success!"
            )
        )
        assertFalse(
            com.example.rclone.OAuthBrowserActivity.isRcloneSuccessPage(
                url = "http://127.0.0.1:53682/auth?state=xyz",
                title = "Sign in",
                bodyText = "Redirecting..."
            )
        )
        assertTrue(
            com.example.rclone.OAuthBrowserActivity.isRcloneSuccessPage(
                url = "http://127.0.0.1:53682/?code=abc&state=xyz",
                title = "Success!",
                bodyText = "All done. Please go back to rclone."
            )
        )
        assertTrue(
            com.example.rclone.OAuthBrowserActivity.isRcloneSuccessPage(
                url = "http://localhost:53682/?code=abc",
                title = "",
                bodyText = "<h1>Success!</h1><p>All done.</p>"
            )
        )

        val launchIntent = Intent(app, com.example.rclone.OAuthBrowserActivity::class.java).apply {
            putExtra(com.example.rclone.OAuthBrowserActivity.EXTRA_URL, "about:blank")
            putExtra(com.example.rclone.OAuthBrowserActivity.EXTRA_TITLE, "Dropbox")
        }
        ActivityScenario.launch<com.example.rclone.OAuthBrowserActivity>(launchIntent).use { scenario ->
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("oauth_webview").assertIsDisplayed()

            app.oauthCompletedEvents.tryEmit(Unit)
            composeRule.waitForIdle()
            shadowOf(android.os.Looper.getMainLooper()).idle()

            scenario.onActivity { activity ->
                assertTrue(activity.isFinishing)
            }
        }
    }

    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test
    fun gridViewIsDefaultOptionsAreOrderedGridThenListAndHoverActivatesThumbnailBorder() {
        val app = ApplicationProvider.getApplicationContext<RoverApplication>()
        shadowOf(app).grantPermissions(
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        )
        val internalRoot = app.fileBrowserRepository.localEngine.getInternalRoot()
        val sampleFile = File(internalRoot, "RoverGridSample_${System.currentTimeMillis()}.txt").apply {
            writeText("hello")
        }
        val gridFolders = (0 until 8).map { index ->
            File(internalRoot, "RoverGridFolder_${System.currentTimeMillis()}_$index").apply {
                mkdirs()
            }
        }
        val refreshedFile = File(internalRoot, "000RoverRefresh_${System.currentTimeMillis()}.txt")

        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                composeRule.waitForIdle()
                composeRule.onNodeWithTag("storage_card_internal").performClick()

                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag("file_grid_view").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("file_grid_view").assertIsDisplayed()
                composeRule.onNodeWithTag("file_list_view").assertDoesNotExist()

                val firstGridFolder = gridFolders.first()
                val thumbnailBounds = composeRule
                    .onNodeWithTag("grid_thumbnail_${firstGridFolder.name}", useUnmergedTree = true)
                    .getBoundsInRoot()
                val gridViewportBounds = composeRule.onNodeWithTag("file_grid_view").getBoundsInRoot()
                val iconBounds = composeRule
                    .onNodeWithContentDescription(firstGridFolder.name, useUnmergedTree = true)
                    .getBoundsInRoot()
                assertTrue(thumbnailBounds.right - thumbnailBounds.left <= 66.dp)
                assertTrue(thumbnailBounds.top - gridViewportBounds.top >= 36.dp)
                assertTrue(iconBounds.right - iconBounds.left <= 38.dp)
                composeRule
                    .onNodeWithTag("grid_thumbnail_${firstGridFolder.name}", useUnmergedTree = true)
                    .assert(
                        SemanticsMatcher.expectValue(
                            com.example.ui.components.ThumbnailContainerSurfaceKey,
                            true
                        )
                    )

                refreshedFile.writeText("refreshed")
                composeRule.onNodeWithTag("directory_pull_to_refresh")
                    .performTouchInput { swipeDown() }
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    runCatching {
                        composeRule.onNodeWithText(refreshedFile.name).assertIsDisplayed()
                        true
                    }.getOrDefault(false)
                }

                // Hovering a grid item highlights via thumbnail border instead of card background
                val borderMatcher = SemanticsMatcher.expectValue(
                    com.example.ui.components.ThumbnailBorderActiveKey,
                    true
                )
                composeRule
                    .onNodeWithTag(
                        "grid_thumbnail_${refreshedFile.name}",
                        useUnmergedTree = true
                    )
                    .performMouseInput { enter(center) }
                composeRule.waitForIdle()
                composeRule.onAllNodes(borderMatcher).fetchSemanticsNodes().let { nodes ->
                    assertTrue(nodes.isNotEmpty())
                }

                // Open View & Sort sheet: Grid appears before List, and show hidden toggle sits inline beside them
                composeRule.onNodeWithTag("view_sort_button").performClick()
                composeRule.waitUntil(timeoutMillis = 2_000) {
                    composeRule.onAllNodesWithTag("view_mode_icon").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("view_section_header").assertIsDisplayed().assertTextEquals("View")
                composeRule.onNodeWithTag("sort_section_header").assertIsDisplayed().assertTextEquals("Sort")
                composeRule.onNodeWithText("Show hidden files and items").assertDoesNotExist()
                composeRule.onNodeWithTag("view_mode_icon").assertTextEquals("Grid")
                composeRule.onNodeWithTag("view_mode_list").assertTextEquals("List")
                composeRule.onNodeWithTag("show_hidden_toggle").assertIsDisplayed()
                val gridBounds = composeRule.onNodeWithTag("view_mode_icon").getBoundsInRoot()
                val listBounds = composeRule.onNodeWithTag("view_mode_list").getBoundsInRoot()
                val hiddenBounds = composeRule.onNodeWithTag("show_hidden_toggle").getBoundsInRoot()
                val sortDirBounds = composeRule.onNodeWithTag("sort_direction_toggle").getBoundsInRoot()
                assertTrue(gridBounds.left < listBounds.left)
                assertTrue(listBounds.right <= hiddenBounds.left)
                assertEquals(hiddenBounds.left, sortDirBounds.left)
                assertTrue(hiddenBounds.bottom < sortDirBounds.top)

                composeRule.onNodeWithTag("show_hidden_toggle").performClick()
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodes(
                        hasTestTag("show_hidden_toggle") and androidx.compose.ui.test.isOn()
                    ).fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("show_hidden_toggle").performClick()
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodes(
                        hasTestTag("show_hidden_toggle") and androidx.compose.ui.test.isOff()
                    ).fetchSemanticsNodes().isNotEmpty()
                }

                composeRule.onNodeWithTag("view_mode_list").performClick()
                composeRule.waitUntil(timeoutMillis = 2_000) {
                    composeRule.onAllNodesWithTag("file_list_view").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("file_list_view").assertIsDisplayed()
                val listViewportBounds = composeRule.onNodeWithTag("file_list_view").getBoundsInRoot()
                val firstRowBounds = composeRule.onNodeWithTag("browser_entry_0").getBoundsInRoot()
                assertTrue(
                    "List first-row top gap was ${firstRowBounds.top - listViewportBounds.top}",
                    firstRowBounds.top - listViewportBounds.top >= 10.dp
                )
                composeRule.onNodeWithTag("file_list_view")
                    .performScrollToNode(androidx.compose.ui.test.hasText(sampleFile.name))
                composeRule.onNodeWithText(sampleFile.name).assertIsDisplayed()
                val listThumbnail = composeRule
                    .onNodeWithTag("list_thumbnail_${sampleFile.name}", useUnmergedTree = true)
                listThumbnail
                    .assert(
                        SemanticsMatcher.expectValue(
                            com.example.ui.components.ThumbnailContainerSurfaceKey,
                            true
                        )
                    )
                val listThumbnailBounds = listThumbnail.getBoundsInRoot()
                assertTrue(listThumbnailBounds.right - listThumbnailBounds.left <= 48.dp)
                val listIconBounds = composeRule
                    .onNodeWithContentDescription(sampleFile.name, useUnmergedTree = true)
                    .getBoundsInRoot()
                assertTrue(listIconBounds.right - listIconBounds.left <= 28.dp)
                composeRule.onNodeWithText("5 B").assertDoesNotExist()

                composeRule.onNodeWithTag("view_sort_button").performClick()
                composeRule.onNodeWithTag("view_mode_icon").performClick()
                composeRule.waitUntil(timeoutMillis = 2_000) {
                    composeRule.onAllNodesWithTag("file_grid_view").fetchSemanticsNodes().isNotEmpty()
                }
            }
        } finally {
            sampleFile.delete()
            gridFolders.forEach { it.deleteRecursively() }
            refreshedFile.delete()
        }
    }

    @Test
    fun remoteDirectoryListingRefreshesNewContents() {
        val app = ApplicationProvider.getApplicationContext<RoverApplication>()
        val repo = app.repository
        val provider = RcloneProviderCatalog.findById("local")!!
        val remote = runBlocking {
            repo.mountNewRemote(
                provider = provider,
                volumeName = "Refresh Remote ${System.currentTimeMillis()}",
                accountLabel = "refresh",
                configFields = emptyMap()
            ).getOrThrow()
        }
        val remoteRoot = repo.rcloneEngine.getLocalMountDir(remote.id)
        val refreshedFile = File(remoteRoot, "RefreshMarker.txt")

        try {
            assertTrue(repo.listSafChildrenSync("${remote.id}:").isEmpty())
            refreshedFile.writeText("remote refresh")
            val refreshedItems = repo.listSafChildrenSync("${remote.id}:")
            assertTrue(refreshedItems.any { it.name == refreshedFile.name })
        } finally {
            refreshedFile.delete()
            runBlocking { repo.unmountAndDeleteRemote(remote.id) }
        }
    }

    @Test
    fun importingRcloneConfigAddsRemoteAndPreservesOptions(): Unit = runBlocking {
        val app = ApplicationProvider.getApplicationContext<RoverApplication>()
        val repo = app.repository
        val volumeName = "Imported Config ${System.currentTimeMillis()}"
        var importedRemoteId: String? = null

        try {
            val result = repo.importRcloneConfigText(
                """
                # Imported remote
                [$volumeName]
                type = local
                subpath = import-test
                custom_option = value=with=equals
                """.trimIndent()
            )
            assertEquals(1, result.importedCount)
            assertTrue(result.failures.isEmpty())

            val imported = repo.getMountedRemotesSync().single { it.volumeName == volumeName }
            importedRemoteId = imported.id
            val config = repo.decryptConfig(requireNotNull(repo.getRemoteEntitySync(imported.id)))
            assertEquals("import-test", config["subpath"])
            assertEquals("value=with=equals", config["custom_option"])
        } finally {
            importedRemoteId?.let { repo.unmountAndDeleteRemote(it) }
        }
    }

    @Test
    fun longPressingMountedRemoteOpensConfigurationAndRemotesModalExportsConfig() {
        val app = ApplicationProvider.getApplicationContext<RoverApplication>()
        shadowOf(app).grantPermissions(
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        )
        val repo = app.repository
        val s3Provider = RcloneProviderCatalog.findById("s3")!!
        val (mounted, exportedIni) = runBlocking {
            val vol = repo.mountNewRemote(
                provider = s3Provider,
                volumeName = "Archive Bucket",
                accountLabel = "archive",
                configFields = mapOf("provider" to "AWS", "access_key_id" to "AKIA123")
            ).getOrThrow()
            vol to repo.exportRcloneConfigText()
        }

        assertTrue(exportedIni.contains("[${mounted.rcloneSectionName}]"))
        assertTrue(exportedIni.contains("type = s3"))
        assertTrue(exportedIni.contains("access_key_id = AKIA123"))

        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitUntil(timeoutMillis = 3_000) {
                composeRule.onAllNodesWithTag("home_grid").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("home_grid")
                .performScrollToNode(hasTestTag("storage_card_remote:${mounted.id}"))
            composeRule.onNodeWithTag("storage_card_remote:${mounted.id}")
                .performScrollTo()
                .performTouchInput { longClick() }

            composeRule.waitUntil(timeoutMillis = 2_000) {
                composeRule.onAllNodesWithTag("volume_manage_sheet").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("volume_manage_sheet").assertIsDisplayed()

            // Dismiss manage sheet via its close button and check config actions in the Storage modal.
            composeRule.onNodeWithTag("manage_remove_volume").assertIsDisplayed()
            composeRule.onNodeWithContentDescription("Close").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("edit_remotes_button").performClick()
            composeRule.waitUntil(timeoutMillis = 2_000) {
                composeRule.onAllNodesWithTag("export_rclone_config_button").fetchSemanticsNodes().isNotEmpty()
            }
            val exportBounds = composeRule.onNodeWithTag("export_rclone_config_button").getBoundsInRoot()
            val importBounds = composeRule.onNodeWithTag("import_rclone_config_button").getBoundsInRoot()
            val closeBounds = composeRule.onNodeWithTag("close_remotes_sheet_button").getBoundsInRoot()
            assertTrue(exportBounds.right <= closeBounds.left + 4.dp)
            assertTrue(importBounds.left >= exportBounds.right - 4.dp)
            assertTrue(importBounds.right <= closeBounds.left + 4.dp)
            composeRule.onNodeWithTag("export_rclone_config_button").assertIsDisplayed()
            composeRule.onNodeWithTag("import_rclone_config_button").assertIsDisplayed()
            composeRule.onNodeWithTag("close_remotes_sheet_button").assertIsDisplayed()
        }
    }

    @Test
    fun fileViewerRepositoryStreamsTextAndArchiveEntriesWithoutExtractingToDisk(): Unit = runBlocking {
        val app = ApplicationProvider.getApplicationContext<RoverApplication>()
        val dir = File(app.cacheDir, "viewer_repo_test_${System.currentTimeMillis()}").apply { mkdirs() }
        try {
            val viewerRepo = app.fileViewerRepository
            val textFile = File(dir, "notes.csv").apply {
                writeText("id,name\n1,Alpha\n2,Beta\n3,Gamma\n")
            }
            val textEntry = BrowserEntry(
                id = "local:${textFile.absolutePath}",
                name = textFile.name,
                path = textFile.absolutePath,
                isDirectory = false,
                sizeBytes = textFile.length(),
                createdAtMs = textFile.lastModified(),
                lastModifiedMs = textFile.lastModified(),
                lastAccessedMs = textFile.lastModified(),
                mimeType = "text/csv",
                extension = "csv",
                storageId = "local_internal",
                storageKind = StorageKind.INTERNAL
            )
            val resolvedText = viewerRepo.resolveSource(textEntry).getOrThrow()
            val fullText = viewerRepo.loadTextPreview(resolvedText).getOrThrow()
            assertFalse(fullText.isTruncated)
            assertEquals(listOf("id,name", "1,Alpha", "2,Beta", "3,Gamma"), fullText.lines)

            val truncatedText = viewerRepo.loadTextPreview(resolvedText, maxLines = 2).getOrThrow()
            assertTrue(truncatedText.isTruncated)
            assertEquals(2, truncatedText.lines.size)

            val zipFile = File(dir, "pack.zip")
            java.util.zip.ZipOutputStream(zipFile.outputStream()).use { zos ->
                zos.putNextEntry(java.util.zip.ZipEntry("docs/"))
                zos.closeEntry()
                zos.putNextEntry(java.util.zip.ZipEntry("docs/readme.txt"))
                zos.write("hello zip".toByteArray())
                zos.closeEntry()
            }
            val zipEntry = BrowserEntry(
                id = "local:${zipFile.absolutePath}",
                name = zipFile.name,
                path = zipFile.absolutePath,
                isDirectory = false,
                sizeBytes = zipFile.length(),
                createdAtMs = zipFile.lastModified(),
                lastModifiedMs = zipFile.lastModified(),
                lastAccessedMs = zipFile.lastModified(),
                mimeType = "application/zip",
                extension = "zip",
                storageId = "local_internal",
                storageKind = StorageKind.INTERNAL
            )
            val resolvedZip = viewerRepo.resolveSource(zipEntry).getOrThrow()
            val zipPreview = viewerRepo.loadArchivePreview(resolvedZip).getOrThrow()
            assertEquals("ZIP", zipPreview.formatLabel)
            assertEquals(9L, zipPreview.totalUncompressedBytes)
            assertTrue(zipPreview.entries.any { it.name == "docs" && it.isDirectory })
            assertTrue(zipPreview.entries.any { it.name == "docs/readme.txt" && !it.isDirectory && it.sizeBytes == 9L })
            assertFalse(File(dir, "docs").exists())

            val tarGzFile = File(dir, "snapshot.tar.gz")
            java.util.zip.GZIPOutputStream(tarGzFile.outputStream()).use { gz ->
                val payload = "tar-content".toByteArray(Charsets.UTF_8)
                val header = ByteArray(512)
                "hello.txt".toByteArray(Charsets.US_ASCII).copyInto(header, 0)
                "0000644\u0000".toByteArray(Charsets.US_ASCII).copyInto(header, 100)
                "0000000\u0000".toByteArray(Charsets.US_ASCII).copyInto(header, 108)
                "0000000\u0000".toByteArray(Charsets.US_ASCII).copyInto(header, 116)
                payload.size.toString(8).padStart(11, '0').toByteArray(Charsets.US_ASCII).copyInto(header, 124)
                header[135] = 0
                "00000000000\u0000".toByteArray(Charsets.US_ASCII).copyInto(header, 136)
                for (i in 148 until 156) header[i] = ' '.code.toByte()
                header[156] = '0'.code.toByte()
                "ustar".toByteArray(Charsets.US_ASCII).copyInto(header, 257)
                val checksum = header.sumOf { it.toInt() and 0xFF }
                checksum.toString(8).padStart(6, '0').toByteArray(Charsets.US_ASCII).copyInto(header, 148)
                header[154] = 0
                header[155] = ' '.code.toByte()

                gz.write(header)
                val padded = ByteArray(512)
                payload.copyInto(padded, 0)
                gz.write(padded)
                gz.write(ByteArray(1024))
            }
            val tarGzEntry = BrowserEntry(
                id = "local:${tarGzFile.absolutePath}",
                name = tarGzFile.name,
                path = tarGzFile.absolutePath,
                isDirectory = false,
                sizeBytes = tarGzFile.length(),
                createdAtMs = tarGzFile.lastModified(),
                lastModifiedMs = tarGzFile.lastModified(),
                lastAccessedMs = tarGzFile.lastModified(),
                mimeType = "application/gzip",
                extension = "gz",
                storageId = "local_internal",
                storageKind = StorageKind.INTERNAL
            )
            val resolvedTar = viewerRepo.resolveSource(tarGzEntry).getOrThrow()
            val tarPreview = viewerRepo.loadArchivePreview(resolvedTar).getOrThrow()
            assertEquals("TAR.GZ", tarPreview.formatLabel)
            assertEquals(11L, tarPreview.totalUncompressedBytes)
            assertEquals(listOf("hello.txt"), tarPreview.entries.map { it.name })
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun fileViewerOpensTextArchiveAndFallbackWithSiblingNavigation() {
        val app = ApplicationProvider.getApplicationContext<RoverApplication>()
        shadowOf(app).grantPermissions(
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        )
        val internalRoot = app.fileBrowserRepository.localEngine.getInternalRoot()
        val folder = File(internalRoot, "RoverViewerSuite_${System.currentTimeMillis()}").apply { mkdirs() }
        File(folder, "alpha.txt").writeText("First line from Rover")
        val zipFile = File(folder, "beta.zip")
        java.util.zip.ZipOutputStream(zipFile.outputStream()).use { zos ->
            zos.putNextEntry(java.util.zip.ZipEntry("inside.txt"))
            zos.write("zip body".toByteArray())
            zos.closeEntry()
        }
        File(folder, "omega.dwg").writeBytes(byteArrayOf(0x01, 0x02, 0x03, 0x04))

        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag("storage_card_internal").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("storage_card_internal").performClick()

                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag("file_grid_view").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("file_grid_view")
                    .performScrollToNode(androidx.compose.ui.test.hasText(folder.name))
                composeRule.onNodeWithText(folder.name).performClick()

                composeRule.waitUntil(timeoutMillis = 3_000) {
                    runCatching {
                        composeRule.onNodeWithText("alpha.txt").assertExists()
                        true
                    }.getOrDefault(false)
                }
                composeRule.onNodeWithText("alpha.txt").performClick()

                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag("viewer_text_surface").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("file_viewer_dialog").assertIsDisplayed()
                composeRule.onNodeWithTag("viewer_text_surface").assertIsDisplayed()
                composeRule.onNodeWithTag("viewer_share_button").assertIsDisplayed()
                composeRule.onNodeWithTag("viewer_open_with_button").assertDoesNotExist()
                composeRule.onNodeWithText("First line from Rover").assertIsDisplayed()

                composeRule.onNodeWithTag("viewer_next_button").performClick()
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag("viewer_archive_surface").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("viewer_archive_surface").assertIsDisplayed()
                composeRule.onNodeWithTag("viewer_archive_extract_button").assertIsDisplayed()
                composeRule.onNodeWithText("inside.txt").assertIsDisplayed()

                composeRule.onNodeWithTag("viewer_next_button").performClick()
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag("viewer_unsupported_surface").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("viewer_unsupported_surface").assertIsDisplayed()
                composeRule.onNodeWithTag("viewer_fallback_open_with").assertDoesNotExist()
                composeRule.onNodeWithTag("viewer_fallback_share").assertIsDisplayed()

                composeRule.onNodeWithTag("viewer_close_button").performClick()
                composeRule.waitForIdle()
                composeRule.onNodeWithTag("file_viewer_dialog").assertDoesNotExist()
            }
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun googleDriveApiClientResolvesShortcutDirectoriesAndNavigatesInside() {
        val app = ApplicationProvider.getApplicationContext<RoverApplication>()
        val server = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        val baseUrl = "http://127.0.0.1:${server.localPort}/drive/v3"
        val uploadBase = "http://127.0.0.1:${server.localPort}/upload/drive/v3"
        val running = java.util.concurrent.atomic.AtomicBoolean(true)

        val serverThread = Thread {
            while (running.get()) {
                val sock = runCatching { server.accept() }.getOrNull() ?: break
                runCatching {
                    sock.use { s ->
                        val input = s.getInputStream().bufferedReader(Charsets.ISO_8859_1)
                        val requestLine = input.readLine() ?: return@use
                        while (true) {
                            val h = input.readLine() ?: break
                            if (h.isEmpty()) break
                        }
                        val decodedReq = runCatching { java.net.URLDecoder.decode(requestLine, "UTF-8") }.getOrDefault(requestLine)
                        val json = when {
                            decodedReq.contains("'root' in parents") -> {
                                """{"files":[{"id":"shortcut_1","name":"Team Shared","mimeType":"application/vnd.google-apps.shortcut","modifiedTime":"2026-12-01T07:00:00.000Z","shortcutDetails":{"targetId":"shared_dir_99","targetMimeType":"application/vnd.google-apps.folder"}}]}"""
                            }
                            decodedReq.contains("'shared_dir_99' in parents") -> {
                                """{"files":[{"id":"shared_file_1","name":"roadmap.txt","mimeType":"text/plain","size":"7","modifiedTime":"2026-12-01T07:05:00.000Z"}]}"""
                            }
                            else -> """{"files":[]}"""
                        }
                        val bytes = json.toByteArray()
                        val out = s.getOutputStream()
                        out.write("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                        out.write(bytes)
                        out.flush()
                    }
                }
            }
        }.apply { isDaemon = true; start() }

        try {
            val client = com.example.drive.GoogleDriveApiClient(
                context = app,
                driveApiBaseUrl = baseUrl,
                uploadApiBaseUrl = uploadBase,
                tokenRefresher = { _, _ -> "tok" }
            )
            val cfg = mapOf(
                "auth_mode" to com.example.drive.GoogleDriveApiClient.AUTH_MODE_GOOGLE_IDENTITY,
                "access_token" to "tok"
            )
            val rootItems = requireNotNull(client.listDirectorySync("drv_sc", cfg, ""))
            assertEquals(1, rootItems.size)
            assertEquals("Team Shared", rootItems[0].name)
            assertTrue(rootItems[0].isDirectory)
            assertEquals(android.provider.DocumentsContract.Document.MIME_TYPE_DIR, rootItems[0].mimeType)

            val sharedChildren = requireNotNull(client.listDirectorySync("drv_sc", cfg, "Team Shared"))
            assertEquals(1, sharedChildren.size)
            assertEquals("roadmap.txt", sharedChildren[0].name)
            assertFalse(sharedChildren[0].isDirectory)
        } finally {
            running.set(false)
            runCatching { server.close() }
            serverThread.join(1000)
        }
    }

    @Test
    fun rcloneEngineUsesMaxDepthListingAndDrainsLargeStderrWithoutDeadlock() {
        val app = ApplicationProvider.getApplicationContext<RoverApplication>()
        val args = com.example.rclone.RcloneEngine.buildLsJsonArgs("box_123:Docs")
        assertTrue("--max-depth" in args)
        assertTrue("1" in args)
        assertFalse("--fast-list" in args)

        val engine = com.example.rclone.RcloneEngine(app)
        val largeStderr = ByteArray(160 * 1024) { 'E'.code.toByte() }
        val stdoutData = """[{"Name":"BoxDoc.pdf","Size":42,"IsDir":false}]""".toByteArray()
        val fakeProcess = object : Process() {
            private val outStream = java.io.ByteArrayInputStream(stdoutData)
            private val errStream = java.io.ByteArrayInputStream(largeStderr)
            private val inStream = java.io.ByteArrayOutputStream()
            override fun getOutputStream() = inStream
            override fun getInputStream() = outStream
            override fun getErrorStream() = errStream
            override fun waitFor(): Int = 0
            override fun waitFor(timeout: Long, unit: java.util.concurrent.TimeUnit?): Boolean = true
            override fun exitValue(): Int = 0
            override fun destroy() {}
        }

        val output = engine.awaitProcessOutput(fakeProcess, timeoutSeconds = 5L)
        assertEquals(0, output.exitCode)
        assertTrue(output.stdout.contains("BoxDoc.pdf"))
        assertTrue(output.stderrTail.isNotEmpty())
    }

    @Test
    fun tappingApkOpensCompliantChoiceDialogAndCanInspectArchive() {
        val app = ApplicationProvider.getApplicationContext<RoverApplication>()
        shadowOf(app).grantPermissions(
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        )
        // Verify REQUEST_INSTALL_PACKAGES is not declared (Play Creator Program compliant)
        val manifestPerms = app.packageManager.getPackageInfo(
            app.packageName,
            android.content.pm.PackageManager.GET_PERMISSIONS
        ).requestedPermissions?.toList().orEmpty()
        assertFalse(Manifest.permission.REQUEST_INSTALL_PACKAGES in manifestPerms)

        val internalRoot = app.fileBrowserRepository.localEngine.getInternalRoot()
        val folder = File(internalRoot, "RoverApkSuite_${System.currentTimeMillis()}").apply { mkdirs() }
        val apkFile = File(folder, "sample-release.apk")
        java.util.zip.ZipOutputStream(apkFile.outputStream()).use { zos ->
            zos.putNextEntry(java.util.zip.ZipEntry("AndroidManifest.xml"))
            zos.write("manifest-bytes".toByteArray())
            zos.closeEntry()
        }

        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag("storage_card_internal").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("storage_card_internal").performClick()

                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag("file_grid_view").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("file_grid_view")
                    .performScrollToNode(androidx.compose.ui.test.hasText(folder.name))
                composeRule.onNodeWithText(folder.name).performClick()

                composeRule.waitUntil(timeoutMillis = 3_000) {
                    runCatching {
                        composeRule.onNodeWithText("sample-release.apk").assertExists()
                        true
                    }.getOrDefault(false)
                }
                composeRule.onNodeWithText("sample-release.apk").performClick()

                composeRule.waitUntil(timeoutMillis = 2_000) {
                    composeRule.onAllNodesWithTag("apk_action_dialog").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("apk_install_open_button").assertIsDisplayed()
                composeRule.onNodeWithTag("apk_inspect_archive_button").performClick()

                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag("viewer_archive_surface").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("viewer_archive_surface").assertIsDisplayed()
                composeRule.onNodeWithText("AndroidManifest.xml").assertIsDisplayed()
            }
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    @Config(qualifiers = "w400dp-h840dp-port")
    fun draggingSelectedFilesShowsGhostsCountAndCancelZoneAndDropsIntoFolder() {
        val app = ApplicationProvider.getApplicationContext<RoverApplication>()
        shadowOf(app).grantPermissions(
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        )
        val internalRoot = app.fileBrowserRepository.localEngine.getInternalRoot()
        val workspace = File(internalRoot, "DragDropDropTest_${System.currentTimeMillis()}").apply { mkdirs() }
        val targetDir = File(workspace, "TargetDir").apply { mkdirs() }
        val alphaFile = File(workspace, "alpha.txt").apply { writeText("alpha") }
        val betaFile = File(workspace, "beta.txt").apply { writeText("beta") }

        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag("storage_card_internal").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("storage_card_internal").performClick()

                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag("file_grid_view").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("toggle_favorite_button").assertDoesNotExist()
                composeRule.onNodeWithTag("select_all_button").assertDoesNotExist()
                composeRule.onNodeWithTag("file_grid_view").performScrollToNode(hasText(workspace.name))
                composeRule.onNodeWithText(workspace.name).performClick()

                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithText("alpha.txt").fetchSemanticsNodes().isNotEmpty()
                }

                // Select both alpha.txt and beta.txt (after selection, tapping adds to selection)
                composeRule.onNodeWithText("alpha.txt").performTouchInput { longClick() }
                composeRule.waitUntil(timeoutMillis = 2_000) {
                    composeRule.onAllNodesWithTag("selection_fab").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithText("beta.txt").performClick()
                composeRule.waitUntil(timeoutMillis = 2_000) {
                    composeRule.onAllNodesWithText("2 selected", useUnmergedTree = true)
                        .fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithText("2 selected", useUnmergedTree = true).assertIsDisplayed()

                composeRule.onNodeWithTag("selection_fab").performClick()
                composeRule.waitUntil(timeoutMillis = 2_000) {
                    composeRule.onAllNodesWithTag("action_header_title_multi")
                        .fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("action_header_thumbnail").assertIsDisplayed()
                val headerIconBounds = composeRule.onNodeWithTag("action_header_thumbnail", useUnmergedTree = true)
                    .fetchSemanticsNode().boundsInRoot
                val selectionBadgeBounds = composeRule.onNodeWithTag("action_header_selection_badge", useUnmergedTree = true)
                    .fetchSemanticsNode().boundsInRoot
                assertTrue(selectionBadgeBounds.top < headerIconBounds.top)
                assertTrue(selectionBadgeBounds.right > headerIconBounds.right)
                assertTrue(
                    selectionBadgeBounds.height >= with(composeRule.density) { 21.dp.toPx() }
                )
                composeRule.onNodeWithTag("action_header_selection_count")
                    .assertIsDisplayed()
                    .assertTextEquals("2")
                composeRule.onNodeWithText("2 items selected", useUnmergedTree = true)
                    .assertIsDisplayed()
                composeRule.onNodeWithTag("action_header_selection_summary", useUnmergedTree = true)
                    .assertIsDisplayed()
                    .assertTextContains("2 files", substring = true)
                composeRule.onNodeWithText("Batch rename").assertDoesNotExist()
                composeRule.onNodeWithTag("action_share_button").assertIsDisplayed()
                val copyBounds = composeRule.onNodeWithTag("action_copy").fetchSemanticsNode().boundsInRoot
                val shareBounds = composeRule.onNodeWithTag("action_share_button").fetchSemanticsNode().boundsInRoot
                val deleteBounds = composeRule.onNodeWithTag("action_delete").fetchSemanticsNode().boundsInRoot
                assertTrue(shareBounds.width > copyBounds.width * 1.4f)
                assertTrue(deleteBounds.width > copyBounds.width * 1.4f)
                composeRule.onNodeWithTag("action_open_with").assertDoesNotExist()
                composeRule.onNodeWithTag("action_toggle_favorite").assertDoesNotExist()
                composeRule.onNodeWithTag("action_header_title_multi").performClick()
                composeRule.waitUntil(timeoutMillis = 2_000) {
                    composeRule.onAllNodesWithTag("batch_rename_drop_zone")
                        .fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("batch_rename_drop_zone").assertIsDisplayed()
                composeRule.onNodeWithTag("batch_rename_drop_zone")
                    .performTouchInput { swipeDown() }
                composeRule.waitUntil(timeoutMillis = 2_000) {
                    composeRule.onAllNodesWithTag("selection_fab").fetchSemanticsNodes().isNotEmpty()
                }

                val alphaCenter = composeRule.onNodeWithText("alpha.txt").fetchSemanticsNode().boundsInRoot.center
                val targetCenter = composeRule.onNodeWithText("TargetDir").fetchSemanticsNode().boundsInRoot.center

                composeRule.onRoot().performTouchInput {
                    down(alphaCenter)
                    advanceEventTime(260L)
                    moveBy(Offset(24f, 0f))
                }

                composeRule.waitUntil(timeoutMillis = 2_000) {
                    composeRule.onAllNodesWithTag("drag_ghost_cluster").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("drag_ghost_cluster").assertIsDisplayed()
                composeRule.onNodeWithTag("drag_item_count_badge").assertIsDisplayed()
                composeRule.onNodeWithTag("drag_item_count_badge").assertTextContains("2")
                composeRule.onNodeWithTag("drag_cancel_drop_zone").assertIsDisplayed()
                composeRule.onNodeWithText("Drag here to cancel").assertIsDisplayed()

                composeRule.onRoot().performTouchInput {
                    moveTo(targetCenter)
                }
                composeRule.waitUntil(timeoutMillis = 2_000) {
                    composeRule.onAllNodesWithTag("drag_target_status_pill").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("drag_target_status_pill").assertTextContains("Move to TargetDir")

                composeRule.onRoot().performTouchInput {
                    up()
                }

                composeRule.waitUntil(timeoutMillis = 4_000) {
                    File(targetDir, "alpha.txt").exists() &&
                        File(targetDir, "beta.txt").exists() &&
                        !alphaFile.exists() &&
                        !betaFile.exists() &&
                        app.activeTransferTracker.transfers.value.isEmpty()
                }
                assertTrue(File(targetDir, "alpha.txt").exists())
                assertTrue(File(targetDir, "beta.txt").exists())
                assertFalse(alphaFile.exists())
                assertFalse(betaFile.exists())
            }
        } finally {
            workspace.deleteRecursively()
        }
    }

    @Test
    @Config(qualifiers = "w400dp-h840dp-port")
    fun draggingToLeftEdgeOpensSidebarHoveringFavoriteNavigatesAndCancelRestoresOrigin() {
        val app = ApplicationProvider.getApplicationContext<RoverApplication>()
        shadowOf(app).grantPermissions(
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        )
        val internalRoot = app.fileBrowserRepository.localEngine.getInternalRoot()
        val workspace = File(internalRoot, "DragSidebarCancel_${System.currentTimeMillis()}").apply { mkdirs() }
        val sourceDir = File(workspace, "SourceFolder").apply { mkdirs() }
        val favDir = File(workspace, "FavDestFolder").apply { mkdirs() }
        val docFile = File(sourceDir, "doc.txt").apply { writeText("keep-me-at-source") }
        runBlocking {
            RoverPreferences(app).setPinnedFavorites(
                listOf(
                    PinnedFavorite(
                        id = "fav:internal:${favDir.absolutePath.trimEnd('/')}",
                        label = favDir.name,
                        storageId = "internal",
                        storageKind = StorageKind.INTERNAL,
                        relativePath = favDir.absolutePath.trimEnd('/')
                    )
                )
            )
        }

        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag("storage_card_internal").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("storage_card_internal").performClick()

                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag("file_grid_view").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("file_grid_view").performScrollToNode(hasText(workspace.name))
                composeRule.onNodeWithText(workspace.name).performClick()

                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithText("SourceFolder").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithText("SourceFolder").performClick()
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithText("doc.txt").fetchSemanticsNodes().isNotEmpty()
                }

                // Select doc.txt then begin drag toward left edge
                composeRule.onNodeWithText("doc.txt").performTouchInput { longClick() }
                composeRule.waitUntil(timeoutMillis = 2_000) {
                    composeRule.onAllNodesWithTag("selection_fab").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("select_all_button").assertIsDisplayed()

                val docBounds = composeRule.onNodeWithText("doc.txt").fetchSemanticsNode().boundsInRoot
                composeRule.onRoot().performTouchInput {
                    down(docBounds.center)
                    advanceEventTime(260L)
                    moveBy(Offset(-20f, 0f))
                }
                composeRule.waitUntil(timeoutMillis = 2_000) {
                    composeRule.onAllNodesWithTag("drag_ghost_cluster").fetchSemanticsNodes().isNotEmpty()
                }

                // Drag to left edge below top bar to pop open the modal sidebar
                composeRule.onRoot().performTouchInput {
                    moveTo(Offset(10f, docBounds.center.y))
                }
                val favTag = "drawer_pinned_favorite_fav:internal:${favDir.absolutePath.trimEnd('/')}"
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag(favTag).fetchSemanticsNodes().isNotEmpty()
                }

                // Hover over pinned favorite in sidebar -> opens FavDestFolder and closes modal drawer
                val favCenter = composeRule.onNodeWithTag(favTag).fetchSemanticsNode().boundsInRoot.center
                composeRule.onRoot().performTouchInput {
                    moveTo(favCenter)
                }
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag("empty_folder_state").fetchSemanticsNodes().isNotEmpty()
                }

                // Move into top navigation cancel zone and drop -> restores origin (SourceFolder) without moving file
                val cancelCenter = composeRule.onNodeWithTag("drag_cancel_drop_zone").fetchSemanticsNode().boundsInRoot.center
                composeRule.onRoot().performTouchInput {
                    moveTo(cancelCenter)
                }
                composeRule.waitUntil(timeoutMillis = 2_000) {
                    composeRule.onAllNodesWithText("Release to cancel").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onRoot().performTouchInput {
                    up()
                }

                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithText("doc.txt").fetchSemanticsNodes().isNotEmpty()
                }
                assertTrue(docFile.exists())
                assertFalse(File(favDir, "doc.txt").exists())
            }
        } finally {
            runBlocking { com.example.data.RoverPreferences(app).setPinnedFavorites(emptyList()) }
            workspace.deleteRecursively()
        }
    }

    @Test
    @Config(qualifiers = "w400dp-h840dp-port")
    fun springLoadingFolderOpensSubfolderMidDragAndDropsInside() {
        val app = ApplicationProvider.getApplicationContext<RoverApplication>()
        shadowOf(app).grantPermissions(
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        )
        val internalRoot = app.fileBrowserRepository.localEngine.getInternalRoot()
        val workspace = File(internalRoot, "SpringLoadTest_${System.currentTimeMillis()}").apply { mkdirs() }
        val outerFolder = File(workspace, "OuterFolder").apply { mkdirs() }
        val deepFolder = File(outerFolder, "DeepFolder").apply { mkdirs() }
        val sourceFile = File(workspace, "payload.txt").apply { writeText("nested-move") }

        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag("storage_card_internal").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("storage_card_internal").performClick()

                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag("file_grid_view").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("file_grid_view").performScrollToNode(hasText(workspace.name))
                composeRule.onNodeWithText(workspace.name).performClick()

                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithText("payload.txt").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithText("payload.txt").performTouchInput { longClick() }
                composeRule.waitUntil(timeoutMillis = 2_000) {
                    composeRule.onAllNodesWithTag("selection_fab").fetchSemanticsNodes().isNotEmpty()
                }

                val payloadCenter = composeRule.onNodeWithText("payload.txt").fetchSemanticsNode().boundsInRoot.center
                val outerCenter = composeRule.onNodeWithText("OuterFolder").fetchSemanticsNode().boundsInRoot.center

                composeRule.onRoot().performTouchInput {
                    down(payloadCenter)
                    advanceEventTime(260L)
                    moveBy(Offset(20f, 0f))
                }
                composeRule.waitUntil(timeoutMillis = 2_000) {
                    composeRule.onAllNodesWithTag("drag_ghost_cluster").fetchSemanticsNodes().isNotEmpty()
                }

                // Hover over OuterFolder until it spring-loads open revealing DeepFolder
                composeRule.onRoot().performTouchInput {
                    moveTo(outerCenter)
                }
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithText("DeepFolder").fetchSemanticsNodes().isNotEmpty()
                }

                // Move over DeepFolder and release to drop into the deeper directory
                val deepCenter = composeRule.onNodeWithText("DeepFolder").fetchSemanticsNode().boundsInRoot.center
                composeRule.onRoot().performTouchInput {
                    moveTo(deepCenter)
                    up()
                }

                composeRule.waitUntil(timeoutMillis = 4_000) {
                    File(deepFolder, "payload.txt").exists() &&
                        !sourceFile.exists() &&
                        app.activeTransferTracker.transfers.value.isEmpty()
                }
                assertTrue(File(deepFolder, "payload.txt").exists())
                assertFalse(sourceFile.exists())
            }
        } finally {
            workspace.deleteRecursively()
        }
    }

    @Test
    @Config(qualifiers = "w400dp-h840dp-port")
    fun dragToSelectStillWorksWhenNoFilesAreInitiallySelected() {
        val app = ApplicationProvider.getApplicationContext<RoverApplication>()
        shadowOf(app).grantPermissions(
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        )
        val internalRoot = app.fileBrowserRepository.localEngine.getInternalRoot()
        val workspace = File(internalRoot, "DragSelectCoexist_${System.currentTimeMillis()}").apply { mkdirs() }
        File(workspace, "one.txt").writeText("1")
        File(workspace, "two.txt").writeText("2")

        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag("storage_card_internal").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("storage_card_internal").performClick()

                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag("file_grid_view").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("file_grid_view").performScrollToNode(hasText(workspace.name))
                composeRule.onNodeWithText(workspace.name).performClick()

                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithText("one.txt").fetchSemanticsNodes().isNotEmpty()
                }
                val oneCenter = composeRule.onNodeWithText("one.txt").fetchSemanticsNode().boundsInRoot.center
                val twoCenter = composeRule.onNodeWithText("two.txt").fetchSemanticsNode().boundsInRoot.center

                composeRule.onRoot().performTouchInput {
                    down(oneCenter)
                    advanceEventTime(650L)
                    moveTo(twoCenter)
                    up()
                }

                composeRule.waitUntil(timeoutMillis = 2_000) {
                    composeRule.onAllNodesWithText("2 selected", useUnmergedTree = true)
                        .fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithText("2 selected", useUnmergedTree = true).assertIsDisplayed()
                composeRule.onNodeWithTag("drag_ghost_cluster").assertDoesNotExist()
            }
        } finally {
            workspace.deleteRecursively()
        }
    }

    @Test
    @Config(qualifiers = "w400dp-h840dp-port")
    fun homeHeaderTransferIndicatorOpensMultiTransferModalAndCancelsTransfers() {
        val app = ApplicationProvider.getApplicationContext<RoverApplication>()
        shadowOf(app).grantPermissions(
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        )
        val internal = StorageVolumeInfo(
            id = "internal",
            name = "Internal storage",
            kind = StorageKind.INTERNAL,
            rootPath = "/storage/emulated/0"
        )
        val drive = StorageVolumeInfo(
            id = "remote:drive",
            name = "Drive",
            kind = StorageKind.REMOTE,
            remoteId = "drive",
            providerId = "drive"
        )
        val t1Id = java.util.UUID.randomUUID()
        val t2Id = java.util.UUID.randomUUID()
        val t1 = ActiveTransferInfo(
            id = t1Id.toString(),
            workId = t1Id,
            entries = listOf(
                BrowserEntry(
                    id = "doc-1",
                    name = "report.pdf",
                    path = "/storage/emulated/0/Docs/report.pdf",
                    isDirectory = false,
                    sizeBytes = 1024L,
                    createdAtMs = 1L,
                    lastModifiedMs = 1L,
                    lastAccessedMs = 1L,
                    mimeType = "application/pdf",
                    extension = "pdf",
                    storageId = internal.id,
                    storageKind = StorageKind.INTERNAL
                )
            ),
            originStorage = internal,
            originSubfolder = "Docs",
            destination = BrowserLocation.Directory(drive, "Archive"),
            isMove = true
        )
        val t2 = ActiveTransferInfo(
            id = t2Id.toString(),
            workId = t2Id,
            entries = listOf(
                BrowserEntry(
                    id = "img-1",
                    name = "photo.jpg",
                    path = "photo.jpg",
                    isDirectory = false,
                    sizeBytes = 2048L,
                    createdAtMs = 1L,
                    lastModifiedMs = 1L,
                    lastAccessedMs = 1L,
                    mimeType = "image/jpeg",
                    extension = "jpg",
                    storageId = drive.id,
                    storageKind = StorageKind.REMOTE,
                    remoteId = "drive"
                ),
                BrowserEntry(
                    id = "img-2",
                    name = "photo2.jpg",
                    path = "photo2.jpg",
                    isDirectory = false,
                    sizeBytes = 2048L,
                    createdAtMs = 1L,
                    lastModifiedMs = 1L,
                    lastAccessedMs = 1L,
                    mimeType = "image/jpeg",
                    extension = "jpg",
                    storageId = drive.id,
                    storageKind = StorageKind.REMOTE,
                    remoteId = "drive"
                )
            ),
            completedCount = 1,
            originStorage = drive,
            originSubfolder = "",
            destination = BrowserLocation.Directory(internal, "Pictures"),
            isMove = false
        )

        app.activeTransferTracker.register(t1)
        app.activeTransferTracker.register(t2)

        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitUntil(timeoutMillis = 3_000) {
                composeRule.onAllNodesWithTag("home_transfer_progress_button").fetchSemanticsNodes().isNotEmpty()
            }
            val indicatorBounds = composeRule.onNodeWithTag("home_transfer_progress_button").getBoundsInRoot()
            val searchBounds = composeRule.onNodeWithTag("home_search_button").getBoundsInRoot()
            val sortBounds = composeRule.onNodeWithTag("home_sort_button").getBoundsInRoot()
            assertTrue(
                "Expected search ($searchBounds) to the left of transfer indicator ($indicatorBounds)",
                searchBounds.right <= indicatorBounds.left
            )
            assertTrue(
                "Expected transfer indicator ($indicatorBounds) to the left of filter ($sortBounds)",
                indicatorBounds.right <= sortBounds.left
            )

            composeRule.onNodeWithTag("home_transfer_progress_button").performClick()
            composeRule.waitUntil(timeoutMillis = 3_000) {
                composeRule.onAllNodesWithTag("transfers_modal_sheet").fetchSemanticsNodes().isNotEmpty()
            }

            // Both active transfers appear in the modal with left-aligned primary and route text
            composeRule.onNodeWithTag("transfer_card_${t1.id}").assertIsDisplayed()
            composeRule.onNodeWithTag("transfer_card_${t2.id}").assertIsDisplayed()
            composeRule.onNodeWithTag("transfer_primary_text_${t1.id}").assertTextEquals("report.pdf")
            composeRule.onNodeWithTag("transfer_primary_text_${t2.id}").assertTextEquals("photo.jpg (+1)")

            composeRule.onNodeWithTag("transfer_secondary_text_${t1.id}")
                .assertTextContains("Internal storage/Docs", substring = true)
            composeRule.onNodeWithTag("transfer_secondary_text_${t1.id}")
                .assertTextContains("Drive/Archive", substring = true)
            composeRule.onNodeWithTag("transfer_secondary_text_${t2.id}")
                .assertTextContains("Drive", substring = true)
            composeRule.onNodeWithTag("transfer_secondary_text_${t2.id}")
                .assertTextContains("Internal storage/Pictures", substring = true)

            // Verify inline arrow icon sits cleanly centered vertically within the secondary line
            val secondary1Bounds = composeRule.onNodeWithTag("transfer_secondary_text_${t1.id}").getBoundsInRoot()
            val arrow1Bounds = composeRule.onNodeWithTag("transfer_arrow_icon_${t1.id}", useUnmergedTree = true).getBoundsInRoot()
            assertTrue(arrow1Bounds.top >= secondary1Bounds.top && arrow1Bounds.bottom <= secondary1Bounds.bottom)

            // Cancel button is on the right and vertically centered in the transfer card container
            val card1Bounds = composeRule.onNodeWithTag("transfer_card_${t1.id}").getBoundsInRoot()
            val cancel1Bounds = composeRule.onNodeWithTag("cancel_transfer_button_${t1.id}").getBoundsInRoot()
            assertTrue(cancel1Bounds.left >= secondary1Bounds.right - 2.dp)
            val cardCenterY = (card1Bounds.top + card1Bounds.bottom) / 2f
            val cancelCenterY = (cancel1Bounds.top + cancel1Bounds.bottom) / 2f
            assertTrue(kotlin.math.abs((cardCenterY - cancelCenterY).value) <= 3f)

            // Cancel first transfer -> card disappears while second remains
            composeRule.onNodeWithTag("cancel_transfer_button_${t1.id}").performClick()
            composeRule.waitUntil(timeoutMillis = 2_000) {
                composeRule.onAllNodesWithTag("transfer_card_${t1.id}").fetchSemanticsNodes().isEmpty()
            }
            composeRule.onNodeWithTag("transfer_card_${t2.id}").assertIsDisplayed()

            // Cancel last transfer -> modal and header indicator dismiss
            composeRule.onNodeWithTag("cancel_transfer_button_${t2.id}").performClick()
            composeRule.waitUntil(timeoutMillis = 2_000) {
                composeRule.onAllNodesWithTag("transfers_modal_sheet").fetchSemanticsNodes().isEmpty() &&
                    composeRule.onAllNodesWithTag("home_transfer_progress_button").fetchSemanticsNodes().isEmpty()
            }
        }
    }

    @Test
    @Config(qualifiers = "w1024dp-h600dp-land")
    fun landscapeSidebarHeaderDisplaysTransferProgressLeftOfSearchAndOpensModal() {
        val app = ApplicationProvider.getApplicationContext<RoverApplication>()
        shadowOf(app).grantPermissions(
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        )
        val internal = StorageVolumeInfo(
            id = "internal",
            name = "Internal storage",
            kind = StorageKind.INTERNAL,
            rootPath = "/storage/emulated/0"
        )
        val workId = java.util.UUID.randomUUID()
        val transfer = ActiveTransferInfo(
            id = workId.toString(),
            workId = workId,
            entries = listOf(
                BrowserEntry(
                    id = "zip-1",
                    name = "bundle.zip",
                    path = "/storage/emulated/0/Download/bundle.zip",
                    isDirectory = false,
                    sizeBytes = 512L,
                    createdAtMs = 1L,
                    lastModifiedMs = 1L,
                    lastAccessedMs = 1L,
                    mimeType = "application/zip",
                    extension = "zip",
                    storageId = internal.id,
                    storageKind = StorageKind.INTERNAL
                )
            ),
            originStorage = internal,
            originSubfolder = "Download",
            destination = BrowserLocation.Directory(internal, "Archive"),
            isMove = false
        )
        app.activeTransferTracker.register(transfer)

        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitUntil(timeoutMillis = 3_000) {
                composeRule.onAllNodesWithTag("drawer_transfer_progress_button").fetchSemanticsNodes().isNotEmpty()
            }
            val indicatorBounds = composeRule.onNodeWithTag("drawer_transfer_progress_button").getBoundsInRoot()
            val searchBounds = composeRule.onNodeWithTag("drawer_search_button").getBoundsInRoot()
            val sortBounds = composeRule.onNodeWithTag("drawer_home_sort_button").getBoundsInRoot()
            assertTrue(
                "Expected sidebar search ($searchBounds) to the left of transfer indicator ($indicatorBounds)",
                searchBounds.right <= indicatorBounds.left
            )
            assertTrue(
                "Expected sidebar transfer indicator ($indicatorBounds) to the left of filter ($sortBounds)",
                indicatorBounds.right <= sortBounds.left
            )

            composeRule.onNodeWithTag("drawer_transfer_progress_button").performClick()
            composeRule.waitUntil(timeoutMillis = 3_000) {
                composeRule.onAllNodesWithTag("transfers_modal_sheet").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("transfer_primary_text_${transfer.id}").assertTextEquals("bundle.zip")
        }
    }

    @Test
    @Config(qualifiers = "w400dp-h840dp-port")
    fun contextMenuHideAndDeleteExpandAcrossBottomRowWithoutCancelButton() {
        val app = ApplicationProvider.getApplicationContext<RoverApplication>()
        shadowOf(app).grantPermissions(
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        )
        val internalRoot = app.fileBrowserRepository.localEngine.getInternalRoot()
        val workspace = File(internalRoot, "ContextMenuConfirm_${System.currentTimeMillis()}").apply { mkdirs() }
        val firstFile = File(workspace, "first.txt").apply { writeText("first payload") }
        val secondFile = File(workspace, "second.txt").apply { writeText("second payload") }
        val deleteTarget = File(workspace, "remove_me.txt").apply { writeText("bye") }

        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag("storage_card_internal").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("storage_card_internal").performClick()
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag("file_grid_view").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("file_grid_view").performScrollToNode(hasText(workspace.name))
                composeRule.onNodeWithText(workspace.name).performClick()

                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithText("first.txt").fetchSemanticsNodes().isNotEmpty()
                }

                composeRule.onNodeWithText("first.txt").performTouchInput { longClick() }
                composeRule.waitUntil(timeoutMillis = 2_000) {
                    composeRule.onAllNodesWithTag("selection_fab").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithText("second.txt").performClick()
                composeRule.waitUntil(timeoutMillis = 2_000) {
                    composeRule.onAllNodesWithText("2 selected", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
                }

                composeRule.onNodeWithTag("selection_fab").performClick()
                composeRule.waitUntil(timeoutMillis = 2_000) {
                    composeRule.onAllNodesWithTag("action_toggle_hidden").fetchSemanticsNodes().isNotEmpty()
                }

                val rowLeft = composeRule.onNodeWithTag("action_copy").fetchSemanticsNode().boundsInRoot.left
                val rowRight = composeRule.onNodeWithTag("action_share_button").fetchSemanticsNode().boundsInRoot.right

                // Tapping Hide expands across the full bottom row without showing a Cancel button
                composeRule.onNodeWithTag("action_toggle_hidden").performClick()
                composeRule.waitUntil(timeoutMillis = 2_000) {
                    composeRule.onAllNodesWithTag("action_hide_confirm").fetchSemanticsNodes().isNotEmpty()
                }
                val confirmHideBounds = composeRule.onNodeWithTag("action_hide_confirm")
                    .fetchSemanticsNode().boundsInRoot
                assertEquals(rowLeft, confirmHideBounds.left, 2f)
                assertEquals(rowRight, confirmHideBounds.right, 2f)
                composeRule.onNodeWithText("Hide 2 items?").assertIsDisplayed()
                composeRule.onNodeWithText("Cancel").assertDoesNotExist()
                composeRule.onNodeWithTag("action_delete_cancel").assertDoesNotExist()

                composeRule.onNodeWithTag("action_hide_confirm").performClick()
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag("action_hide_confirm").fetchSemanticsNodes().isEmpty() &&
                        composeRule.onAllNodesWithText("first.txt").fetchSemanticsNodes().isEmpty() &&
                        composeRule.onAllNodesWithTag("selection_fab").fetchSemanticsNodes().isEmpty()
                }
                composeRule.mainClock.advanceTimeBy(4_500L)
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithText("Hidden 2 items").fetchSemanticsNodes().isEmpty() &&
                        composeRule.onAllNodesWithText("remove_me.txt").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithText("remove_me.txt").performTouchInput { longClick() }
                composeRule.waitUntil(timeoutMillis = 2_000) {
                    composeRule.onAllNodesWithTag("selection_fab").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("selection_fab").performClick()
                composeRule.waitUntil(timeoutMillis = 2_000) {
                    composeRule.onAllNodesWithTag("action_delete").fetchSemanticsNodes().isNotEmpty()
                }

                val deleteRowLeft = composeRule.onNodeWithTag("action_copy").fetchSemanticsNode().boundsInRoot.left
                val deleteRowRight = composeRule.onNodeWithTag("action_share_button").fetchSemanticsNode().boundsInRoot.right

                composeRule.onNodeWithTag("action_delete").performClick()
                composeRule.waitUntil(timeoutMillis = 2_000) {
                    composeRule.onAllNodesWithTag("action_delete_confirm").fetchSemanticsNodes().isNotEmpty()
                }
                val confirmDeleteBounds = composeRule.onNodeWithTag("action_delete_confirm")
                    .fetchSemanticsNode().boundsInRoot
                assertEquals(deleteRowLeft, confirmDeleteBounds.left, 2f)
                assertEquals(deleteRowRight, confirmDeleteBounds.right, 2f)
                composeRule.onNodeWithText("Delete this item?").assertIsDisplayed()
                composeRule.onNodeWithText("Cancel").assertDoesNotExist()
                composeRule.onNodeWithTag("action_delete_cancel").assertDoesNotExist()

                composeRule.onNodeWithTag("action_delete_confirm").performClick()
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    !deleteTarget.exists() &&
                        composeRule.onAllNodesWithText("remove_me.txt").fetchSemanticsNodes().isEmpty()
                }
                assertFalse(deleteTarget.exists())
            }
        } finally {
            runBlocking { RoverPreferences(app).clearHiddenItemsForStorage("internal") }
            workspace.deleteRecursively()
        }
    }

    @Test
    @Config(qualifiers = "w400dp-h840dp-port")
    fun archiveOperationShowsInOperationsIndicatorModalAndCreatesZip() {
        val app = ApplicationProvider.getApplicationContext<RoverApplication>()
        shadowOf(app).grantPermissions(
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        )
        val internal = StorageVolumeInfo(
            id = "internal",
            name = "Internal storage",
            kind = StorageKind.INTERNAL,
            rootPath = app.fileBrowserRepository.localEngine.getInternalRoot().absolutePath
        )
        val workspace = File(internal.rootPath, "ArchiveOpsTest_${System.currentTimeMillis()}").apply { mkdirs() }
        File(workspace, "chapter.txt").writeText("hello archive progress")

        try {
            // Verify an active archive operation surfaces in the header indicator and operations modal
            val syntheticWorkId = java.util.UUID.randomUUID()
            app.activeTransferTracker.register(
                ActiveTransferInfo(
                    id = syntheticWorkId.toString(),
                    workId = syntheticWorkId,
                    entries = listOf(
                        BrowserEntry(
                            id = "c1",
                            name = "chapter.txt",
                            path = File(workspace, "chapter.txt").absolutePath,
                            isDirectory = false,
                            sizeBytes = 22L,
                            createdAtMs = 1L,
                            lastModifiedMs = 1L,
                            lastAccessedMs = 1L,
                            mimeType = "text/plain",
                            extension = "txt",
                            storageId = internal.id,
                            storageKind = StorageKind.INTERNAL
                        )
                    ),
                    originStorage = internal,
                    originSubfolder = workspace.name,
                    destination = BrowserLocation.Directory(internal, workspace.name),
                    isMove = false,
                    archiveName = "PreviewBundle.zip"
                )
            )

            ActivityScenario.launch(MainActivity::class.java).use {
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag("home_transfer_progress_button").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("home_transfer_progress_button").performClick()
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag("transfers_modal_sheet").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("transfer_primary_text_$syntheticWorkId")
                    .assertTextEquals("PreviewBundle.zip")
                composeRule.onNodeWithTag("cancel_transfer_button_$syntheticWorkId").performClick()
                composeRule.waitUntil(timeoutMillis = 2_000) {
                    composeRule.onAllNodesWithTag("transfers_modal_sheet").fetchSemanticsNodes().isEmpty()
                }

                // Now trigger an actual ZIP archive via context menu -> creates chapter.zip through TransferWorker
                composeRule.onNodeWithTag("storage_card_internal").performClick()
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag("file_grid_view").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("file_grid_view").performScrollToNode(hasText(workspace.name))
                composeRule.onNodeWithText(workspace.name).performClick()

                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithText("chapter.txt").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithText("chapter.txt").performTouchInput { longClick() }
                composeRule.waitUntil(timeoutMillis = 2_000) {
                    composeRule.onAllNodesWithTag("selection_fab").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("selection_fab").performClick()
                composeRule.waitUntil(timeoutMillis = 2_000) {
                    composeRule.onAllNodesWithTag("action_compress").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("action_compress").performClick()
                composeRule.waitUntil(timeoutMillis = 2_000) {
                    composeRule.onAllNodesWithText("Compress").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithText("Compress").performClick()

                composeRule.waitUntil(timeoutMillis = 5_000) {
                    File(workspace, "chapter.zip").exists() &&
                        app.activeTransferTracker.transfers.value.isEmpty()
                }
                assertTrue(File(workspace, "chapter.zip").exists())
            }
        } finally {
            workspace.deleteRecursively()
        }
    }

    /**
     * AndroidX FileProvider compares canonical paths with `/` separators. That works on Android
     * and Linux, but Robolectric on Windows produces `\` paths, so every lookup fails with
     * "Failed to find configured root". Install a small pass-through strategy for Windows test
     * runs; Linux/CI still exercises the real FileProvider implementation.
     */
    private fun installWindowsFileProviderStrategy(context: Context) {
        if (!System.getProperty("os.name").orEmpty().startsWith("Windows", ignoreCase = true)) return
        val authority = "${context.packageName}.fileprovider"
        val strategyInterface = Class.forName("androidx.core.content.FileProvider\$PathStrategy")
        val strategy = java.lang.reflect.Proxy.newProxyInstance(
            strategyInterface.classLoader,
            arrayOf(strategyInterface)
        ) { proxy, method, args ->
            when (method.name) {
                "getUriForFile" -> {
                    val file = args!![0] as File
                    Uri.Builder()
                        .scheme("content")
                        .authority(authority)
                        .appendPath(file.name)
                        .build()
                }
                "getFileForUri" -> File(args!![0].toString())
                "equals" -> proxy === args?.firstOrNull()
                "hashCode" -> System.identityHashCode(proxy)
                "toString" -> "TestFileProviderPathStrategy"
                else -> null
            }
        }
        val cacheField = androidx.core.content.FileProvider::class.java
            .getDeclaredField("sCache")
            .apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val cache = cacheField.get(null) as MutableMap<String, Any>
        cache[authority] = strategy
    }

    @Test
    @Config(qualifiers = "w400dp-h840dp-port")
    fun contextMenuHidesFileFavoriteAndZipsDirectoryMixBeforeSharing() {
        val app = ApplicationProvider.getApplicationContext<RoverApplication>()
        installWindowsFileProviderStrategy(app)
        shadowOf(app).grantPermissions(
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        )
        val internalRoot = app.fileBrowserRepository.localEngine.getInternalRoot()
        val workspace = File(internalRoot, "ZipShareMenuTest_${System.currentTimeMillis()}").apply { mkdirs() }
        val nestedDir = File(workspace, "ProjectFolder").apply { mkdirs() }
        File(nestedDir, "inside.txt").writeText("inside folder")
        val topFile = File(workspace, "notes.txt").apply { writeText("top file") }

        try {
            // Verify repository prepareZipShareUri reports progress and writes a valid zip
            val updates = mutableListOf<Pair<Int, Int>>()
            val repoEntries = listOf(
                BrowserEntry(
                    id = "d1",
                    name = nestedDir.name,
                    path = nestedDir.absolutePath,
                    isDirectory = true,
                    sizeBytes = 0L,
                    createdAtMs = 1L,
                    lastModifiedMs = 1L,
                    lastAccessedMs = 1L,
                    mimeType = "vnd.android.document/directory",
                    extension = "",
                    storageId = "internal",
                    storageKind = StorageKind.INTERNAL
                ),
                BrowserEntry(
                    id = "f1",
                    name = topFile.name,
                    path = topFile.absolutePath,
                    isDirectory = false,
                    sizeBytes = topFile.length(),
                    createdAtMs = 1L,
                    lastModifiedMs = 1L,
                    lastAccessedMs = 1L,
                    mimeType = "text/plain",
                    extension = "txt",
                    storageId = "internal",
                    storageKind = StorageKind.INTERNAL
                )
            )
            val preparedUri = runBlocking {
                app.fileBrowserRepository.prepareZipShareUri(repoEntries) { completed, total ->
                    updates.add(completed to total)
                }.getOrThrow()
            }
            assertTrue(preparedUri.toString().endsWith(".zip"))
            assertTrue(updates.isNotEmpty())
            assertEquals(2 to 2, updates.last())

            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag("storage_card_internal").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("storage_card_internal").performClick()

                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag("file_grid_view").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("file_grid_view").performScrollToNode(hasText(workspace.name))
                composeRule.onNodeWithText(workspace.name).performClick()

                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithText("notes.txt").fetchSemanticsNodes().isNotEmpty()
                }

                // Single file: no favorite button in header or body; Row 1 large capsule is "Share"
                composeRule.onNodeWithText("notes.txt").performTouchInput { longClick() }
                composeRule.waitUntil(timeoutMillis = 2_000) {
                    composeRule.onAllNodesWithTag("selection_fab").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("selection_fab").performClick()
                composeRule.waitUntil(timeoutMillis = 2_000) {
                    composeRule.onAllNodesWithTag("action_share_button").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("action_toggle_favorite").assertDoesNotExist()
                composeRule.onNodeWithTag("action_share_button")
                    .assertIsDisplayed()
                    .assertTextContains("Share")

                // Dismiss context menu and add folder to selection (mix of folder + file)
                composeRule.onNodeWithTag("action_header_title").performTouchInput { swipeDown() }
                composeRule.waitUntil(timeoutMillis = 2_000) {
                    composeRule.onAllNodesWithTag("action_share_button").fetchSemanticsNodes().isEmpty()
                }
                composeRule.onNodeWithText("ProjectFolder").performClick()
                composeRule.onNodeWithTag("selection_fab").performClick()
                composeRule.waitUntil(timeoutMillis = 2_000) {
                    composeRule.onAllNodesWithTag("action_share_button").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("action_toggle_favorite").assertDoesNotExist()
                composeRule.onNodeWithTag("action_share_button")
                    .assertIsDisplayed()
                    .assertTextContains("Zip & share")

                composeRule.onNodeWithTag("action_share_button").performClick()
                composeRule.waitUntil(timeoutMillis = 5_000) {
                    var chooserLaunched = false
                    scenario.onActivity { activity ->
                        val started = shadowOf(activity).nextStartedActivity
                        if (started?.action == Intent.ACTION_CHOOSER) {
                            @Suppress("DEPRECATION")
                            val targetIntent = started.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                            chooserLaunched = targetIntent?.action == Intent.ACTION_SEND &&
                                targetIntent.type == "application/zip"
                        }
                    }
                    chooserLaunched
                }
            }
        } finally {
            workspace.deleteRecursively()
        }
    }

    @Test
    @Config(qualifiers = "w400dp-h840dp-port")
    fun zipAndShareProgressRendersDeterminateProgressDirectlyOnShareButton() {
        val app = ApplicationProvider.getApplicationContext<RoverApplication>()
        val folderEntry = BrowserEntry(
            id = "dir_progress",
            name = "DesignAssets",
            path = "/tmp/DesignAssets",
            isDirectory = true,
            sizeBytes = 0L,
            createdAtMs = 1L,
            lastModifiedMs = 1L,
            lastAccessedMs = 1L,
            mimeType = "vnd.android.document/directory",
            extension = "",
            storageId = "internal",
            storageKind = StorageKind.INTERNAL
        )
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    com.example.ui.theme.RoverTheme {
                        com.example.ui.components.SelectionActionsSheet(
                            selectedEntries = listOf(folderEntry),
                            thumbnailManager = app.thumbnailManager,
                            parentDirectoryName = "Internal",
                            isSingleFavorited = false,
                            areSelectedHidden = false,
                            zipAndShareProgress = com.example.ui.ZipAndShareProgress(completed = 1, total = 2),
                            onToggleFavorite = {},
                            onToggleHidden = {},
                            onShare = {},
                            onZipAndShare = {},
                            onCancelZipAndShare = {},
                            onRenameSingle = {},
                            onBatchRename = {},
                            onCompress = {},
                            onExtract = {},
                            onCopyTo = {},
                            onMoveTo = {},
                            onDeleteConfirm = {},
                            onDismiss = {}
                        )
                    }
                }
            }
            composeRule.waitUntil(timeoutMillis = 2_000) {
                composeRule.onAllNodesWithTag("zip_share_progress_indicator").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("action_share_button")
                .assertIsDisplayed()
            composeRule.onNodeWithText("Zipping 50%")
                .assertIsDisplayed()
            composeRule.onNodeWithTag("zip_share_progress_indicator")
                .assertIsDisplayed()
                .assert(
                    androidx.compose.ui.test.hasProgressBarRangeInfo(
                        androidx.compose.ui.semantics.ProgressBarRangeInfo(0.5f, 0f..1f)
                    )
                )
        }
    }

    @Test
    @Config(qualifiers = "w400dp-h840dp-port")
    fun imagesCategoryShowsGooglePhotosButtonWhenInstalledAndLaunchesFreeUpSpace() {
        val app = ApplicationProvider.getApplicationContext<RoverApplication>()
        shadowOf(app).grantPermissions(
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        )
        val shadowPm = shadowOf(app.packageManager)
        val photosPkg = com.example.ui.screens.GOOGLE_PHOTOS_PACKAGE

        // First launch without Google Photos installed -> button must not appear
        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitUntil(timeoutMillis = 3_000) {
                composeRule.onAllNodesWithTag("shortcut_card_images").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("shortcut_card_images").performClick()
            composeRule.waitUntil(timeoutMillis = 3_000) {
                composeRule.onAllNodesWithTag("view_sort_button").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("images_google_photos_button").assertDoesNotExist()
        }

        // Register Google Photos package & free-up-space deep link handler
        val pkgInfo = PackageInfo().apply {
            packageName = photosPkg
            applicationInfo = ApplicationInfo().apply {
                packageName = photosPkg
                enabled = true
            }
        }
        shadowPm.installPackage(pkgInfo)
        val photosComponent = ComponentName(
            photosPkg,
            "com.google.android.apps.photos.home.entrypoint.deeplink.HomeDeepLinkActivity"
        )
        shadowPm.addActivityIfNotPresent(photosComponent)
        val deepLinkFilter = IntentFilter(Intent.ACTION_VIEW).apply {
            addCategory(Intent.CATEGORY_DEFAULT)
            addCategory(Intent.CATEGORY_BROWSABLE)
            addDataScheme("https")
            addDataAuthority("photos.google.com", null)
            addDataPath("/link/freeupspace", android.os.PatternMatcher.PATTERN_LITERAL)
        }
        shadowPm.addIntentFilterForActivity(photosComponent, deepLinkFilter)

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            composeRule.waitUntil(timeoutMillis = 3_000) {
                composeRule.onAllNodesWithTag("shortcut_card_images").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("shortcut_card_images").performClick()
            composeRule.waitUntil(timeoutMillis = 3_000) {
                composeRule.onAllNodesWithTag("images_google_photos_button").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("images_google_photos_button").assertIsDisplayed()
            composeRule.onNodeWithTag("images_google_photos_button").performClick()
            composeRule.waitForIdle()

            scenario.onActivity { activity ->
                val startedIntent = shadowOf(activity).nextStartedActivity
                assertNotNull(startedIntent)
                assertEquals(Intent.ACTION_VIEW, startedIntent.action)
                assertEquals(photosPkg, startedIntent.`package`)
                assertEquals(
                    com.example.ui.screens.GOOGLE_PHOTOS_FREE_UP_SPACE_URI,
                    startedIntent.dataString
                )
            }
        }
    }

    @Test
    fun globalSearchHandlesDuplicateIdsAndFailingStoragesWithoutCrashing() {
        val app = ApplicationProvider.getApplicationContext<RoverApplication>()
        val tempRoot = File(app.cacheDir, "search_fail_test_${System.currentTimeMillis()}").apply { mkdirs() }
        val testFolder = File(tempRoot, "rover_search_test").apply { mkdirs() }
        File(testFolder, "quarterly_search_match.txt").writeText("hello search")

        try {
            val localEngine = LocalStorageEngine(app, internalRootOverride = tempRoot)
            val repo = FileBrowserRepository(app, app.repository, localEngine)
            val storages = listOf(
                StorageVolumeInfo(
                    id = "internal",
                    name = "Internal storage",
                    kind = StorageKind.INTERNAL,
                    rootPath = tempRoot.absolutePath
                ),
                StorageVolumeInfo(
                    id = "saf_broken",
                    name = "Broken SAF",
                    kind = StorageKind.SAF_TREE,
                    rootPath = "",
                    treeUri = "not://a-valid-tree"
                ),
                StorageVolumeInfo(
                    id = "remote:missing",
                    name = "Missing Remote",
                    kind = StorageKind.REMOTE,
                    rootPath = "missing:",
                    remoteId = "missing"
                )
            )
            val groups = runBlocking {
                repo.globalSearch(
                    query = "quarterly_search_match",
                    storages = storages,
                    sortConfig = SortConfig()
                )
            }
            assertTrue(groups.any { g -> g.entries.any { it.name == "quarterly_search_match.txt" } })
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    @Config(qualifiers = "w400dp-h840dp-port")
    fun floatingSelectionToolbarExposesQuickActionsAndProviderFiltersWork() {
        val app = ApplicationProvider.getApplicationContext<RoverApplication>()
        shadowOf(app).grantPermissions(
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        )
        val internalRoot = app.fileBrowserRepository.localEngine.getInternalRoot()
        val workspace = File(internalRoot, "ToolbarTest_${System.currentTimeMillis()}").apply { mkdirs() }
        val doc = File(workspace, "notes.txt").apply { writeText("hello") }

        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag("storage_card_internal").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("edit_remotes_button").performClick()
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag("provider_category_filters").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("provider_filter_all").assertIsDisplayed()
                composeRule.onNodeWithTag("provider_filter_object_storage").performClick()
                composeRule.waitForIdle()
                composeRule.onAllNodesWithTag("provider_card_dropbox").fetchSemanticsNodes().let { nodes ->
                    assertTrue(nodes.isEmpty())
                }
                composeRule.onNodeWithTag("provider_filter_all").performClick()
                composeRule.waitForIdle()
                composeRule.onNodeWithTag("close_remotes_sheet_button").performClick()
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag("storages_sheet_title").fetchSemanticsNodes().isEmpty()
                }

                composeRule.onNodeWithTag("storage_card_internal").performClick()
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag("file_grid_view").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("file_grid_view").performScrollToNode(hasText(workspace.name))
                composeRule.onNodeWithText(workspace.name).performClick()
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithText(doc.name).fetchSemanticsNodes().isNotEmpty()
                }

                composeRule.onNodeWithText(doc.name).performTouchInput { longClick() }
                composeRule.waitUntil(timeoutMillis = 2_000) {
                    composeRule.onAllNodesWithTag("toolbar_copy_button").fetchSemanticsNodes().isNotEmpty()
                }
                val copyBounds = composeRule.onNodeWithTag("toolbar_copy_button").getBoundsInRoot()
                val moveBounds = composeRule.onNodeWithTag("toolbar_move_button").getBoundsInRoot()
                val shareBounds = composeRule.onNodeWithTag("toolbar_share_button").getBoundsInRoot()
                val moreBounds = composeRule.onNodeWithTag("selection_fab").getBoundsInRoot()
                assertTrue(copyBounds.right <= moveBounds.left)
                assertTrue(moveBounds.right <= shareBounds.left)
                assertTrue(shareBounds.right <= moreBounds.left)

                composeRule.onNodeWithTag("toolbar_copy_button").performClick()
                composeRule.waitUntil(timeoutMillis = 2_000) {
                    composeRule.onAllNodesWithText("Copy here").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithText("Copy here").assertIsDisplayed()
            }
        } finally {
            workspace.deleteRecursively()
        }
    }

    @Test
    @Config(qualifiers = "w400dp-h840dp-port")
    fun pillHeaderShowsDirectoryTitleAndScopedNestedSearchWhileHomeSearchesGlobally() {
        val app = ApplicationProvider.getApplicationContext<RoverApplication>()
        shadowOf(app).grantPermissions(
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        )
        val internalRoot = app.fileBrowserRepository.localEngine.getInternalRoot()
        val workspace = File(internalRoot, "ScopedPill_${System.currentTimeMillis()}").apply { mkdirs() }
        val scopedAlpha = File(workspace, "ScopedAlpha").apply { mkdirs() }
        val nestedSub = File(scopedAlpha, "SubFolder").apply { mkdirs() }
        val outsideBeta = File(workspace, "OutsideBeta").apply { mkdirs() }
        File(scopedAlpha, "scoped_match_root.txt").writeText("root")
        File(nestedSub, "scoped_match_nested.txt").writeText("nested")
        File(outsideBeta, "scoped_match_outside.txt").writeText("outside")

        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag("storage_card_internal").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("home_search_icon_button").assertIsDisplayed()
                composeRule.onNodeWithTag("files_header_title").assertDoesNotExist()
                composeRule.onNodeWithTag("home_search_button")
                    .assertIsDisplayed()
                    .assertTextContains("Search files")

                // Open Internal storage -> header pill shows directory name and contextual controls
                composeRule.onNodeWithTag("storage_card_internal").performClick()
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag("location_search_button").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("location_search_button")
                    .assertIsDisplayed()
                    .assertTextEquals("Internal storage")
                composeRule.onNodeWithTag("drawer_menu_button").assertIsDisplayed()
                composeRule.onNodeWithTag("view_sort_button").assertIsDisplayed()

                // Navigate into ScopedAlpha
                composeRule.onNodeWithTag("file_grid_view").performScrollToNode(hasText(workspace.name))
                composeRule.onNodeWithText(workspace.name).performClick()
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithText("ScopedAlpha").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithText("ScopedAlpha").performClick()
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithText("scoped_match_root.txt").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("location_search_button")
                    .assertIsDisplayed()
                    .assertTextEquals("ScopedAlpha")

                // Selection incorporates select_all_button & clear_selection_button into the pill header
                composeRule.onNodeWithText("scoped_match_root.txt").performTouchInput { longClick() }
                composeRule.waitUntil(timeoutMillis = 2_000) {
                    composeRule.onAllNodesWithTag("select_all_button").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("select_all_button").assertIsDisplayed()
                composeRule.onNodeWithTag("clear_selection_button").assertIsDisplayed()
                composeRule.onNodeWithTag("drawer_menu_button").assertIsDisplayed()
                composeRule.onNodeWithTag("clear_selection_button").performClick()
                composeRule.waitUntil(timeoutMillis = 2_000) {
                    composeRule.onAllNodesWithTag("location_search_button").fetchSemanticsNodes().isNotEmpty()
                }

                // Tapping directory title enables search scoped to ScopedAlpha and nested folders
                composeRule.onNodeWithTag("location_search_button").performClick()
                composeRule.waitUntil(timeoutMillis = 2_000) {
                    composeRule.onAllNodesWithTag("global_search_input").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("global_search_input").performTextInput("scoped_match")
                composeRule.waitUntil(timeoutMillis = 4_000) {
                    composeRule.onAllNodesWithText("scoped_match_nested.txt").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithText("scoped_match_root.txt").assertIsDisplayed()
                composeRule.onNodeWithText("scoped_match_nested.txt").assertIsDisplayed()
                composeRule.onAllNodesWithText("scoped_match_outside.txt").fetchSemanticsNodes().let { nodes ->
                    assertTrue("Scoped search must exclude sibling directory outside ScopedAlpha", nodes.isEmpty())
                }

                // Closing scoped search returns to ScopedAlpha; sidebar keeps Home button and returning Home searches globally
                composeRule.onNodeWithTag("close_search_button").performClick()
                composeRule.waitUntil(timeoutMillis = 2_000) {
                    composeRule.onAllNodesWithTag("location_search_button").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("drawer_menu_button").performClick()
                composeRule.waitUntil(timeoutMillis = 2_000) {
                    composeRule.onAllNodesWithTag("drawer_files_header_title").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("drawer_files_header_title").performClick()
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag("home_search_icon_button").fetchSemanticsNodes().isNotEmpty() &&
                        composeRule.onAllNodesWithTag("drawer_files_header_title").fetchSemanticsNodes().let { nodes ->
                            nodes.isEmpty() || nodes.first().boundsInRoot.right <= 0f
                        }
                }

                composeRule.onNodeWithTag("home_search_icon_button").performClick()
                composeRule.waitUntil(timeoutMillis = 2_000) {
                    composeRule.onAllNodesWithTag("global_search_input").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("global_search_input").performTextInput("scoped_match")
                composeRule.waitUntil(timeoutMillis = 5_000) {
                    composeRule.onAllNodesWithText("scoped_match_outside.txt").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithText("scoped_match_root.txt").assertIsDisplayed()
                composeRule.onNodeWithText("scoped_match_nested.txt").assertIsDisplayed()
                composeRule.onNodeWithText("scoped_match_outside.txt").assertIsDisplayed()
            }
        } finally {
            workspace.deleteRecursively()
        }
    }

    @Test
    fun repositoryScopedSearchRestrictsToDirectoryAndNestedSubfolders(): Unit = runBlocking {
        val app = ApplicationProvider.getApplicationContext<RoverApplication>()
        val repo = app.fileBrowserRepository
        val internalRoot = repo.localEngine.getInternalRoot()
        val workspace = File(internalRoot, "RepoScope_${System.currentTimeMillis()}").apply { mkdirs() }
        val branchA = File(workspace, "BranchA").apply { mkdirs() }
        val deepA = File(branchA, "Deep/Inner").apply { mkdirs() }
        val branchB = File(workspace, "BranchB").apply { mkdirs() }
        File(branchA, "budget_a.txt").writeText("a")
        File(deepA, "budget_deep.txt").writeText("deep")
        File(branchB, "budget_b.txt").writeText("b")

        try {
            val internal = repo.listStorages(emptyList()).first { it.kind == StorageKind.INTERNAL }
            val branchARel = branchA.relativeTo(internalRoot).path.replace(File.separatorChar, '/')
            val scoped = repo.searchInLocation(
                query = "budget",
                location = BrowserLocation.Directory(internal, branchARel),
                storages = listOf(internal),
                sortConfig = SortConfig()
            )
            val scopedNames = scoped.flatMap { grp -> grp.entries.map { it.name } }.toSet()
            assertEquals(setOf("budget_a.txt", "budget_deep.txt"), scopedNames)

            val global = repo.searchInLocation(
                query = "budget",
                location = BrowserLocation.Home,
                storages = listOf(internal),
                sortConfig = SortConfig()
            )
            val globalNames = global.flatMap { grp -> grp.entries.map { it.name } }.toSet()
            assertTrue(globalNames.containsAll(setOf("budget_a.txt", "budget_deep.txt", "budget_b.txt")))
        } finally {
            workspace.deleteRecursively()
        }
    }

    @Test
    fun imageViewerShowsContextualWallpaperButtonAndAppliesWallpaper() {
        val app = ApplicationProvider.getApplicationContext<RoverApplication>()
        shadowOf(app).grantPermissions(
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        )
        val internalRoot = app.fileBrowserRepository.localEngine.getInternalRoot()
        val folder = File(internalRoot, "RoverWallpaperUi_${System.currentTimeMillis()}").apply { mkdirs() }
        File(folder, "alpha_note.txt").writeText("Just a text note")
        val imageFile = File(folder, "beta_photo.png")
        val sampleBmp = Bitmap.createBitmap(48, 64, Bitmap.Config.ARGB_8888).apply {
            eraseColor(android.graphics.Color.CYAN)
        }
        imageFile.outputStream().use { out ->
            sampleBmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }

        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag("storage_card_internal").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("storage_card_internal").performClick()

                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag("file_grid_view").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("file_grid_view")
                    .performScrollToNode(hasText(folder.name))
                composeRule.onNodeWithText(folder.name).performClick()

                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithText("alpha_note.txt").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithText("alpha_note.txt").performClick()

                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag("viewer_text_surface").fetchSemanticsNodes().isNotEmpty()
                }
                // Wallpaper button is hidden when previewing non-image files
                composeRule.onNodeWithTag("viewer_wallpaper_button").assertDoesNotExist()

                composeRule.onNodeWithTag("viewer_next_button").performClick()
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag("viewer_image_surface").fetchSemanticsNodes().isNotEmpty() &&
                        composeRule.onAllNodesWithTag("viewer_bottom_bar").fetchSemanticsNodes().isNotEmpty() &&
                        composeRule.onAllNodesWithTag("viewer_wallpaper_button").fetchSemanticsNodes().isNotEmpty()
                }
                val dialogBounds = composeRule.onNodeWithTag("file_viewer_dialog").getBoundsInRoot()
                val imageBounds = composeRule.onNodeWithTag("viewer_image_surface").getBoundsInRoot()
                val bottomBarBounds = composeRule.onNodeWithTag("viewer_bottom_bar").getBoundsInRoot()
                val closeBounds = composeRule.onNodeWithTag("viewer_close_button").getBoundsInRoot()
                val shareBounds = composeRule.onNodeWithTag("viewer_share_button").getBoundsInRoot()
                assertEquals(dialogBounds.left.value, bottomBarBounds.left.value, 0.5f)
                assertEquals(dialogBounds.right.value, bottomBarBounds.right.value, 0.5f)
                assertEquals(dialogBounds.bottom.value, bottomBarBounds.bottom.value, 0.5f)
                assertTrue(imageBounds.bottom <= bottomBarBounds.top)
                assertTrue(closeBounds.top >= bottomBarBounds.top && closeBounds.bottom <= bottomBarBounds.bottom)
                assertTrue(shareBounds.top >= bottomBarBounds.top && shareBounds.bottom <= bottomBarBounds.bottom)
                composeRule.onNodeWithTag("viewer_wallpaper_button").assertIsDisplayed()
                composeRule.onNodeWithTag("viewer_wallpaper_button").performClick()

                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag("wallpaper_target_dialog").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("viewer_wallpaper_home_button").assertIsDisplayed()
                composeRule.onNodeWithTag("viewer_wallpaper_lock_button").assertIsDisplayed()
                composeRule.onNodeWithTag("viewer_wallpaper_both_button").assertIsDisplayed()
                composeRule.onNodeWithTag("viewer_wallpaper_both_button").performClick()

                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag("wallpaper_target_dialog").fetchSemanticsNodes().isEmpty() &&
                        composeRule.onAllNodesWithText("Wallpaper updated").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithText("Wallpaper updated").assertIsDisplayed()

                val wmShadow = shadowOf(WallpaperManager.getInstance(app))
                val systemBmp = wmShadow.getBitmap(WallpaperManager.FLAG_SYSTEM)!!
                val lockBmp = wmShadow.getBitmap(WallpaperManager.FLAG_LOCK)!!
                assertEquals(48, systemBmp.width)
                assertEquals(64, systemBmp.height)
                assertEquals(48, lockBmp.width)
            }
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun fileViewerRepositorySetAsWallpaperSupportsHomeLockAndBothTargets(): Unit = runBlocking {
        val app = ApplicationProvider.getApplicationContext<RoverApplication>()
        val folder = File(app.cacheDir, "wallpaper_repo_${System.currentTimeMillis()}").apply { mkdirs() }
        val photo = File(folder, "scenic.png")
        val bmp = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888).apply {
            eraseColor(android.graphics.Color.MAGENTA)
        }
        photo.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }

        try {
            val now = photo.lastModified()
            val entry = BrowserEntry(
                id = "wallpaper_entry_1",
                name = "scenic.png",
                path = photo.absolutePath,
                isDirectory = false,
                sizeBytes = photo.length(),
                createdAtMs = now,
                lastModifiedMs = now,
                lastAccessedMs = now,
                mimeType = "image/png",
                extension = "png",
                storageId = "internal",
                storageKind = StorageKind.INTERNAL
            )

            val viewerRepo = app.fileViewerRepository
            val wmShadow = shadowOf(WallpaperManager.getInstance(app))

            val homeRes = viewerRepo.setAsWallpaper(entry, com.example.viewer.WallpaperTarget.HOME)
            assertTrue(homeRes.isSuccess)
            val homeBmp = wmShadow.getBitmap(WallpaperManager.FLAG_SYSTEM)!!
            assertEquals(32, homeBmp.width)

            val lockRes = viewerRepo.setAsWallpaper(entry, com.example.viewer.WallpaperTarget.LOCK)
            assertTrue(lockRes.isSuccess)
            val lockBmp = wmShadow.getBitmap(WallpaperManager.FLAG_LOCK)!!
            assertEquals(32, lockBmp.width)

            val bothRes = viewerRepo.setAsWallpaper(entry, com.example.viewer.WallpaperTarget.BOTH)
            assertTrue(bothRes.isSuccess)
            assertNotNull(wmShadow.getBitmap(WallpaperManager.FLAG_SYSTEM))
            assertNotNull(wmShadow.getBitmap(WallpaperManager.FLAG_LOCK))
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun thumbnailManagerCachesLocallyAcrossAllProvidersAndPrefetchesDirectory(): Unit = runBlocking {
        val app = ApplicationProvider.getApplicationContext<RoverApplication>()
        val tempRoot = File(app.cacheDir, "thumb_providers_${System.currentTimeMillis()}").apply { mkdirs() }
        val thumbManager = app.thumbnailManager
        thumbManager.cacheDirectory().deleteRecursively()
        thumbManager.clearMemoryCacheForTesting()

        fun pngBytes(color: Int): ByteArray {
            val bmp = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
            val out = java.io.ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
            bmp.recycle()
            return out.toByteArray()
        }

        val internalFile = File(tempRoot, "internal_photo.png").apply { writeBytes(pngBytes(android.graphics.Color.RED)) }
        val externalFile = File(tempRoot, "sd_photo.png").apply { writeBytes(pngBytes(android.graphics.Color.BLUE)) }
        val safFile = File(tempRoot, "saf_photo.png").apply { writeBytes(pngBytes(android.graphics.Color.GREEN)) }
        val remotePng = pngBytes(android.graphics.Color.YELLOW)

        val server = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        val running = java.util.concurrent.atomic.AtomicBoolean(true)
        val remoteHits = java.util.concurrent.atomic.AtomicInteger(0)
        val serverThread = Thread {
            while (running.get()) {
                val sock = runCatching { server.accept() }.getOrNull() ?: break
                runCatching {
                    sock.use { s ->
                        val reader = s.getInputStream().bufferedReader(Charsets.ISO_8859_1)
                        val requestLine = reader.readLine() ?: return@use
                        while (true) {
                            val line = reader.readLine() ?: break
                            if (line.isEmpty()) break
                        }
                        val out = s.getOutputStream()
                        when {
                            requestLine.startsWith("PROPFIND ") -> {
                                val xml = """<?xml version="1.0" encoding="utf-8"?><D:multistatus xmlns:D="DAV:"><D:response><D:href>/dav/</D:href><D:propstat><D:prop><D:resourcetype><D:collection/></D:resourcetype></D:prop><D:status>HTTP/1.1 200 OK</D:status></D:propstat></D:response></D:multistatus>"""
                                val body = xml.toByteArray(Charsets.UTF_8)
                                out.write("HTTP/1.1 207 Multi-Status\r\nContent-Type: application/xml\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
                                out.write(body)
                            }
                            requestLine.startsWith("GET /dav/cloud_photo.png") -> {
                                remoteHits.incrementAndGet()
                                out.write("HTTP/1.1 200 OK\r\nContent-Type: image/png\r\nContent-Length: ${remotePng.size}\r\nConnection: close\r\n\r\n".toByteArray())
                                out.write(remotePng)
                            }
                            else -> {
                                out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                            }
                        }
                        out.flush()
                    }
                }
            }
        }.apply { isDaemon = true; start() }

        val safAuthority = "com.example.test.saf.thumbs"
        val safProviderInfo = ProviderInfo().apply {
            authority = safAuthority
            exported = true
        }
        val testSafProvider = object : android.content.ContentProvider() {
            override fun onCreate(): Boolean = true
            override fun query(
                uri: android.net.Uri,
                projection: Array<out String>?,
                selection: String?,
                selectionArgs: Array<out String>?,
                sortOrder: String?
            ): android.database.Cursor? = null
            override fun getType(uri: android.net.Uri): String = "image/png"
            override fun insert(uri: android.net.Uri, values: android.content.ContentValues?): android.net.Uri? = null
            override fun delete(uri: android.net.Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
            override fun update(
                uri: android.net.Uri,
                values: android.content.ContentValues?,
                selection: String?,
                selectionArgs: Array<out String>?
            ): Int = 0
            override fun openFile(uri: android.net.Uri, mode: String): android.os.ParcelFileDescriptor =
                android.os.ParcelFileDescriptor.open(safFile, android.os.ParcelFileDescriptor.MODE_READ_ONLY)
        }
        testSafProvider.attachInfo(app, safProviderInfo)
        org.robolectric.shadows.ShadowContentResolver.registerProviderInternal(safAuthority, testSafProvider)

        var mountedRemoteId: String? = null
        try {
            assertTrue(thumbManager.cacheDirectory().canonicalPath.startsWith(app.filesDir.canonicalPath))

            val internalEntry = BrowserEntry(
                id = internalFile.absolutePath,
                name = internalFile.name,
                path = internalFile.absolutePath,
                isDirectory = false,
                sizeBytes = internalFile.length(),
                createdAtMs = 1000L,
                lastModifiedMs = 1000L,
                lastAccessedMs = 1000L,
                mimeType = "image/png",
                extension = "png",
                storageId = "internal",
                storageKind = StorageKind.INTERNAL
            )
            val externalEntry = BrowserEntry(
                id = externalFile.absolutePath,
                name = externalFile.name,
                path = externalFile.absolutePath,
                isDirectory = false,
                sizeBytes = externalFile.length(),
                createdAtMs = 2000L,
                lastModifiedMs = 2000L,
                lastAccessedMs = 2000L,
                mimeType = "image/png",
                extension = "png",
                storageId = "external:sd1",
                storageKind = StorageKind.EXTERNAL
            )
            val safEntry = BrowserEntry(
                id = "saf::doc_saf_1",
                name = "saf_photo.png",
                path = "doc_saf_1",
                isDirectory = false,
                sizeBytes = safFile.length(),
                createdAtMs = 0L,
                lastModifiedMs = 0L,
                lastAccessedMs = 0L,
                mimeType = "image/png",
                extension = "png",
                storageId = com.example.files.SafDriveBridge.DRIVE_SAF_STORAGE_ID,
                storageKind = StorageKind.SAF_TREE,
                treeUri = "content://$safAuthority/tree/root"
            )

            val webdavProvider = RcloneProviderCatalog.findById("webdav")!!
            val mounted = app.repository.mountNewRemote(
                provider = webdavProvider,
                volumeName = "ThumbDav_${System.currentTimeMillis()}",
                accountLabel = "tester",
                configFields = mapOf("url" to "http://127.0.0.1:${server.localPort}/dav")
            ).getOrThrow()
            mountedRemoteId = mounted.id

            val remoteEntry = BrowserEntry(
                id = "${mounted.id}:cloud_photo.png",
                name = "cloud_photo.png",
                path = "cloud_photo.png",
                isDirectory = false,
                sizeBytes = remotePng.size.toLong(),
                createdAtMs = 5000L,
                lastModifiedMs = 5000L,
                lastAccessedMs = 5000L,
                mimeType = "image/png",
                extension = "png",
                storageId = "remote:${mounted.id}",
                storageKind = StorageKind.REMOTE,
                remoteId = mounted.id
            )

            assertNotNull(thumbManager.loadThumbnail(internalEntry))
            assertNotNull(thumbManager.loadThumbnail(externalEntry))
            assertNotNull(thumbManager.loadThumbnail(safEntry))
            assertNotNull(thumbManager.loadThumbnail(remoteEntry))
            assertEquals(1, remoteHits.get())

            assertTrue(thumbManager.isDiskCached(internalEntry))
            assertTrue(thumbManager.isDiskCached(externalEntry))
            assertTrue(thumbManager.isDiskCached(safEntry))
            assertTrue(thumbManager.isDiskCached(remoteEntry))

            // Delete original sources & clear memory cache: new manager instance must load from persistent filesDir cache
            internalFile.delete()
            externalFile.delete()
            safFile.delete()
            app.repository.rcloneEngine.getLocalMountDir(mounted.id).deleteRecursively()
            thumbManager.clearMemoryCacheForTesting()

            val freshManager = com.example.files.ThumbnailManager(app, app.repository)
            assertNotNull(freshManager.loadThumbnail(internalEntry))
            assertNotNull(freshManager.loadThumbnail(externalEntry))
            assertNotNull(freshManager.loadThumbnail(safEntry))
            assertNotNull(freshManager.loadThumbnail(remoteEntry))
            assertEquals(1, remoteHits.get())

            // Directory prefetch populates disk cache for image entries and skips directories
            val batchA = File(tempRoot, "batch_a.png").apply { writeBytes(pngBytes(android.graphics.Color.CYAN)) }
            val batchB = File(tempRoot, "batch_b.png").apply { writeBytes(pngBytes(android.graphics.Color.MAGENTA)) }
            val folderEntry = BrowserEntry(
                id = File(tempRoot, "sub").apply { mkdirs() }.absolutePath,
                name = "sub",
                path = File(tempRoot, "sub").absolutePath,
                isDirectory = true,
                sizeBytes = 0L,
                createdAtMs = 1L,
                lastModifiedMs = 1L,
                lastAccessedMs = 1L,
                mimeType = DocumentsContract.Document.MIME_TYPE_DIR,
                extension = "",
                storageId = "internal",
                storageKind = StorageKind.INTERNAL
            )
            val entryA = internalEntry.copy(id = batchA.absolutePath, name = batchA.name, path = batchA.absolutePath, sizeBytes = batchA.length())
            val entryB = internalEntry.copy(id = batchB.absolutePath, name = batchB.name, path = batchB.absolutePath, sizeBytes = batchB.length())

            freshManager.prefetchThumbnails(listOf(folderEntry, entryA, entryB))
            assertFalse(freshManager.isDiskCached(folderEntry))
            assertTrue(freshManager.isDiskCached(entryA))
            assertTrue(freshManager.isDiskCached(entryB))
        } finally {
            running.set(false)
            runCatching { server.close() }
            serverThread.join(1000)
            mountedRemoteId?.let { id -> runCatching { app.repository.unmountAndDeleteRemote(id) } }
            thumbManager.cacheDirectory().deleteRecursively()
            tempRoot.deleteRecursively()
        }
    }

    @Test
    @Config(qualifiers = "w400dp-h840dp-port")
    fun trashCategoryIsDisabledByDefaultInFavoritesAndShowsFoldersAndFilesFromTrashDirectories() {
        assertFalse(ShortcutType.TRASH in ShortcutType.DEFAULT_SHORTCUTS)

        val app = ApplicationProvider.getApplicationContext<RoverApplication>()
        shadowOf(app).grantPermissions(
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        )

        // 1. Unit verification across common Android/desktop file manager trash conventions
        val isolatedRoot = File(app.cacheDir, "trash_engine_${System.currentTimeMillis()}").apply { mkdirs() }
        try {
            val googleTrash = File(isolatedRoot, ".FilesByGoogleTrash").apply { mkdirs() }
            val googleTrashFolder = File(googleTrash, "Old Album").apply { mkdirs() }
            File(googleTrashFolder, "inside_album.txt").writeText("inside")
            File(googleTrash, "deleted_receipt.pdf").writeText("pdf")
            File(googleTrash, ".nomedia").writeText("")

            val freedesktopFiles = File(isolatedRoot, ".Trash-1000/files").apply { mkdirs() }
            val freedesktopInfo = File(isolatedRoot, ".Trash-1000/info").apply { mkdirs() }
            File(freedesktopFiles, "linux_notes.txt").writeText("notes")
            File(freedesktopInfo, "linux_notes.txt.trashinfo").writeText("[Trash Info]")

            val solidTrash = File(isolatedRoot, ".recycle_bin").apply { mkdirs() }
            File(solidTrash, "Solid Trashed Folder").mkdirs()

            val esTrash = File(isolatedRoot, ".estrongs/recycle").apply { mkdirs() }
            File(esTrash, "es_video.mp4").writeText("vid")

            val googleNbuTrash = File(isolatedRoot, "Android/data/com.google.android.apps.nbu.files/files/Trash").apply { mkdirs() }
            File(googleNbuTrash, "nbu_doc.txt").writeText("nbu")

            val engine = LocalStorageEngine(app, internalRootOverride = isolatedRoot)
            val trashEntries = engine.scanCategoryInternal(ShortcutType.TRASH)
            val names = trashEntries.map { it.name }.toSet()

            assertTrue(names.contains("Old Album"))
            assertTrue(names.contains("deleted_receipt.pdf"))
            assertTrue(names.contains("linux_notes.txt"))
            assertTrue(names.contains("Solid Trashed Folder"))
            assertTrue(names.contains("es_video.mp4"))
            assertTrue(names.contains("nbu_doc.txt"))
            assertFalse(names.contains(".nomedia"))
            assertFalse(names.contains("linux_notes.txt.trashinfo"))
            assertTrue(trashEntries.first { it.name == "Old Album" }.isDirectory)
            assertTrue(trashEntries.first { it.name == "Solid Trashed Folder" }.isDirectory)
        } finally {
            isolatedRoot.deleteRecursively()
        }

        // 2. End-to-end UI verification: disabled by default in Favorites, enable via customize sheet, browse folders & files
        val internalRoot = app.fileBrowserRepository.localEngine.getInternalRoot()
        val ts = System.currentTimeMillis()
        val realGoogleTrash = File(internalRoot, ".FilesByGoogleTrash")
        val hadGoogleTrash = realGoogleTrash.exists()
        realGoogleTrash.mkdirs()
        val trashedFolder = File(realGoogleTrash, "TrashedTrip_$ts").apply { mkdirs() }
        File(trashedFolder, "nested_ticket.txt").writeText("ticket")
        val trashedFile = File(realGoogleTrash, "trashed_note_$ts.txt").apply { writeText("deleted note") }
        val prefs = RoverPreferences(app)

        try {
            runBlocking { prefs.setHomeShortcuts(ShortcutType.DEFAULT_SHORTCUTS) }
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag("files_home_view").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("shortcut_card_trash").assertDoesNotExist()

                composeRule.onNodeWithTag("customize_shortcuts_button").performClick()
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag("customize_shortcut_trash").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("customize_shortcut_trash").performScrollTo().performClick()
                composeRule.waitForIdle()
                scenario.onActivity { EspressoCompat.pressBack(it) }

                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithTag("shortcut_card_trash").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithTag("shortcut_card_trash").assertIsDisplayed().performClick()

                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithText(trashedFolder.name).fetchSemanticsNodes().isNotEmpty() &&
                        composeRule.onAllNodesWithText(trashedFile.name).fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithText(trashedFolder.name).assertIsDisplayed()
                composeRule.onNodeWithText(trashedFile.name).assertIsDisplayed()

                composeRule.onNodeWithText(trashedFolder.name).performClick()
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    composeRule.onAllNodesWithText("nested_ticket.txt").fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithText("nested_ticket.txt").assertIsDisplayed()
            }
        } finally {
            runBlocking { prefs.setHomeShortcuts(ShortcutType.DEFAULT_SHORTCUTS) }
            trashedFolder.deleteRecursively()
            trashedFile.delete()
            if (!hadGoogleTrash && realGoogleTrash.listFiles().isNullOrEmpty()) {
                realGoogleTrash.delete()
            }
        }
    }
}

private object EspressoCompat {
    fun pressBack(activity: MainActivity) {
        activity.onBackPressedDispatcher.onBackPressed()
    }
}
