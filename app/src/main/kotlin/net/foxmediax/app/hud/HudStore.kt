package net.foxmediax.app.hud

import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.util.UUID

/**
 * Безопасное хранилище HUD-определений проекта.
 *
 * Расположение:
 *
 * <project>/hud/<id>.json
 *
 * JSON полностью совместим с HudRegistry из ScriptFX Mod.
 *
 * Хранилище:
 * - проверяет ID и соответствие имени файла;
 * - не перезаписывает неизвестные файлы;
 * - защищает сохранённые определения от внешних изменений;
 * - проверяет пути и символические ссылки;
 * - использует атомарную запись;
 * - сохраняет неизвестные JSON-поля через HudJsonCodec.
 */
class HudStore(
    projectRoot: File
) {

    private val projectRoot =
        projectRoot.canonicalFile

    companion object {
        private const val HUD_DIRECTORY = "hud"
        private const val HUD_EXTENSION = ".json"

        private const val MAX_DEFINITION_SIZE =
            2L * 1024L * 1024L

        private const val MAX_HUD_FILES = 10_000
    }

    init {
        if (
            !this.projectRoot.exists() ||
            !this.projectRoot.isDirectory
        ) {
            throw IOException(
                "Папка проекта не существует: " +
                        this.projectRoot.absolutePath
            )
        }
    }

    /**
     * Открывает папку HUD.
     *
     * При create=false отсутствующая директория
     * не создаётся.
     */
    @Synchronized
    fun openFolder(
        create: Boolean = true
    ): File {
        return hudDirectory(create)
            ?: throw IOException(
                "Папка HUD недоступна."
            )
    }

    /**
     * Загружает все HUD проекта.
     *
     * Повреждённые файлы, недопустимые ID
     * и несовпадение ID с именем файла
     * приводят к явной ошибке.
     */
    @Synchronized
    fun list(): List<HudDefinition> {
        val directory = hudDirectory(create = false)
            ?: return emptyList()

        val entries = directory.listFiles()
            ?: throw IOException(
                "Не удалось прочитать папку HUD."
            )

        val files = entries
            .filter { file ->
                file.name.endsWith(
                    HUD_EXTENSION,
                    ignoreCase = true
                )
            }
            .onEach { file ->
                rejectSymbolicLink(file)

                if (!file.isFile) {
                    throw IOException(
                        "Файл HUD имеет неправильный тип: ${file.name}"
                    )
                }

                ensureInside(directory, file)
            }
            .sortedBy {
                it.name.lowercase()
            }

        if (files.size > MAX_HUD_FILES) {
            throw IOException(
                "В проекте слишком много HUD-файлов."
            )
        }

        val definitions =
            linkedMapOf<String, HudDefinition>()

        files.forEach { file ->
            val definition = readDefinition(file)

            val expectedId = file.name.dropLast(
                HUD_EXTENSION.length
            )

            if (!HudDefinition.isValidId(expectedId)) {
                throw IOException(
                    "Недопустимый ID в имени HUD-файла: ${file.name}"
                )
            }

            if (definition.id != expectedId) {
                throw IOException(
                    "ID внутри ${file.name} не совпадает " +
                            "с именем файла. " +
                            "Ожидался '$expectedId', " +
                            "получен '${definition.id}'."
                )
            }

            if (definitions.putIfAbsent(
                    definition.id,
                    definition
                ) != null
            ) {
                throw IOException(
                    "Найдено несколько определений HUD '${definition.id}'."
                )
            }
        }

        return definitions.values.sortedBy {
            it.id
        }
    }

    /**
     * Загружает один HUD по ID.
     */
    @Synchronized
    fun get(
        id: String
    ): HudDefinition? {
        validateId(id)

        val directory = hudDirectory(create = false)
            ?: return null

        val file = findDefinitionFile(
            directory = directory,
            id = id
        ) ?: return null

        rejectSymbolicLink(file)
        ensureInside(directory, file)

        if (!file.isFile) {
            throw IOException(
                "Путь HUD '$id' не является обычным файлом."
            )
        }

        val definition = readDefinition(file)

        if (definition.id != id) {
            throw IOException(
                "ID внутри файла ${file.name} " +
                        "не совпадает с запрошенным ID '$id'."
            )
        }

        return definition
    }

    /**
     * Сохраняет HUD.
     *
     * Новый HUD не может перезаписать существующий файл.
     *
     * Существующий HUD можно обновить только в том случае,
     * если исходный файл не изменился после загрузки.
     *
     * Возвращает обновлённую модель с новой базовой версией.
     */
    @Synchronized
    fun save(
        definition: HudDefinition
    ): HudDefinition {
        val issues = definition.validationIssues()

        require(issues.isEmpty()) {
            issues.joinToString("\n")
        }

        validateId(definition.id)

        val directory = hudDirectory(create = true)
            ?: throw IOException(
                "Не удалось создать папку HUD."
            )

        val sourcePath = definition.sourceRelativePath

        val fileName = sourcePath
            ?: "${definition.id}$HUD_EXTENSION"

        validateStorageFileName(
            fileName = fileName,
            id = definition.id
        )

        val destination = File(
            directory,
            fileName
        )

        rejectSymbolicLink(destination)
        ensureInside(directory, destination)

        // Проверяем существующие определения,
        // включая возможные конфликты ID.
        val existing = list().firstOrNull {
            it.id == definition.id
        }

        val replaceExisting = sourcePath != null

        if (replaceExisting) {
            if (definition.sourceIdentifier != definition.id) {
                throw IOException(
                    "Изменение ID существующего HUD " +
                            "не поддерживается. " +
                            "Создай новый HUD с другим ID."
                )
            }

            val baseline = definition.sourceContent
                ?: throw IOException(
                    "Для сохранения HUD отсутствует исходная версия."
                )

            if (existing == null) {
                throw IOException(
                    "Исходный HUD больше не существует."
                )
            }

            if (existing.sourceRelativePath != sourcePath) {
                throw IOException(
                    "Путь исходного HUD изменился. " +
                            "Сохранение отменено."
                )
            }

            if (!destination.exists()) {
                throw IOException(
                    "Исходный файл HUD больше не существует."
                )
            }

            if (!destination.isFile) {
                throw IOException(
                    "Исходный путь HUD не является обычным файлом."
                )
            }

            val actualContent = destination.readText(
                Charsets.UTF_8
            )

            if (actualContent != baseline) {
                throw IOException(
                    "Файл HUD ${destination.name} изменён вне Studio. " +
                            "Сохранение отменено, чтобы не потерять изменения."
                )
            }
        } else {
            if (
                definition.sourceContent != null ||
                definition.sourceIdentifier != null
            ) {
                throw IOException(
                    "Некорректные данные исходной версии HUD."
                )
            }

            if (existing != null || destination.exists()) {
                throw IOException(
                    "HUD '${definition.id}' уже существует. " +
                            "Перезапись неизвестного файла запрещена."
                )
            }
        }

        val content = HudJsonCodec.encode(definition)

        atomicWrite(
            destination = destination,
            content = content,
            replaceExisting = replaceExisting
        )

        return HudJsonCodec.decode(
            content = content,
            sourceRelativePath = fileName
        )
    }

    /**
     * Удаляет только ранее загруженное определение HUD.
     *
     * Если файл изменился после загрузки, удаление запрещается.
     */
    @Synchronized
    fun delete(
        definition: HudDefinition
    ): Boolean {
        validateId(definition.id)

        val relativePath = definition.sourceRelativePath
            ?: return false

        validateStorageFileName(
            fileName = relativePath,
            id = definition.id
        )

        if (definition.sourceIdentifier != definition.id) {
            throw IOException(
                "ID HUD был изменён. Удаление отменено."
            )
        }

        val baseline = definition.sourceContent
            ?: throw IOException(
                "Отсутствует исходное содержимое HUD."
            )

        val directory = hudDirectory(create = false)
            ?: return false

        val file = File(
            directory,
            relativePath
        )

        rejectSymbolicLink(file)
        ensureInside(directory, file)

        if (!file.exists()) {
            return false
        }

        if (!file.isFile) {
            throw IOException(
                "Путь HUD не является обычным файлом."
            )
        }

        val currentDefinition = get(definition.id)
            ?: return false

        if (currentDefinition.sourceRelativePath != relativePath) {
            throw IOException(
                "Путь HUD изменился. Удаление отменено."
            )
        }

        val actualContent = file.readText(
            Charsets.UTF_8
        )

        if (actualContent != baseline) {
            throw IOException(
                "Файл HUD ${file.name} изменён вне Studio. " +
                        "Удаление отменено, чтобы не потерять изменения."
            )
        }

        return Files.deleteIfExists(
            file.toPath()
        )
    }

    // =====================================================
    // DIRECTORY
    // =====================================================

    private fun hudDirectory(
        create: Boolean
    ): File? {
        val directory = File(
            projectRoot,
            HUD_DIRECTORY
        )

        rejectSymbolicLink(directory)

        if (!directory.exists()) {
            if (!create) {
                return null
            }

            if (
                !directory.mkdir() &&
                !directory.isDirectory
            ) {
                throw IOException(
                    "Не удалось создать папку HUD."
                )
            }
        }

        rejectSymbolicLink(directory)

        if (!directory.isDirectory) {
            throw IOException(
                "Путь hud существует, но не является папкой."
            )
        }

        ensureInside(
            parent = projectRoot,
            candidate = directory
        )

        return directory
    }

    // =====================================================
    // FILE LOOKUP
    // =====================================================

    /**
     * Ищет файл по ID без учёта регистра расширения.
     *
     * Runtime также принимает .json в любом регистре.
     */
    private fun findDefinitionFile(
        directory: File,
        id: String
    ): File? {
        val entries = directory.listFiles()
            ?: throw IOException(
                "Не удалось прочитать папку HUD."
            )

        val matches = entries.filter { file ->
            if (!file.name.endsWith(
                    HUD_EXTENSION,
                    ignoreCase = true
                )
            ) {
                return@filter false
            }

            val fileId = file.name.dropLast(
                HUD_EXTENSION.length
            )

            fileId.equals(id, ignoreCase = true)
        }

        if (matches.size > 1) {
            throw IOException(
                "Найдено несколько файлов HUD с ID '$id'."
            )
        }

        return matches.singleOrNull()
    }

    /**
     * Проверяет, что путь является одним именем файла,
     * соответствующим ID HUD.
     */
    private fun validateStorageFileName(
        fileName: String,
        id: String
    ) {
        if (
            fileName.isBlank() ||
            fileName.startsWith(".") ||
            '/' in fileName ||
            '\\' in fileName ||
            ':' in fileName ||
            !fileName.equals(
                "$id$HUD_EXTENSION",
                ignoreCase = true
            )
        ) {
            throw IOException(
                "Недопустимый путь файла HUD: '$fileName'."
            )
        }
    }

    // =====================================================
    // VALIDATION
    // =====================================================

    private fun validateId(
        id: String
    ) {
        require(HudDefinition.isValidId(id)) {
            "Некорректный ID HUD: '$id'. " +
                    "Разрешены строчные латинские буквы, " +
                    "цифры, дефис и подчёркивание."
        }
    }

    // =====================================================
    // READ
    // =====================================================

    private fun readDefinition(
        file: File
    ): HudDefinition {
        rejectSymbolicLink(file)

        if (!file.isFile) {
            throw IOException(
                "Файл HUD недоступен: ${file.absolutePath}"
            )
        }

        if (file.length() > MAX_DEFINITION_SIZE) {
            throw IOException(
                "Файл ${file.name} превышает допустимый размер."
            )
        }

        val directory = file.parentFile
            ?: throw IOException(
                "Не удалось определить папку файла HUD."
            )

        ensureInside(
            parent = directory,
            candidate = file
        )

        val content = file.readText(
            Charsets.UTF_8
        )

        return try {
            HudJsonCodec.decode(
                content = content,
                sourceRelativePath = file.name
            )
        } catch (error: Exception) {
            throw IOException(
                "Не удалось прочитать HUD ${file.name}: " +
                        (error.message ?: "неизвестная ошибка"),
                error
            )
        }
    }

    // =====================================================
    // ATOMIC WRITE
    // =====================================================

    private fun atomicWrite(
        destination: File,
        content: String,
        replaceExisting: Boolean
    ) {
        val parent = destination.parentFile
            ?: throw IOException(
                "У файла HUD отсутствует родительская папка."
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
            Files.writeString(
                temporary.toPath(),
                content,
                Charsets.UTF_8,
                StandardOpenOption.CREATE_NEW,
                StandardOpenOption.WRITE
            )

            if (replaceExisting) {
                moveReplace(
                    source = temporary,
                    destination = destination
                )
            } else {
                moveNew(
                    source = temporary,
                    destination = destination
                )
            }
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

    /**
     * Перемещает новый файл без разрешения перезаписи.
     */
    private fun moveNew(
        source: File,
        destination: File
    ) {
        try {
            Files.move(
                source.toPath(),
                destination.toPath(),
                StandardCopyOption.ATOMIC_MOVE
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(
                source.toPath(),
                destination.toPath()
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

        if (!candidatePath.startsWith(parentPath)) {
            throw SecurityException(
                "Путь выходит за пределы разрешённой директории: " +
                        candidate.absolutePath
            )
        }
    }
}