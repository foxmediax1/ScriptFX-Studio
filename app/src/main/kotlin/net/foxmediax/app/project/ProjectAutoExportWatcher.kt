
package net.foxmediax.app.project

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.ClosedWatchServiceException
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.nio.file.StandardWatchEventKinds.ENTRY_CREATE
import java.nio.file.StandardWatchEventKinds.ENTRY_DELETE
import java.nio.file.StandardWatchEventKinds.ENTRY_MODIFY
import java.nio.file.StandardWatchEventKinds.OVERFLOW
import java.nio.file.WatchKey
import java.nio.file.WatchService
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Автоматически экспортирует изменения проекта Studio
 * в привязанную папку Minecraft.
 *
 * После успешного экспорта создаёт IPC-запрос для клиента
 * Minecraft. Клиент использует своё действующее соединение
 * с сервером для отправки проекта.
 */
class ProjectAutoExportWatcher(
    projectRoot: File
) : AutoCloseable {

    private val root: Path =
        projectRoot.absoluteFile.toPath().normalize()

    private val started = AtomicBoolean(false)
    private val closed = AtomicBoolean(false)

    @Volatile
    private var watchService: WatchService? = null

    @Volatile
    private var worker: Thread? = null

    private val manifestJson = Json {
        ignoreUnknownKeys = true
    }

    private data class PendingSync(
        val resultsDirectory: Path,
        val createdAtMillis: Long
    )

    private val pendingSyncRequests =
        ConcurrentHashMap<String, PendingSync>()

    fun start() {
        if (closed.get()) return
        if (!started.compareAndSet(false, true)) return

        worker = Thread(
            ::watchLoop,
            "ScriptFX-Studio-AutoExport"
        ).apply {
            isDaemon = true
            start()
        }
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return

        runCatching {
            watchService?.close()
        }

        worker?.interrupt()
    }

    private fun watchLoop() {
        val directories = mutableMapOf<WatchKey, Path>()
        val watchedDirectories = mutableSetOf<Path>()

        try {
            if (
                Files.isSymbolicLink(root) ||
                !Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)
            ) {
                report(
                    "Автоэкспорт не запущен: папка проекта недоступна."
                )
                return
            }

            val service = FileSystems.getDefault().newWatchService()
            watchService = service

            if (closed.get()) {
                service.close()
                return
            }

            registerTree(
                start = root,
                service = service,
                directories = directories,
                watchedDirectories = watchedDirectories
            )

            report(
                "Отслеживание изменений проекта включено: " +
                        root.toAbsolutePath()
            )

            var hasPendingChanges = false
            var exportDeadline = 0L

            while (!closed.get()) {
                pollSyncResults()

                val key = service.poll(
                    POLL_INTERVAL_MS,
                    TimeUnit.MILLISECONDS
                )

                if (key != null) {
                    val directory = directories[key]

                    if (directory != null) {
                        for (event in key.pollEvents()) {
                            val kind = event.kind()

                            if (kind == OVERFLOW) {
                                hasPendingChanges = true
                                exportDeadline =
                                    System.currentTimeMillis() + DEBOUNCE_MS
                                continue
                            }

                            val relativePath =
                                event.context() as? Path ?: continue

                            val changedPath = directory
                                .resolve(relativePath)
                                .normalize()
                                .toAbsolutePath()

                            val isCreatedDirectory =
                                kind == ENTRY_CREATE &&
                                        !Files.isSymbolicLink(changedPath) &&
                                        Files.isDirectory(
                                            changedPath,
                                            LinkOption.NOFOLLOW_LINKS
                                        )

                            val isDeletedDirectory =
                                kind == ENTRY_DELETE &&
                                        watchedDirectories.contains(changedPath)

                            if (isCreatedDirectory) {
                                registerTree(
                                    start = changedPath,
                                    service = service,
                                    directories = directories,
                                    watchedDirectories = watchedDirectories
                                )
                            }

                            val isDirectoryEvent =
                                isCreatedDirectory || isDeletedDirectory

                            val runtimeChange =
                                isRuntimeFile(changedPath) ||
                                        (
                                                isDirectoryEvent &&
                                                        isRuntimeDirectory(changedPath)
                                                )

                            if (runtimeChange) {
                                hasPendingChanges = true
                                exportDeadline =
                                    System.currentTimeMillis() + DEBOUNCE_MS
                            }

                            if (isDeletedDirectory) {
                                unregisterTree(
                                    deletedRoot = changedPath,
                                    directories = directories,
                                    watchedDirectories = watchedDirectories
                                )
                            }
                        }
                    }

                    if (!key.reset()) {
                        val removedDirectory = directories.remove(key)

                        // Не удаляем путь из watchedDirectories, если сам каталог
                        // уже удалён: родитель ещё должен сообщить ENTRY_DELETE.
                        if (
                            removedDirectory != null &&
                            Files.exists(
                                removedDirectory,
                                LinkOption.NOFOLLOW_LINKS
                            ) &&
                            !Files.isSymbolicLink(removedDirectory)
                        ) {
                            watchedDirectories.remove(removedDirectory)
                        }
                    }
                }

                if (
                    hasPendingChanges &&
                    System.currentTimeMillis() >= exportDeadline
                ) {
                    hasPendingChanges = false
                    exportProject()
                }
            }

        } catch (_: ClosedWatchServiceException) {
            // Нормальное завершение при закрытии workspace.

        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()

        } catch (error: Exception) {
            report(
                "Ошибка отслеживания проекта: " +
                        (error.message ?: "неизвестная ошибка")
            )

        } finally {
            runCatching {
                watchService?.close()
            }

            watchService = null
            directories.clear()
        }
    }

    private fun registerTree(
        start: Path,
        service: WatchService,
        directories: MutableMap<WatchKey, Path>,
        watchedDirectories: MutableSet<Path>
    ) {
        if (!Files.exists(start, LinkOption.NOFOLLOW_LINKS)) {
            return
        }

        Files.walk(start).use { stream ->
            stream
                .filter { directory ->
                    !Files.isSymbolicLink(directory) &&
                            Files.isDirectory(
                                directory,
                                LinkOption.NOFOLLOW_LINKS
                            )
                }
                .forEach { directory ->
                    val normalized = directory
                        .toAbsolutePath()
                        .normalize()

                    if (watchedDirectories.add(normalized)) {
                        try {
                            val key = normalized.register(
                                service,
                                ENTRY_CREATE,
                                ENTRY_MODIFY,
                                ENTRY_DELETE
                            )

                            directories[key] = normalized

                        } catch (error: Exception) {
                            watchedDirectories.remove(normalized)

                            report(
                                "Не удалось отслеживать папку " +
                                        "$normalized: ${error.message}"
                            )
                        }
                    }
                }
        }
    }

    private fun unregisterTree(
        deletedRoot: Path,
        directories: MutableMap<WatchKey, Path>,
        watchedDirectories: MutableSet<Path>
    ) {
        val normalizedRoot = deletedRoot
            .toAbsolutePath()
            .normalize()

        for ((key, directory) in directories.toMap()) {
            if (
                directory == normalizedRoot ||
                directory.startsWith(normalizedRoot)
            ) {
                key.cancel()
                directories.remove(key)
            }
        }

        watchedDirectories.toList().forEach { directory ->
            if (
                directory == normalizedRoot ||
                directory.startsWith(normalizedRoot)
            ) {
                watchedDirectories.remove(directory)
            }
        }
    }

    /**
     * Проверяет, является ли путь runtime-файлом,
     * который поддерживается сетевым протоколом ScriptFX.
     */
    private fun isRuntimeFile(path: Path): Boolean =
        isRuntimeProjectPath(
            projectRoot = root,
            candidate = path,
            isDirectory = false
        )

    private fun isRuntimeDirectory(path: Path): Boolean =
        isRuntimeProjectPath(
            projectRoot = root,
            candidate = path,
            isDirectory = true
        )

    private fun exportProject() {

        try {
            val manifestFile = root.resolve("scriptfx.project.json")

            if (
                Files.isSymbolicLink(manifestFile) ||
                !Files.isRegularFile(
                    manifestFile,
                    LinkOption.NOFOLLOW_LINKS
                )
            ) {
                return
            }

            val manifest = manifestJson.decodeFromString(
                ProjectManifest.serializer(),
                Files.readString(manifestFile)
            )

            val exportPath = manifest.exportPath.trim()

            if (exportPath.isBlank()) {
                return
            }

            val target = File(exportPath).absoluteFile

            val targetPath = target.toPath()
                .toAbsolutePath()
                .normalize()

            val canonicalRoot = root.toFile()
                .canonicalFile
                .toPath()

            if (
                Files.isSymbolicLink(targetPath) ||
                !Files.isDirectory(
                    targetPath,
                    LinkOption.NOFOLLOW_LINKS
                )
            ) {
                report(
                    "Автоэкспорт отменён: папка Minecraft недоступна."
                )
                return
            }

            val canonicalTarget = target.canonicalFile
                .toPath()

            if (
                canonicalTarget.startsWith(canonicalRoot) ||
                canonicalRoot.startsWith(canonicalTarget)
            ) {
                report(
                    "Автоэкспорт отменён: папка Minecraft " +
                            "пересекается с папкой исходного проекта."
                )
                return
            }

            val result = ExportService.export(
                projectRoot = root.toFile(),
                targetDir = target
            )

            if (result.success) {
                report(
                    "Автоэкспорт завершён: ${result.message}"
                )

                queueRemoteSync(targetPath)

            } else {
                report(
                    "Автоэкспорт не выполнен: ${result.message}"
                )
            }

        } catch (error: Exception) {
            report(
                "Ошибка автоэкспорта: " +
                        (error.message ?: "неизвестная ошибка")
            )
        }
    }

    /**
     * Создаёт запрос для клиента Minecraft.
     *
     * Запрос не содержит произвольного пути к проекту.
     * Передаётся только проверенный projectId.
     */
    private fun queueRemoteSync(
        minecraftRoot: Path
    ) {
        try {
            val rawProjectName = root.fileName
                ?.toString()
                ?: throw IOException("Не удалось определить имя проекта.")

            // Должно совпадать с sanitize() в ExportService.
            val projectId = rawProjectName
                .replace(Regex("""[\\/:*?"<>|]"""), "_")
                .trim()
                .let {
                    if (
                        it.isBlank() ||
                        it == "." ||
                        it == ".."
                    ) {
                        "project"
                    } else {
                        it
                    }
                }

            if (!PROJECT_ID_PATTERN.matches(projectId)) {
                report(
                    "Автосинхронизация пропущена: " +
                            "недопустимый ID проекта '$projectId'."
                )
                return
            }

            val scriptfxRoot = minecraftRoot
                .resolve("config")
                .resolve("scriptfx")

            val projectsRoot = scriptfxRoot.resolve("projects")
            val exportedProject = projectsRoot.resolve(projectId)

            if (
                !isSafeExistingDirectory(
                    minecraftRoot,
                    exportedProject
                )
            ) {
                report(
                    "Автосинхронизация пропущена: " +
                            "экспортированная папка проекта недоступна."
                )
                return
            }

            val ipcRoot = scriptfxRoot.resolve("studio-ipc")
            val requestRoot = ipcRoot.resolve("requests")
            val resultRoot = ipcRoot.resolve("results")

            if (
                !ensureSafeChildDirectories(
                    minecraftRoot,
                    requestRoot
                ) ||
                !ensureSafeChildDirectories(
                    minecraftRoot,
                    resultRoot
                )
            ) {
                throw IOException(
                    "Не удалось безопасно подготовить папки IPC."
                )
            }

            val requestId = UUID.randomUUID().toString()
            val now = System.currentTimeMillis()

            val requestFile = requestRoot.resolve(
                "$requestId.json"
            )

            val temporary = requestRoot.resolve(
                ".$requestId.tmp"
            )

            val requestJson =
                """
                {
                  "format": "scriptfx-studio-sync",
                  "version": 1,
                  "requestId": "$requestId",
                  "projectId": "$projectId",
                  "createdAtEpochMillis": $now
                }
                """.trimIndent()

            pendingSyncRequests[requestId] = PendingSync(
                resultsDirectory = resultRoot,
                createdAtMillis = now
            )

            try {
                Files.writeString(
                    temporary,
                    requestJson,
                    Charsets.UTF_8,
                    StandardOpenOption.CREATE_NEW,
                    StandardOpenOption.WRITE
                )

                try {
                    Files.move(
                        temporary,
                        requestFile,
                        StandardCopyOption.ATOMIC_MOVE
                    )
                } catch (_: AtomicMoveNotSupportedException) {
                    Files.move(
                        temporary,
                        requestFile
                    )
                }

                report(
                    "Запрос автоматической синхронизации создан: " +
                            "проект '$projectId'. Ожидаю ответ Minecraft."
                )

            } catch (error: Exception) {
                pendingSyncRequests.remove(requestId)
                throw error

            } finally {
                Files.deleteIfExists(temporary)
            }

        } catch (error: Exception) {
            report(
                "Не удалось создать запрос сетевой синхронизации: " +
                        (error.message ?: "неизвестная ошибка")
            )
        }
    }

    /**
     * Проверяет ответы клиента Minecraft.
     */
    private fun pollSyncResults() {
        val now = System.currentTimeMillis()

        for ((requestId, pending) in pendingSyncRequests.entries) {

            val resultFile = pending.resultsDirectory.resolve(
                "$requestId.json"
            )

            if (
                !Files.exists(
                    resultFile,
                    LinkOption.NOFOLLOW_LINKS
                )
            ) {
                if (
                    now - pending.createdAtMillis >
                    SYNC_RESPONSE_TIMEOUT_MS
                ) {
                    pendingSyncRequests.remove(requestId)

                    report(
                        "Не получен ответ Minecraft по запросу " +
                                "$requestId. Запрос мог остаться в очереди."
                    )
                }

                continue
            }

            try {
                if (
                    Files.isSymbolicLink(resultFile) ||
                    !Files.isRegularFile(
                        resultFile,
                        LinkOption.NOFOLLOW_LINKS
                    ) ||
                    Files.size(resultFile) > MAX_RESULT_BYTES
                ) {
                    throw IOException(
                        "Файл результата IPC имеет недопустимый тип или размер."
                    )
                }

                val response = manifestJson.parseToJsonElement(
                    Files.readString(resultFile)
                ).jsonObject

                val format = response["format"]
                    ?.jsonPrimitive
                    ?.content

                val responseRequestId = response["requestId"]
                    ?.jsonPrimitive
                    ?.content

                val success = response["success"]
                    ?.jsonPrimitive
                    ?.content
                    ?.toBooleanStrictOrNull()
                    ?: throw IOException(
                        "В ответе IPC отсутствует success."
                    )

                if (
                    format != "scriptfx-studio-sync-result" ||
                    responseRequestId != requestId
                ) {
                    throw IOException(
                        "Формат или requestId ответа IPC не совпадает."
                    )
                }

                val message = response["message"]
                    ?.jsonPrimitive
                    ?.content
                    ?: "Сервер не передал описание результата."

                if (success) {
                    val files = response["filesTransferred"]
                        ?.jsonPrimitive
                        ?.content
                        ?: "0"

                    val bytes = response["bytesTransferred"]
                        ?.jsonPrimitive
                        ?.content
                        ?: "0"

                    report(
                        "Сервер подтвердил автоматическую синхронизацию: " +
                                "$message Файлов: $files, байт: $bytes."
                    )
                } else {
                    report(
                        "Сервер отклонил автоматическую синхронизацию: " +
                                message
                    )
                }

                Files.deleteIfExists(resultFile)
                pendingSyncRequests.remove(requestId)

            } catch (error: Exception) {
                report(
                    "Не удалось прочитать ответ IPC $requestId: " +
                            (error.message ?: "неизвестная ошибка")
                )

                runCatching {
                    Files.deleteIfExists(resultFile)
                }

                pendingSyncRequests.remove(requestId)
            }
        }
    }

    private fun isSafeExistingDirectory(
        base: Path,
        target: Path
    ): Boolean {
        val normalizedBase = base.toAbsolutePath().normalize()
        val normalizedTarget = target.toAbsolutePath().normalize()

        if (
            !normalizedTarget.startsWith(normalizedBase) ||
            Files.isSymbolicLink(normalizedBase) ||
            !Files.isDirectory(
                normalizedBase,
                LinkOption.NOFOLLOW_LINKS
            )
        ) {
            return false
        }

        var current = normalizedBase

        for (segment in normalizedBase.relativize(normalizedTarget)) {
            current = current.resolve(segment)

            if (
                Files.isSymbolicLink(current) ||
                !Files.isDirectory(
                    current,
                    LinkOption.NOFOLLOW_LINKS
                )
            ) {
                return false
            }
        }

        return true
    }

    private fun ensureSafeChildDirectories(
        base: Path,
        target: Path
    ): Boolean {
        val normalizedBase = base.toAbsolutePath().normalize()
        val normalizedTarget = target.toAbsolutePath().normalize()

        if (
            !normalizedTarget.startsWith(normalizedBase) ||
            Files.isSymbolicLink(normalizedBase) ||
            !Files.isDirectory(
                normalizedBase,
                LinkOption.NOFOLLOW_LINKS
            )
        ) {
            return false
        }

        var current = normalizedBase

        for (segment in normalizedBase.relativize(normalizedTarget)) {
            current = current.resolve(segment)

            if (Files.exists(current, LinkOption.NOFOLLOW_LINKS)) {
                if (
                    Files.isSymbolicLink(current) ||
                    !Files.isDirectory(
                        current,
                        LinkOption.NOFOLLOW_LINKS
                    )
                ) {
                    return false
                }
            } else {
                Files.createDirectory(current)
            }
        }

        return true
    }

    private fun report(message: String) {
        println("ScriptFX Studio AutoExport: $message")
    }

    private companion object {
        const val DEBOUNCE_MS = 900L
        const val POLL_INTERVAL_MS = 200L
        const val SYNC_RESPONSE_TIMEOUT_MS =
            24L * 60L * 60L * 1000L
        const val MAX_RESULT_BYTES = 16 * 1024L

        val PROJECT_ID_PATTERN =
            Regex("[A-Za-z0-9_-][A-Za-z0-9._-]{0,127}")
    }
}

private val RUNTIME_PROJECT_FOLDERS = setOf(
    "scenarios",
    "scripts",
    "npc",
    "quests",
    "triggers",
    "hud",
    "graphs",
    "particles",
    "audio",
    "video",
    "avatars"
)

private val RUNTIME_PROJECT_FILE_EXTENSIONS = mapOf(
    "scenarios" to setOf(".sfxs"),
    "scripts" to setOf(".sfxs"),
    "npc" to setOf(
        ".fxnpc",
        ".geo.json",
        ".animation.json",
        ".bbmodel",
        ".png",
        ".json",
        ".mcmeta"
    ),
    "quests" to setOf(".fxquest"),
    "triggers" to setOf(".json"),
    "hud" to setOf(".json"),
    "graphs" to setOf(".fxgraph"),
    "particles" to setOf(
        ".particle.json",
        ".json",
        ".png",
        ".efkefc",
        ".mcmeta"
    ),
    "audio" to setOf(".ogg"),
    "video" to setOf(".mp4"),
    "avatars" to setOf(
        ".png",
        ".jpg",
        ".jpeg",
        ".webp"
    )
)

internal fun isRuntimeProjectPath(
    projectRoot: Path,
    candidate: Path,
    isDirectory: Boolean
): Boolean {
    val normalizedRoot = projectRoot
        .toAbsolutePath()
        .normalize()

    val normalizedCandidate = candidate
        .toAbsolutePath()
        .normalize()

    if (
        normalizedCandidate == normalizedRoot ||
        !normalizedCandidate.startsWith(normalizedRoot)
    ) {
        return false
    }

    val relative = normalizedRoot.relativize(normalizedCandidate)

    if (relative.isAbsolute || relative.nameCount < 1) {
        return false
    }

    val segments = relative.map { it.toString() }

    if (
        segments.any {
            it.isBlank() ||
                    it == "." ||
                    it == ".." ||
                    it.startsWith(".")
        }
    ) {
        return false
    }

    val folder = segments.first().lowercase()

    if (folder !in RUNTIME_PROJECT_FOLDERS) {
        return false
    }

    if (isDirectory) {
        return true
    }

    if (segments.size < 2) {
        return false
    }

    val fileName = segments.last().lowercase()

    val allowedExtensions =
        RUNTIME_PROJECT_FILE_EXTENSIONS[folder] ?: return false

    return allowedExtensions.any(fileName::endsWith)
}
