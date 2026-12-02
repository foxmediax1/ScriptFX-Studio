
package net.foxmediax.app.npc

object PngTextureHeader {

    const val HEADER_SIZE = 24
    const val MAX_DIMENSION = 8192
    const val MAX_PIXELS = 33_554_432L

    data class Dimensions(
        val width: Int,
        val height: Int
    )

    private val PNG_SIGNATURE = byteArrayOf(
        0x89.toByte(),
        0x50,
        0x4E,
        0x47,
        0x0D,
        0x0A,
        0x1A,
        0x0A
    )

    /**
     * Проверяет PNG-заголовок и извлекает размеры изображения
     * до передачи файла декодеру.
     *
     * Проверяются:
     * - сигнатура PNG;
     * - длина IHDR;
     * - название первого блока IHDR;
     * - допустимые размеры изображения;
     * - максимальное количество пикселей.
     *
     * CRC блока проверяется декодером изображения.
     */
    fun read(bytes: ByteArray): Dimensions {
        require(bytes.size >= HEADER_SIZE) {
            "PNG-файл слишком короткий или повреждён."
        }

        validateSignature(bytes)
        validateIhdr(bytes)

        val width = readUnsignedInt(
            bytes = bytes,
            offset = 16
        )

        val height = readUnsignedInt(
            bytes = bytes,
            offset = 20
        )

        require(width in 1L..MAX_DIMENSION.toLong()) {
            "Недопустимая ширина PNG: $width."
        }

        require(height in 1L..MAX_DIMENSION.toLong()) {
            "Недопустимая высота PNG: $height."
        }

        require(width * height <= MAX_PIXELS) {
            "PNG содержит слишком много пикселей."
        }

        return Dimensions(
            width = width.toInt(),
            height = height.toInt()
        )
    }

    private fun validateSignature(bytes: ByteArray) {
        PNG_SIGNATURE.forEachIndexed { index, expected ->
            require(bytes[index] == expected) {
                "Файл не является корректным PNG."
            }
        }
    }

    private fun validateIhdr(bytes: ByteArray) {
        val chunkLength = readUnsignedInt(
            bytes = bytes,
            offset = 8
        )

        require(chunkLength == 13L) {
            "Некорректная длина PNG-блока IHDR."
        }

        val validType =
            bytes[12] == 'I'.code.toByte() &&
                    bytes[13] == 'H'.code.toByte() &&
                    bytes[14] == 'D'.code.toByte() &&
                    bytes[15] == 'R'.code.toByte()

        require(validType) {
            "PNG не содержит корректный блок IHDR."
        }
    }

    /**
     * Читает беззнаковое 32-битное число
     * в формате Big Endian.
     */
    private fun readUnsignedInt(
        bytes: ByteArray,
        offset: Int
    ): Long {
        return (
                (bytes[offset].toLong() and 0xFFL) shl 24
                ) or (
                (bytes[offset + 1].toLong() and 0xFFL) shl 16
                ) or (
                (bytes[offset + 2].toLong() and 0xFFL) shl 8
                ) or (
                bytes[offset + 3].toLong() and 0xFFL
                )
    }
}
