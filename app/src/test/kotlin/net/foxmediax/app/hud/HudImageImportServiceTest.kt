package net.foxmediax.app.hud

import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class HudImageImportServiceTest {

    private fun withProject(
        block: (File) -> Unit
    ) {
        val root = Files.createTempDirectory(
            "hud-image-import"
        ).toFile()

        try {
            block(root)
        } finally {
            root.deleteRecursively()
        }
    }

    private fun createPngHeader(
        width: Int = 32,
        height: Int = 16
    ): ByteArray {
        val bytes = ByteArray(24)

        byteArrayOf(
            0x89.toByte(),
            0x50,
            0x4E,
            0x47,
            0x0D,
            0x0A,
            0x1A,
            0x0A
        ).copyInto(bytes)

        writeInt(bytes, 8, 13)

        bytes[12] = 'I'.code.toByte()
        bytes[13] = 'H'.code.toByte()
        bytes[14] = 'D'.code.toByte()
        bytes[15] = 'R'.code.toByte()

        writeInt(bytes, 16, width)
        writeInt(bytes, 20, height)

        return bytes
    }

    private fun writeInt(
        destination: ByteArray,
        offset: Int,
        value: Int
    ) {
        destination[offset] = (value ushr 24).toByte()
        destination[offset + 1] = (value ushr 16).toByte()
        destination[offset + 2] = (value ushr 8).toByte()
        destination[offset + 3] = value.toByte()
    }

    @Test
    fun `imports png into hud textures directory`() {
        withProject { root ->
            val sourceDirectory = Files.createTempDirectory(
                "hud-image-source"
            ).toFile()

            try {
                val source = File(sourceDirectory, "logo.png")
                val bytes = createPngHeader(64, 32)
                source.writeBytes(bytes)

                val imported = HudImageImportService(root)
                    .importPng(source)

                assertEquals(
                    "textures/logo.png",
                    imported.relativePath
                )
                assertEquals(64, imported.width)
                assertEquals(32, imported.height)
                assertEquals(bytes.size.toLong(), imported.sizeBytes)
                assertTrue(imported.file.isFile)
                assertEquals(
                    bytes.toList(),
                    imported.file.readBytes().toList()
                )
            } finally {
                sourceDirectory.deleteRecursively()
            }
        }
    }

    @Test
    fun `creates hud and textures directories`() {
        withProject { root ->
            val sourceDirectory = Files.createTempDirectory(
                "hud-image-source"
            ).toFile()

            try {
                File(sourceDirectory, "image.png")
                    .writeBytes(createPngHeader())

                HudImageImportService(root).importPng(
                    File(sourceDirectory, "image.png")
                )

                assertTrue(root.resolve("hud").isDirectory)
                assertTrue(root.resolve("hud/textures").isDirectory)
            } finally {
                sourceDirectory.deleteRecursively()
            }
        }
    }

    @Test
    fun `duplicate file name receives numeric suffix`() {
        withProject { root ->
            val firstDirectory = Files.createTempDirectory(
                "hud-image-first"
            ).toFile()

            val secondDirectory = Files.createTempDirectory(
                "hud-image-second"
            ).toFile()

            try {
                val firstSource = File(firstDirectory, "logo.png")
                val secondSource = File(secondDirectory, "logo.png")

                firstSource.writeBytes(createPngHeader(32, 32))
                secondSource.writeBytes(createPngHeader(64, 64))

                val service = HudImageImportService(root)

                val first = service.importPng(firstSource)
                val second = service.importPng(secondSource)

                assertEquals(
                    "textures/logo.png",
                    first.relativePath
                )

                assertEquals(
                    "textures/logo-2.png",
                    second.relativePath
                )

                assertEquals(32, first.width)
                assertEquals(64, second.width)

                assertEquals(
                    firstSource.readBytes().toList(),
                    first.file.readBytes().toList()
                )

                assertEquals(
                    secondSource.readBytes().toList(),
                    second.file.readBytes().toList()
                )
            } finally {
                firstDirectory.deleteRecursively()
                secondDirectory.deleteRecursively()
            }
        }
    }

    @Test
    fun `spaces in file name are replaced safely`() {
        withProject { root ->
            val directory = Files.createTempDirectory(
                "hud-image-source"
            ).toFile()

            try {
                val source = File(
                    directory,
                    "my logo image.png"
                )

                source.writeBytes(createPngHeader())

                val imported = HudImageImportService(root)
                    .importPng(source)

                assertEquals(
                    "textures/my_logo_image.png",
                    imported.relativePath
                )
            } finally {
                directory.deleteRecursively()
            }
        }
    }

    @Test
    fun `windows reserved file name is replaced safely`() {
        withProject { root ->
            val directory = Files.createTempDirectory(
                "hud-image-source"
            ).toFile()

            try {
                val source = File(directory, "CON.png")
                source.writeBytes(createPngHeader())

                val imported = HudImageImportService(root)
                    .importPng(source)

                assertEquals(
                    "textures/image_CON.png",
                    imported.relativePath
                )
            } finally {
                directory.deleteRecursively()
            }
        }
    }

    @Test
    fun `non png file is rejected`() {
        withProject { root ->
            val directory = Files.createTempDirectory(
                "hud-image-source"
            ).toFile()

            try {
                val source = File(directory, "image.jpg")
                source.writeBytes(createPngHeader())

                assertFailsWith<Exception> {
                    HudImageImportService(root).importPng(source)
                }
            } finally {
                directory.deleteRecursively()
            }
        }
    }

    @Test
    fun `invalid png signature is rejected`() {
        withProject { root ->
            val directory = Files.createTempDirectory(
                "hud-image-source"
            ).toFile()

            try {
                val source = File(directory, "invalid.png")
                source.writeBytes(ByteArray(24))

                assertFailsWith<Exception> {
                    HudImageImportService(root).importPng(source)
                }
            } finally {
                directory.deleteRecursively()
            }
        }
    }

    @Test
    fun `too short png is rejected`() {
        withProject { root ->
            val directory = Files.createTempDirectory(
                "hud-image-source"
            ).toFile()

            try {
                val source = File(directory, "short.png")
                source.writeBytes(byteArrayOf(1, 2, 3))

                assertFailsWith<Exception> {
                    HudImageImportService(root).importPng(source)
                }
            } finally {
                directory.deleteRecursively()
            }
        }
    }
}