package net.foxmediax.app.project

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Хранит пользовательскую политику хранения версий Studio.
 *
 * Настройки общие для всех проектов.
 *
 * Файл:
 * %APPDATA%\ScriptFX Studio\settings\project-version-retention.json
 *
 * Чтение отсутствующего файла возвращает значения по умолчанию.
 * Повреждённый файл не перезаписывается автоматически.
 */
class ProjectVersionRetentionSettingsStore(
    private val settingsFile: File = File(
        File(ProjectService().studioDataRoot(), "settings"),
        "project-version-retention.json"
    )
) {

    data class Settings(
        val keepLatestCount: Int = 10,
        val maxTotalArchiveBytes: Long =
            5L * 1024L * 1024L * 1024L
    ) {

        init {
            require(
                keepLatestCount in
                        1..ProjectVersionRetentionSettingsStore.MAX_KEEP_LATEST_COUNT
            ) {
                "Количество сохраняемых версий должно быть от 1 до " +
                        "${ProjectVersionRetentionSettingsStore.MAX_KEEP_LATEST_COUNT}."
            }

            require(
                maxTotalArchiveBytes >=
                        ProjectVersionRetentionSettingsStore.BYTES_PER_GIB &&
                        maxTotalArchiveBytes <=
                        ProjectVersionRetentionSettingsStore.MAX_TOTAL_ARCHIVE_BYTES
            ) {
                "Лимит объёма архивов находится за допустимыми пределами."
            }

            require(
                maxTotalArchiveBytes %
                        ProjectVersionRetentionSettingsStore.BYTES_PER_GIB == 0L
            ) {
                "Лимит объёма должен задаваться целым количеством ГиБ."
            }
        }

        fun toPolicy(): ProjectVersionRetentionService.Policy {
            return ProjectVersionRetentionService.Policy(
                keepLatestCount = keepLatestCount,
                maxTotalArchiveBytes = maxTotalArchiveBytes
            )
        }
    }

    @Serializable
    private data class PersistedSettings(
        val format: String,
        val version: Int,
        val keepLatestCount: Int,
        val maxTotalArchiveBytes: Long
    )

    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
        ignoreUnknownKeys = false
    }

    companion object {
        const val BYTES_PER_GIB: Long =
            1024L * 1024L * 1024L

        const val MIN_LIMIT_GIB: Long = 1L

        const val MAX_LIMIT_GIB: Long = 1_000_000L

        const val MAX_KEEP_LATEST_COUNT: Int = 1_000

        const val MAX_TOTAL_ARCHIVE_BYTES: Long =
            MAX_LIMIT_GIB * BYTES_PER_GIB

        private const val FORMAT =
            "scriptfx-project-version-retention-settings"

        private const val FORMAT_VERSION = 1

        private const val MAX_SETTINGS_FILE_SIZE =
            64L * 1024L
    }

    // =====================================================
    // LOAD
    // =====================================================

    /**
     * Загружает настройки.
     *
     * Если файла ещё нет, возвращает значения по умолчанию.
     * Если файл повреждён, выбрасывает IOException.
     */
    fun load(): Settings {

        val target = resolveTarget(
            createParent = false
        )

        if (!target.parentFile.isDirectory) {
            return Settings()
        }

        if (!target.exists()) {
            return Settings()
        }

        if (!target.isFile) {
            throw IOException(
                "Файл настроек хранения не является обычным файлом."
            )
        }

        if (
            target.length() <= 0L ||
            target.length() > MAX_SETTINGS_FILE_SIZE
        ) {
            throw IOException(
                "Некорректный размер файла настроек хранения."
            )
        }

        val persisted = try {
            json.decodeFromString<PersistedSettings>(
                target.readText(StandardCharsets.UTF_8)
            )
        } catch (error: Exception) {
            throw IOException(
                "Файл настроек хранения повреждён или имеет неверный формат.",
                error
            )
        }

        if (persisted.format != FORMAT) {
            throw IOException(
                "Неизвестный формат файла настроек хранения."
            )
        }

        if (persisted.version != FORMAT_VERSION) {
            throw IOException(
                "Версия формата настроек хранения не поддерживается."
            )
        }

        return try {
            Settings(
                keepLatestCount = persisted.keepLatestCount,
                maxTotalArchiveBytes = persisted.maxTotalArchiveBytes
            )
        } catch (error: IllegalArgumentException) {
            throw IOException(
                "Файл настроек хранения содержит недопустимые значения.",
                error
            )
        }
    }

    // =====================================================
    // SAVE
    // =====================================================

    /**
     * Сохраняет настройки атомарной заменой файла.
     *
     * Сначала полностью записывает временный файл,
     * затем заменяет основной.
     */
    fun save(settings: Settings) {

        val target = resolveTarget(
            createParent = true
        )

        if (target.exists() && !target.isFile) {
            throw IOException(
                "Путь файла настроек занят директорией."
            )
        }

        val temporaryFile = File(
            target.parentFile,
            target.name + ".tmp"
        )

        if (Files.isSymbolicLink(temporaryFile.toPath())) {
            throw IOException(
                "Временный файл настроек является символической ссылкой."
            )
        }

        if (temporaryFile.exists() && !temporaryFile.isFile) {
            throw IOException(
                "Временный путь настроек не является обычным файлом."
            )
        }

        val persisted = PersistedSettings(
            format = FORMAT,
            version = FORMAT_VERSION,
            keepLatestCount = settings.keepLatestCount,
            maxTotalArchiveBytes = settings.maxTotalArchiveBytes
        )

        try {
            temporaryFile.writeText(
                json.encodeToString(persisted),
                StandardCharsets.UTF_8
            )

            try {
                Files.move(
                    temporaryFile.toPath(),
                    target.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(
                    temporaryFile.toPath(),
                    target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING
                )
            }

        } catch (error: Exception) {
            throw IOException(
                "Не удалось сохранить настройки хранения.",
                error
            )
        } finally {
            if (temporaryFile.exists()) {
                temporaryFile.delete()
            }
        }
    }

    // =====================================================
    // PATH VALIDATION
    // =====================================================

    private fun resolveTarget(
        createParent: Boolean
    ): File {

        val normalizedPath = settingsFile.absoluteFile
            .toPath()
            .normalize()

        val target = normalizedPath.toFile()

        if (Files.isSymbolicLink(normalizedPath)) {
            throw IOException(
                "Файл настроек является символической ссылкой."
            )
        }

        val parent = target.parentFile
            ?: throw IOException(
                "Не удалось определить каталог настроек."
            )

        if (Files.isSymbolicLink(parent.toPath())) {
            throw IOException(
                "Каталог настроек является символической ссылкой."
            )
        }

        if (!parent.exists()) {
            if (!createParent) {
                return target
            }

            if (!parent.mkdirs() && !parent.isDirectory) {
                throw IOException(
                    "Не удалось создать каталог настроек."
                )
            }
        }

        if (!parent.isDirectory) {
            throw IOException(
                "Каталог настроек не является директорией."
            )
        }

        return target
    }
}