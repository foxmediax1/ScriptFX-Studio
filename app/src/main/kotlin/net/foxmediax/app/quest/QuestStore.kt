
package net.foxmediax.app.quest

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption
import java.util.UUID

/**
 * Хранилище определений квестов проекта.
 *
 * Расположение:
 *
 * <project>/quests/<id>.fxquest
 *
 * Формат совместим с QuestRegistry из ScriptFX Mod.
 */
class QuestStore(
    projectRoot: File
) {

    private val projectRoot: File =
        projectRoot.canonicalFile

    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    companion object {
        private const val QUEST_DIRECTORY = "quests"
        private const val QUEST_EXTENSION = ".fxquest"
        private const val MAX_DEFINITION_SIZE = 1024L * 1024L
    }

    init {
        if (
            !this.projectRoot.exists() ||
            !this.projectRoot.isDirectory
        ) {
            throw IOException(
                "Папка проекта не существует: ${this.projectRoot.absolutePath}"
            )
        }
    }

    /**
     * Возвращает директорию квестов.
     *
     * При create=true создаёт каталог, если его ещё нет.
     */
    fun openFolder(
        create: Boolean = true
    ): File {
        return questDirectory(create)
            ?: throw IOException(
                "Не удалось открыть папку квестов."
            )
    }

    /**
     * Загружает все определения квестов.
     *
     * Повреждённые файлы не пропускаются молча:
     * ошибка чтения должна быть видна пользователю,
     * чтобы он не перезаписал потерянные данные.
     */
    fun list(): List<QuestDefinition> {
        val directory = questDirectory(create = false)
            ?: return emptyList()

        val entries = directory.listFiles()
            ?: throw IOException(
                "Не удалось прочитать папку квестов."
            )

        val files = entries
            .filter { file ->
                file.name.endsWith(
                    QUEST_EXTENSION,
                    ignoreCase = true
                )
            }
            .onEach { file ->
                rejectSymbolicLink(file)

                if (!file.isFile) {
                    throw IOException(
                        "Файл квеста имеет неправильный тип: ${file.name}"
                    )
                }

                ensureInside(directory, file)
            }
            .sortedBy {
                it.name.lowercase()
            }

        val result = linkedMapOf<String, QuestDefinition>()

        files.forEach { file ->
            val definition = readDefinition(file)
            val expectedId = file.name.dropLast(QUEST_EXTENSION.length)

            if (definition.id != expectedId) {
                throw IOException(
                    "ID внутри ${file.name} не совпадает с именем файла. " +
                            "Ожидался '$expectedId', получен '${definition.id}'."
                )
            }

            val previous = result.putIfAbsent(
                definition.id,
                definition
            )

            if (previous != null) {
                throw IOException(
                    "Найдено несколько определений квеста '${definition.id}'."
                )
            }
        }

        return result.values.sortedBy {
            it.id
        }
    }

    /**
     * Загружает один квест по ID.
     */
    fun get(
        id: String
    ): QuestDefinition? {
        validateId(id)

        val directory = questDirectory(create = false)
            ?: return null

        val file = File(
            directory,
            "$id$QUEST_EXTENSION"
        )

        rejectSymbolicLink(file)
        ensureInside(directory, file)

        if (!file.exists()) {
            return null
        }

        if (!file.isFile) {
            throw IOException(
                "Путь квеста '$id' не является файлом."
            )
        }

        val definition = readDefinition(file)

        if (definition.id != id) {
            throw IOException(
                "ID внутри файла $id$QUEST_EXTENSION " +
                        "не совпадает с именем файла."
            )
        }

        return definition
    }

    /**
     * Сохраняет определение квеста.
     *
     * Некорректные данные не записываются.
     */
    fun save(
        definition: QuestDefinition
    ): File {
        val issues = definition.validationIssues()

        require(issues.isEmpty()) {
            issues.joinToString("\n")
        }

        validateId(definition.id)

        val directory = questDirectory(create = true)
            ?: throw IOException(
                "Не удалось создать папку квестов."
            )

        val destination = File(
            directory,
            "${definition.id}$QUEST_EXTENSION"
        )

        rejectSymbolicLink(destination)
        ensureInside(directory, destination)

        val content = json.encodeToString(
            QuestDefinition.serializer(),
            definition
        )

        atomicWrite(
            destination,
            content
        )

        return destination
    }

    /**
     * Удаляет квест по ID.
     *
     * Другие файлы и каталоги не затрагиваются.
     */
    fun delete(
        id: String
    ): Boolean {
        validateId(id)

        val directory = questDirectory(create = false)
            ?: return false

        val file = File(
            directory,
            "$id$QUEST_EXTENSION"
        )

        rejectSymbolicLink(file)
        ensureInside(directory, file)

        if (!file.exists()) {
            return false
        }

        if (!file.isFile) {
            throw IOException(
                "Путь квеста '$id' не является обычным файлом."
            )
        }

        return Files.deleteIfExists(file.toPath())
    }

    // =====================================================
    // DIRECTORY
    // =====================================================

    private fun questDirectory(
        create: Boolean
    ): File? {
        val directory = File(
            projectRoot,
            QUEST_DIRECTORY
        )

        rejectSymbolicLink(directory)

        if (!directory.exists()) {
            if (!create) {
                return null
            }

            if (
                !directory.mkdirs() &&
                !directory.isDirectory
            ) {
                throw IOException(
                    "Не удалось создать папку квестов."
                )
            }
        }

        if (!directory.isDirectory) {
            throw IOException(
                "Путь quests существует, но не является папкой."
            )
        }

        ensureInside(
            projectRoot,
            directory
        )

        return directory
    }

    // =====================================================
    // VALIDATION
    // =====================================================

    private fun validateId(
        id: String
    ) {
        require(QuestDefinition.isValidId(id)) {
            "Некорректный ID квеста: '$id'. " +
                    "Разрешены строчные латинские буквы, цифры, дефис и подчёркивание."
        }
    }

    // =====================================================
    // READ
    // =====================================================

    private fun readDefinition(
        file: File
    ): QuestDefinition {
        rejectSymbolicLink(file)

        if (!file.isFile) {
            throw IOException(
                "Файл квеста недоступен: ${file.absolutePath}"
            )
        }

        ensureInside(
            file.parentFile
                ?: throw IOException(
                    "Не удалось определить папку файла квеста."
                ),
            file
        )

        if (file.length() > MAX_DEFINITION_SIZE) {
            throw IOException(
                "Файл квеста ${file.name} превышает допустимый размер."
            )
        }

        return try {
            json.decodeFromString(
                QuestDefinition.serializer(),
                file.readText(Charsets.UTF_8)
            )
        } catch (error: Exception) {
            throw IOException(
                "Не удалось прочитать квест ${file.name}: ${error.message}",
                error
            )
        }
    }

    // =====================================================
    // SAFE WRITE
    // =====================================================

    private fun atomicWrite(
        destination: File,
        content: String
    ) {
        val parent = destination.parentFile
            ?: throw IOException(
                "У файла квеста отсутствует родительская директория."
            )

        rejectSymbolicLink(destination)
        ensureInside(parent, destination)

        val temporary = File(
            parent,
            ".${destination.name}.${UUID.randomUUID()}.tmp"
        )

        rejectSymbolicLink(temporary)
        ensureInside(parent, temporary)

        try {
            temporary.writeText(
                content,
                Charsets.UTF_8
            )

            moveReplace(
                temporary,
                destination
            )
        } finally {
            Files.deleteIfExists(
                temporary.toPath()
            )
        }
    }

    private fun moveReplace(
        source: File,
        destination: File
    ) {
        try {
            Files.move(
                source.toPath(),
                destination.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(
                source.toPath(),
                destination.toPath(),
                StandardCopyOption.REPLACE_EXISTING
            )
        }
    }

    // =====================================================
    // PATH SAFETY
    // =====================================================

    private fun rejectSymbolicLink(
        file: File
    ) {
        if (Files.isSymbolicLink(file.toPath())) {
            throw IOException(
                "Символические ссылки запрещены: ${file.absolutePath}"
            )
        }
    }

    private fun ensureInside(
        parent: File,
        candidate: File
    ) {
        val parentPath = parent.canonicalFile.toPath()
        val candidatePath = candidate.canonicalFile.toPath()

        if (
            candidatePath == parentPath ||
            !candidatePath.startsWith(parentPath)
        ) {
            throw SecurityException(
                "Путь выходит за пределы разрешённой директории: " +
                        candidate.absolutePath
            )
        }
    }
}
