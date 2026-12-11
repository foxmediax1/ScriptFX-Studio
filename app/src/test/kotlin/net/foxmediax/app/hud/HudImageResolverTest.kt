package net.foxmediax.app.hud

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HudImageResolverTest {

    private fun withProject(
        block: (java.io.File) -> Unit
    ) {
        val root = Files.createTempDirectory(
            "hud-image-resolver"
        ).toFile()

        try {
            block(root)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `resolves image inside hud directory`() {
        withProject { root ->
            val directory = root.resolve("hud/textures")
            directory.mkdirs()

            val image = directory.resolve("logo.png")
            image.writeBytes(byteArrayOf(1, 2, 3))

            assertEquals(
                image.canonicalFile,
                HudImageResolver.resolve(
                    root,
                    "textures/logo.png"
                )
            )
        }
    }

    @Test
    fun `falls back to project root`() {
        withProject { root ->
            val directory = root.resolve("textures")
            directory.mkdirs()

            val image = directory.resolve("logo.png")
            image.writeBytes(byteArrayOf(1, 2, 3))

            assertEquals(
                image.canonicalFile,
                HudImageResolver.resolve(
                    root,
                    "textures/logo.png"
                )
            )
        }
    }

    @Test
    fun `hud directory has priority over project root`() {
        withProject { root ->
            val hudDirectory = root.resolve("hud/textures")
            val rootDirectory = root.resolve("textures")

            hudDirectory.mkdirs()
            rootDirectory.mkdirs()

            val hudImage = hudDirectory.resolve("logo.png")
            val rootImage = rootDirectory.resolve("logo.png")

            hudImage.writeBytes(byteArrayOf(1))
            rootImage.writeBytes(byteArrayOf(2))

            assertEquals(
                hudImage.canonicalFile,
                HudImageResolver.resolve(
                    root,
                    "textures/logo.png"
                )
            )
        }
    }

    @Test
    fun `path traversal is rejected`() {
        withProject { root ->
            assertNull(
                HudImageResolver.resolve(
                    root,
                    "../outside.png"
                )
            )
        }
    }

    @Test
    fun `absolute path is rejected`() {
        withProject { root ->
            val image = root.resolve("logo.png")

            assertNull(
                HudImageResolver.resolve(
                    root,
                    image.absolutePath
                )
            )
        }
    }

    @Test
    fun `hidden path is rejected`() {
        withProject { root ->
            val directory = root.resolve("textures/.hidden")
            directory.mkdirs()

            directory.resolve("logo.png")
                .writeBytes(byteArrayOf(1))

            assertNull(
                HudImageResolver.resolve(
                    root,
                    "textures/.hidden/logo.png"
                )
            )
        }
    }

    @Test
    fun `missing image returns null`() {
        withProject { root ->
            assertNull(
                HudImageResolver.resolve(
                    root,
                    "textures/missing.png"
                )
            )
        }
    }

    @Test
    fun `non png file is rejected`() {
        withProject { root ->
            val directory = root.resolve("textures")
            directory.mkdirs()

            directory.resolve("image.jpg")
                .writeBytes(byteArrayOf(1))

            assertNull(
                HudImageResolver.resolve(
                    root,
                    "textures/image.jpg"
                )
            )
        }
    }
}