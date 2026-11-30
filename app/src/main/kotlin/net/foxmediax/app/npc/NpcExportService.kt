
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
import java.util.UUID

object NpcExportService {

    enum class Action {
        ADD, UPDATE, UNCHANGED, REMOVE, PRESERVE, CONFLICT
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

    private val journalStore = NpcExportJournalStore()

    private data class SourceFile(
        val file: File,
        val relativePath: String
    )

    private data class PreparedChange(
        val relativePath: String,
        val target: File,
        val staged: File?,
        val backup: File?,
        val existedBefore: Boolean,
        val remove: Boolean
    )

    private fun collectSources(projectRoot: File): List<SourceFile> {
        val store = NpcStore(projectRoot)
        val result = mutableListOf<SourceFile>()

        for (npc in store.list()) {
            val npcFolder = store.openFolder(npc.id).canonicalFile
            val definition = File(npcFolder, "${npc.id}.fxnpc")

            if (!definition.isFile || Files.isSymbolicLink(definition.toPath())) {
                throw IOException("Не найден безопасный файл NPC '${npc.id}'.")
            }

            result += SourceFile(
                definition,
                "npc/${npc.id}/${npc.id}.fxnpc"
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

                    if (
                        !canonical.toPath().startsWith(npcFolder.toPath()) ||
                        Files.isSymbolicLink(file.toPath()) ||
                        !canonical.isFile
                    ) {
                        throw SecurityException(
                            "Небезопасный NPC-ресурс: ${file.name}"
                        )
                    }

                    result += SourceFile(
                        canonical,
                        "npc/${npc.id}/$destination/${file.name}"
                    )
                }
            }
        }

        if (result.size > MAX_FILES) {
            throw IOException("Превышено допустимое количество NPC-файлов.")
        }

        var totalSize = 0L

        for (source in result) {
            val size = source.file.length()

            if (size > MAX_FILE_SIZE) {
                throw IOException("Файл слишком большой: ${source.relativePath}")
            }

            totalSize += size

            if (totalSize > MAX_TOTAL_SIZE) {
                throw IOException("NPC-ресурсы превышают общий лимит размера.")
            }
        }

        val duplicates = result.groupBy { it.relativePath }
            .filterValues { it.size > 1 }

        if (duplicates.isNotEmpty()) {
            throw IOException(
                "Обнаружены повторяющиеся пути NPC: ${duplicates.keys.joinToString()}"
            )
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

    private fun isSafePath(root: File, file: File): Boolean {
        return try {
            file.canonicalFile.toPath()
                .startsWith(root.canonicalFile.toPath())
        } catch (_: Exception) {
            false
        }
    }

    private fun hasSymlinkInPath(root: File, target: File): Boolean {
        return try {
            val rootPath = root.absoluteFile.toPath().normalize()
            val targetPath = target.absoluteFile.toPath().normalize()

            if (!targetPath.startsWith(rootPath)) return true

            var current = rootPath

            if (Files.isSymbolicLink(current)) return true

            for (part in rootPath.relativize(targetPath)) {
                current = current.resolve(part)
                if (Files.isSymbolicLink(current)) return true
            }

            false
        } catch (_: Exception) {
            true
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

    private fun readManifest(file: File): Map<String, String> {
        if (
            Files.isSymbolicLink(file.toPath()) ||
            !file.isFile
        ) {
            throw IOException("Манифест NPC является небезопасным объектом.")
        }

        val root = json.parseToJsonElement(file.readText()).jsonObject

        val version = root["version"]
            ?.jsonPrimitive
            ?.content
            ?.toIntOrNull()

        if (version != MANIFEST_VERSION) {
            throw IOException("Неподдерживаемая версия манифеста NPC.")
        }

        val managed = root["managedFiles"]?.jsonObject
            ?: throw IOException("В манифесте NPC отсутствует managedFiles.")

        val result = linkedMapOf<String, String>()

        for ((path, hashElement) in managed) {
            if (!isValidRelativePath(path)) {
                throw IOException("Небезопасный путь в манифесте NPC: $path")
            }

            val hash = hashElement.jsonPrimitive.content

            if (!Regex("^[0-9a-f]{64}$").matches(hash)) {
                throw IOException("Некорректный SHA-256 в манифесте NPC.")
            }

            result[path] = hash
        }

        return result
    }

    private fun isValidRelativePath(path: String): Boolean {
        if (path.isBlank()) return false
        if (path.startsWith("/") || path.startsWith("\\")) return false
        if (path.contains('\\')) return false

        if (path.split('/').any {
                it.isBlank() || it == "." || it == ".."
            }
        ) {
            return false
        }

        return path.startsWith("npc/")
    }

    fun createPlan(
        projectRoot: File,
        minecraftRoot: File
    ): Plan {
        if (!projectRoot.isDirectory) {
            return Plan(emptyList(), "Папка проекта не найдена.")
        }

        if (!File(projectRoot, "scriptfx.project.json").isFile) {
            return Plan(emptyList(), "Отсутствует scriptfx.project.json.")
        }

        if (!minecraftRoot.isDirectory) {
            return Plan(emptyList(), "Папка Minecraft не найдена.")
        }

        val destinationRoot = npcDestinationRoot(
            minecraftRoot,
            projectRoot.name
        )

        if (!isSafePath(minecraftRoot, destinationRoot)) {
            return Plan(emptyList(), "Небезопасный путь назначения NPC.")
        }

        if (hasSymlinkInPath(minecraftRoot, destinationRoot)) {
            return Plan(
                emptyList(),
                "Путь назначения содержит символическую ссылку."
            )
        }

        if (destinationRoot.exists() && !destinationRoot.isDirectory) {
            return Plan(emptyList(), "Папка NPC назначения занята файлом.")
        }

        val previous = try {
            val manifest = File(destinationRoot, MANIFEST)

            when {
                Files.isSymbolicLink(manifest.toPath()) ->
                    throw IOException("Манифест NPC является ссылкой.")

                manifest.exists() -> readManifest(manifest)
                else -> emptyMap()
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

        val current = sources.associateBy { it.relativePath }
        val entries = mutableListOf<Entry>()

        for (source in sources) {
            val target = File(
                destinationRoot,
                source.relativePath.removePrefix("npc/")
            )

            if (
                !isSafePath(destinationRoot, target) ||
                hasSymlinkInPath(destinationRoot, target)
            ) {
                entries += Entry(
                    source.relativePath,
                    Action.CONFLICT,
                    "Путь назначения небезопасен."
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
                targetHash == sourceHash -> entries += Entry(
                    source.relativePath,
                    Action.UNCHANGED,
                    "Файл уже совпадает."
                )

                targetHash == oldHash -> entries += Entry(
                    source.relativePath,
                    Action.UPDATE,
                    "Файл можно безопасно обновить."
                )

                else -> entries += Entry(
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
                hasSymlinkInPath(destinationRoot, target) ||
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

    fun export(
        projectRoot: File,
        minecraftRoot: File
    ): ExportResult {
        return export(projectRoot, minecraftRoot) { _, _ -> }
    }

    @Synchronized
    internal fun export(
        projectRoot: File,
        minecraftRoot: File,
        beforeApply: (Int, Entry) -> Unit
    ): ExportResult {
        if (!projectRoot.isDirectory) {
            return failed("Папка проекта не найдена.")
        }

        if (!minecraftRoot.isDirectory) {
            return failed("Папка Minecraft не найдена.")
        }

        val destinationRoot = npcDestinationRoot(
            minecraftRoot,
            projectRoot.name
        )

        // Сначала восстанавливаем предыдущую транзакцию.
        // Новый экспорт не должен начинаться, если восстановление не удалось.
        val recovery = NpcExportRecoveryService.recover(destinationRoot)

        if (!recovery.success) {
            return failed(
                "Новый экспорт NPC заблокирован. " +
                        recovery.message
            )
        }

        val plan = createPlan(projectRoot, minecraftRoot)

        if (!plan.canExport) {
            return failed(
                plan.error ?: "Экспорт заблокирован конфликтами."
            )
        }

        val transactionRoot = File(
            destinationRoot,
            ".scriptfx-npc-transaction-${UUID.randomUUID()}"
        )

        var transactionCreated = false
        var journal: NpcExportJournalStore.Journal? = null

        val changes = mutableListOf<PreparedChange>()

        try {
            val sources = collectSources(projectRoot)
                .associateBy { it.relativePath }

            if (!destinationRoot.exists()) {
                if (!destinationRoot.mkdirs() && !destinationRoot.isDirectory) {
                    throw IOException("Не удалось создать папку экспорта NPC.")
                }
            }

            if (hasSymlinkInPath(minecraftRoot, destinationRoot)) {
                throw SecurityException(
                    "Путь назначения содержит символическую ссылку."
                )
            }

            val manifest = File(destinationRoot, MANIFEST)

            val previous = if (manifest.isFile) {
                readManifest(manifest)
            } else {
                emptyMap()
            }

            if (!transactionRoot.mkdir()) {
                throw IOException(
                    "Не удалось создать временную область транзакции."
                )
            }

            transactionCreated = true

            val stagedRoot = File(transactionRoot, "staged")
            val backupRoot = File(transactionRoot, "backup")

            if (!stagedRoot.mkdirs() || !backupRoot.mkdirs()) {
                throw IOException(
                    "Не удалось подготовить области транзакции."
                )
            }

            var copied = 0
            var removed = 0

            val newManaged = linkedMapOf<String, String>()

            // Подготавливаем файлы и резервные копии.
            // Игровые файлы пока не изменяются.
            for (entry in plan.entries) {
                when (entry.action) {
                    Action.ADD, Action.UPDATE -> {
                        val source = sources[entry.path]
                            ?: throw IOException(
                                "Исходный файл не найден: ${entry.path}"
                            )

                        val target = File(
                            destinationRoot,
                            entry.path.removePrefix("npc/")
                        )

                        val staged = File(stagedRoot, entry.path)
                        val backup = File(backupRoot, entry.path)

                        if (
                            !isSafePath(destinationRoot, target) ||
                            hasSymlinkInPath(destinationRoot, target)
                        ) {
                            throw SecurityException(
                                "Небезопасный путь: ${entry.path}"
                            )
                        }

                        if (
                            !staged.parentFile.mkdirs() &&
                            !staged.parentFile.isDirectory
                        ) {
                            throw IOException(
                                "Не удалось подготовить временный файл."
                            )
                        }

                        if (
                            !target.parentFile.exists() &&
                            !target.parentFile.mkdirs() &&
                            !target.parentFile.isDirectory
                        ) {
                            throw IOException(
                                "Не удалось создать папку назначения."
                            )
                        }

                        source.file.copyTo(staged, overwrite = false)

                        val existed = target.exists()

                        if (existed) {
                            if (!target.isFile) {
                                throw IOException(
                                    "Целевой объект не является файлом."
                                )
                            }

                            if (
                                !backup.parentFile.mkdirs() &&
                                !backup.parentFile.isDirectory
                            ) {
                                throw IOException(
                                    "Не удалось создать резервную копию."
                                )
                            }

                            target.copyTo(backup, overwrite = false)
                        }

                        changes += PreparedChange(
                            entry.path,
                            target,
                            staged,
                            if (existed) backup else null,
                            existed,
                            false
                        )

                        newManaged[entry.path] = sha256(source.file)
                        copied++
                    }

                    Action.REMOVE -> {
                        val target = File(
                            destinationRoot,
                            entry.path.removePrefix("npc/")
                        )

                        if (
                            !isSafePath(destinationRoot, target) ||
                            hasSymlinkInPath(destinationRoot, target)
                        ) {
                            throw SecurityException(
                                "Небезопасный путь удаления."
                            )
                        }

                        if (target.exists()) {
                            if (!target.isFile) {
                                throw IOException(
                                    "Удаляемый объект не является файлом."
                                )
                            }

                            val backup = File(backupRoot, entry.path)

                            if (
                                !backup.parentFile.mkdirs() &&
                                !backup.parentFile.isDirectory
                            ) {
                                throw IOException(
                                    "Не удалось создать резервную копию."
                                )
                            }

                            target.copyTo(backup, overwrite = false)

                            changes += PreparedChange(
                                entry.path,
                                target,
                                null,
                                backup,
                                true,
                                true
                            )

                            removed++
                        }
                    }

                    Action.UNCHANGED -> {
                        val source = sources[entry.path]
                            ?: throw IOException(
                                "Исходный файл не найден: ${entry.path}"
                            )

                        newManaged[entry.path] = sha256(source.file)
                    }

                    Action.PRESERVE -> Unit

                    Action.CONFLICT -> {
                        throw IOException(
                            "Обнаружен конфликт: ${entry.path}"
                        )
                    }
                }
            }

            // Проверяем и резервируем старый манифест.
            val manifestExisted = manifest.exists()

            var manifestBackup: File? = null

            if (manifestExisted) {
                if (
                    !manifest.isFile ||
                    Files.isSymbolicLink(manifest.toPath())
                ) {
                    throw IOException(
                        "Манифест NPC является небезопасным объектом."
                    )
                }

                manifestBackup = File(transactionRoot, "manifest.backup")
                manifest.copyTo(manifestBackup, overwrite = false)
            }

            // Подготавливаем новый манифест.
            val stagedManifest = File(transactionRoot, "manifest.new")
            writeManifestFile(stagedManifest, newManaged)

            // Создаём постоянный журнал.
            // Пути внутри журнала относительные к transactionRoot.
            val journalEntries = changes.map { change ->
                val sourceHash = if (change.remove) {
                    null
                } else {
                    val staged = change.staged
                        ?: throw IOException(
                            "Не найден подготовленный файл: ${change.relativePath}"
                        )
                    sha256(staged)
                }

                val backupHash = change.backup?.let(::sha256)

                NpcExportJournalStore.Entry(
                    targetPath = change.relativePath,
                    action = if (change.remove) "REMOVE" else if (
                        change.existedBefore
                    ) {
                        "UPDATE"
                    } else {
                        "ADD"
                    },
                    stagedPath = change.staged?.let {
                        transactionRoot.toPath()
                            .relativize(it.toPath())
                            .toString()
                            .replace(File.separatorChar, '/')
                    },
                    backupPath = change.backup?.let {
                        transactionRoot.toPath()
                            .relativize(it.toPath())
                            .toString()
                            .replace(File.separatorChar, '/')
                    },
                    targetExisted = change.existedBefore,
                    sourceHash = sourceHash,
                    backupHash = backupHash
                )
            }

            journal = journalStore.create(
                destinationRoot = destinationRoot,
                workspace = transactionRoot,
                entries = journalEntries,
                manifestExisted = manifestExisted,
                manifestNewHash = sha256(stagedManifest),
                manifestBackupPath = manifestBackup?.let {
                    transactionRoot.toPath()
                        .relativize(it.toPath())
                        .toString()
                        .replace(File.separatorChar, '/')
                },
                manifestBackupHash = manifestBackup?.let(::sha256)
            )

            // Все файлы и резервные копии подготовлены.
            journal = journalStore.update(
                journal,
                NpcExportJournalStore.State.STAGED
            )

            // Важно: APPLYING сохраняется до первой модификации Minecraft.
            journal = journalStore.update(
                journal,
                NpcExportJournalStore.State.APPLYING
            )

            // Применяем подготовленные изменения.
            for ((index, change) in changes.withIndex()) {
                val entry = plan.entries.firstOrNull {
                    it.path == change.relativePath
                } ?: throw IOException(
                    "Не найдена запись плана: ${change.relativePath}"
                )

                beforeApply(index, entry)

                if (change.remove) {
                    if (hasSymlinkInPath(destinationRoot, change.target)) {
                        throw SecurityException(
                            "Путь удаления содержит символическую ссылку."
                        )
                    }

                    Files.deleteIfExists(change.target.toPath())
                } else {
                    val staged = change.staged
                        ?: throw IOException(
                            "Не найден подготовленный файл."
                        )

                    if (hasSymlinkInPath(destinationRoot, change.target)) {
                        throw SecurityException(
                            "Путь назначения изменился во время экспорта."
                        )
                    }

                    moveReplacing(staged, change.target)
                }
            }

            // Манифест записывается последним.
            if (hasSymlinkInPath(destinationRoot, manifest)) {
                throw SecurityException(
                    "Путь манифеста содержит символическую ссылку."
                )
            }

            moveReplacing(stagedManifest, manifest)

            // Фиксируем успешное завершение до очистки рабочей области.
            journal = journalStore.update(
                journal,
                NpcExportJournalStore.State.COMPLETED
            )

            // Если очистка прервётся, следующий запуск обнаружит COMPLETED
            // и завершит очистку через RecoveryService.
            cleanupTransactionWorkspace(transactionRoot)
            journalStore.delete(destinationRoot)

            return ExportResult(
                success = true,
                copied = copied,
                removed = removed,
                message = buildString {
                    append("Экспорт NPC завершён. ")
                    append("Файлов скопировано: $copied, удалено: $removed.")

                    if (recovery.recovered) {
                        append(" Предыдущая незавершённая транзакция восстановлена.")
                    }
                }
            )
        } catch (error: Exception) {
            // Если постоянный журнал уже создан, откат выполняет
            // единый RecoveryService с проверкой SHA-256.
            if (journal != null) {
                val recoveryResult =
                    NpcExportRecoveryService.recover(destinationRoot)

                if (recoveryResult.success) {
                    return ExportResult(
                        success = false,
                        copied = 0,
                        removed = 0,
                        message = "Ошибка экспорта NPC: ${error.message}. " +
                                recoveryResult.message
                    )
                }

                return ExportResult(
                    success = false,
                    copied = 0,
                    removed = 0,
                    message = "Ошибка экспорта NPC: ${error.message}. " +
                            "Аварийное восстановление не завершено: " +
                            recoveryResult.message +
                            " Журнал и резервные копии сохранены."
                )
            }

            // Если журнал ещё не был создан, Minecraft не изменялся.
            // Можно безопасно удалить только нашу неподтверждённую рабочую область.
            if (transactionCreated) {
                try {
                    cleanupTransactionWorkspace(transactionRoot)
                } catch (cleanupError: Exception) {
                    return ExportResult(
                        success = false,
                        copied = 0,
                        removed = 0,
                        message = "Ошибка подготовки экспорта NPC: " +
                                "${error.message}. Не удалось очистить временную " +
                                "область: ${cleanupError.message}. Путь: " +
                                transactionRoot.path
                    )
                }
            }

            return failed("Ошибка подготовки экспорта NPC: ${error.message}")
        }
    }

    private fun failed(message: String): ExportResult {
        return ExportResult(
            success = false,
            copied = 0,
            removed = 0,
            message = message
        )
    }

    private fun cleanupTransactionWorkspace(workspace: File) {
        if (!workspace.exists()) return

        if (Files.isSymbolicLink(workspace.toPath())) {
            throw IOException(
                "Рабочая область транзакции является символической ссылкой."
            )
        }

        if (!workspace.isDirectory) {
            throw IOException(
                "Рабочая область транзакции не является папкой."
            )
        }

        if (!workspace.deleteRecursively() && workspace.exists()) {
            throw IOException(
                "Не удалось очистить рабочую область транзакции."
            )
        }
    }

    private fun moveReplacing(source: File, target: File) {
        val parent = target.parentFile

        if (!parent.exists() && !parent.mkdirs() && !parent.isDirectory) {
            throw IOException(
                "Не удалось создать директорию: ${parent.path}"
            )
        }

        try {
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING
            )
        } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING
            )
        }
    }

    private fun copyReplacing(source: File, target: File) {
        val temporary = File(
            target.parentFile,
            ".${target.name}.scriptfx-rollback-${UUID.randomUUID()}"
        )

        try {
            source.copyTo(temporary, overwrite = false)
            moveReplacing(temporary, target)
        } finally {
            if (temporary.exists()) {
                temporary.delete()
            }
        }
    }

    private fun writeManifestFile(
        file: File,
        managedFiles: Map<String, String>
    ) {
        val jsonObject = JsonObject(
            mapOf(
                "format" to JsonPrimitive("scriptfx-studio-npc-export"),
                "version" to JsonPrimitive(MANIFEST_VERSION),
                "managedFiles" to JsonObject(
                    managedFiles.toSortedMap().mapValues {
                        JsonPrimitive(it.value)
                    }
                )
            )
        )

        file.writeText(jsonObject.toString(), Charsets.UTF_8)
    }
}
