
package net.foxmediax.app.npc

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption
import java.util.Locale
import java.util.UUID

@Serializable
data class NpcScenePlacement(
    val npcId: String,
    val x: Double = 0.0,
    val y: Double = 0.0,
    val z: Double = 0.0,
    val yaw: Float = 0f,
    val pitch: Float = 0f,
    val dimension: String = "overworld",
    val animation: String = "",
    val mode: String = NpcMode.INTERACT.id
)

@Serializable
data class NpcScene(
    val id: String,
    val name: String = id,
    val placements: List<NpcScenePlacement> = emptyList(),
    val formatVersion: Int = 1
)

class NpcSceneStore(projectRoot: File) {

    private val root = projectRoot.canonicalFile

    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
        ignoreUnknownKeys = false
    }

    companion object {
        private const val DIRECTORY = "scenes"
        private const val EXTENSION = "fxscene"
        private const val MAX_FILE_SIZE = 2L * 1024L * 1024L
        private const val MAX_PLACEMENTS = 512

        private val ID_PATTERN =
            Regex("^[a-z0-9][a-z0-9_-]{0,47}$")

        private val DIMENSIONS =
            setOf("overworld", "nether", "end")

        private const val MAX_COORDINATE = 30_000_000.0
    }

    init {
        if (!root.isDirectory) {
            throw IOException(
                "Папка проекта не существует: ${root.absolutePath}"
            )
        }
    }

    private fun rejectLink(file: File) {
        if (Files.isSymbolicLink(file.toPath())) {
            throw IOException(
                "Символические ссылки запрещены: ${file.absolutePath}"
            )
        }
    }

    private fun ensureInside(parent: File, child: File) {
        val parentPath = parent.canonicalFile.toPath()
        val childPath = child.canonicalFile.toPath()

        if (childPath == parentPath || !childPath.startsWith(parentPath)) {
            throw SecurityException(
                "Путь выходит за пределы директории проекта."
            )
        }
    }

    private fun scenesDirectory(create: Boolean): File? {
        val directory = File(root, DIRECTORY)
        rejectLink(directory)

        if (!directory.exists()) {
            if (!create) return null

            if (!directory.mkdirs() && !directory.isDirectory) {
                throw IOException("Не удалось создать папку сцен.")
            }
        }

        if (!directory.isDirectory) {
            throw IOException("Путь scenes не является папкой.")
        }

        ensureInside(root, directory)
        return directory
    }

    private fun sceneFile(id: String, create: Boolean): File? {
        validateId(id)

        val directory = scenesDirectory(create) ?: return null
        val file = File(directory, "$id.$EXTENSION")

        rejectLink(file)
        ensureInside(directory, file)

        return file
    }

    private fun validateId(id: String) {
        require(ID_PATTERN.matches(id)) {
            "Некорректный ID сцены: '$id'."
        }
    }

    fun list(): List<NpcScene> {
        val directory = scenesDirectory(create = false)
            ?: return emptyList()

        val files = directory.listFiles()
            ?.onEach(::rejectLink)
            ?.filter {
                it.isFile &&
                        it.extension.equals(EXTENSION, ignoreCase = true)
            }
            ?.sortedBy { it.name.lowercase() }
            ?: return emptyList()

        return files.map(::read)
            .sortedBy { it.id }
    }

    fun get(id: String): NpcScene? {
        val file = sceneFile(id, create = false) ?: return null
        if (!file.isFile) return null

        return read(file).also {
            if (it.id != id) {
                throw IOException(
                    "ID внутри файла сцены не совпадает с именем файла."
                )
            }
        }
    }

    fun save(scene: NpcScene): File {
        val issues = validate(scene)

        require(issues.isEmpty()) {
            issues.joinToString("\n")
        }

        val file = sceneFile(scene.id, create = true)!!

        val content = json.encodeToString(
            NpcScene.serializer(),
            scene
        )

        if (content.toByteArray(Charsets.UTF_8).size > MAX_FILE_SIZE) {
            throw IOException("Файл сцены превышает допустимый размер.")
        }

        atomicWrite(file, content)
        return file
    }

    fun delete(id: String): Boolean {
        val file = sceneFile(id, create = false) ?: return false

        if (!file.exists()) return false

        rejectLink(file)

        if (!file.isFile) {
            throw IOException("Файл сцены недоступен.")
        }

        return Files.deleteIfExists(file.toPath())
    }

    fun validate(
        scene: NpcScene,
        knownNpcIds: Set<String>? = null
    ): List<String> {
        val issues = mutableListOf<String>()

        if (!ID_PATTERN.matches(scene.id)) {
            issues += "Некорректный ID сцены."
        }

        if (scene.name.isBlank()) {
            issues += "Название сцены не может быть пустым."
        }

        if (scene.name.length > 128) {
            issues += "Название сцены слишком длинное."
        }

        if (scene.formatVersion != 1) {
            issues += "Неподдерживаемая версия формата сцены: ${scene.formatVersion}."
        }

        if (scene.placements.size > MAX_PLACEMENTS) {
            issues += "Сцена содержит слишком много NPC."
        }

        val ids = mutableSetOf<String>()

        scene.placements.forEachIndexed { index, placement ->
            val prefix = "NPC #${index + 1}"

            if (!ID_PATTERN.matches(placement.npcId)) {
                issues += "$prefix: некорректный ID NPC."
            }

            if (!ids.add(placement.npcId)) {
                issues += "$prefix: NPC '${placement.npcId}' уже размещён в сцене."
            }

            if (
                knownNpcIds != null &&
                placement.npcId !in knownNpcIds
            ) {
                issues += "$prefix: определение '${placement.npcId}' не найдено."
            }

            if (
                !placement.x.isFinite() ||
                !placement.y.isFinite() ||
                !placement.z.isFinite() ||
                kotlin.math.abs(placement.x) > MAX_COORDINATE ||
                kotlin.math.abs(placement.y) > MAX_COORDINATE ||
                kotlin.math.abs(placement.z) > MAX_COORDINATE
            ) {
                issues += "$prefix: некорректные координаты."
            }

            if (!placement.yaw.isFinite()) {
                issues += "$prefix: некорректный поворот."
            }

            if (
                !placement.pitch.isFinite() ||
                placement.pitch !in -90f..90f
            ) {
                issues += "$prefix: наклон должен быть от -90 до 90 градусов."
            }

            if (placement.dimension !in DIMENSIONS) {
                issues += "$prefix: неизвестное измерение '${placement.dimension}'."
            }

            if (placement.animation.length > 128) {
                issues += "$prefix: название анимации слишком длинное."
            }

            if (NpcMode.entries.none { it.id == placement.mode }) {
                issues += "$prefix: неизвестный режим '${placement.mode}'."
            }
        }

        return issues
    }

    /**
     * Создаёт команды, совместимые с NpcCommands.npc_spawn
     * в текущем ScriptFX.
     */
    fun toScript(scene: NpcScene): String {
        val issues = validate(scene)

        require(issues.isEmpty()) {
            issues.joinToString("\n")
        }

        return buildString {
            appendLine("# ScriptFX NPC Scene: ${scene.name}")
            appendLine("# Generated by ScriptFX Studio")
            appendLine()

            scene.placements.forEach { placement ->
                val animation = placement.animation

                append("npc_spawn ")
                append(quote(placement.npcId))
                append(" ")
                append(number(placement.x))
                append(" ")
                append(number(placement.y))
                append(" ")
                append(number(placement.z))
                append(" ")
                append(number(placement.yaw.toDouble()))
                append(" ")
                append(number(placement.pitch.toDouble()))
                append(" ")
                append(placement.dimension)
                append(" ")
                append(quote(animation))
                append(" ")
                append(quote(placement.mode))
                appendLine()
            }
        }.trimEnd()
    }

    private fun number(value: Double): String =
        String.format(Locale.ROOT, "%.6f", value)
            .trimEnd('0')
            .trimEnd('.')
            .let {
                if (it == "-0" || it.isBlank()) "0" else it
            }

    private fun quote(value: String): String {
        val escaped = value
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
            .replace("\r", "\\r")

        return "\"$escaped\""
    }

    private fun read(file: File): NpcScene {
        rejectLink(file)

        if (!file.isFile) {
            throw IOException("Файл сцены недоступен: ${file.name}")
        }

        if (file.length() > MAX_FILE_SIZE) {
            throw IOException("Файл сцены слишком большой: ${file.name}")
        }

        return try {
            json.decodeFromString(
                NpcScene.serializer(),
                file.readText(Charsets.UTF_8)
            )
        } catch (error: Exception) {
            throw IOException(
                "Не удалось прочитать сцену ${file.name}: ${error.message}",
                error
            )
        }
    }

    private fun atomicWrite(file: File, content: String) {
        val parent = file.parentFile
            ?: throw IOException("У файла сцены отсутствует родительская папка.")

        val temporary = File(
            parent,
            ".${file.name}.${UUID.randomUUID()}.tmp"
        )

        rejectLink(temporary)
        ensureInside(parent, temporary)

        try {
            temporary.writeText(content, Charsets.UTF_8)

            try {
                Files.move(
                    temporary.toPath(),
                    file.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(
                    temporary.toPath(),
                    file.toPath(),
                    StandardCopyOption.REPLACE_EXISTING
                )
            }
        } finally {
            Files.deleteIfExists(temporary.toPath())
        }
    }
}
