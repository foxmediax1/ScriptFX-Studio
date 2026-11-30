package net.foxmediax.app.project

import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ProjectVersionRetentionSettingsStoreTest {

    private val temporaryDirectories = mutableListOf<File>()

    private fun createTempDirectory(name: String): File {
        val directory = Files.createTempDirectory(name).toFile()
        temporaryDirectories += directory
        return directory
    }

    private fun createSettingsFile(root: File): File {
        return File(
            File(root, "settings"),
            "project-version-retention.json"
        )
    }

    private fun createStore(root: File): ProjectVersionRetentionSettingsStore {
        return ProjectVersionRetentionSettingsStore(
            settingsFile = createSettingsFile(root)
        )
    }

    @AfterTest
    fun cleanup() {
        temporaryDirectories.forEach {
            it.deleteRecursively()
        }

        temporaryDirectories.clear()
    }

    // =====================================================
    // DEFAULT SETTINGS
    // =====================================================

    @Test
    fun `missing settings file returns defaults without creating files`() {
        val root = createTempDirectory(
            "scriptfx-retention-settings-defaults"
        )

        val settingsFile = createSettingsFile(root)
        val store = createStore(root)

        val settings = store.load()

        assertEquals(
            ProjectVersionRetentionSettingsStore.Settings(),
            settings
        )

        assertFalse(settingsFile.exists())
        assertFalse(settingsFile.parentFile.exists())

        assertEquals(
            ProjectVersionRetentionService.DEFAULT_POLICY,
            settings.toPolicy()
        )
    }

    // =====================================================
    // SAVE AND RELOAD
    // =====================================================

    @Test
    fun `saved settings survive store recreation`() {
        val root = createTempDirectory(
            "scriptfx-retention-settings-persist"
        )

        val settingsFile = createSettingsFile(root)

        val firstStore = ProjectVersionRetentionSettingsStore(
            settingsFile
        )

        val expected = ProjectVersionRetentionSettingsStore.Settings(
            keepLatestCount = 42,
            maxTotalArchiveBytes =
                37L * ProjectVersionRetentionSettingsStore.BYTES_PER_GIB
        )

        firstStore.save(expected)

        val secondStore = ProjectVersionRetentionSettingsStore(
            settingsFile
        )

        val loaded = secondStore.load()

        assertEquals(
            expected,
            loaded
        )

        assertEquals(
            42,
            loaded.toPolicy().keepLatestCount
        )

        assertEquals(
            37L * ProjectVersionRetentionSettingsStore.BYTES_PER_GIB,
            loaded.toPolicy().maxTotalArchiveBytes
        )

        assertTrue(settingsFile.isFile)

        assertFalse(
            File(
                settingsFile.parentFile,
                settingsFile.name + ".tmp"
            ).exists()
        )
    }

    // =====================================================
    // INVALID SETTINGS
    // =====================================================

    @Test
    fun `settings reject invalid latest version count`() {
        assertFailsWith<IllegalArgumentException> {
            ProjectVersionRetentionSettingsStore.Settings(
                keepLatestCount = 0,
                maxTotalArchiveBytes =
                    5L * ProjectVersionRetentionSettingsStore.BYTES_PER_GIB
            )
        }

        assertFailsWith<IllegalArgumentException> {
            ProjectVersionRetentionSettingsStore.Settings(
                keepLatestCount =
                    ProjectVersionRetentionSettingsStore.MAX_KEEP_LATEST_COUNT + 1,
                maxTotalArchiveBytes =
                    5L * ProjectVersionRetentionSettingsStore.BYTES_PER_GIB
            )
        }
    }

    @Test
    fun `settings reject invalid archive size`() {
        assertFailsWith<IllegalArgumentException> {
            ProjectVersionRetentionSettingsStore.Settings(
                keepLatestCount = 10,
                maxTotalArchiveBytes = 0L
            )
        }

        assertFailsWith<IllegalArgumentException> {
            ProjectVersionRetentionSettingsStore.Settings(
                keepLatestCount = 10,
                maxTotalArchiveBytes =
                    ProjectVersionRetentionSettingsStore.BYTES_PER_GIB + 1L
            )
        }
    }

    @Test
    fun `settings reject archive size above maximum`() {
        assertFailsWith<IllegalArgumentException> {
            ProjectVersionRetentionSettingsStore.Settings(
                keepLatestCount = 10,
                maxTotalArchiveBytes =
                    ProjectVersionRetentionSettingsStore.MAX_TOTAL_ARCHIVE_BYTES +
                            ProjectVersionRetentionSettingsStore.BYTES_PER_GIB
            )
        }
    }

    // =====================================================
    // CORRUPTED FILE
    // =====================================================

    @Test
    fun `corrupted settings file is rejected and preserved`() {
        val root = createTempDirectory(
            "scriptfx-retention-settings-corrupted"
        )

        val settingsFile = createSettingsFile(root)

        assertTrue(settingsFile.parentFile.mkdirs())

        val originalContent = """
            {
                this is not valid json
            }
        """.trimIndent()

        settingsFile.writeText(originalContent)

        val store = createStore(root)

        assertFailsWith<IOException> {
            store.load()
        }

        assertEquals(
            originalContent,
            settingsFile.readText()
        )
    }

    // =====================================================
    // INVALID PERSISTED VALUES
    // =====================================================

    @Test
    fun `invalid values in settings file are rejected`() {
        val root = createTempDirectory(
            "scriptfx-retention-settings-invalid-values"
        )

        val settingsFile = createSettingsFile(root)

        assertTrue(settingsFile.parentFile.mkdirs())

        settingsFile.writeText(
            """
            {
                "format": "scriptfx-project-version-retention-settings",
                "version": 1,
                "keepLatestCount": 0,
                "maxTotalArchiveBytes": 5368709120
            }
            """.trimIndent()
        )

        val store = createStore(root)

        assertFailsWith<IOException> {
            store.load()
        }

        assertTrue(settingsFile.isFile)
    }

    // =====================================================
    // UNSUPPORTED FORMAT VERSION
    // =====================================================

    @Test
    fun `unsupported settings format version is rejected`() {
        val root = createTempDirectory(
            "scriptfx-retention-settings-version"
        )

        val settingsFile = createSettingsFile(root)

        assertTrue(settingsFile.parentFile.mkdirs())

        settingsFile.writeText(
            """
            {
                "format": "scriptfx-project-version-retention-settings",
                "version": 999,
                "keepLatestCount": 10,
                "maxTotalArchiveBytes": 5368709120
            }
            """.trimIndent()
        )

        val store = createStore(root)

        assertFailsWith<IOException> {
            store.load()
        }
    }

    // =====================================================
    // INVALID SETTINGS DIRECTORY
    // =====================================================

    @Test
    fun `save rejects settings parent that is a file`() {
        val root = createTempDirectory(
            "scriptfx-retention-settings-parent"
        )

        val settingsParent = File(
            root,
            "settings"
        )

        settingsParent.writeText("not a directory")

        val settingsFile = File(
            settingsParent,
            "project-version-retention.json"
        )

        val store = ProjectVersionRetentionSettingsStore(
            settingsFile
        )

        assertFailsWith<IOException> {
            store.save(
                ProjectVersionRetentionSettingsStore.Settings()
            )
        }

        assertTrue(settingsParent.isFile)
    }
}