
package net.foxmediax.app.project

import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

/**
 * Управляет файлами сценариев Studio.
 *
 * Основной файл сценария и sidecar графа рассматриваются
 * как единая пара при переименовании и удалении.
 */
class ScenarioFileService {

    data class RenameResult(
        val scenarioFile: File,
        val graphFile: File?
    )

    data class DeleteResult(
        val scenarioFile: File,
        val graphFileDeleted: Boolean
    )

    fun rename(
        projectRoot: File,
        scenarioFile: File,
        requestedName: String
    ): RenameResult {
        val source = resolveScenario(projectRoot, scenarioFile)

        if (!source.isFile) {
            throw IOException("Файл сценария не найден: ${source.name}")
        }

        val newBaseName = normalizeName(requestedName)
        val oldBaseName = source.nameWithoutExtension

        if (newBaseName.equals(oldBaseName, ignoreCase = true)) {
            return RenameResult(
                scenarioFile = source,
                graphFile = graphFileFor(source).takeIf { it.isFile }
            )
        }

        val directory = source.parentFile
            ?: throw IOException("Не удалось определить папку сценариев.")

        val target = File(directory, "$newBaseName.sfxs")
        val sourceGraph = graphFileFor(source)
        val targetGraph = graphFileFor(target)

        ensureNoConflict(directory, source, target, newBaseName)

        if (targetGraph.exists()) {
            throw IOException(
                "Файл графа с таким именем уже существует: ${targetGraph.name}"
            )
        }

        val token = UUID.randomUUID().toString()
        val stagedSource = File(directory, ".scriptfx-$token-source.tmp")
        val stagedGraph = File(directory, ".scriptfx-$token-graph.tmp")

        var sourceStaged = false
        var graphStaged = false
        var sourceMovedToTarget = false
        var graphMovedToTarget = false

        try {
            move(source, stagedSource)
            sourceStaged = true

            if (sourceGraph.exists()) {
                if (!sourceGraph.isFile) {
                    throw IOException(
                        "Файл графа имеет неправильный тип: ${sourceGraph.name}"
                    )
                }

                move(sourceGraph, stagedGraph)
                graphStaged = true
            }

            move(stagedSource, target)
            sourceMovedToTarget = true

            if (graphStaged) {
                move(stagedGraph, targetGraph)
                graphMovedToTarget = true
            }

            return RenameResult(
                scenarioFile = target,
                graphFile = targetGraph.takeIf { graphMovedToTarget }
            )
        } catch (error: Exception) {
            val rollbackErrors = mutableListOf<String>()

            if (graphMovedToTarget && targetGraph.exists()) {
                runCatching { move(targetGraph, sourceGraph) }
                    .onFailure { rollbackErrors += it.message ?: "ошибка возврата графа" }
            } else if (graphStaged && stagedGraph.exists()) {
                runCatching { move(stagedGraph, sourceGraph) }
                    .onFailure { rollbackErrors += it.message ?: "ошибка восстановления графа" }
            }

            if (sourceMovedToTarget && target.exists()) {
                runCatching { move(target, source) }
                    .onFailure { rollbackErrors += it.message ?: "ошибка возврата сценария" }
            } else if (sourceStaged && stagedSource.exists()) {
                runCatching { move(stagedSource, source) }
                    .onFailure { rollbackErrors += it.message ?: "ошибка восстановления сценария" }
            }

            val suffix = if (rollbackErrors.isEmpty()) {
                ""
            } else {
                " Не удалось полностью выполнить откат: ${rollbackErrors.joinToString("; ")}."
            }

            throw IOException(
                "Не удалось переименовать сценарий: ${error.message}.$suffix",
                error
            )
        } finally {
            stagedSource.delete()
            stagedGraph.delete()
        }
    }

    fun delete(
        projectRoot: File,
        scenarioFile: File
    ): DeleteResult {
        val source = resolveScenario(projectRoot, scenarioFile)

        if (!source.isFile) {
            throw IOException("Файл сценария не найден: ${source.name}")
        }

        val directory = source.parentFile
            ?: throw IOException("Не удалось определить папку сценариев.")

        val graph = graphFileFor(source)
        if (graph.exists() && !graph.isFile) {
            throw IOException("Файл графа имеет неправильный тип: ${graph.name}")
        }

        val token = UUID.randomUUID().toString()
        val stagedSource = File(directory, ".scriptfx-$token-delete-source.tmp")
        val stagedGraph = File(directory, ".scriptfx-$token-delete-graph.tmp")

        var sourceStaged = false
        var graphStaged = false

        try {
            move(source, stagedSource)
            sourceStaged = true

            if (graph.exists()) {
                move(graph, stagedGraph)
                graphStaged = true
            }
        } catch (error: Exception) {
            val rollbackErrors = mutableListOf<String>()

            if (graphStaged && stagedGraph.exists()) {
                runCatching { move(stagedGraph, graph) }
                    .onFailure { rollbackErrors += it.message ?: "ошибка возврата графа" }
            }

            if (sourceStaged && stagedSource.exists()) {
                runCatching { move(stagedSource, source) }
                    .onFailure { rollbackErrors += it.message ?: "ошибка возврата сценария" }
            }

            val suffix = if (rollbackErrors.isEmpty()) {
                ""
            } else {
                " Не удалось полностью выполнить откат: ${rollbackErrors.joinToString("; ")}."
            }

            throw IOException(
                "Не удалось подготовить сценарий к удалению: ${error.message}.$suffix",
                error
            )
        }

        // После успешного перемещения исходные пути свободны.
        // Если удаление временных файлов не удастся, возвращаем их обратно.
        try {
            if (graphStaged && !stagedGraph.delete()) {
                throw IOException("Не удалось удалить временный файл графа.")
            }

            if (!stagedSource.delete()) {
                throw IOException("Не удалось удалить временный файл сценария.")
            }
        } catch (error: Exception) {
            val rollbackErrors = mutableListOf<String>()

            if (stagedGraph.exists()) {
                runCatching { move(stagedGraph, graph) }
                    .onFailure { rollbackErrors += it.message ?: "ошибка возврата графа" }
            }

            if (stagedSource.exists()) {
                runCatching { move(stagedSource, source) }
                    .onFailure { rollbackErrors += it.message ?: "ошибка возврата сценария" }
            }

            val suffix = if (rollbackErrors.isEmpty()) {
                ""
            } else {
                " Не удалось полностью выполнить откат: ${rollbackErrors.joinToString("; ")}."
            }

            throw IOException(
                "Не удалось удалить сценарий: ${error.message}.$suffix",
                error
            )
        }

        return DeleteResult(
            scenarioFile = source,
            graphFileDeleted = graphStaged
        )
    }

    private fun resolveScenario(
        projectRoot: File,
        scenarioFile: File
    ): File {
        val root = projectRoot.canonicalFile
        val scenariosDirectory = File(root, "scenarios").canonicalFile
        val scenario = scenarioFile.canonicalFile

        require(scenario.parentFile == scenariosDirectory) {
            "Сценарий должен находиться непосредственно в папке scenarios проекта."
        }

        require(scenario.extension.equals("sfxs", ignoreCase = true)) {
            "Ожидался файл сценария с расширением .sfxs."
        }

        return scenario
    }

    private fun normalizeName(requestedName: String): String {
        var name = requestedName.trim()

        if (name.endsWith(".sfxs", ignoreCase = true)) {
            name = name.dropLast(5)
        }

        require(name.isNotBlank()) {
            "Имя сценария не может быть пустым."
        }

        require(name != "." && name != "..") {
            "Недопустимое имя сценария."
        }

        require(name.length <= 120) {
            "Имя сценария не должно превышать 120 символов."
        }

        require(!name.endsWith(".") && !name.endsWith(" ")) {
            "Имя сценария не может заканчиваться точкой или пробелом."
        }

        require(name.none { it in "<>:\"/\\|?*" || it.code < 32 }) {
            "Имя содержит недопустимые для Windows символы."
        }

        val reservedName = name.substringBefore('.').uppercase()
        require(
            reservedName !in setOf(
                "CON", "PRN", "AUX", "NUL",
                "COM1", "COM2", "COM3", "COM4", "COM5",
                "COM6", "COM7", "COM8", "COM9",
                "LPT1", "LPT2", "LPT3", "LPT4", "LPT5",
                "LPT6", "LPT7", "LPT8", "LPT9"
            )
        ) {
            "Это имя зарезервировано Windows."
        }

        return name
    }

    private fun ensureNoConflict(
        directory: File,
        source: File,
        target: File,
        newBaseName: String
    ) {
        val conflict = directory.listFiles()
            ?.any { candidate ->
                candidate.isFile &&
                        candidate.extension.equals("sfxs", ignoreCase = true) &&
                        candidate != source &&
                        candidate.nameWithoutExtension.equals(
                            newBaseName,
                            ignoreCase = true
                        )
            } == true

        if (conflict || target.exists()) {
            throw IOException(
                "Сценарий с именем \"$newBaseName\" уже существует."
            )
        }
    }

    private fun graphFileFor(scenario: File): File {
        return File(
            scenario.parentFile,
            "${scenario.nameWithoutExtension}.graph.json"
        )
    }

    private fun move(source: File, target: File) {
        try {
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.ATOMIC_MOVE
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(
                source.toPath(),
                target.toPath()
            )
        }
    }
}
