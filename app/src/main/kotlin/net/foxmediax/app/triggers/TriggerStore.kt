
package net.foxmediax.app.triggers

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
 * Хранилище JSON-триггеров проекта.
 *
 * Расположение:
 *
 * <project>/triggers/<id>.json
 *
 * Формат полностью совместим с TriggerRegistry из ScriptFX Mod.
 */
class TriggerStore(
    projectRoot: File
) {

    private val projectRoot: File =
        projectRoot.canonicalFile

    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
        explicitNulls = false
        ignoreUnknownKeys = true
    }

    companion object {
        private const val TRIGGER_DIRECTORY = "triggers"
        private const val TRIGGER_EXTENSION = ".json"

        private const val MAX_DEFINITION_SIZE =
            256L * 1024L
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
     * Возвращает директорию триггеров.
     *
     * При create=true создаёт каталог, если его ещё нет.
     */
    fun openFolder(
        create: Boolean = true
    ): File {
        return triggerDirectory(create)
            ?: throw IOException(
                "Не удалось открыть папку триггеров."
            )
    }

    /**
     * Загружает все определения триггеров.
     *
     * Повреждённые файлы и несоответствие ID имени файла
     * приводят к явной ошибке.
     */
    fun list(): List<TriggerDefinition> {
        val directory = triggerDirectory(create = false)
            ?: return emptyList()

        val entries = directory.listFiles()
            ?: throw IOException(
                "Не удалось прочитать папку триггеров."
            )

        val files = entries
            .filter { file ->
                file.name.endsWith(
                    TRIGGER_EXTENSION,
                    ignoreCase = true
                )
            }
            .onEach { file ->
                rejectSymbolicLink(file)

                if (!file.isFile) {
                    throw IOException(
                        "Файл триггера имеет неправильный тип: ${file.name}"
                    )
                }

                ensureInside(directory, file)
            }
            .sortedBy {
                it.name.lowercase()
            }

        val result = linkedMapOf<String, TriggerDefinition>()

        files.forEach { file ->
            val definition = readDefinition(file)
            val expectedId = file.name.dropLast(
                TRIGGER_EXTENSION.length
            )

            if (!TriggerDefinition.isValidId(expectedId)) {
                throw IOException(
                    "Недопустимый ID в имени файла триггера: ${file.name}"
                )
            }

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
                    "Найдено несколько определений триггера '${definition.id}'."
                )
            }
        }

        return result.values.sortedBy {
            it.id
        }
    }

    /**
     * Загружает один триггер по ID.
     */
    fun get(
        id: String
    ): TriggerDefinition? {
        validateId(id)

        val directory = triggerDirectory(create = false)
            ?: return null

        val file = File(
            directory,
            "$id$TRIGGER_EXTENSION"
        )

        rejectSymbolicLink(file)
        ensureInside(directory, file)

        if (!file.exists()) {
            return null
        }

        if (!file.isFile) {
            throw IOException(
                "Путь триггера '$id' не является файлом."
            )
        }

        val definition = readDefinition(file)

        if (definition.id != id) {
            throw IOException(
                "ID внутри файла $id$TRIGGER_EXTENSION " +
                        "не совпадает с именем файла."
            )
        }

        return definition
    }

    /**
     * Сохраняет триггер в JSON-файл.
     *
     * Некорректные данные не записываются.
     */
    fun save(
        definition: TriggerDefinition
    ): File {
        val issues = definition.validationIssues()

        require(issues.isEmpty()) {
            issues.joinToString("\n")
        }

        validateId(definition.id)

        val directory = triggerDirectory(create = true)
            ?: throw IOException(
                "Не удалось создать папку триггеров."
            )

        val destination = File(
            directory,
            "${definition.id}$TRIGGER_EXTENSION"
        )

        rejectSymbolicLink(destination)
        ensureInside(directory, destination)

        val content = json.encodeToString(
            TriggerDefinition.serializer(),
            definition
        )

        atomicWrite(
            destination = destination,
            content = content
        )

        return destination
    }

    /**
     * Удаляет один триггер.
     *
     * Другие JSON и каталоги не затрагиваются.
     */
    fun delete(
        id: String
    ): Boolean {
        validateId(id)

        val directory = triggerDirectory(create = false)
            ?: return false

        val file = File(
            directory,
            "$id$TRIGGER_EXTENSION"
        )

        rejectSymbolicLink(file)
        ensureInside(directory, file)

        if (!file.exists()) {
            return false
        }

        if (!file.isFile) {
            throw IOException(
                "Путь триггера '$id' не является обычным файлом."
            )
        }

        return Files.deleteIfExists(file.toPath())
    }

    // =====================================================
    // DIRECTORY
    // =====================================================

    private fun triggerDirectory(
        create: Boolean
    ): File? {
        val directory = File(
            projectRoot,
            TRIGGER_DIRECTORY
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
                    "Не удалось создать папку триггеров."
                )
            }
        }

        if (!directory.isDirectory) {
            throw IOException(
                "Путь triggers существует, но не является папкой."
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
        require(TriggerDefinition.isValidId(id)) {
            "Некорректный ID триггера: '$id'. " +
                    "Разрешены строчные латинские буквы, цифры, дефис и подчёркивание."
        }
    }

    // =====================================================
    // READ
    // =====================================================

    private fun readDefinition(
        file: File
    ): TriggerDefinition {
        rejectSymbolicLink(file)

        if (!file.isFile) {
            throw IOException(
                "Файл триггера недоступен: ${file.absolutePath}"
            )
        }

        ensureInside(
            file.parentFile
                ?: throw IOException(
                    "Не удалось определить папку файла триггера."
                ),
            file
        )

        if (file.length() > MAX_DEFINITION_SIZE) {
            throw IOException(
                "Файл триггера ${file.name} превышает допустимый размер."
            )
        }

        return try {
            json.decodeFromString(
                TriggerDefinition.serializer(),
                file.readText(Charsets.UTF_8)
            )
        } catch (error: Exception) {
            throw IOException(
                "Не удалось прочитать триггер ${file.name}: ${error.message}",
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
                "У файла триггера отсутствует родительская директория."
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
                source = temporary,
                destination = destination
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
