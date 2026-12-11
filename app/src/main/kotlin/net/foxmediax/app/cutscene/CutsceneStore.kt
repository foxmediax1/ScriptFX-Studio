
package net.foxmediax.app.cutscene

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.util.UUID

class CutsceneStore(
    projectRoot: File
) {

    private val projectRoot =
        projectRoot.canonicalFile

    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
        explicitNulls = false
        ignoreUnknownKeys = true
    }

    companion object {
        private val INTERNAL_DIRECTORY =
            listOf(".studio", "cutscenes")

        private val RUNTIME_DIRECTORY =
            listOf("scripts", "cutscenes")

        private const val METADATA_EXTENSION = ".json"
        private const val SCRIPT_PREFIX = "cutscene_"
        private const val SCRIPT_EXTENSION = ".sfxs"

        private const val MAX_DEFINITION_SIZE =
            512L * 1024L
    }

    init {
        if (!this.projectRoot.isDirectory) {
            throw IOException(
                "Папка проекта не существует: ${this.projectRoot.absolutePath}"
            )
        }
    }

    /**
     * Папка с редактируемыми JSON-определениями.
     *
     * Эти данные не должны попадать в Minecraft runtime.
     */
    fun openFolder(
        create: Boolean = true
    ): File =
        resolveDirectory(
            INTERNAL_DIRECTORY,
            create
        ) ?: throw IOException(
            "Папка данных катсцен недоступна."
        )

    /**
     * Папка со сгенерированными .sfxs.
     */
    fun openRuntimeFolder(
        create: Boolean = true
    ): File =
        resolveDirectory(
            RUNTIME_DIRECTORY,
            create
        ) ?: throw IOException(
            "Папка runtime-катсцен недоступна."
        )

    fun list(): List<CutsceneDefinition> {
        val directory = resolveDirectory(
            INTERNAL_DIRECTORY,
            create = false
        ) ?: return emptyList()

        val entries = directory.listFiles()
            ?: throw IOException(
                "Не удалось прочитать папку катсцен."
            )

        val files = entries
            .filter {
                it.name.endsWith(
                    METADATA_EXTENSION,
                    ignoreCase = true
                )
            }
            .onEach { file ->
                rejectSymbolicLink(file)

                if (!file.isFile) {
                    throw IOException(
                        "Файл определения катсцены имеет неправильный тип: ${file.name}"
                    )
                }

                ensureInside(directory, file)
            }
            .sortedBy {
                it.name.lowercase()
            }

        val result = mutableListOf<CutsceneDefinition>()

        for (file in files) {
            val expectedId = file.name.dropLast(
                METADATA_EXTENSION.length
            )

            if (!CutsceneDefinition.isValidId(expectedId)) {
                throw IOException(
                    "Недопустимый ID в имени файла катсцены: ${file.name}"
                )
            }

            val definition = readDefinition(file)

            if (definition.id != expectedId) {
                throw IOException(
                    "ID внутри ${file.name} не совпадает с именем файла."
                )
            }

            result += definition
        }

        return result.sortedBy {
            it.id
        }
    }

    fun get(
        id: String
    ): CutsceneDefinition? {
        validateId(id)

        val directory = resolveDirectory(
            INTERNAL_DIRECTORY,
            create = false
        ) ?: return null

        val file = File(
            directory,
            "$id$METADATA_EXTENSION"
        )

        rejectSymbolicLink(file)
        ensureInside(directory, file)

        if (!file.exists()) {
            return null
        }

        if (!file.isFile) {
            throw IOException(
                "Путь определения катсцены '$id' не является файлом."
            )
        }

        val definition = readDefinition(file)

        if (definition.id != id) {
            throw IOException(
                "ID внутри определения не совпадает с '$id'."
            )
        }

        return definition
    }

    /**
     * Сохраняет JSON редактора и runtime .sfxs.
     *
     * Если runtime-файл уже существует, он должен совпадать
     * с предыдущей версией, сгенерированной этим хранилищем.
     */
    fun save(
        definition: CutsceneDefinition
    ): File {
        val issues = definition.validationIssues()

        require(issues.isEmpty()) {
            issues.joinToString("\n")
        }

        validateId(definition.id)

        val metadataDirectory = openFolder(create = true)
        val runtimeDirectory = openRuntimeFolder(create = true)

        val metadataFile = File(
            metadataDirectory,
            "${definition.id}$METADATA_EXTENSION"
        )

        val runtimeFile = File(
            runtimeDirectory,
            "$SCRIPT_PREFIX${definition.id}$SCRIPT_EXTENSION"
        )

        rejectSymbolicLink(metadataFile)
        rejectSymbolicLink(runtimeFile)

        ensureInside(metadataDirectory, metadataFile)
        ensureInside(runtimeDirectory, runtimeFile)

        val previousDefinition = if (metadataFile.exists()) {
            readDefinition(metadataFile).also {
                if (it.id != definition.id) {
                    throw IOException(
                        "ID существующего определения не совпадает с именем файла."
                    )
                }
            }
        } else {
            null
        }

        val previousScript = if (runtimeFile.exists()) {
            if (!runtimeFile.isFile) {
                throw IOException(
                    "Runtime-путь катсцены не является обычным файлом."
                )
            }

            if (previousDefinition == null) {
                throw IOException(
                    "Runtime-файл ${runtimeFile.name} уже существует, " +
                            "но не зарегистрирован в данных Studio. " +
                            "Перезапись запрещена."
                )
            }

            val actualContent = runtimeFile.readText(Charsets.UTF_8)
            val expectedContent =
                CutsceneScriptGenerator.generate(previousDefinition)

            if (actualContent != expectedContent) {
                throw IOException(
                    "Runtime-файл ${runtimeFile.name} изменён вне Studio. " +
                            "Сохранение отменено, чтобы не потерять ручные изменения."
                )
            }

            actualContent
        } else {
            null
        }

        ensureNoScriptNameConflict(runtimeFile)

        val generatedScript =
            CutsceneScriptGenerator.generate(definition)

        val metadataContent = json.encodeToString(
            CutsceneDefinition.serializer(),
            definition
        )

        try {
            atomicWrite(
                destination = runtimeFile,
                content = generatedScript
            )

            atomicWrite(
                destination = metadataFile,
                content = metadataContent
            )
        } catch (error: Exception) {
            try {
                if (previousScript != null) {
                    atomicWrite(
                        destination = runtimeFile,
                        content = previousScript
                    )
                } else {
                    Files.deleteIfExists(
                        runtimeFile.toPath()
                    )
                }
            } catch (rollbackError: Exception) {
                error.addSuppressed(rollbackError)
            }

            throw error
        }

        return runtimeFile
    }

    /**
     * Удаляет определение и связанный runtime-сценарий.
     *
     * Ручные изменения runtime-файла защищены.
     */
    fun delete(
        id: String
    ): Boolean {
        validateId(id)

        val metadataDirectory = resolveDirectory(
            INTERNAL_DIRECTORY,
            create = false
        ) ?: return false

        val runtimeDirectory = resolveDirectory(
            RUNTIME_DIRECTORY,
            create = false
        )

        val metadataFile = File(
            metadataDirectory,
            "$id$METADATA_EXTENSION"
        )

        rejectSymbolicLink(metadataFile)
        ensureInside(metadataDirectory, metadataFile)

        if (!metadataFile.exists()) {
            return false
        }

        val definition = readDefinition(metadataFile)

        if (definition.id != id) {
            throw IOException(
                "ID внутри определения не совпадает с '$id'."
            )
        }

        val runtimeFile = runtimeDirectory?.let {
            File(
                it,
                "$SCRIPT_PREFIX$id$SCRIPT_EXTENSION"
            )
        }

        var previousScript: String? = null

        if (runtimeFile != null) {
            val runtimeParent = runtimeFile.parentFile
                ?: throw IOException(
                    "Не удалось определить папку runtime-катсцен."
                )

            rejectSymbolicLink(runtimeFile)
            ensureInside(runtimeParent, runtimeFile)

            if (runtimeFile.exists()) {
                if (!runtimeFile.isFile) {
                    throw IOException(
                        "Runtime-путь катсцены не является обычным файлом."
                    )
                }

                previousScript = runtimeFile.readText(Charsets.UTF_8)

                val expected =
                    CutsceneScriptGenerator.generate(definition)

                if (previousScript != expected) {
                    throw IOException(
                        "Runtime-файл ${runtimeFile.name} изменён вручную. " +
                                "Удаление отменено."
                    )
                }
            }
        }

        try {
            if (runtimeFile != null) {
                Files.deleteIfExists(runtimeFile.toPath())
            }

            Files.deleteIfExists(metadataFile.toPath())
        } catch (error: Exception) {
            if (
                previousScript != null &&
                runtimeFile != null &&
                !runtimeFile.exists()
            ) {
                try {
                    atomicWrite(
                        destination = runtimeFile,
                        content = previousScript
                    )
                } catch (rollbackError: Exception) {
                    error.addSuppressed(rollbackError)
                }
            }

            throw error
        }

        return true
    }

    private fun validateId(
        id: String
    ) {
        require(CutsceneDefinition.isValidId(id)) {
            "Некорректный ID катсцены: '$id'."
        }
    }

    private fun readDefinition(
        file: File
    ): CutsceneDefinition {
        rejectSymbolicLink(file)

        if (!file.isFile) {
            throw IOException(
                "Файл определения катсцены недоступен: ${file.absolutePath}"
            )
        }

        if (file.length() > MAX_DEFINITION_SIZE) {
            throw IOException(
                "Файл определения катсцены ${file.name} слишком большой."
            )
        }

        return try {
            val definition = json.decodeFromString(
                CutsceneDefinition.serializer(),
                file.readText(Charsets.UTF_8)
            )

            val issues = definition.validationIssues()

            if (issues.isNotEmpty()) {
                throw IOException(
                    "Определение катсцены ${file.name} содержит ошибки: " +
                            issues.joinToString(" ")
                )
            }

            definition
        } catch (error: IOException) {
            throw error
        } catch (error: Exception) {
            throw IOException(
                "Не удалось прочитать катсцену ${file.name}: ${error.message}",
                error
            )
        }
    }

    /**
     * Не допускает конфликты basename между scripts/**/*.sfxs.
     *
     * ScriptManager хранит сценарии по имени файла,
     * а не по относительному пути.
     */
    private fun ensureNoScriptNameConflict(
        destination: File
    ) {
        val scriptsRoot = File(
            projectRoot,
            "scripts"
        )

        if (!scriptsRoot.isDirectory) {
            return
        }

        val expectedName =
            destination.nameWithoutExtension

        Files.walk(scriptsRoot.toPath()).use { stream ->
            stream
                .filter {
                    Files.isRegularFile(
                        it,
                        LinkOption.NOFOLLOW_LINKS
                    )
                }
                .forEach { path ->
                    val file = path.toFile()

                    if (
                        file.canonicalFile == destination.canonicalFile
                    ) {
                        return@forEach
                    }

                    if (
                        file.extension.equals(
                            "sfxs",
                            ignoreCase = true
                        ) &&
                        file.nameWithoutExtension.equals(
                            expectedName,
                            ignoreCase = true
                        )
                    ) {
                        throw IOException(
                            "Имя runtime-сценария '$expectedName' уже используется: " +
                                    file.relativeTo(projectRoot).invariantSeparatorsPath
                        )
                    }
                }
        }
    }

    private fun resolveDirectory(
        segments: List<String>,
        create: Boolean
    ): File? {
        var current = projectRoot

        for (segment in segments) {
            val next = File(current, segment)

            rejectSymbolicLink(next)

            if (!next.exists()) {
                if (!create) {
                    return null
                }

                if (!next.mkdir() && !next.isDirectory) {
                    throw IOException(
                        "Не удалось создать каталог: ${next.absolutePath}"
                    )
                }
            }

            if (!next.isDirectory) {
                throw IOException(
                    "Путь существует, но не является каталогом: ${next.absolutePath}"
                )
            }

            ensureInside(projectRoot, next)
            current = next
        }

        return current
    }

    private fun atomicWrite(
        destination: File,
        content: String
    ) {
        val parent = destination.parentFile
            ?: throw IOException(
                "У файла катсцены отсутствует родительская папка."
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
