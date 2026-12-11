package net.foxmediax.app.hud

import net.foxmediax.app.project.isRuntimeProjectPath
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HudRuntimePathTest {

    private fun withProjectRoot(
        block: (Path) -> Unit
    ) {
        val root = Files.createTempDirectory(
            "hud-runtime-path"
        )

        try {
            block(root)
        } finally {
            Files.deleteIfExists(root)
        }
    }

    @Test
    fun `hud directory triggers runtime synchronization`() {
        withProjectRoot { root ->
            assertTrue(
                isRuntimeProjectPath(
                    projectRoot = root,
                    candidate = root.resolve("hud"),
                    isDirectory = true
                )
            )
        }
    }

    @Test
    fun `hud json definition triggers runtime synchronization`() {
        withProjectRoot { root ->
            assertTrue(
                isRuntimeProjectPath(
                    projectRoot = root,
                    candidate = root.resolve("hud/status.json"),
                    isDirectory = false
                )
            )
        }
    }

    @Test
    fun `nested hud json definition triggers runtime synchronization`() {
        withProjectRoot { root ->
            assertTrue(
                isRuntimeProjectPath(
                    projectRoot = root,
                    candidate = root.resolve("hud/dialogs/main.JSON"),
                    isDirectory = false
                )
            )
        }
    }

    @Test
    fun `unsupported hud file does not trigger synchronization`() {
        withProjectRoot { root ->
            assertFalse(
                isRuntimeProjectPath(
                    projectRoot = root,
                    candidate = root.resolve("hud/preview.txt"),
                    isDirectory = false
                )
            )
        }
    }

    @Test
    fun `hidden hud file does not trigger synchronization`() {
        withProjectRoot { root ->
            assertFalse(
                isRuntimeProjectPath(
                    projectRoot = root,
                    candidate = root.resolve("hud/.draft.json"),
                    isDirectory = false
                )
            )
        }
    }

    @Test
    fun `path outside project does not trigger synchronization`() {
        withProjectRoot { root ->
            assertFalse(
                isRuntimeProjectPath(
                    projectRoot = root,
                    candidate = root.resolveSibling("other/hud/status.json"),
                    isDirectory = false
                )
            )
        }
    }
}