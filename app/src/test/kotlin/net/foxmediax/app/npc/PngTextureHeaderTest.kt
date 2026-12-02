
package net.foxmediax.app.npc

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class PngTextureHeaderTest {

    @Test
    fun `reads valid png dimensions`() {
        val header = createHeader(
            width = 64,
            height = 32
        )

        assertEquals(
            PngTextureHeader.Dimensions(
                width = 64,
                height = 32
            ),
            PngTextureHeader.read(header)
        )
    }

    @Test
    fun `accepts maximum allowed pixel count`() {
        val header = createHeader(
            width = 8192,
            height = 4096
        )

        assertEquals(
            PngTextureHeader.Dimensions(
                width = 8192,
                height = 4096
            ),
            PngTextureHeader.read(header)
        )
    }

    @Test
    fun `rejects invalid png signature`() {
        val header = createHeader(64, 64)
        header[0] = 0

        assertFailsWith<IllegalArgumentException> {
            PngTextureHeader.read(header)
        }
    }

    @Test
    fun `rejects incomplete png header`() {
        assertFailsWith<IllegalArgumentException> {
            PngTextureHeader.read(ByteArray(16))
        }
    }

    @Test
    fun `rejects invalid ihdr length`() {
        val header = createHeader(64, 64)

        writeUInt32(
            bytes = header,
            offset = 8,
            value = 12
        )

        assertFailsWith<IllegalArgumentException> {
            PngTextureHeader.read(header)
        }
    }

    @Test
    fun `rejects missing ihdr block`() {
        val header = createHeader(64, 64)
        header[12] = 'I'.code.toByte()
        header[13] = 'D'.code.toByte()
        header[14] = 'A'.code.toByte()
        header[15] = 'T'.code.toByte()

        assertFailsWith<IllegalArgumentException> {
            PngTextureHeader.read(header)
        }
    }

    @Test
    fun `rejects zero width`() {
        val header = createHeader(0, 64)

        assertFailsWith<IllegalArgumentException> {
            PngTextureHeader.read(header)
        }
    }

    @Test
    fun `rejects zero height`() {
        val header = createHeader(64, 0)

        assertFailsWith<IllegalArgumentException> {
            PngTextureHeader.read(header)
        }
    }

    @Test
    fun `rejects excessive width`() {
        val header = createHeader(8193, 1)

        assertFailsWith<IllegalArgumentException> {
            PngTextureHeader.read(header)
        }
    }

    @Test
    fun `rejects excessive height`() {
        val header = createHeader(1, 8193)

        assertFailsWith<IllegalArgumentException> {
            PngTextureHeader.read(header)
        }
    }

    @Test
    fun `rejects excessive pixel count`() {
        val header = createHeader(
            width = 8192,
            height = 4097
        )

        assertFailsWith<IllegalArgumentException> {
            PngTextureHeader.read(header)
        }
    }

    private fun createHeader(
        width: Int,
        height: Int
    ): ByteArray {
        val bytes = ByteArray(
            PngTextureHeader.HEADER_SIZE
        )

        val signature = byteArrayOf(
            0x89.toByte(),
            0x50,
            0x4E,
            0x47,
            0x0D,
            0x0A,
            0x1A,
            0x0A
        )

        signature.copyInto(bytes)

        writeUInt32(
            bytes = bytes,
            offset = 8,
            value = 13
        )

        bytes[12] = 'I'.code.toByte()
        bytes[13] = 'H'.code.toByte()
        bytes[14] = 'D'.code.toByte()
        bytes[15] = 'R'.code.toByte()

        writeUInt32(
            bytes = bytes,
            offset = 16,
            value = width
        )

        writeUInt32(
            bytes = bytes,
            offset = 20,
            value = height
        )

        return bytes
    }

    private fun writeUInt32(
        bytes: ByteArray,
        offset: Int,
        value: Int
    ) {
        bytes[offset] = (value ushr 24).toByte()
        bytes[offset + 1] = (value ushr 16).toByte()
        bytes[offset + 2] = (value ushr 8).toByte()
        bytes[offset + 3] = value.toByte()
    }
}
