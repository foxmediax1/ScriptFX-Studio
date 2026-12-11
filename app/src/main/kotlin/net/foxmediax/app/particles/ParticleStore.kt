package net.foxmediax.app.particles

import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.util.UUID

/**
 * Безопасное хранилище Snowstorm-эффектов проекта.
 *
 * Расположение:
 *
 * <project>/particles/<name>.particle.json
 *
 * Для namespace, отличного от scriptfx:
 *
 * <project>/particles/<namespace>/<name>.particle.json
 *
 * Хранилище не перезаписывает неизвестные файлы и защищает
 * загруженные определения от внешних изменений.
 */
class ParticleStore(
    projectRoot: File
) {

    private val projectRoot =
        projectRoot.canonicalFile

    companion object {
        private const val PARTICLE_DIRECTORY = "particles"
        private const val PARTICLE_SUFFIX = ".particle.json"

        private const val MAX_DEFINITION_SIZE =
            2L * 1024L * 1024L

        private const val MAX_PARTICLE_FILES = 10_000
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
     * Открывает папку частиц.
     *
     * При create=false отсутствующая директория не создаётся.
     */
    @Synchronized
    fun openFolder(
        create: Boolean = true
    ): File =
        particleDirectory(create)
            ?: throw IOException(
                "Папка частиц недоступна."
            )

    /**
     * Загружает все Snowstorm-эффекты проекта.
     */
    @Synchronized
    fun list(): List<ParticleDefinition> {
        val directory = particleDirectory(create = false)
            ?: return emptyList()

        val files = mutableListOf<File>()

        collectParticleFiles(
            directory = directory,
            result = files
        )

        if (files.size > MAX_PARTICLE_FILES) {
            throw IOException(
                "В проекте слишком много файлов частиц."
            )
        }

        val definitions = mutableListOf<ParticleDefinition>()
        val identifiers = mutableSetOf<String>()

        files.sortedBy {
            it.relativeTo(directory).invariantSeparatorsPath
                .lowercase()
        }.forEach { file ->
            val relativePath = directory.toPath()
                .relativize(file.toPath())
                .toString()
                .replace(File.separatorChar, '/')

            val definition = readDefinition(
                file = file,
                relativePath = relativePath
            )

            if (!identifiers.add(definition.identifier)) {
                throw IOException(
                    "Найдено несколько файлов частицы " +
                            "'${definition.identifier}'."
                )
            }

            definitions += definition
        }

        return definitions.sortedBy {
            it.identifier
        }
    }

    /**
     * Загружает эффект по полному identifier.
     */
    @Synchronized
    fun get(
        identifier: String
    ): ParticleDefinition? {
        validateIdentifier(identifier)

        return list().firstOrNull {
            it.identifier == identifier
        }
    }

    /**
     * Сохраняет эффект.
     *
     * Новый эффект не может перезаписать существующий файл.
     * Существующий эффект сохраняется только при условии,
     * что файл не изменялся после загрузки в Studio.
     *
     * Возвращает обновлённую модель с новой базовой версией.
     */
    @Synchronized
    fun save(
        definition: ParticleDefinition
    ): ParticleDefinition {
        val issues = definition.validationIssues()

        require(issues.isEmpty()) {
            issues.joinToString("\n")
        }

        validateIdentifier(definition.identifier)

        val relativePath = definition.sourceRelativePath
            ?: relativePathFor(definition.identifier)

        val destination = resolveFile(
            relativePath = relativePath,
            createParents = true
        ) ?: throw IOException(
            "Не удалось определить путь файла частицы."
        )

        if (definition.sourceRelativePath != null) {
            if (definition.sourceIdentifier != definition.identifier) {
                throw IOException(
                    "Изменение ID существующей частицы пока не поддерживается. " +
                            "Создай новый эффект с другим ID."
                )
            }

            val baseline = definition.sourceContent
                ?: throw IOException(
                    "Для сохранения существующей частицы отсутствует исходная версия."
                )

            if (!destination.isFile) {
                throw IOException(
                    "Исходный файл частицы больше не существует."
                )
            }

            val currentContent = destination.readText(
                Charsets.UTF_8
            )

            if (currentContent != baseline) {
                throw IOException(
                    "Файл частицы ${destination.name} изменён вне Studio. " +
                            "Сохранение отменено, чтобы не потерять изменения."
                )
            }
        } else {
            if (
                destination.exists() ||
                Files.isSymbolicLink(destination.toPath())
            ) {
                throw IOException(
                    "Файл ${destination.name} уже существует. " +
                            "Перезапись неизвестного файла запрещена."
                )
            }
        }

        val duplicate = list().firstOrNull {
            it.identifier == definition.identifier &&
                    it.sourceRelativePath != relativePath
        }

        if (duplicate != null) {
            throw IOException(
                "Частица '${definition.identifier}' уже существует в другом файле."
            )
        }

        val content = ParticleJsonCodec.encode(definition)

        atomicWrite(
            destination = destination,
            content = content
        )

        return ParticleJsonCodec.decode(
            content = content,
            sourceRelativePath = relativePath
        )
    }

    /**
     * Удаляет только ранее загруженное определение.
     *
     * Если файл изменился после загрузки, удаление запрещается.
     */
    @Synchronized
    fun delete(
        definition: ParticleDefinition
    ): Boolean {
        validateIdentifier(definition.identifier)

        val relativePath = definition.sourceRelativePath
            ?: return false

        if (definition.sourceIdentifier != definition.identifier) {
            throw IOException(
                "ID частицы изменён. Удаление отменено."
            )
        }

        val baseline = definition.sourceContent
            ?: throw IOException(
                "Нет исходного содержимого для проверки удаления."
            )

        val file = resolveFile(
            relativePath = relativePath,
            createParents = false
        ) ?: return false

        if (!file.exists()) {
            return false
        }

        if (!file.isFile) {
            throw IOException(
                "Путь частицы не является обычным файлом."
            )
        }

        val actual = file.readText(Charsets.UTF_8)

        if (actual != baseline) {
            throw IOException(
                "Файл частицы ${file.name} изменён вне Studio. " +
                        "Удаление отменено."
            )
        }

        return Files.deleteIfExists(file.toPath())
    }

    // =====================================================
    // DIRECTORY
    // =====================================================

    private fun particleDirectory(
        create: Boolean
    ): File? {
        val directory = File(
            projectRoot,
            PARTICLE_DIRECTORY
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
                    "Не удалось создать папку particles."
                )
            }
        }

        if (!directory.isDirectory) {
            throw IOException(
                "Путь particles существует, но не является папкой."
            )
        }

        ensureInside(projectRoot, directory)

        return directory
    }

    private fun collectParticleFiles(
        directory: File,
        result: MutableList<File>
    ) {
        rejectSymbolicLink(directory)

        if (!directory.isDirectory) {
            throw IOException(
                "Недоступная папка частиц: ${directory.absolutePath}"
            )
        }

        val particleRoot = particleDirectory(create = false)
            ?: throw IOException(
                "Папка частиц недоступна."
            )

        ensureInside(
            parent = particleRoot,
            candidate = directory
        )

        val children = directory.listFiles()
            ?: throw IOException(
                "Не удалось прочитать папку: ${directory.absolutePath}"
            )

        children.sortedBy {
            it.name.lowercase()
        }.forEach { child ->
            if (child.name.startsWith(".")) {
                return@forEach
            }

            rejectSymbolicLink(child)

            if (child.isDirectory) {
                collectParticleFiles(
                    directory = child,
                    result = result
                )
                return@forEach
            }

            if (
                child.name.endsWith(
                    PARTICLE_SUFFIX,
                    ignoreCase = true
                )
            ) {
                if (!child.isFile) {
                    throw IOException(
                        "Файл частицы имеет неправильный тип: ${child.name}"
                    )
                }

                ensureInside(
                    parent = particleRoot,
                    candidate = child
                )

                result += child
            }
        }
    }

    private fun relativePathFor(
        identifier: String
    ): String {
        val namespace = identifier.substringBefore(':')
        val name = identifier.substringAfter(':')

        return if (namespace == "scriptfx") {
            "$name$PARTICLE_SUFFIX"
        } else {
            "$namespace/$name$PARTICLE_SUFFIX"
        }
    }

    private fun resolveFile(
        relativePath: String,
        createParents: Boolean
    ): File? {
        val segments = validateRelativePath(relativePath)

        val root = particleDirectory(
            create = createParents
        ) ?: return null

        var parent = root

        segments.dropLast(1).forEach { segment ->
            val next = File(parent, segment)

            rejectSymbolicLink(next)

            if (!next.exists()) {
                if (!createParents) {
                    return null
                }

                if (!next.mkdir() && !next.isDirectory) {
                    throw IOException(
                        "Не удалось создать папку частицы: ${next.absolutePath}"
                    )
                }
            }

            if (!next.isDirectory) {
                throw IOException(
                    "Путь частицы содержит файл вместо папки."
                )
            }

            ensureInside(root, next)
            parent = next
        }

        val file = File(
            parent,
            segments.last()
        )

        rejectSymbolicLink(file)
        ensureInside(root, file)

        return file
    }

    private fun validateRelativePath(
        relativePath: String
    ): List<String> {
        if (
            relativePath.isBlank() ||
            relativePath.startsWith("/") ||
            relativePath.contains('\\') ||
            relativePath.contains(':')
        ) {
            throw SecurityException(
                "Недопустимый относительный путь частицы."
            )
        }

        val segments = relativePath.split('/')

        if (
            segments.isEmpty() ||
            segments.any {
                it.isBlank() ||
                        it == "." ||
                        it == ".." ||
                        it.startsWith(".")
            } ||
            !segments.last().endsWith(
                PARTICLE_SUFFIX,
                ignoreCase = true
            )
        ) {
            throw SecurityException(
                "Небезопасный путь файла частицы: $relativePath"
            )
        }

        return segments
    }

    private fun validateIdentifier(
        identifier: String
    ) {
        require(
            ParticleDefinition.isValidIdentifier(identifier)
        ) {
            "Некорректный ID частицы: '$identifier'."
        }
    }

    // =====================================================
    // READ
    // =====================================================

    private fun readDefinition(
        file: File,
        relativePath: String
    ): ParticleDefinition {
        rejectSymbolicLink(file)

        if (!file.isFile) {
            throw IOException(
                "Файл частицы недоступен: ${file.absolutePath}"
            )
        }

        if (file.length() > MAX_DEFINITION_SIZE) {
            throw IOException(
                "Файл ${file.name} превышает допустимый размер."
            )
        }

        val particleRoot = particleDirectory(create = false)
            ?: throw IOException(
                "Папка частиц недоступна."
            )

        ensureInside(particleRoot, file)

        val content = file.readText(Charsets.UTF_8)

        return try {
            ParticleJsonCodec.decode(
                content = content,
                sourceRelativePath = relativePath
            )
        } catch (error: Exception) {
            throw IOException(
                "Не удалось прочитать частицу ${file.name}: " +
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
        content: String
    ) {
        val parent = destination.parentFile
            ?: throw IOException(
                "У файла частицы отсутствует родительская папка."
            )

        val particleRoot = particleDirectory(create = false)
            ?: throw IOException(
                "Папка частиц недоступна."
            )

        rejectSymbolicLink(destination)
        ensureInside(particleRoot, destination)
        ensureInside(particleRoot, parent)

        val temporary = File(
            parent,
            ".${destination.name}.${UUID.randomUUID()}.tmp"
        )

        rejectSymbolicLink(temporary)
        ensureInside(particleRoot, temporary)

        try {
            Files.writeString(
                temporary.toPath(),
                content,
                Charsets.UTF_8,
                StandardOpenOption.CREATE_NEW,
                StandardOpenOption.WRITE
            )

            try {
                Files.move(
                    temporary.toPath(),
                    destination.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(
                    temporary.toPath(),
                    destination.toPath(),
                    StandardCopyOption.REPLACE_EXISTING
                )
            }
        } finally {
            Files.deleteIfExists(
                temporary.toPath()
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

    /**
     * Проверяет, что кандидат находится внутри разрешённого пути
     * или совпадает с ним.
     *
     * Совпадение разрешено, поскольку при обходе дерева частиц
     * корневая папка particles сама является проверяемой директорией.
     *
     * Path.startsWith сравнивает компоненты пути, а не строковый префикс,
     * поэтому соседняя папка с похожим именем не проходит проверку.
     */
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