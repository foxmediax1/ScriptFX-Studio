package net.foxmediax.app.particles

import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ParticleStoreTest {

    private val temporaryDirectories = mutableListOf<File>()

    private fun createProject(): File {
        val root = Files
            .createTempDirectory("scriptfx-particle-test-")
            .toFile()

        temporaryDirectories += root

        return root
    }

    @AfterTest
    fun cleanup() {
        temporaryDirectories.forEach {
            it.deleteRecursively()
        }

        temporaryDirectories.clear()
    }

    @Test
    fun `list does not create missing particle directory`() {
        val project = createProject()
        val store = ParticleStore(project)

        assertTrue(store.list().isEmpty())

        assertFalse(
            File(project, "particles").exists()
        )
    }

    @Test
    fun `new particle is saved in runtime compatible location`() {
        val project = createProject()
        val store = ParticleStore(project)

        val saved = store.save(
            ParticleDefinition.create("smoke")
        )

        val file = File(
            project,
            "particles/smoke.particle.json"
        )

        assertTrue(file.isFile)
        assertEquals("scriptfx:smoke", saved.identifier)

        val loaded = store.get("scriptfx:smoke")

        assertNotNull(loaded)
        assertEquals(saved.identifier, loaded.identifier)
    }

    @Test
    fun `saved particle survives store recreation`() {
        val project = createProject()

        ParticleStore(project).save(
            ParticleDefinition.create("fire")
                .copy(
                    rateMode = ParticleRateMode.STEADY,
                    spawnRate = 15f,
                    maxParticles = 250,
                    colorR = 1f,
                    colorG = 0.3f,
                    colorB = 0.1f
                )
        )

        val loaded = ParticleStore(project)
            .get("scriptfx:fire")

        assertNotNull(loaded)

        assertEquals(
            ParticleRateMode.STEADY,
            loaded.rateMode
        )

        assertEquals(15f, loaded.spawnRate)
        assertEquals(250, loaded.maxParticles)
        assertEquals(0.3f, loaded.colorG)
    }

    @Test
    fun `list returns definitions sorted by identifier`() {
        val project = createProject()
        val store = ParticleStore(project)

        store.save(ParticleDefinition.create("zeta"))
        store.save(ParticleDefinition.create("alpha"))
        store.save(ParticleDefinition.create("middle"))

        assertEquals(
            listOf(
                "scriptfx:alpha",
                "scriptfx:middle",
                "scriptfx:zeta"
            ),
            store.list().map { it.identifier }
        )
    }

    @Test
    fun `custom namespace uses nested directory`() {
        val project = createProject()
        val store = ParticleStore(project)

        store.save(
            ParticleDefinition.create(
                id = "spark",
                namespace = "custom_pack"
            )
        )

        assertTrue(
            File(
                project,
                "particles/custom_pack/spark.particle.json"
            ).isFile
        )

        assertNotNull(
            store.get("custom_pack:spark")
        )
    }

    @Test
    fun `save updates only unchanged source file`() {
        val project = createProject()
        val store = ParticleStore(project)

        store.save(
            ParticleDefinition.create("smoke")
        )

        val loaded = store.get("scriptfx:smoke")
            ?: error("Частица не найдена.")

        val updated = store.save(
            loaded.copy(
                colorR = 0.2f,
                colorG = 0.4f
            )
        )

        assertEquals(0.2f, updated.colorR)
        assertEquals(0.4f, updated.colorG)

        val reloaded = store.get("scriptfx:smoke")

        assertNotNull(reloaded)
        assertEquals(0.2f, reloaded.colorR)
        assertEquals(0.4f, reloaded.colorG)
    }

    @Test
    fun `save refuses to overwrite untracked file`() {
        val project = createProject()

        val file = File(
            project,
            "particles/smoke.particle.json"
        )

        file.parentFile.mkdirs()
        file.writeText("manual data")

        val store = ParticleStore(project)

        assertFailsWith<IOException> {
            store.save(
                ParticleDefinition.create("smoke")
            )
        }

        assertEquals(
            "manual data",
            file.readText()
        )
    }

    @Test
    fun `save refuses external modification`() {
        val project = createProject()
        val store = ParticleStore(project)

        store.save(
            ParticleDefinition.create("smoke")
        )

        val loaded = store.get("scriptfx:smoke")
            ?: error("Частица не найдена.")

        File(
            project,
            "particles/smoke.particle.json"
        ).writeText(
            """{"manual":"change"}"""
        )

        assertFailsWith<IOException> {
            store.save(
                loaded.copy(colorR = 0.1f)
            )
        }
    }

    @Test
    fun `delete removes only selected particle`() {
        val project = createProject()
        val store = ParticleStore(project)

        store.save(
            ParticleDefinition.create("smoke")
        )

        store.save(
            ParticleDefinition.create("fire")
        )

        val smoke = store.get("scriptfx:smoke")
            ?: error("Частица smoke не найдена.")

        assertTrue(
            store.delete(smoke)
        )

        assertFalse(
            File(
                project,
                "particles/smoke.particle.json"
            ).exists()
        )

        assertTrue(
            File(
                project,
                "particles/fire.particle.json"
            ).isFile
        )

        assertNotNull(
            store.get("scriptfx:fire")
        )
    }

    @Test
    fun `delete refuses to remove manually modified file`() {
        val project = createProject()
        val store = ParticleStore(project)

        store.save(
            ParticleDefinition.create("smoke")
        )

        val loaded = store.get("scriptfx:smoke")
            ?: error("Частица не найдена.")

        val file = File(
            project,
            "particles/smoke.particle.json"
        )

        file.writeText(
            """{"manual":"change"}"""
        )

        assertFailsWith<IOException> {
            store.delete(loaded)
        }

        assertTrue(file.isFile)
    }

    @Test
    fun `invalid particle definition cannot be saved`() {
        val project = createProject()
        val store = ParticleStore(project)

        val invalid = ParticleDefinition.create(
            "smoke"
        ).copy(
            particleCount = 0
        )

        assertFailsWith<IllegalArgumentException> {
            store.save(invalid)
        }

        assertFalse(
            File(
                project,
                "particles/smoke.particle.json"
            ).exists()
        )
    }

    @Test
    fun `path traversal identifier is rejected`() {
        val project = createProject()
        val store = ParticleStore(project)

        val invalid = ParticleDefinition(
            identifier = "scriptfx:../outside"
        )

        assertFailsWith<IllegalArgumentException> {
            store.save(invalid)
        }

        assertFalse(
            File(project, "outside.particle.json").exists()
        )
    }
}