
package net.foxmediax.app.project

import java.io.File
import java.io.IOException
import java.nio.file.Files

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ScenarioFileServiceTest {

    private val temporaryDirectories = mutableListOf<File>()
    private val service = ScenarioFileService()

    private fun createProject(): File {
        val root = Files
            .createTempDirectory("scriptfx-scenario-test-")
            .toFile()

        temporaryDirectories += root

        File(root, "scenarios").mkdirs()

        return root
    }

    private fun createScenario(
        root: File,
        name: String,
        graph: Boolean = true
    ): File {
        val directory = File(root, "scenarios")
        val scenario = File(directory, "$name.sfxs")

        scenario.writeText("scenario:$name")

        if (graph) {
            File(directory, "$name.graph.json")
                .writeText("""{"nodes":[],"edges":[]}""")
        }

        return scenario
    }

    @AfterTest
    fun cleanup() {
        temporaryDirectories.forEach {
            it.deleteRecursively()
        }

        temporaryDirectories.clear()
    }

    @Test
    fun `rename moves scenario and graph sidecar`() {
        val root = createProject()
        val source = createScenario(root, "intro")

        val result = service.rename(
            projectRoot = root,
            scenarioFile = source,
            requestedName = "opening"
        )

        val renamed = File(root, "scenarios/opening.sfxs")
        val renamedGraph = File(root, "scenarios/opening.graph.json")

        assertEquals(renamed.canonicalFile, result.scenarioFile.canonicalFile)
        assertEquals(renamedGraph.canonicalFile, result.graphFile?.canonicalFile)

        assertFalse(source.exists())
        assertFalse(File(root, "scenarios/intro.graph.json").exists())
        assertTrue(renamed.isFile)
        assertTrue(renamedGraph.isFile)

        assertEquals("scenario:intro", renamed.readText())
        assertTrue(renamedGraph.readText().contains("\"nodes\""))
    }

    @Test
    fun `rename works when graph sidecar is missing`() {
        val root = createProject()
        val source = createScenario(root, "intro", graph = false)

        val result = service.rename(
            projectRoot = root,
            scenarioFile = source,
            requestedName = "opening.sfxs"
        )

        assertTrue(result.scenarioFile.isFile)
        assertEquals("opening.sfxs", result.scenarioFile.name)
        assertEquals(null, result.graphFile)
        assertFalse(source.exists())
    }

    @Test
    fun `rename rejects existing scenario name case insensitively`() {
        val root = createProject()
        val source = createScenario(root, "intro")
        createScenario(root, "opening")

        assertFailsWith<IllegalArgumentException> {
            service.rename(root, source, "OPENING")
        }

        assertTrue(source.isFile)
        assertTrue(File(root, "scenarios/intro.graph.json").isFile)
    }

    @Test
    fun `rename rejects invalid windows filename`() {
        val root = createProject()
        val source = createScenario(root, "intro")

        assertFailsWith<IllegalArgumentException> {
            service.rename(root, source, "bad:name")
        }

        assertTrue(source.isFile)
    }

    @Test
    fun `rename rejects blank filename`() {
        val root = createProject()
        val source = createScenario(root, "intro")

        assertFailsWith<IllegalArgumentException> {
            service.rename(root, source, "   ")
        }

        assertTrue(source.isFile)
    }

    @Test
    fun `rename rejects reserved windows filename`() {
        val root = createProject()
        val source = createScenario(root, "intro")

        assertFailsWith<IllegalArgumentException> {
            service.rename(root, source, "CON")
        }

        assertTrue(source.isFile)
    }

    @Test
    fun `rename to same name is a no op`() {
        val root = createProject()
        val source = createScenario(root, "intro")

        val result = service.rename(
            projectRoot = root,
            scenarioFile = source,
            requestedName = "intro.sfxs"
        )

        assertEquals(source.canonicalFile, result.scenarioFile.canonicalFile)
        assertTrue(source.isFile)
        assertTrue(File(root, "scenarios/intro.graph.json").isFile)
    }

    @Test
    fun `rename rejects missing source`() {
        val root = createProject()
        val missing = File(root, "scenarios/missing.sfxs")

        assertFailsWith<IOException> {
            service.rename(root, missing, "renamed")
        }
    }

    @Test
    fun `delete removes scenario and graph sidecar`() {
        val root = createProject()
        val source = createScenario(root, "intro")

        val result = service.delete(root, source)

        assertFalse(source.exists())
        assertFalse(File(root, "scenarios/intro.graph.json").exists())
        assertEquals(source.canonicalFile, result.scenarioFile.canonicalFile)
        assertTrue(result.graphFileDeleted)
    }

    @Test
    fun `delete works when graph sidecar is missing`() {
        val root = createProject()
        val source = createScenario(root, "intro", graph = false)

        val result = service.delete(root, source)

        assertFalse(source.exists())
        assertFalse(result.graphFileDeleted)
    }

    @Test
    fun `delete rejects missing source`() {
        val root = createProject()
        val missing = File(root, "scenarios/missing.sfxs")

        assertFailsWith<IOException> {
            service.delete(root, missing)
        }
    }

    @Test
    fun `service rejects scenario outside project scenarios directory`() {
        val root = createProject()
        val outside = File(root, "outside.sfxs")
        outside.writeText("outside")

        assertFailsWith<IllegalArgumentException> {
            service.rename(root, outside, "renamed")
        }

        assertTrue(outside.isFile)
    }
}
