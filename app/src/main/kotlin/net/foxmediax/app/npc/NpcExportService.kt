package net.foxmediax.app.npc

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

object NpcExportService {

    enum class Action {
        ADD,
        UPDATE,
        UNCHANGED,
        REMOVE,
        PRESERVE,
        CONFLICT
    }

    data class Entry(
        val path: String,
        val action: Action,
        val description: String
    )

    data class Plan(
        val entries: List<Entry>,
        val error: String? = null
    ) {
        val conflicts: Int
            get() = entries.count { it.action == Action.CONFLICT }

        val canExport: Boolean
            get() = error == null && conflicts == 0
    }

    data class ExportResult(
        val success: Boolean,
        val copied: Int,
        val removed: Int,
        val message: String
    )

    private const val MANIFEST =
        ".scriptfx-studio-npc-export-manifest.json"

    private const val MANIFEST_VERSION = 1

    private const val MAX_FILES = 10_000

    private const val MAX_FILE_SIZE = 64L * 1024L * 1024L

    private const val MAX_TOTAL_SIZE = 512L * 1024L * 1024L

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
    }

    private data class SourceFile(
        val file: File,
        val relativePath: String
    )

    private fun collectSources(
        projectRoot: File
    ): List<SourceFile> {

        val store = NpcStore(projectRoot)
        val result = mutableListOf<SourceFile>()

        for (npc in store.list()) {

            val npcFolder = store.openFolder(npc.id)
                .canonicalFile

            val definition = File(
                npcFolder,
                "${npc.id}.fxnpc"
            )

            if (!definition.isFile) {
                throw IOException(
                    "Не найден файл определения NPC '${npc.id}'."
                )
            }

            result += SourceFile(
                file = definition,
                relativePath = "npc/${npc.id}/${npc.id}.fxnpc"
            )

            val assets = store.assetFiles(npc.id)

            val groups = listOf(
                assets.models to "customs/models",
                assets.animations to "customs/animations",
                assets.textures to "customs/textures"
            )

            for ((files, destination) in groups) {
                for (file in files) {

                    val canonical = file.canonicalFile

                    if (!canonical.toPath().startsWith(npcFolder.toPath())) {
                        throw SecurityException(
                            "NPC-ресурс находится за пределами папки NPC: ${file.name}"
                        )
                    }

                    if (Files.isSymbolicLink(file.toPath())) {
                        throw SecurityException(
                            "Символическая ссылка запрещена: ${file.name}"
                        )
                    }

                    result += SourceFile(
                        file = canonical,
                        relativePath = "npc/${npc.id}/$destination/${file.name}"
                    )
                }
            }
        }

        if (result.size > MAX_FILES) {
            throw IOException(
                "Превышено допустимое количество NPC-файлов: ${result.size}."
            )
        }

        var totalSize = 0L

        for (source in result) {

            if (source.file.length() > MAX_FILE_SIZE) {
                throw IOException(
                    "Файл слишком большой: ${source.relativePath}"
                )
            }

            totalSize += source.file.length()

            if (totalSize > MAX_TOTAL_SIZE) {
                throw IOException(
                    "NPC-ресурсы превышают общий лимит размера."
                )
            }
        }

        return result.sortedBy { it.relativePath }
    }

    private fun npcDestinationRoot(
        minecraftRoot: File,
        projectName: String
    ): File {
        return File(
            minecraftRoot,
            "config/scriptfx/projects/$projectName/npc"
        )
    }

    private fun isSafePath(
        root: File,
        file: File
    ): Boolean {
        return try {
            file.canonicalFile.toPath()
                .startsWith(root.canonicalFile.toPath())
        } catch (_: Exception) {
            false
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")

        file.inputStream().use { input ->
            val buffer = ByteArray(8192)

            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break

                digest.update(buffer, 0, read)
            }
        }

        return digest.digest().joinToString("") {
            "%02x".format(it)
        }
    }

    private fun readManifest(
        file: File
    ): Map<String, String> {

        if (Files.isSymbolicLink(file.toPath())) {
            throw IOException(
                "Манифест экспорта NPC является символической ссылкой."
            )
        }

        if (!file.isFile) {
            throw IOException(
                "Манифест NPC не является обычным файлом."
            )
        }

        val root = json.parseToJsonElement(
            file.readText()
        ).jsonObject

        val version = root["version"]
            ?.jsonPrimitive
            ?.content
            ?.toIntOrNull()

        if (version != MANIFEST_VERSION) {
            throw IOException(
                "Неподдерживаемая версия манифеста NPC."
            )
        }

        val managed = root["managedFiles"]
            ?.jsonObject
            ?: throw IOException(
                "В манифесте NPC отсутствует managedFiles."
            )

        val result = linkedMapOf<String, String>()

        for ((path, hashElement) in managed) {

            if (!isValidRelativePath(path)) {
                throw IOException(
                    "Небезопасный путь в манифесте NPC: $path"
                )
            }

            val hash = hashElement.jsonPrimitive.content

            if (!Regex("^[0-9a-f]{64}$").matches(hash)) {
                throw IOException(
                    "Некорректный SHA-256 в манифесте NPC."
                )
            }

            result[path] = hash
        }

        return result
    }

    private fun isValidRelativePath(
        path: String
    ): Boolean {
        if (path.isBlank()) return false
        if (path.startsWith("/") || path.startsWith("\\")) return false
        if (path.contains('\\')) return false
        if (path.split('/').any { it.isBlank() || it == "." || it == ".." }) {
            return false
        }

        return path.startsWith("npc/")
    }

    fun createPlan(
        projectRoot: File,
        minecraftRoot: File
    ): Plan {

        if (!projectRoot.isDirectory) {
            return Plan(
                emptyList(),
                "Папка проекта не найдена."
            )
        }

        if (!File(projectRoot, "scriptfx.project.json").isFile) {
            return Plan(
                emptyList(),
                "Отсутствует scriptfx.project.json."
            )
        }

        if (!minecraftRoot.isDirectory) {
            return Plan(
                emptyList(),
                "Папка Minecraft не найдена."
            )
        }

        val projectName = projectRoot.name
        val destinationRoot = npcDestinationRoot(
            minecraftRoot,
            projectName
        )

        if (!isSafePath(minecraftRoot, destinationRoot)) {
            return Plan(
                emptyList(),
                "Небезопасный путь назначения NPC."
            )
        }

        if (
            destinationRoot.exists() &&
            !destinationRoot.isDirectory
        ) {
            return Plan(
                emptyList(),
                "Папка NPC назначения занята файлом."
            )
        }

        val previous = try {
            val manifestFile = File(destinationRoot, MANIFEST)

            when {
                Files.isSymbolicLink(manifestFile.toPath()) ->
                    throw IOException("Манифест NPC является ссылкой.")

                manifestFile.exists() ->
                    readManifest(manifestFile)

                else ->
                    emptyMap()
            }
        } catch (error: Exception) {
            return Plan(
                emptyList(),
                "Ошибка чтения манифеста NPC: ${error.message}"
            )
        }

        val sources = try {
            collectSources(projectRoot)
        } catch (error: Exception) {
            return Plan(
                emptyList(),
                "Ошибка сбора NPC-файлов: ${error.message}"
            )
        }

        val current = sources.associateBy {
            it.relativePath
        }

        val entries = mutableListOf<Entry>()

        for (source in sources) {

            val target = File(
                destinationRoot,
                source.relativePath.removePrefix("npc/")
            )

            if (!isSafePath(destinationRoot, target)) {
                entries += Entry(
                    source.relativePath,
                    Action.CONFLICT,
                    "Путь назначения выходит за пределы папки NPC."
                )
                continue
            }

            if (Files.isSymbolicLink(target.toPath())) {
                entries += Entry(
                    source.relativePath,
                    Action.CONFLICT,
                    "Файл назначения является символической ссылкой."
                )
                continue
            }

            if (!target.exists()) {
                entries += Entry(
                    source.relativePath,
                    Action.ADD,
                    "Файл NPC ещё не экспортирован."
                )
                continue
            }

            if (!target.isFile) {
                entries += Entry(
                    source.relativePath,
                    Action.CONFLICT,
                    "Вместо файла существует другой объект."
                )
                continue
            }

            val oldHash = previous[source.relativePath]

            if (oldHash == null) {
                entries += Entry(
                    source.relativePath,
                    Action.CONFLICT,
                    "Файл существует, но Studio не владеет им."
                )
                continue
            }

            val sourceHash = sha256(source.file)
            val targetHash = sha256(target)

            when {
                targetHash == sourceHash ->
                    entries += Entry(
                        source.relativePath,
                        Action.UNCHANGED,
                        "Файл уже совпадает."
                    )

                targetHash == oldHash ->
                    entries += Entry(
                        source.relativePath,
                        Action.UPDATE,
                        "Файл можно безопасно обновить."
                    )

                else ->
                    entries += Entry(
                        source.relativePath,
                        Action.CONFLICT,
                        "Файл был изменён вручную."
                    )
            }
        }

        for (stale in previous.keys.filterNot { it in current }) {

            val target = File(
                destinationRoot,
                stale.removePrefix("npc/")
            )

            if (!target.exists() && !Files.isSymbolicLink(target.toPath())) {
                continue
            }

            if (
                !isSafePath(destinationRoot, target) ||
                Files.isSymbolicLink(target.toPath()) ||
                !target.isFile
            ) {
                entries += Entry(
                    stale,
                    Action.PRESERVE,
                    "Небезопасный объект оставлен без изменений."
                )
                continue
            }

            if (sha256(target) == previous[stale]) {
                entries += Entry(
                    stale,
                    Action.REMOVE,
                    "NPC-файл удалён из проекта и не изменён вручную."
                )
            } else {
                entries += Entry(
                    stale,
                    Action.PRESERVE,
                    "Файл изменён вручную и будет сохранён."
                )
            }
        }

        return Plan(entries.sortedBy { it.path })
    }

    // =====================================================
    // EXPORT
    // =====================================================

    fun export(
        projectRoot: File,
        minecraftRoot: File
    ): ExportResult {

        val plan = createPlan(
            projectRoot,
            minecraftRoot
        )

        if (!plan.canExport) {
            return ExportResult(
                success = false,
                copied = 0,
                removed = 0,
                message = plan.error
                    ?: "Экспорт заблокирован конфликтами."
            )
        }

        val projectName = projectRoot.name
        val destinationRoot = npcDestinationRoot(
            minecraftRoot,
            projectName
        )

        return try {

            val sources = collectSources(projectRoot)
                .associateBy { it.relativePath }

            val manifestFile = File(
                destinationRoot,
                MANIFEST
            )

            val previous = if (manifestFile.exists()) {
                readManifest(manifestFile)
            } else {
                emptyMap()
            }

            if (!destinationRoot.exists()) {
                if (!destinationRoot.mkdirs() && !destinationRoot.isDirectory) {
                    throw IOException(
                        "Не удалось создать папку экспорта NPC."
                    )
                }
            }

            var copied = 0
            var removed = 0

            val newManaged = linkedMapOf<String, String>()

            for (entry in plan.entries) {

                when (entry.action) {

                    Action.ADD,
                    Action.UPDATE -> {

                        val source = sources[entry.path]
                            ?: throw IOException(
                                "Исходный NPC-файл не найден: ${entry.path}"
                            )

                        val target = File(
                            destinationRoot,
                            entry.path.removePrefix("npc/")
                        )

                        copyAtomic(
                            source.file,
                            target,
                            destinationRoot
                        )

                        newManaged[entry.path] =
                            sha256(source.file)

                        copied++
                    }

                    Action.UNCHANGED -> {

                        val source = sources[entry.path]
                            ?: throw IOException(
                                "Исходный NPC-файл не найден: ${entry.path}"
                            )

                        newManaged[entry.path] =
                            sha256(source.file)
                    }

                    Action.REMOVE -> {

                        val target = File(
                            destinationRoot,
                            entry.path.removePrefix("npc/")
                        )

                        if (
                            isSafePath(destinationRoot, target) &&
                            !Files.isSymbolicLink(target.toPath())
                        ) {
                            Files.deleteIfExists(target.toPath())
                            removed++
                        }
                    }

                    Action.PRESERVE -> {
                        // Файл не принадлежит текущему экспорту.
                        // Не включаем его в новый ownership manifest.
                    }

                    Action.CONFLICT -> {
                        throw IOException(
                            "Обнаружен конфликт: ${entry.path}"
                        )
                    }
                }
            }

            writeManifest(
                destinationRoot,
                newManaged
            )

            ExportResult(
                success = true,
                copied = copied,
                removed = removed,
                message = "Экспорт NPC завершён. " +
                        "Файлов скопировано: $copied, удалено: $removed."
            )

        } catch (error: Exception) {

            ExportResult(
                success = false,
                copied = 0,
                removed = 0,
                message = "Ошибка экспорта NPC: ${error.message}"
            )
        }
    }

    private fun copyAtomic(
        source: File,
        target: File,
        root: File
    ) {

        if (!isSafePath(root, target)) {
            throw SecurityException(
                "Небезопасный путь NPC: ${target.path}"
            )
        }

        if (Files.isSymbolicLink(target.toPath())) {
            throw SecurityException(
                "Запрещено копирование через символическую ссылку."
            )
        }

        val parent = target.parentFile

        if (!parent.exists()) {
            if (!parent.mkdirs() && !parent.isDirectory) {
                throw IOException(
                    "Не удалось создать директорию: ${parent.path}"
                )
            }
        }

        if (!isSafePath(root, parent)) {
            throw SecurityException(
                "Директория выходит за пределы NPC."
            )
        }

        val temporary = File(
            parent,
            ".${target.name}.scriptfx-tmp"
        )

        if (Files.isSymbolicLink(temporary.toPath())) {
            throw SecurityException(
                "Временный файл экспорта является ссылкой."
            )
        }

        try {

            source.copyTo(
                temporary,
                overwrite = true
            )

            try {
                Files.move(
                    temporary.toPath(),
                    target.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING
                )
            } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                Files.move(
                    temporary.toPath(),
                    target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING
                )
            }

        } finally {
            if (temporary.exists()) {
                temporary.delete()
            }
        }
    }

    private fun writeManifest(
        destinationRoot: File,
        managedFiles: Map<String, String>
    ) {

        val manifest = File(
            destinationRoot,
            MANIFEST
        )

        val temporary = File(
            destinationRoot,
            "$MANIFEST.tmp"
        )

        if (
            !isSafePath(destinationRoot, manifest) ||
            !isSafePath(destinationRoot, temporary)
        ) {
            throw SecurityException(
                "Небезопасный путь манифеста NPC."
            )
        }

        val jsonObject = JsonObject(
            mapOf(
                "format" to JsonPrimitive(
                    "scriptfx-studio-npc-export"
                ),
                "version" to JsonPrimitive(
                    MANIFEST_VERSION
                ),
                "managedFiles" to JsonObject(
                    managedFiles.toSortedMap().mapValues {
                        JsonPrimitive(it.value)
                    }
                )
            )
        )

        temporary.writeText(
            jsonObject.toString(),
            Charsets.UTF_8
        )

        try {
            try {
                Files.move(
                    temporary.toPath(),
                    manifest.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING
                )
            } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                Files.move(
                    temporary.toPath(),
                    manifest.toPath(),
                    StandardCopyOption.REPLACE_EXISTING
                )
            }
        } finally {
            if (temporary.exists()) {
                temporary.delete()
            }
        }
    }
}