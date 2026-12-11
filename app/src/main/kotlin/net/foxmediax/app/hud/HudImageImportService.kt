package net.foxmediax.app.hud

import net.foxmediax.app.npc.PngTextureHeader
import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption

data class HudImportedImage(
    val relativePath: String,
    val file: File,
    val width: Int,
    val height: Int,
    val sizeBytes: Long
)

class HudImageImportService(
    projectRoot: File
) {

    private val projectRoot =
        projectRoot.canonicalFile.toPath()

    companion object {
        const val MAX_IMAGE_BYTES =
            64L * 1024L * 1024L

        private const val MAX_FILE_NAME_LENGTH = 100
        private const val MAX_COLLISION_ATTEMPTS = 10_000

        private val INVALID_FILE_NAME =
            Regex("[^a-zA-Z0-9._-]")

        private val WINDOWS_RESERVED_NAMES = setOf(
            "con",
            "prn",
            "aux",
            "nul",
            "com1",
            "com2",
            "com3",
            "com4",
            "com5",
            "com6",
            "com7",
            "com8",
            "com9",
            "lpt1",
            "lpt2",
            "lpt3",
            "lpt4",
            "lpt5",
            "lpt6",
            "lpt7",
            "lpt8",
            "lpt9"
        )
    }

    init {
        if (
            !Files.isDirectory(
                this.projectRoot,
                LinkOption.NOFOLLOW_LINKS
            )
        ) {
            throw IOException(
                "Папка проекта недоступна."
            )
        }
    }

    fun importPng(
        source: File
    ): HudImportedImage {
        val sourcePath = source.absoluteFile
            .toPath()
            .normalize()

        if (
            Files.isSymbolicLink(sourcePath) ||
            !Files.isRegularFile(
                sourcePath,
                LinkOption.NOFOLLOW_LINKS
            )
        ) {
            throw IOException(
                "Выбранный файл не является обычным файлом."
            )
        }

        if (!source.name.endsWith(".png", ignoreCase = true)) {
            throw IOException(
                "Для HUD разрешены только PNG-файлы."
            )
        }

        val initialSize = Files.size(sourcePath)

        if (
            initialSize <
            PngTextureHeader.HEADER_SIZE.toLong()
        ) {
            throw IOException(
                "PNG-файл слишком короткий."
            )
        }

        if (initialSize > MAX_IMAGE_BYTES) {
            throw IOException(
                "PNG превышает допустимый размер 64 MB."
            )
        }

        val bytes = Files.readAllBytes(sourcePath)

        if (bytes.size.toLong() != initialSize) {
            throw IOException(
                "Файл изменился во время чтения."
            )
        }

        val dimensions = try {
            PngTextureHeader.read(bytes)
        } catch (error: Exception) {
            throw IOException(
                "Некорректный PNG: ${error.message}",
                error
            )
        }

        val directory = ensureTextureDirectory()

        val baseName = sanitizeFileName(
            source.nameWithoutExtension
        )

        val temporary = Files.createTempFile(
            directory,
            ".hud-image-",
            ".tmp"
        )

        var reservedDestination: Path? = null

        try {
            Files.write(
                temporary,
                bytes,
                StandardOpenOption.TRUNCATE_EXISTING,
                StandardOpenOption.WRITE
            )

            val destination = reserveDestination(
                directory = directory,
                baseName = baseName
            )

            reservedDestination = destination

            moveReservedFile(
                source = temporary,
                destination = destination
            )

            val fileName = destination.fileName.toString()

            return HudImportedImage(
                relativePath = "textures/$fileName",
                file = destination.toFile(),
                width = dimensions.width,
                height = dimensions.height,
                sizeBytes = bytes.size.toLong()
            )
        } catch (error: Exception) {
            reservedDestination?.let { destination ->
                runCatching {
                    Files.deleteIfExists(destination)
                }
            }

            throw error
        } finally {
            Files.deleteIfExists(temporary)
        }
    }

    private fun ensureTextureDirectory(): Path {
        val hudDirectory = projectRoot.resolve("hud")
        val textureDirectory = hudDirectory.resolve("textures")

        ensureDirectory(hudDirectory)
        ensureDirectory(textureDirectory)

        return textureDirectory
    }

    private fun ensureDirectory(
        path: Path
    ) {
        val normalized = path.toAbsolutePath().normalize()

        if (!normalized.startsWith(projectRoot)) {
            throw SecurityException(
                "Путь каталога выходит за границы проекта."
            )
        }

        if (Files.exists(normalized, LinkOption.NOFOLLOW_LINKS)) {
            if (
                Files.isSymbolicLink(normalized) ||
                !Files.isDirectory(
                    normalized,
                    LinkOption.NOFOLLOW_LINKS
                )
            ) {
                throw IOException(
                    "Недопустимый каталог: $normalized"
                )
            }
        } else {
            Files.createDirectory(normalized)
        }

        val real = normalized.toRealPath()

        if (!real.startsWith(projectRoot)) {
            throw SecurityException(
                "Каталог текстур находится за пределами проекта."
            )
        }
    }

    private fun sanitizeFileName(
        value: String
    ): String {
        val sanitized = value
            .replace(INVALID_FILE_NAME, "_")
            .trim('.', '_', ' ')
            .take(MAX_FILE_NAME_LENGTH)

        val result = sanitized.ifBlank {
            "image"
        }

        val reserved = result.substringBefore('.')
            .lowercase() in WINDOWS_RESERVED_NAMES

        return if (reserved) {
            "image_$result"
        } else {
            result
        }
    }

    private fun reserveDestination(
        directory: Path,
        baseName: String
    ): Path {
        for (index in 1..MAX_COLLISION_ATTEMPTS) {
            val fileName = if (index == 1) {
                "$baseName.png"
            } else {
                "$baseName-$index.png"
            }

            val destination = directory.resolve(fileName)

            try {
                Files.createFile(destination)
                return destination
            } catch (_: FileAlreadyExistsException) {
                // Имя занято — пробуем следующее.
            }
        }

        throw IOException(
            "Не удалось подобрать свободное имя для PNG."
        )
    }

    private fun moveReservedFile(
        source: Path,
        destination: Path
    ) {
        try {
            Files.move(
                source,
                destination,
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(
                source,
                destination,
                StandardCopyOption.REPLACE_EXISTING
            )
        }
    }
}