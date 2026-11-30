package net.foxmediax.app.integration

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith

class StudioLaunchContextTest {

    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
    }

    @Test
    fun `no launch argument returns null`() {

        val result = StudioLaunchContextStore.consumeFromArguments(
            arrayOf("--some-other-argument")
        )

        assertNull(result)
    }

    @Test
    fun `valid context is consumed and deleted`() {

        withTemporaryDirectory { directory ->

            val minecraftRoot = File(directory, "minecraft")
            assertTrue(minecraftRoot.mkdirs())

            val context = StudioLaunchContext(
                minecraftRoot = minecraftRoot.absolutePath,
                projectId = "village",
                projectName = "Village",
                requestedWorkspace = "NPC",
                modVersion = "1.0.0",
                gameVersion = "26.1"
            )

            val contextFile = File(directory, "launch-context.json")

            contextFile.writeText(
                json.encodeToString(context)
            )

            val result = StudioLaunchContextStore.consumeFromArguments(
                arrayOf(
                    StudioLaunchContextStore.ARGUMENT,
                    contextFile.absolutePath
                )
            )

            assertEquals(context, result)
            assertFalse(contextFile.exists())
        }
    }

    @Test
    fun `inline argument syntax is supported`() {

        withTemporaryDirectory { directory ->

            val minecraftRoot = File(directory, "minecraft")
            assertTrue(minecraftRoot.mkdirs())

            val context = StudioLaunchContext(
                minecraftRoot = minecraftRoot.absolutePath,
                projectId = "test_project",
                requestedWorkspace = "SCENARIOS"
            )

            val contextFile = File(directory, "context.json")

            contextFile.writeText(
                json.encodeToString(context)
            )

            val result = StudioLaunchContextStore.consumeFromArguments(
                arrayOf(
                    "${StudioLaunchContextStore.ARGUMENT}=${contextFile.absolutePath}"
                )
            )

            assertEquals(context, result)
            assertFalse(contextFile.exists())
        }
    }

    @Test
    fun `multiple context arguments are rejected`() {

        val error = assertFailsWith<IOException> {

            StudioLaunchContextStore.consumeFromArguments(
                arrayOf(
                    StudioLaunchContextStore.ARGUMENT,
                    "first.json",
                    "${StudioLaunchContextStore.ARGUMENT}=second.json"
                )
            )
        }

        assertTrue(
            error.message.orEmpty().contains("несколько")
        )
    }

    @Test
    fun `missing context path is rejected`() {

        val error = assertFailsWith<IOException> {

            StudioLaunchContextStore.consumeFromArguments(
                arrayOf(
                    StudioLaunchContextStore.ARGUMENT
                )
            )
        }

        assertTrue(
            error.message.orEmpty().contains("путь")
        )
    }

    @Test
    fun `unsupported protocol version is rejected`() {

        withTemporaryDirectory { directory ->

            val minecraftRoot = File(directory, "minecraft")
            assertTrue(minecraftRoot.mkdirs())

            val context = StudioLaunchContext(
                minecraftRoot = minecraftRoot.absolutePath,
                protocolVersion = 999
            )

            val contextFile = File(directory, "context.json")

            contextFile.writeText(
                json.encodeToString(context)
            )

            val error = assertFailsWith<IOException> {
                StudioLaunchContextStore.consume(contextFile)
            }

            assertTrue(
                error.message.orEmpty().contains("версия протокола")
            )

            // При ошибке файл сохраняется для диагностики.
            assertTrue(contextFile.exists())
        }
    }

    @Test
    fun `unknown protocol is rejected`() {

        withTemporaryDirectory { directory ->

            val minecraftRoot = File(directory, "minecraft")
            assertTrue(minecraftRoot.mkdirs())

            val context = StudioLaunchContext(
                minecraftRoot = minecraftRoot.absolutePath,
                protocol = "unknown-protocol"
            )

            val contextFile = File(directory, "context.json")

            contextFile.writeText(
                json.encodeToString(context)
            )

            val error = assertFailsWith<IOException> {
                StudioLaunchContextStore.consume(contextFile)
            }

            assertTrue(
                error.message.orEmpty().contains("Неизвестный протокол")
            )
        }
    }

    @Test
    fun `relative Minecraft path is rejected`() {

        withTemporaryDirectory { directory ->

            val context = StudioLaunchContext(
                minecraftRoot = "relative/minecraft"
            )

            val contextFile = File(directory, "context.json")

            contextFile.writeText(
                json.encodeToString(context)
            )

            val error = assertFailsWith<IOException> {
                StudioLaunchContextStore.consume(contextFile)
            }

            assertTrue(
                error.message.orEmpty().contains("абсолютным")
            )
        }
    }

    @Test
    fun `unknown workspace is rejected`() {

        withTemporaryDirectory { directory ->

            val minecraftRoot = File(directory, "minecraft")
            assertTrue(minecraftRoot.mkdirs())

            val context = StudioLaunchContext(
                minecraftRoot = minecraftRoot.absolutePath,
                requestedWorkspace = "UNKNOWN_WORKSPACE"
            )

            val contextFile = File(directory, "context.json")

            contextFile.writeText(
                json.encodeToString(context)
            )

            val error = assertFailsWith<IOException> {
                StudioLaunchContextStore.consume(contextFile)
            }

            assertTrue(
                error.message.orEmpty().contains("рабочая область")
            )
        }
    }

    @Test
    fun `unknown project path separators are rejected`() {

        withTemporaryDirectory { directory ->

            val minecraftRoot = File(directory, "minecraft")
            assertTrue(minecraftRoot.mkdirs())

            val context = StudioLaunchContext(
                minecraftRoot = minecraftRoot.absolutePath,
                projectId = "../outside"
            )

            val contextFile = File(directory, "context.json")

            contextFile.writeText(
                json.encodeToString(context)
            )

            assertFailsWith<IOException> {
                StudioLaunchContextStore.consume(contextFile)
            }
        }
    }

    @Test
    fun `oversized context file is rejected`() {

        withTemporaryDirectory { directory ->

            val contextFile = File(directory, "large-context.json")

            contextFile.writeBytes(
                ByteArray(StudioLaunchContextStore.MAX_CONTEXT_BYTES + 1)
            )

            val error = assertFailsWith<IOException> {
                StudioLaunchContextStore.consume(contextFile)
            }

            assertTrue(
                error.message.orEmpty().contains("большой")
            )

            assertTrue(contextFile.exists())
        }
    }

    @Test
    fun `missing Minecraft directory is rejected`() {

        withTemporaryDirectory { directory ->

            val missingRoot = File(directory, "missing-minecraft")

            val context = StudioLaunchContext(
                minecraftRoot = missingRoot.absolutePath
            )

            val contextFile = File(directory, "context.json")

            contextFile.writeText(
                json.encodeToString(context)
            )

            val error = assertFailsWith<IOException> {
                StudioLaunchContextStore.consume(contextFile)
            }

            assertTrue(
                error.message.orEmpty().contains("не найдена")
            )
        }
    }

    private fun withTemporaryDirectory(
        block: (File) -> Unit
    ) {

        val directory = Files.createTempDirectory(
            "scriptfx-studio-launch-context-"
        ).toFile()

        try {
            block(directory)
        } finally {
            directory.deleteRecursively()
        }
    }
}