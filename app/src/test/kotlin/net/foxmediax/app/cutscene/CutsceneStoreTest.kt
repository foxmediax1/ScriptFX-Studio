
package net.foxmediax.app.cutscene

import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CutsceneStoreTest {

    private val temporaryDirectories = mutableListOf<File>()

    private fun createProject(): File {
        val directory = Files
            .createTempDirectory("scriptfx-cutscene-store-")
            .toFile()

        temporaryDirectories += directory
        return directory
    }

    @AfterTest
    fun cleanup() {
        temporaryDirectories.forEach {
            it.deleteRecursively()
        }

        temporaryDirectories.clear()
    }

    private fun sample(
        id: String = "intro"
    ): CutsceneDefinition =
        CutsceneDefinition.create(
            id = id,
            title = "Вступительная катсцена"
        ).copy(
            description = "Начало истории",
            targetMode = CutsceneTargetMode.PLAYER,
            steps = listOf(
                CutsceneStep.create(
                    "move_1",
                    CutsceneStepKind.CAMERA_MOVE
                ).copy(
                    x = 120.0,
                    y = 75.0,
                    z = 220.0,
                    yaw = 90f,
                    pitch = 5f,
                    durationTicks = 40
                ),
                CutsceneStep.create(
                    "text_1",
                    CutsceneStepKind.BIG_TEXT
                ).copy(
                    text = "Добро пожаловать",
                    durationTicks = 60
                )
            )
        )

    @Test
    fun `save writes metadata and runtime script`() {
        val project = createProject()
        val store = CutsceneStore(project)
        val definition = sample()

        val runtimeFile = store.save(definition)

        val metadataFile = File(
            project,
            ".studio/cutscenes/intro.json"
        )

        assertTrue(metadataFile.isFile)
        assertTrue(runtimeFile.isFile)

        assertEquals(
            File(
                project,
                "scripts/cutscenes/cutscene_intro.sfxs"
            ).canonicalFile,
            runtimeFile.canonicalFile
        )

        assertEquals(
            definition,
            store.get("intro")
        )

        assertEquals(
            definition,
            store.list().single()
        )

        assertEquals(
            CutsceneScriptGenerator.generate(definition),
            runtimeFile.readText(Charsets.UTF_8)
        )
    }

    @Test
    fun `list returns definitions sorted by id`() {
        val project = createProject()
        val store = CutsceneStore(project)

        store.save(sample("z_final"))
        store.save(sample("a_first"))
        store.save(sample("m_middle"))

        assertEquals(
            listOf(
                "a_first",
                "m_middle",
                "z_final"
            ),
            store.list().map { it.id }
        )
    }

    @Test
    fun `missing definition returns null`() {
        val project = createProject()
        val store = CutsceneStore(project)

        assertNull(
            store.get("missing")
        )
    }

    @Test
    fun `list does not create missing internal directory`() {
        val project = createProject()
        val store = CutsceneStore(project)

        assertTrue(store.list().isEmpty())

        assertFalse(
            File(project, ".studio").exists()
        )
    }

    @Test
    fun `delete removes only selected cutscene`() {
        val project = createProject()
        val store = CutsceneStore(project)

        store.save(sample("first"))
        store.save(sample("second"))

        assertTrue(
            store.delete("first")
        )

        assertNull(
            store.get("first")
        )

        assertEquals(
            "second",
            store.get("second")?.id
        )

        assertFalse(
            File(
                project,
                "scripts/cutscenes/cutscene_first.sfxs"
            ).exists()
        )

        assertTrue(
            File(
                project,
                "scripts/cutscenes/cutscene_second.sfxs"
            ).isFile
        )

        assertFalse(
            store.delete("first")
        )
    }

    @Test
    fun `save rejects invalid definition`() {
        val project = createProject()
        val store = CutsceneStore(project)

        val invalid = sample().copy(
            title = ""
        )

        assertFailsWith<IllegalArgumentException> {
            store.save(invalid)
        }

        assertFalse(
            File(
                project,
                "scripts/cutscenes/cutscene_intro.sfxs"
            ).exists()
        )
    }

    @Test
    fun `save rejects path traversal id`() {
        val project = createProject()
        val store = CutsceneStore(project)

        assertFailsWith<IllegalArgumentException> {
            store.save(sample("../outside"))
        }

        assertFalse(
            File(project, "outside.sfxs").exists()
        )
    }

    @Test
    fun `save does not overwrite untracked runtime script`() {
        val project = createProject()
        val store = CutsceneStore(project)

        val runtimeFile = File(
            project,
            "scripts/cutscenes/cutscene_intro.sfxs"
        )

        runtimeFile.parentFile.mkdirs()
        runtimeFile.writeText(
            "print \"ручной сценарий\""
        )

        assertFailsWith<IOException> {
            store.save(sample())
        }

        assertEquals(
            "print \"ручной сценарий\"",
            runtimeFile.readText()
        )
    }

    @Test
    fun `save rejects runtime script modified outside studio`() {
        val project = createProject()
        val store = CutsceneStore(project)

        val runtimeFile = store.save(sample())

        runtimeFile.appendText(
            "\nprint \"ручное изменение\"\n"
        )

        val changedDefinition = sample().copy(
            title = "Новое название"
        )

        assertFailsWith<IOException> {
            store.save(changedDefinition)
        }

        assertTrue(
            runtimeFile.readText().contains("ручное изменение")
        )
    }

    @Test
    fun `save regenerates missing runtime script`() {
        val project = createProject()
        val store = CutsceneStore(project)
        val definition = sample()

        val runtimeFile = store.save(definition)

        assertTrue(runtimeFile.delete())

        val updated = definition.copy(
            title = "Обновлённое вступление"
        )

        val regenerated = store.save(updated)

        assertTrue(regenerated.isFile)

        assertEquals(
            CutsceneScriptGenerator.generate(updated),
            regenerated.readText(Charsets.UTF_8)
        )

        assertEquals(
            updated,
            store.get("intro")
        )
    }

    @Test
    fun `list rejects metadata id that differs from file name`() {
        val project = createProject()
        val directory = File(
            project,
            ".studio/cutscenes"
        )

        directory.mkdirs()

        File(
            directory,
            "wrong_name.json"
        ).writeText(
            """
            {
              "id": "actual_name",
              "title": "Несовпадающий ID"
            }
            """.trimIndent()
        )

        val store = CutsceneStore(project)

        assertFailsWith<IOException> {
            store.list()
        }
    }

    @Test
    fun `delete refuses to remove manually modified runtime script`() {
        val project = createProject()
        val store = CutsceneStore(project)

        val runtimeFile = store.save(sample())

        runtimeFile.appendText(
            "\nprint \"не удалять\"\n"
        )

        assertFailsWith<IOException> {
            store.delete("intro")
        }

        assertTrue(runtimeFile.isFile)
        assertTrue(
            File(
                project,
                ".studio/cutscenes/intro.json"
            ).isFile
        )
    }
}
