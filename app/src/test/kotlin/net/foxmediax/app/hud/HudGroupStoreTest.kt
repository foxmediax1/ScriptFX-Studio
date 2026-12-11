package net.foxmediax.app.hud

import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HudGroupStoreTest {

    private fun withSandbox(
        block: (File, File) -> Unit
    ) {
        val sandbox = Files.createTempDirectory(
            "hud-group-store"
        ).toFile()

        val project = File(sandbox, "project")
        val dataRoot = File(sandbox, "appdata")

        project.mkdirs()
        dataRoot.mkdirs()

        try {
            block(project, dataRoot)
        } finally {
            sandbox.deleteRecursively()
        }
    }

    private fun groups(): List<HudGroup> {
        return listOf(
            HudGroup(
                id = "group_1",
                name = "Основная панель",
                elementIds = listOf("title", "body")
            )
        )
    }

    @Test
    fun `missing metadata returns empty without creating directory`() {
        withSandbox { project, dataRoot ->
            val store = HudGroupStore(dataRoot)

            val result = store.load(
                project,
                "status",
                setOf("title", "body")
            )

            assertTrue(result.isEmpty())
            assertFalse(File(dataRoot, "HudGroups").exists())
        }
    }

    @Test
    fun `groups survive store recreation`() {
        withSandbox { project, dataRoot ->
            val first = HudGroupStore(dataRoot)

            first.save(
                project,
                "status",
                groups(),
                setOf("title", "body")
            )

            val second = HudGroupStore(dataRoot)

            assertEquals(
                groups(),
                second.load(
                    project,
                    "status",
                    setOf("title", "body")
                )
            )
        }
    }

    @Test
    fun `metadata is stored outside project root`() {
        withSandbox { project, dataRoot ->
            val store = HudGroupStore(dataRoot)

            store.save(
                project,
                "status",
                groups(),
                setOf("title", "body")
            )

            assertTrue(
                File(dataRoot, "HudGroups").isDirectory
            )

            assertFalse(
                File(project, "HudGroups").exists()
            )

            assertFalse(
                File(project, "hud/groups.json").exists()
            )
        }
    }

    @Test
    fun `different hud ids have independent groups`() {
        withSandbox { project, dataRoot ->
            val store = HudGroupStore(dataRoot)

            store.save(
                project,
                "status",
                groups(),
                setOf("title", "body")
            )

            assertTrue(
                store.load(
                    project,
                    "dialog",
                    setOf("title", "body")
                ).isEmpty()
            )
        }
    }

    @Test
    fun `different projects have independent groups`() {
        withSandbox { project, dataRoot ->
            val secondProject = File(
                project.parentFile,
                "second-project"
            ).apply {
                mkdirs()
            }

            val store = HudGroupStore(dataRoot)

            store.save(
                project,
                "status",
                groups(),
                setOf("title", "body")
            )

            assertTrue(
                store.load(
                    secondProject,
                    "status",
                    setOf("title", "body")
                ).isEmpty()
            )
        }
    }

    @Test
    fun `deleted element references are filtered during load`() {
        withSandbox { project, dataRoot ->
            val store = HudGroupStore(dataRoot)

            store.save(
                project,
                "status",
                groups(),
                setOf("title", "body")
            )

            val result = store.load(
                project,
                "status",
                setOf("title")
            )

            assertEquals(
                listOf("title"),
                result.first().elementIds
            )
        }
    }

    @Test
    fun `save rejects unknown element references`() {
        withSandbox { project, dataRoot ->
            val store = HudGroupStore(dataRoot)

            assertFailsWith<IllegalArgumentException> {
                store.save(
                    project,
                    "status",
                    groups(),
                    setOf("title")
                )
            }
        }
    }

    @Test
    fun `save rejects duplicated element membership`() {
        withSandbox { project, dataRoot ->
            val store = HudGroupStore(dataRoot)

            val invalid = listOf(
                HudGroup("group_1", "Первая", listOf("title")),
                HudGroup("group_2", "Вторая", listOf("title"))
            )

            assertFailsWith<IllegalArgumentException> {
                store.save(
                    project,
                    "status",
                    invalid,
                    setOf("title")
                )
            }
        }
    }

    @Test
    fun `corrupted metadata is rejected and preserved`() {
        withSandbox { project, dataRoot ->
            val store = HudGroupStore(dataRoot)

            store.save(
                project,
                "status",
                groups(),
                setOf("title", "body")
            )

            val directory = File(dataRoot, "HudGroups")
            val file = directory.listFiles()!!.single()

            val corrupted = "{ invalid metadata"
            file.writeText(corrupted)

            assertFailsWith<Exception> {
                store.load(
                    project,
                    "status",
                    setOf("title", "body")
                )
            }

            assertEquals(
                corrupted,
                file.readText()
            )
        }
    }

    @Test
    fun `empty group list removes metadata file`() {
        withSandbox { project, dataRoot ->
            val store = HudGroupStore(dataRoot)

            store.save(
                project,
                "status",
                groups(),
                setOf("title", "body")
            )

            assertTrue(
                File(dataRoot, "HudGroups").listFiles()!!.isNotEmpty()
            )

            store.save(
                project,
                "status",
                emptyList(),
                setOf("title", "body")
            )

            assertTrue(
                File(dataRoot, "HudGroups").listFiles()!!.isEmpty()
            )
        }
    }

    @Test
    fun `delete removes only selected hud metadata`() {
        withSandbox { project, dataRoot ->
            val store = HudGroupStore(dataRoot)

            store.save(
                project,
                "status",
                groups(),
                setOf("title", "body")
            )

            store.save(
                project,
                "dialog",
                groups(),
                setOf("title", "body")
            )

            assertTrue(
                store.delete(project, "status")
            )

            assertTrue(
                store.load(
                    project,
                    "status",
                    setOf("title", "body")
                ).isEmpty()
            )

            assertEquals(
                groups(),
                store.load(
                    project,
                    "dialog",
                    setOf("title", "body")
                )
            )
        }
    }

    @Test
    fun `unsafe hud id is rejected`() {
        withSandbox { project, dataRoot ->
            val store = HudGroupStore(dataRoot)

            assertFailsWith<IllegalArgumentException> {
                store.load(
                    project,
                    "../outside",
                    emptySet()
                )
            }
        }
    }

    @Test
    fun `group metadata does not modify runtime hud file`() {
        withSandbox { project, dataRoot ->
            val hudDirectory = File(project, "hud")
                .apply { mkdirs() }

            val runtimeFile = File(
                hudDirectory,
                "status.json"
            )

            val runtimeContent = """{"id":"status","elements":[]}"""
            runtimeFile.writeText(runtimeContent)

            HudGroupStore(dataRoot).save(
                project,
                "status",
                groups(),
                setOf("title", "body")
            )

            assertEquals(
                runtimeContent,
                runtimeFile.readText()
            )
        }
    }
}