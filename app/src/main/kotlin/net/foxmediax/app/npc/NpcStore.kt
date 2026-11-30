package net.foxmediax.app.npc

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.UUID

class NpcStore(
    projectRoot: File
) {

    enum class AssetType {
        MODEL,
        ANIMATION,
        TEXTURE
    }

    data class ImportedAsset(
        val file: File,
        val reference: String,
        val replacedExisting: Boolean
    )

    data class NpcAssetFiles(
        val models: List<File>,
        val animations: List<File>,
        val textures: List<File>,
        val blockbenchProjects: List<File>
    )

    private val projectRoot: File =
        projectRoot.canonicalFile

    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    companion object {
        private const val NPC_DIRECTORY = "npc"

        private const val CUSTOMS_DIRECTORY = "customs"

        private const val SOURCE_DIRECTORY = "source"

        private const val MODEL_DIRECTORY = "models"

        private const val ANIMATION_DIRECTORY = "animations"

        private const val TEXTURE_DIRECTORY = "textures"

        private const val MAX_DEFINITION_SIZE = 1024L * 1024L

        private const val MAX_MODEL_SIZE = 32L * 1024L * 1024L

        private const val MAX_ANIMATION_SIZE = 32L * 1024L * 1024L

        private const val MAX_TEXTURE_SIZE = 64L * 1024L * 1024L

        private const val MAX_BLOCKBENCH_SIZE = 64L * 1024L * 1024L

        private const val MAX_TEXTURE_DIMENSION = 8192

        private const val MAX_TEXTURE_PIXELS = 33_554_432L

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
    }

    init {
        if (!this.projectRoot.exists() || !this.projectRoot.isDirectory) {
            throw IOException(
                "Папка проекта не существует: ${this.projectRoot.absolutePath}"
            )
        }
    }

    // =====================================================
    // ROOT
    // =====================================================

    private fun npcRoot(
        create: Boolean
    ): File? {

        val directory = File(
            projectRoot,
            NPC_DIRECTORY
        )

        rejectSymbolicLink(directory)

        if (!directory.exists()) {
            if (!create) {
                return null
            }

            if (!directory.mkdirs() && !directory.isDirectory) {
                throw IOException(
                    "Не удалось создать папку NPC."
                )
            }
        }

        if (!directory.isDirectory) {
            throw IOException(
                "Путь npc существует, но не является папкой."
            )
        }

        ensureInside(
            projectRoot,
            directory
        )

        return directory
    }

    private fun npcFolder(
        id: String,
        create: Boolean
    ): File? {

        validateId(id)

        val root = npcRoot(create) ?: return null

        val folder = File(root, id)

        rejectSymbolicLink(folder)

        if (!folder.exists()) {
            if (!create) {
                return null
            }

            if (!folder.mkdirs() && !folder.isDirectory) {
                throw IOException(
                    "Не удалось создать папку NPC '$id'."
                )
            }
        }

        if (!folder.isDirectory) {
            throw IOException(
                "Папка NPC '$id' недоступна."
            )
        }

        ensureInside(root, folder)

        return folder
    }

    private fun ensureSubdirectory(
        parent: File,
        name: String
    ): File {

        val directory = File(parent, name)

        rejectSymbolicLink(directory)

        if (!directory.exists()) {
            if (!directory.mkdirs() && !directory.isDirectory) {
                throw IOException(
                    "Не удалось создать директорию: ${directory.absolutePath}"
                )
            }
        }

        if (!directory.isDirectory) {
            throw IOException(
                "Путь не является директорией: ${directory.absolutePath}"
            )
        }

        ensureInside(parent, directory)

        return directory
    }

    private fun validateId(id: String) {
        require(
            Regex("^[a-z0-9][a-z0-9_-]{0,47}$").matches(id)
        ) {
            "Некорректный ID NPC: '$id'."
        }
    }

    // =====================================================
    // DEFINITIONS
    // =====================================================

    fun list(): List<NpcDefinition> {

        val root = npcRoot(create = false)
            ?: return emptyList()

        val entries = root.listFiles()
            ?.sortedBy { it.name.lowercase() }
            ?: return emptyList()

        val nestedFiles = mutableListOf<File>()
        val legacyFiles = mutableListOf<File>()

        for (entry in entries) {

            rejectSymbolicLink(entry)

            when {
                entry.isDirectory -> {

                    val primary = File(
                        entry,
                        "${entry.name}.fxnpc"
                    )

                    if (primary.exists()) {
                        nestedFiles += primary
                    }

                    entry.listFiles()
                        ?.filter {
                            it.isFile &&
                                    it.extension.equals("fxnpc", ignoreCase = true) &&
                                    it.canonicalFile != primary.canonicalFile
                        }
                        ?.sortedBy { it.name.lowercase() }
                        ?.let(nestedFiles::addAll)
                }

                entry.isFile &&
                        entry.extension.equals("fxnpc", ignoreCase = true) -> {
                    legacyFiles += entry
                }
            }
        }

        val result = linkedMapOf<String, NpcDefinition>()

        for (file in nestedFiles + legacyFiles) {

            val definition = readDefinition(file)

            val previous = result.putIfAbsent(
                definition.id,
                definition
            )

            if (previous != null && previous != definition) {
                throw IOException(
                    "Найдено несколько разных определений NPC '${definition.id}'."
                )
            }
        }

        return result.values.sortedBy { it.id }
    }

    fun get(id: String): NpcDefinition? {

        validateId(id)

        val root = npcRoot(create = false)
            ?: return null

        val folder = File(root, id)

        if (folder.exists()) {

            rejectSymbolicLink(folder)

            if (!folder.isDirectory) {
                throw IOException(
                    "Путь NPC '$id' не является папкой."
                )
            }

            val primary = File(
                folder,
                "$id.fxnpc"
            )

            if (primary.exists()) {
                return readDefinition(primary).also {
                    if (it.id != id) {
                        throw IOException(
                            "ID внутри $id.fxnpc не совпадает с именем папки."
                        )
                    }
                }
            }
        }

        // Поддержка старого расположения:
        // npc/<id>.fxnpc
        val legacy = File(root, "$id.fxnpc")

        if (legacy.isFile) {
            return readDefinition(legacy).also {
                if (it.id != id) {
                    throw IOException(
                        "ID внутри legacy-файла не совпадает с именем файла."
                    )
                }
            }
        }

        return null
    }

    fun save(
        definition: NpcDefinition
    ): File {

        val issues = definition.validationIssues()

        require(issues.isEmpty()) {
            issues.joinToString("\n")
        }

        val folder = npcFolder(
            definition.id,
            create = true
        )!!

        val file = File(
            folder,
            "${definition.id}.fxnpc"
        )

        rejectSymbolicLink(file)
        ensureInside(folder, file)

        val content = json.encodeToString(
            NpcDefinition.serializer(),
            definition
        )

        atomicWrite(
            file,
            content
        )

        // Удаляем старый формат расположения после
        // успешного сохранения нового определения.
        val legacy = File(
            npcRoot(create = true)!!,
            "${definition.id}.fxnpc"
        )

        if (legacy.exists() && legacy.canonicalFile != file.canonicalFile) {
            rejectSymbolicLink(legacy)
            Files.deleteIfExists(legacy.toPath())
        }

        return file
    }

    fun delete(
        id: String
    ): Boolean {

        validateId(id)

        val root = npcRoot(create = false)
            ?: return false

        val folder = File(root, id)
        val legacy = File(root, "$id.fxnpc")

        val existed =
            folder.exists() ||
                    Files.isSymbolicLink(folder.toPath()) ||
                    legacy.exists() ||
                    Files.isSymbolicLink(legacy.toPath())

        if (!existed) {
            return false
        }

        deleteWithoutFollowingLinks(folder)
        deleteWithoutFollowingLinks(legacy)

        return true
    }

    private fun readDefinition(
        file: File
    ): NpcDefinition {

        rejectSymbolicLink(file)

        if (!file.isFile) {
            throw IOException(
                "Файл NPC недоступен: ${file.absolutePath}"
            )
        }

        if (file.length() > MAX_DEFINITION_SIZE) {
            throw IOException(
                "Файл NPC превышает допустимый размер."
            )
        }

        return try {

            json.decodeFromString(
                NpcDefinition.serializer(),
                file.readText(Charsets.UTF_8)
            )

        } catch (error: Exception) {

            throw IOException(
                "Не удалось прочитать NPC ${file.name}: ${error.message}",
                error
            )
        }
    }

    // =====================================================
    // ASSET DIRECTORIES
    // =====================================================

    fun openFolder(
        npcId: String
    ): File {

        return npcFolder(
            npcId,
            create = true
        )!!
    }

    fun assetFiles(
        npcId: String
    ): NpcAssetFiles {

        val folder = npcFolder(
            npcId,
            create = false
        ) ?: return NpcAssetFiles(
            models = emptyList(),
            animations = emptyList(),
            textures = emptyList(),
            blockbenchProjects = emptyList()
        )

        val customs = safeExistingDirectory(
            folder,
            CUSTOMS_DIRECTORY
        )

        val source = safeExistingDirectory(
            folder,
            SOURCE_DIRECTORY
        )

        val models = customs?.let {
            safeExistingDirectory(it, MODEL_DIRECTORY)
        }

        val animations = customs?.let {
            safeExistingDirectory(it, ANIMATION_DIRECTORY)
        }

        val textures = customs?.let {
            safeExistingDirectory(it, TEXTURE_DIRECTORY)
        }

        return NpcAssetFiles(
            models = listFiles(models) {
                it.name.endsWith(".geo.json", ignoreCase = true) ||
                        it.extension.equals("json", ignoreCase = true)
            },

            animations = listFiles(animations) {
                it.name.endsWith(".animation.json", ignoreCase = true) ||
                        it.extension.equals("json", ignoreCase = true)
            },

            textures = listFiles(textures) {
                it.extension.equals("png", ignoreCase = true)
            },

            blockbenchProjects = listFiles(source) {
                it.extension.equals("bbmodel", ignoreCase = true)
            }
        )
    }

    private fun safeExistingDirectory(
        parent: File,
        name: String
    ): File? {

        val directory = File(parent, name)

        if (!directory.exists()) {
            return null
        }

        rejectSymbolicLink(directory)

        if (!directory.isDirectory) {
            throw IOException(
                "Путь ресурса не является директорией: ${directory.absolutePath}"
            )
        }

        ensureInside(parent, directory)

        return directory
    }

    private fun listFiles(
        directory: File?,
        predicate: (File) -> Boolean
    ): List<File> {

        if (directory == null) {
            return emptyList()
        }

        return directory.listFiles()
            ?.onEach(::rejectSymbolicLink)
            ?.filter {
                it.isFile && predicate(it)
            }
            ?.sortedBy {
                it.name.lowercase()
            }
            ?: emptyList()
    }

    // =====================================================
    // GECKOLIB ASSET IMPORT
    // =====================================================

    fun importAsset(
        npcId: String,
        source: File,
        type: AssetType
    ): ImportedAsset {

        validateId(npcId)
        validateSourceFile(source)

        val maxSize = when (type) {
            AssetType.MODEL -> MAX_MODEL_SIZE
            AssetType.ANIMATION -> MAX_ANIMATION_SIZE
            AssetType.TEXTURE -> MAX_TEXTURE_SIZE
        }

        if (source.length() > maxSize) {
            throw IOException(
                "Файл '${source.name}' превышает допустимый размер."
            )
        }

        val assetName = getAssetName(
            source.name,
            type
        )

        when (type) {
            AssetType.MODEL -> validateModelJson(source)
            AssetType.ANIMATION -> validateAnimationJson(source)
            AssetType.TEXTURE -> validatePng(source)
        }

        val folder = npcFolder(
            npcId,
            create = true
        )!!

        val customs = ensureSubdirectory(
            folder,
            CUSTOMS_DIRECTORY
        )

        val (directoryName, fileName) = when (type) {

            AssetType.MODEL -> {
                MODEL_DIRECTORY to "$assetName.geo.json"
            }

            AssetType.ANIMATION -> {
                ANIMATION_DIRECTORY to "$assetName.animation.json"
            }

            AssetType.TEXTURE -> {
                TEXTURE_DIRECTORY to "$assetName.png"
            }
        }

        val destinationDirectory = ensureSubdirectory(
            customs,
            directoryName
        )

        val destination = File(
            destinationDirectory,
            fileName
        )

        rejectSymbolicLink(destination)
        ensureInside(destinationDirectory, destination)

        val replaced = destination.exists()

        atomicCopy(
            source,
            destination
        )

        return ImportedAsset(
            file = destination,
            reference = "customs:$assetName",
            replacedExisting = replaced
        )
    }

    private fun getAssetName(
        fileName: String,
        type: AssetType
    ): String {

        val raw = when (type) {

            AssetType.MODEL -> when {
                fileName.endsWith(".geo.json", true) ->
                    fileName.dropLast(".geo.json".length)

                fileName.endsWith(".json", true) ->
                    fileName.dropLast(".json".length)

                else -> throw IOException(
                    "Модель должна иметь расширение .geo.json или .json."
                )
            }

            AssetType.ANIMATION -> when {
                fileName.endsWith(".animation.json", true) ->
                    fileName.dropLast(".animation.json".length)

                fileName.endsWith(".json", true) ->
                    fileName.dropLast(".json".length)

                else -> throw IOException(
                    "Анимация должна иметь расширение .animation.json или .json."
                )
            }

            AssetType.TEXTURE -> {
                if (!fileName.endsWith(".png", true)) {
                    throw IOException(
                        "Текстура должна иметь формат PNG."
                    )
                }

                fileName.dropLast(".png".length)
            }
        }

        val normalized = raw
            .lowercase()
            .replace(Regex("[^a-z0-9_-]"), "_")
            .replace(Regex("_+"), "_")
            .trim('_')

        if (
            normalized.isBlank() ||
            normalized.length > 64
        ) {
            throw IOException(
                "Не удалось получить безопасное имя ресурса из '$fileName'."
            )
        }

        return normalized
    }

    private fun validateModelJson(
        file: File
    ) {

        val root = parseJsonObject(file)

        val geometry = root["minecraft:geometry"] as? JsonArray
            ?: throw IOException(
                "В модели отсутствует массив minecraft:geometry. " +
                        "Экспортируй модель из Blockbench в формате GeckoLib."
            )

        if (geometry.isEmpty()) {
            throw IOException(
                "Модель GeckoLib не содержит геометрию."
            )
        }
    }

    private fun validateAnimationJson(
        file: File
    ) {

        val root = parseJsonObject(file)

        val animations = root["animations"] as? JsonObject
            ?: throw IOException(
                "В файле отсутствует объект animations."
            )

        if (animations.isEmpty()) {
            throw IOException(
                "Файл не содержит ни одной анимации."
            )
        }
    }

    private fun parseJsonObject(
        file: File
    ): JsonObject {

        val parsed = try {
            json.parseToJsonElement(
                file.readText(Charsets.UTF_8)
            )
        } catch (error: Exception) {
            throw IOException(
                "Некорректный JSON в файле ${file.name}: ${error.message}",
                error
            )
        }

        return parsed as? JsonObject
            ?: throw IOException(
                "Корнем JSON должен быть объект."
            )
    }

    // =====================================================
    // BLOCKBENCH SOURCE PROJECT
    // =====================================================

    fun importBlockbenchProject(
        npcId: String,
        source: File
    ): File {

        validateId(npcId)
        validateSourceFile(source)

        if (!source.name.endsWith(".bbmodel", ignoreCase = true)) {
            throw IOException(
                "Исходный проект Blockbench должен иметь расширение .bbmodel."
            )
        }

        if (source.length() > MAX_BLOCKBENCH_SIZE) {
            throw IOException(
                "Проект Blockbench превышает допустимый размер."
            )
        }

        // .bbmodel — JSON-документ Blockbench.
        // Сохраняем исходный файл целиком, не преобразовывая его.
        parseJsonObject(source)

        val folder = npcFolder(
            npcId,
            create = true
        )!!

        val sourceDirectory = ensureSubdirectory(
            folder,
            SOURCE_DIRECTORY
        )

        val destination = File(
            sourceDirectory,
            "$npcId.bbmodel"
        )

        rejectSymbolicLink(destination)
        ensureInside(sourceDirectory, destination)

        atomicCopy(
            source,
            destination
        )

        return destination
    }

    fun blockbenchProject(
        npcId: String
    ): File? {

        validateId(npcId)

        val folder = npcFolder(
            npcId,
            create = false
        ) ?: return null

        val sourceDirectory = safeExistingDirectory(
            folder,
            SOURCE_DIRECTORY
        ) ?: return null

        val file = File(
            sourceDirectory,
            "$npcId.bbmodel"
        )

        if (!file.exists()) {
            return null
        }

        rejectSymbolicLink(file)

        if (!file.isFile) {
            throw IOException(
                "Файл проекта Blockbench недоступен."
            )
        }

        ensureInside(sourceDirectory, file)

        return file
    }

    // =====================================================
    // RESOURCE VALIDATION
    // =====================================================

    fun validateAssets(
        definition: NpcDefinition
    ): List<String> {

        val issues = mutableListOf<String>()

        fun customName(
            reference: String,
            resourceLabel: String
        ): String? {

            if (!reference.startsWith("customs:", ignoreCase = true)) {
                return null
            }

            val name = reference
                .substringAfter(':')
                .substringAfterLast('/')
                .trim()

            if (
                name.isBlank() ||
                !Regex("^[a-zA-Z0-9_-]{1,64}$").matches(name)
            ) {
                issues +=
                    "Некорректная ссылка на $resourceLabel: '$reference'."

                return null
            }

            return name
        }

        // Сначала проверяем существование папок.
        // Пустая папка или даже отсутствие npc/<id>
        // не должны скрывать ошибки отдельных ресурсов.
        val folder = npcFolder(
            definition.id,
            create = false
        )

        val customs = folder?.let {
            safeExistingDirectory(
                it,
                CUSTOMS_DIRECTORY
            )
        }

        val modelsDirectory = customs?.let {
            safeExistingDirectory(
                it,
                MODEL_DIRECTORY
            )
        }

        val animationsDirectory = customs?.let {
            safeExistingDirectory(
                it,
                ANIMATION_DIRECTORY
            )
        }

        val texturesDirectory = customs?.let {
            safeExistingDirectory(
                it,
                TEXTURE_DIRECTORY
            )
        }

        fun containsFile(
            directory: File?,
            fileNames: List<String>
        ): Boolean {

            if (directory == null) {
                return false
            }

            for (fileName in fileNames) {

                val candidate = File(
                    directory,
                    fileName
                )

                rejectSymbolicLink(candidate)

                if (candidate.isFile) {
                    ensureInside(
                        directory,
                        candidate
                    )

                    return true
                }
            }

            return false
        }

        customName(
            definition.model,
            "модель"
        )?.let { name ->

            val exists = containsFile(
                modelsDirectory,
                listOf(
                    "$name.geo.json",
                    "$name.json"
                )
            )

            if (!exists) {
                issues += "Не найдена модель '$name'."
            }
        }

        customName(
            definition.animation,
            "анимацию"
        )?.let { name ->

            val exists = containsFile(
                animationsDirectory,
                listOf(
                    "$name.animation.json",
                    "$name.json"
                )
            )

            if (!exists) {
                issues += "Не найдена анимация '$name'."
            }
        }

        customName(
            definition.texture,
            "текстуру"
        )?.let { name ->

            val exists = containsFile(
                texturesDirectory,
                listOf(
                    "$name.png"
                )
            )

            if (!exists) {
                issues += "Не найдена текстура '$name'."
            }
        }

        return issues
    }

    // =====================================================
    // PNG VALIDATION
    // =====================================================

    private fun validatePng(
        file: File
    ) {

        try {
            DataInputStream(
                BufferedInputStream(file.inputStream())
            ).use { input ->

                val signature = ByteArray(8)
                input.readFully(signature)

                if (!signature.contentEquals(PNG_SIGNATURE)) {
                    throw IOException(
                        "Файл не является PNG-изображением."
                    )
                }

                val chunkLength = input.readInt()

                if (chunkLength != 13) {
                    throw IOException(
                        "Некорректный PNG: отсутствует стандартный IHDR."
                    )
                }

                val chunkType = ByteArray(4)
                input.readFully(chunkType)

                if (
                    !chunkType.contentEquals(
                        "IHDR".toByteArray(StandardCharsets.US_ASCII)
                    )
                ) {
                    throw IOException(
                        "Некорректная структура PNG."
                    )
                }

                val width = input.readInt()
                val height = input.readInt()

                if (
                    width <= 0 ||
                    height <= 0 ||
                    width > MAX_TEXTURE_DIMENSION ||
                    height > MAX_TEXTURE_DIMENSION ||
                    width.toLong() * height.toLong() > MAX_TEXTURE_PIXELS
                ) {
                    throw IOException(
                        "Недопустимый размер текстуры: ${width}x$height."
                    )
                }
            }
        } catch (error: IOException) {
            throw error
        } catch (error: Exception) {
            throw IOException(
                "Не удалось проверить PNG: ${error.message}",
                error
            )
        }
    }

    // =====================================================
    // SOURCE VALIDATION
    // =====================================================

    private fun validateSourceFile(
        source: File
    ) {

        rejectSymbolicLink(source)

        if (!source.exists() || !source.isFile) {
            throw IOException(
                "Исходный файл не найден: ${source.absolutePath}"
            )
        }

        if (source.length() <= 0L) {
            throw IOException(
                "Исходный файл пустой."
            )
        }
    }

    // =====================================================
    // ATOMIC FILE OPERATIONS
    // =====================================================

    private fun atomicWrite(
        destination: File,
        content: String
    ) {

        val parent = destination.parentFile
            ?: throw IOException(
                "У файла отсутствует родительская директория."
            )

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

    private fun atomicCopy(
        source: File,
        destination: File
    ) {

        val parent = destination.parentFile
            ?: throw IOException(
                "У файла отсутствует родительская директория."
            )

        val temporary = File(
            parent,
            ".${destination.name}.${UUID.randomUUID()}.tmp"
        )

        rejectSymbolicLink(temporary)
        ensureInside(parent, temporary)

        try {

            Files.copy(
                source.toPath(),
                temporary.toPath(),
                StandardCopyOption.REPLACE_EXISTING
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
    // PATH SECURITY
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

    private fun deleteWithoutFollowingLinks(
        file: File
    ) {

        val path = file.toPath()

        if (
            !Files.exists(path, LinkOption.NOFOLLOW_LINKS) &&
            !Files.isSymbolicLink(path)
        ) {
            return
        }

        if (Files.isSymbolicLink(path)) {
            Files.deleteIfExists(path)
            return
        }

        if (Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) {

            Files.newDirectoryStream(path).use { stream ->
                for (child in stream) {
                    deleteWithoutFollowingLinks(
                        child.toFile()
                    )
                }
            }
        }

        Files.deleteIfExists(path)
    }
}