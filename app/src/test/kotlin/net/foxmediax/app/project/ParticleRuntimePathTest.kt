package net.foxmediax.app.project

import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ParticleRuntimePathTest {

    private val projectRoot = Path.of(
        "studio",
        "projects",
        "particle_project"
    ).toAbsolutePath().normalize()

    @Test
    fun `particle definition triggers synchronization`() {
        assertTrue(
            isRuntimeProjectPath(
                projectRoot,
                projectRoot.resolve(
                    "particles/smoke.particle.json"
                ),
                isDirectory = false
            )
        )
    }

    @Test
    fun `nested particle definition triggers synchronization`() {
        assertTrue(
            isRuntimeProjectPath(
                projectRoot,
                projectRoot.resolve(
                    "particles/custom_pack/smoke.particle.json"
                ),
                isDirectory = false
            )
        )
    }

    @Test
    fun `particle directory triggers synchronization`() {
        assertTrue(
            isRuntimeProjectPath(
                projectRoot,
                projectRoot.resolve("particles"),
                isDirectory = true
            )
        )
    }

    @Test
    fun `nested particle texture triggers synchronization`() {
        assertTrue(
            isRuntimeProjectPath(
                projectRoot,
                projectRoot.resolve(
                    "particles/textures/smoke.png"
                ),
                isDirectory = false
            )
        )
    }

    @Test
    fun `unsupported particle file does not trigger synchronization`() {
        assertFalse(
            isRuntimeProjectPath(
                projectRoot,
                projectRoot.resolve(
                    "particles/README.txt"
                ),
                isDirectory = false
            )
        )
    }

    @Test
    fun `hidden particle file does not trigger synchronization`() {
        assertFalse(
            isRuntimeProjectPath(
                projectRoot,
                projectRoot.resolve(
                    "particles/.draft.particle.json"
                ),
                isDirectory = false
            )
        )
    }
}