package net.foxmediax.app.npc

import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

object NpcSceneScenarioGenerator {

    private const val SCENARIOS_DIRECTORY = "scenarios"
    private const val MAX_SCRIPT_SIZE = 2L * 1024L * 1024L

    fun generate(
        projectRoot: File,
        scene: NpcScene,
        knownNpcIds: Set<String>
    ): File {
        val root = projectRoot.canonicalFile

        if (!root.isDirectory) {
            throw IOException(
                "Папка проекта не существует: ${root.absolutePath}"
            )
        }

        val store = NpcSceneStore(root)

        val issues = store.validate(
            scene = scene,
            knownNpcIds = knownNpcIds
        )

        if (issues.isNotEmpty()) {
            throw IllegalArgumentException(
                "Сцена не прошла проверку:\n" +
                        issues.joinToString("\n")
            )
        }

        val script = store.toScript(scene)
        val content = buildString {
            appendLine("# Generated from NPC scene '${scene.id}'.")
            appendLine("# Edit the source scene in ScriptFX Studio.")
            appendLine()
            appendLine(script)
        }

        val bytes = content.toByteArray(Charsets.UTF_8)

        if (bytes.size.toLong() > MAX_SCRIPT_SIZE) {
            throw IOException(
                "Сгенерированный сценарий превышает допустимый размер."
            )
        }

        val scenariosDirectory = File(
            root,
            SCENARIOS_DIRECTORY
        )

        rejectSymbolicLink(scenariosDirectory)

        if (!scenariosDirectory.exists()) {
            if (
                !scenariosDirectory.mkdirs() &&
                !scenariosDirectory.isDirectory
            ) {
                throw IOException(
                    "Не удалось создать папку scenarios/."
                )
            }
        }

        if (!scenariosDirectory.isDirectory) {
            throw IOException(
                "Путь scenarios/ не является папкой."
            )
        }

        ensureInside(root, scenariosDirectory)

        val target = File(
            scenariosDirectory,
            "npc_scene_${scene.id}.sfxs"
        )

        rejectSymbolicLink(target)
        ensureInside(scenariosDirectory, target)

        if (target.exists()) {
            throw IOException(
                "Сценарий '${target.name}' уже существует. " +
                        "Он не был изменён."
            )
        }

        val temporary = File(
            scenariosDirectory,
            ".${target.name}.${UUID.randomUUID()}.tmp"
        )

        rejectSymbolicLink(temporary)
        ensureInside(scenariosDirectory, temporary)

        try {
            Files.write(
                temporary.toPath(),
                bytes
            )

            try {
                // Без REPLACE_EXISTING: не перезаписываем файл,
                // даже если он появился после предварительной проверки.
                Files.move(
                    temporary.toPath(),
                    target.toPath(),
                    StandardCopyOption.ATOMIC_MOVE
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(
                    temporary.toPath(),
                    target.toPath()
                )
            }

            return target
        } finally {
            Files.deleteIfExists(temporary.toPath())
        }
    }

    private fun rejectSymbolicLink(file: File) {
        if (Files.isSymbolicLink(file.toPath())) {
            throw IOException(
                "Символические ссылки запрещены: ${file.absolutePath}"
            )
        }
    }

    private fun ensureInside(
        parent: File,
        child: File
    ) {
        val parentPath = parent.canonicalFile.toPath()
        val childPath = child.canonicalFile.toPath()

        if (
            childPath == parentPath ||
            !childPath.startsWith(parentPath)
        ) {
            throw SecurityException(
                "Путь выходит за пределы директории проекта."
            )
        }
    }
}