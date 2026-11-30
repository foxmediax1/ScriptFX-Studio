package net.foxmediax.app.integration

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.LinkOption
import java.util.UUID

/**
 * Контекст запуска ScriptFX Studio из Minecraft.
 *
 * Файл создаётся модом ScriptFX и передаётся Studio
 * через аргумент командной строки:
 *
 * --scriptfx-context <absolute-path>
 *
 * Контекст является одноразовым: после успешного чтения
 * файл удаляется.
 */
@Serializable
data class StudioLaunchContext(
    val minecraftRoot: String,

    val protocol: String = StudioLaunchContextStore.PROTOCOL_ID,
    val protocolVersion: Int = StudioLaunchContextStore.CURRENT_PROTOCOL_VERSION,

    val requestId: String = UUID.randomUUID().toString(),

    val source: String = "minecraft",

    val projectId: String? = null,
    val projectName: String? = null,

    val requestedWorkspace: String = "SCENARIOS",

    val modVersion: String? = null,
    val studioVersion: String? = null,
    val gameVersion: String? = null,

    val createdAtEpochMillis: Long = System.currentTimeMillis()
)

object StudioLaunchContextStore {

    const val ARGUMENT = "--scriptfx-context"

    const val PROTOCOL_ID = "scriptfx-studio-launch"

    const val CURRENT_PROTOCOL_VERSION = 1

    const val MAX_CONTEXT_BYTES = 64 * 1024

    private val allowedWorkspaces = setOf(
        "SCENARIOS",
        "NPC",
        "NPC_SCENES",
        "QUESTS",
        "TRIGGERS",
        "CUTSCENES",
        "HUD",
        "PARTICLES",
        "SETTINGS",
        "VERSIONS"
    )

    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
        ignoreUnknownKeys = true
        isLenient = false
    }

    /**
     * Извлекает путь к контексту из аргументов запуска
     * и читает одноразовый файл.
     *
     * Поддерживаемые варианты:
     *
     * --scriptfx-context C:/path/context.json
     *
     * --scriptfx-context=C:/path/context.json
     *
     * Если аргумент отсутствует, возвращает null.
     */
    fun consumeFromArguments(
        arguments: Array<String>
    ): StudioLaunchContext? {

        val contextPaths = mutableListOf<String>()

        var index = 0

        while (index < arguments.size) {

            val argument = arguments[index]

            when {

                argument == ARGUMENT -> {

                    val path = arguments.getOrNull(index + 1)

                    if (path.isNullOrBlank() || path.startsWith("--")) {
                        throw IOException(
                            "После $ARGUMENT необходимо указать путь к файлу контекста."
                        )
                    }

                    contextPaths += path
                    index += 2
                }

                argument.startsWith("$ARGUMENT=") -> {

                    val path = argument.substringAfter('=')

                    if (path.isBlank()) {
                        throw IOException(
                            "Не указан путь к файлу контекста."
                        )
                    }

                    contextPaths += path
                    index++
                }

                else -> {
                    index++
                }
            }
        }

        if (contextPaths.isEmpty()) {
            return null
        }

        if (contextPaths.size != 1) {
            throw IOException(
                "При запуске Studio передано несколько файлов контекста."
            )
        }

        return consume(File(contextPaths.single()))
    }

    /**
     * Считывает и проверяет одноразовый файл контекста.
     *
     * Файл удаляется только после успешной десериализации
     * и полной проверки содержимого.
     */
    fun consume(
        contextFile: File
    ): StudioLaunchContext {

        val path = contextFile.toPath()

        if (!contextFile.isAbsolute) {
            throw IOException(
                "Путь к файлу контекста должен быть абсолютным."
            )
        }

        if (Files.isSymbolicLink(path)) {
            throw IOException(
                "Файл контекста не должен быть символической ссылкой."
            )
        }

        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
            throw IOException(
                "Файл контекста не существует или не является обычным файлом: " +
                        contextFile.absolutePath
            )
        }

        val size = try {
            Files.size(path)
        } catch (error: Exception) {
            throw IOException(
                "Не удалось определить размер файла контекста.",
                error
            )
        }

        if (size <= 0L) {
            throw IOException(
                "Файл контекста пуст."
            )
        }

        if (size > MAX_CONTEXT_BYTES) {
            throw IOException(
                "Файл контекста слишком большой. " +
                        "Максимальный размер: $MAX_CONTEXT_BYTES байт."
            )
        }

        val bytes = try {
            Files.readAllBytes(path)
        } catch (error: Exception) {
            throw IOException(
                "Не удалось прочитать файл контекста.",
                error
            )
        }

        if (bytes.size > MAX_CONTEXT_BYTES) {
            throw IOException(
                "Размер файла контекста превышает допустимый лимит."
            )
        }

        if (Files.isSymbolicLink(path)) {
            throw IOException(
                "Файл контекста был заменён символической ссылкой во время чтения."
            )
        }

        val content = String(
            bytes,
            StandardCharsets.UTF_8
        )

        val context = try {
            json.decodeFromString<StudioLaunchContext>(content)
        } catch (error: SerializationException) {
            throw IOException(
                "Файл контекста имеет неверный формат JSON.",
                error
            )
        } catch (error: IllegalArgumentException) {
            throw IOException(
                "Не удалось разобрать файл контекста.",
                error
            )
        }

        validate(context)

        try {
            Files.delete(path)
        } catch (error: Exception) {
            throw IOException(
                "Контекст прочитан, но одноразовый файл не удалось удалить: " +
                        contextFile.absolutePath,
                error
            )
        }

        return context
    }

    /**
     * Проверяет корректность и совместимость контекста.
     */
    private fun validate(
        context: StudioLaunchContext
    ) {

        if (context.protocol != PROTOCOL_ID) {
            throw IOException(
                "Неизвестный протокол интеграции: ${context.protocol}"
            )
        }

        if (context.protocolVersion != CURRENT_PROTOCOL_VERSION) {
            throw IOException(
                "Несовместимая версия протокола интеграции: " +
                        "${context.protocolVersion}. " +
                        "Поддерживается версия $CURRENT_PROTOCOL_VERSION."
            )
        }

        if (context.source != "minecraft") {
            throw IOException(
                "Неизвестный источник запуска Studio: ${context.source}"
            )
        }

        if (
            context.requestId.isBlank() ||
            context.requestId.length > 128 ||
            !context.requestId.matches(Regex("[A-Za-z0-9._-]+"))
        ) {
            throw IOException(
                "Некорректный идентификатор запроса интеграции."
            )
        }

        if (context.createdAtEpochMillis <= 0L) {
            throw IOException(
                "Некорректная дата создания контекста."
            )
        }

        validateMinecraftRoot(context.minecraftRoot)

        context.projectId?.let {
            validateProjectId(it)
        }

        context.projectName?.let {
            if (
                it.isBlank() ||
                it.length > 128 ||
                it.any(Char::isISOControl)
            ) {
                throw IOException(
                    "Некорректное название проекта в контексте запуска."
                )
            }
        }

        if (context.requestedWorkspace !in allowedWorkspaces) {
            throw IOException(
                "Неизвестная рабочая область Studio: " +
                        context.requestedWorkspace
            )
        }

        validateOptionalVersion("modVersion", context.modVersion)
        validateOptionalVersion("studioVersion", context.studioVersion)
        validateOptionalVersion("gameVersion", context.gameVersion)
    }

    private fun validateMinecraftRoot(
        rawPath: String
    ) {

        if (rawPath.isBlank()) {
            throw IOException(
                "В контексте не указан путь к Minecraft."
            )
        }

        if (rawPath.length > 4096) {
            throw IOException(
                "Путь к Minecraft слишком длинный."
            )
        }

        val minecraftRoot = File(rawPath)

        if (!minecraftRoot.isAbsolute) {
            throw IOException(
                "Путь к Minecraft должен быть абсолютным: $rawPath"
            )
        }

        if (!minecraftRoot.exists() || !minecraftRoot.isDirectory) {
            throw IOException(
                "Папка Minecraft не найдена или не является директорией: $rawPath"
            )
        }
    }

    private fun validateProjectId(
        projectId: String
    ) {

        if (
            projectId.isBlank() ||
            projectId.length > 128 ||
            projectId != projectId.trim() ||
            projectId == "." ||
            projectId == ".." ||
            projectId.any {
                it == '/' ||
                        it == '\\' ||
                        it == ':' ||
                        it.isISOControl()
            }
        ) {
            throw IOException(
                "Некорректный идентификатор проекта: $projectId"
            )
        }
    }

    private fun validateOptionalVersion(
        field: String,
        value: String?
    ) {

        if (value == null) {
            return
        }

        if (
            value.isBlank() ||
            value.length > 64 ||
            value.any(Char::isISOControl)
        ) {
            throw IOException(
                "Некорректное значение $field."
            )
        }
    }
}