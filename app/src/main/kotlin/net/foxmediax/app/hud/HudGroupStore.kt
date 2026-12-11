package net.foxmediax.app.hud

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import net.foxmediax.app.project.ProjectService
import java.io.File
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

class HudGroupStore(
    private val dataRoot: File = ProjectService().studioDataRoot()
) {

    @Serializable
    private data class StoredGroups(
        val format: String,
        val version: Int,
        val projectPath: String,
        val hudId: String,
        val groups: List<HudGroup>,
        val savedAtMillis: Long
    )

    private companion object {
        const val FORMAT = "scriptfx-studio-hud-groups"
        const val VERSION = 1

        const val DIRECTORY_NAME = "HudGroups"

        const val MAX_FILE_SIZE = 2L * 1024L * 1024L
    }

    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    // =====================================================
    // LOAD
    // =====================================================

    @Synchronized
    fun load(
        projectRoot: File,
        hudId: String,
        availableElementIds: Set<String>
    ): List<HudGroup> {
        validateHudId(hudId)

        val root = resolveProjectRoot(projectRoot)

        val file = resolveStoreFile(
            projectRoot = root,
            hudId = hudId,
            createDirectory = false
        ) ?: return emptyList()

        val filePath = file.toPath()

        // Отсутствие файла означает отсутствие сохранённых групп.
        // NOFOLLOW_LINKS позволяет отдельно обнаружить даже
        // символическую ссылку, ведущую на отсутствующий объект.
        if (!Files.exists(
                filePath,
                LinkOption.NOFOLLOW_LINKS
            )
        ) {
            return emptyList()
        }

        // Символические ссылки запрещены.
        rejectSymbolicLink(file)

        // Существующий объект должен быть обычным файлом.
        if (!Files.isRegularFile(
                filePath,
                LinkOption.NOFOLLOW_LINKS
            )
        ) {
            throw IOException(
                "Файл групп HUD имеет неправильный тип."
            )
        }

        if (Files.size(filePath) > MAX_FILE_SIZE) {
            throw IOException(
                "Файл групп HUD превышает допустимый размер."
            )
        }

        val record = try {
            json.decodeFromString<StoredGroups>(
                file.readText(StandardCharsets.UTF_8)
            )
        } catch (error: Exception) {
            throw IOException(
                "Не удалось прочитать группы HUD: ${error.message}",
                error
            )
        }

        if (
            record.format != FORMAT ||
            record.version != VERSION
        ) {
            throw IOException(
                "Неподдерживаемый формат метаданных групп HUD."
            )
        }

        if (record.projectPath != root.path) {
            throw IOException(
                "Метаданные групп относятся к другому проекту."
            )
        }

        if (record.hudId != hudId) {
            throw IOException(
                "Метаданные групп относятся к другому HUD."
            )
        }

        val issues = HudGroupEditor.validationIssues(
            record.groups
        )

        if (issues.isNotEmpty()) {
            throw IOException(
                issues.joinToString("\n")
            )
        }

        // Удаляем ссылки на элементы, которых больше нет в HUD.
        // Сами группы сохраняются, даже если временно стали пустыми.
        return record.groups.map { group ->
            group.copy(
                elementIds = group.elementIds.filter {
                    it in availableElementIds
                }
            )
        }
    }

    // =====================================================
    // SAVE
    // =====================================================

    @Synchronized
    fun save(
        projectRoot: File,
        hudId: String,
        groups: List<HudGroup>,
        availableElementIds: Set<String>
    ) {
        validateHudId(hudId)

        val root = resolveProjectRoot(projectRoot)

        val issues = HudGroupEditor.validationIssues(groups)

        require(issues.isEmpty()) {
            issues.joinToString("\n")
        }

        val unknownElements = groups
            .flatMap { it.elementIds }
            .filterNot {
                it in availableElementIds
            }
            .distinct()

        require(unknownElements.isEmpty()) {
            "Группы ссылаются на отсутствующие элементы: " +
                    unknownElements.joinToString(", ")
        }

        // Пустой список групп означает удаление метаданных.
        if (groups.isEmpty()) {
            delete(root, hudId)
            return
        }

        val file = resolveStoreFile(
            projectRoot = root,
            hudId = hudId,
            createDirectory = true
        ) ?: throw IOException(
            "Не удалось открыть хранилище групп HUD."
        )

        rejectSymbolicLink(file)

        val record = StoredGroups(
            format = FORMAT,
            version = VERSION,
            projectPath = root.path,
            hudId = hudId,
            groups = groups,
            savedAtMillis = System.currentTimeMillis()
        )

        val content = json.encodeToString(record)

        val contentSize = content
            .toByteArray(StandardCharsets.UTF_8)
            .size

        if (contentSize > MAX_FILE_SIZE) {
            throw IOException(
                "Метаданные групп HUD превышают допустимый размер."
            )
        }

        atomicWrite(
            file = file,
            content = content
        )
    }

    // =====================================================
    // DELETE
    // =====================================================

    @Synchronized
    fun delete(
        projectRoot: File,
        hudId: String
    ): Boolean {
        validateHudId(hudId)

        val root = resolveProjectRoot(projectRoot)

        val file = resolveStoreFile(
            projectRoot = root,
            hudId = hudId,
            createDirectory = false
        ) ?: return false

        val filePath = file.toPath()

        rejectSymbolicLink(file)

        if (!Files.exists(
                filePath,
                LinkOption.NOFOLLOW_LINKS
            )
        ) {
            return false
        }

        if (!Files.isRegularFile(
                filePath,
                LinkOption.NOFOLLOW_LINKS
            )
        ) {
            throw IOException(
                "Файл метаданных групп HUD имеет неправильный тип."
            )
        }

        return Files.deleteIfExists(filePath)
    }

    // =====================================================
    // PATHS
    // =====================================================

    private fun resolveProjectRoot(
        projectRoot: File
    ): File {
        val absolute = projectRoot.absoluteFile
            .toPath()
            .normalize()

        rejectSymbolicLink(absolute.toFile())

        val canonical = projectRoot.canonicalFile

        if (!Files.isDirectory(
                canonical.toPath(),
                LinkOption.NOFOLLOW_LINKS
            )
        ) {
            throw IOException(
                "Папка проекта недоступна."
            )
        }

        return canonical
    }

    private fun resolveStoreFile(
        projectRoot: File,
        hudId: String,
        createDirectory: Boolean
    ): File? {
        val rawDataRoot = dataRoot.absoluteFile
            .toPath()
            .normalize()

        rejectSymbolicLink(rawDataRoot.toFile())

        // AppData может ещё не существовать.
        if (!Files.exists(
                rawDataRoot,
                LinkOption.NOFOLLOW_LINKS
            )
        ) {
            if (!createDirectory) {
                return null
            }

            Files.createDirectories(rawDataRoot)
        }

        if (!Files.isDirectory(
                rawDataRoot,
                LinkOption.NOFOLLOW_LINKS
            )) {
            throw IOException(
                "Каталог данных ScriptFX Studio недоступен."
            )
        }

        val canonicalDataRoot = rawDataRoot
            .toFile()
            .canonicalFile

        val directory = File(
            canonicalDataRoot,
            DIRECTORY_NAME
        )

        rejectSymbolicLink(directory)

        if (!directory.exists()) {
            if (!createDirectory) {
                return null
            }

            if (
                !directory.mkdir() &&
                !directory.isDirectory
            ) {
                throw IOException(
                    "Не удалось создать каталог групп HUD."
                )
            }
        }

        rejectSymbolicLink(directory)

        if (!directory.isDirectory) {
            throw IOException(
                "Каталог групп HUD имеет неправильный тип."
            )
        }

        val directoryPath = directory
            .canonicalFile
            .toPath()

        val dataRootPath = canonicalDataRoot.toPath()

        if (!directoryPath.startsWith(dataRootPath)) {
            throw SecurityException(
                "Каталог групп находится за пределами AppData."
            )
        }

        // Каждый проект и каждый HUD имеют отдельный файл.
        val fileName = sha256(
            "${projectRoot.path}\n$hudId"
        ) + ".json"

        val file = File(
            directoryPath.toFile(),
            fileName
        )

        rejectSymbolicLink(file)

        val filePath = file.absoluteFile
            .toPath()
            .normalize()

        if (!filePath.startsWith(directoryPath)) {
            throw SecurityException(
                "Путь файла групп выходит за пределы хранилища."
            )
        }

        return file
    }

    private fun validateHudId(
        hudId: String
    ) {
        require(HudDefinition.isValidId(hudId)) {
            "Некорректный ID HUD: '$hudId'."
        }
    }

    // =====================================================
    // ATOMIC WRITE
    // =====================================================

    private fun atomicWrite(
        file: File,
        content: String
    ) {
        val directory = file.parentFile
            ?: throw IOException(
                "Не удалось определить каталог метаданных."
            )

        rejectSymbolicLink(directory)
        rejectSymbolicLink(file)

        val temporary = Files.createTempFile(
            directory.toPath(),
            ".${file.name}.",
            ".tmp"
        )

        try {
            Files.writeString(
                temporary,
                content,
                StandardCharsets.UTF_8
            )

            try {
                Files.move(
                    temporary,
                    file.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(
                    temporary,
                    file.toPath(),
                    StandardCopyOption.REPLACE_EXISTING
                )
            }
        } finally {
            Files.deleteIfExists(temporary)
        }
    }

    // =====================================================
    // SAFETY
    // =====================================================

    private fun rejectSymbolicLink(
        file: File
    ) {
        if (Files.isSymbolicLink(file.toPath())) {
            throw IOException(
                "Символическая ссылка запрещена: ${file.absolutePath}"
            )
        }
    }

    // =====================================================
    // SHA-256
    // =====================================================

    private fun sha256(
        value: String
    ): String {
        val digest = MessageDigest.getInstance("SHA-256")

        val bytes = digest.digest(
            value.toByteArray(StandardCharsets.UTF_8)
        )

        return bytes.joinToString("") {
            "%02x".format(it.toInt() and 0xFF)
        }
    }
}