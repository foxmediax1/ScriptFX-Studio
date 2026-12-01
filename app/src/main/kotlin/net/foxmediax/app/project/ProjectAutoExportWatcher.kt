
package net.foxmediax.app.project

import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.ClosedWatchServiceException
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardWatchEventKinds.ENTRY_CREATE
import java.nio.file.StandardWatchEventKinds.ENTRY_DELETE
import java.nio.file.StandardWatchEventKinds.ENTRY_MODIFY
import java.nio.file.StandardWatchEventKinds.OVERFLOW
import java.nio.file.WatchKey
import java.nio.file.WatchService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Автоматически экспортирует изменения проекта Studio
 * в привязанную папку Minecraft.
 *
 * Отслеживает только файлы, поддерживаемые протоколом
 * синхронизации ScriptFX.
 *
 * Перед экспортом использует существующий ExportService,
 * поэтому сохраняются проверки конфликтов и ownership manifest.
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
                directories = directories
            )

            report(
                "Отслеживание изменений проекта включено: " +
                        root.toAbsolutePath()
            )

            var hasPendingChanges = false
            var exportDeadline = 0L

            while (!closed.get()) {

                val key = service.poll(
                    POLL_INTERVAL_MS,
                    TimeUnit.MILLISECONDS
                )

                if (key != null) {

                    val directory = directories[key]

                    if (directory != null) {

                        for (event in key.pollEvents()) {

                            if (event.kind() == OVERFLOW) {
                                hasPendingChanges = true
                                exportDeadline =
                                    System.currentTimeMillis() +
                                            DEBOUNCE_MS
                                continue
                            }

                            val relativePath =
                                event.context() as? Path
                                    ?: continue

                            val changedPath = directory
                                .resolve(relativePath)
                                .normalize()

                            // Регистрируем новые вложенные папки.
                            if (
                                event.kind() == ENTRY_CREATE &&
                                !Files.isSymbolicLink(changedPath) &&
                                Files.isDirectory(
                                    changedPath,
                                    LinkOption.NOFOLLOW_LINKS
                                )
                            ) {
                                registerTree(
                                    start = changedPath,
                                    service = service,
                                    directories = directories
                                )
                            }

                            if (isRuntimeFile(changedPath)) {
                                hasPendingChanges = true

                                // Каждое новое событие продлевает
                                // задержку, чтобы дождаться окончания записи.
                                exportDeadline =
                                    System.currentTimeMillis() +
                                            DEBOUNCE_MS
                            }
                        }
                    }

                    if (!key.reset()) {
                        directories.remove(key)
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
        directories: MutableMap<WatchKey, Path>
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

                    try {
                        val key = directory.register(
                            service,
                            ENTRY_CREATE,
                            ENTRY_MODIFY,
                            ENTRY_DELETE
                        )

                        directories[key] = directory

                    } catch (error: Exception) {
                        report(
                            "Не удалось отслеживать папку " +
                                    "$directory: ${error.message}"
                        )
                    }
                }
        }
    }

    /**
     * Проверяет, является ли путь runtime-файлом,
     * который может передаваться через ProjectSyncRules.
     */
    private fun isRuntimeFile(path: Path): Boolean {

        val relative = runCatching {
            root.relativize(path.normalize())
        }.getOrNull() ?: return false

        if (
            relative.isAbsolute ||
            relative.nameCount < 2
        ) {
            return false
        }

        val segments = relative.map {
            it.toString()
        }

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
        val fileName = segments.last().lowercase()

        return when (folder) {

            "scenarios",
            "scripts" ->
                fileName.endsWith(".sfxs")

            "npc" ->
                listOf(
                    ".fxnpc",
                    ".geo.json",
                    ".animation.json",
                    ".bbmodel",
                    ".png",
                    ".json",
                    ".mcmeta"
                ).any(fileName::endsWith)

            "quests" ->
                fileName.endsWith(".fxquest")

            "triggers",
            "hud" ->
                fileName.endsWith(".json")

            "graphs" ->
                fileName.endsWith(".fxgraph")

            "particles" ->
                listOf(
                    ".particle.json",
                    ".json",
                    ".png",
                    ".efkefc",
                    ".mcmeta"
                ).any(fileName::endsWith)

            "audio" ->
                fileName.endsWith(".ogg")

            "video" ->
                fileName.endsWith(".mp4")

            "avatars" ->
                listOf(
                    ".png",
                    ".jpg",
                    ".jpeg",
                    ".webp"
                ).any(fileName::endsWith)

            else -> false
        }
    }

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

            // Автоэкспорт работает только для проектов,
            // у которых настроена папка Minecraft.
            if (exportPath.isBlank()) {
                return
            }

            val target = File(exportPath).absoluteFile

            val canonicalRoot = root.toFile()
                .canonicalFile
                .toPath()

            val canonicalTarget = target.canonicalFile
                .toPath()

            // Не допускаем экспорта внутрь исходного проекта
            // или в его родительскую директорию.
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

    private fun report(message: String) {
        println("ScriptFX Studio AutoExport: $message")
    }

    private companion object {
        const val DEBOUNCE_MS = 900L
        const val POLL_INTERVAL_MS = 200L
    }
}
