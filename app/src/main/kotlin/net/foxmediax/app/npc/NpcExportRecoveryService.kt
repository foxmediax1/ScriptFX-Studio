
package net.foxmediax.app.npc

import java.io.File
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.BasicFileAttributes
import java.security.MessageDigest

object NpcExportRecoveryService {

    data class RecoveryResult(
        val success: Boolean,
        val recovered: Boolean,
        val message: String
    )

    private const val MANIFEST =
        ".scriptfx-studio-npc-export-manifest.json"

    private val journalStore = NpcExportJournalStore()

    fun recover(destinationRoot: File): RecoveryResult {
        val root = try {
            destinationRoot.canonicalFile
        } catch (error: Exception) {
            return failure("Не удалось определить папку экспорта: ${error.message}")
        }

        if (!root.exists() || !root.isDirectory) {
            return RecoveryResult(
                success = true,
                recovered = false,
                message = "Папка экспорта NPC отсутствует."
            )
        }

        var journal = try {
            journalStore.read(root)
        } catch (error: Exception) {
            return failure(
                "Не удалось прочитать журнал экспорта NPC: ${error.message}"
            )
        } ?: return RecoveryResult(
            success = true,
            recovered = false,
            message = "Незавершённых операций экспорта NPC нет."
        )

        return try {
            validateWorkspace(root, File(journal.workspacePath))

            when (journal.state) {
                NpcExportJournalStore.State.COMPLETED,
                NpcExportJournalStore.State.ROLLED_BACK -> {
                    cleanupWorkspace(root, File(journal.workspacePath))
                    journalStore.delete(root)

                    RecoveryResult(
                        success = true,
                        recovered = true,
                        message = "Очистка завершённой транзакции NPC выполнена."
                    )
                }

                NpcExportJournalStore.State.PREPARING,
                NpcExportJournalStore.State.STAGED -> {
                    journal = journalStore.update(
                        journal,
                        NpcExportJournalStore.State.ROLLBACK_REQUIRED
                    )

                    journal = journalStore.update(
                        journal,
                        NpcExportJournalStore.State.ROLLED_BACK
                    )

                    cleanupWorkspace(root, File(journal.workspacePath))
                    journalStore.delete(root)

                    RecoveryResult(
                        success = true,
                        recovered = true,
                        message = "Незавершённая подготовка NPC очищена. Игровые файлы не изменялись."
                    )
                }

                NpcExportJournalStore.State.APPLYING,
                NpcExportJournalStore.State.ROLLBACK_REQUIRED,
                NpcExportJournalStore.State.ROLLBACK_FAILED -> {
                    if (
                        journal.state !=
                        NpcExportJournalStore.State.ROLLBACK_REQUIRED
                    ) {
                        journal = journalStore.update(
                            journal,
                            NpcExportJournalStore.State.ROLLBACK_REQUIRED
                        )
                    }

                    val errors = rollback(root, journal)

                    if (errors.isNotEmpty()) {
                        journalStore.update(
                            journal,
                            NpcExportJournalStore.State.ROLLBACK_FAILED
                        )

                        return RecoveryResult(
                            success = false,
                            recovered = false,
                            message = "Не удалось полностью восстановить экспорт NPC: " +
                                    errors.joinToString("; ") +
                                    ". Журнал и резервные копии сохранены для повторной попытки."
                        )
                    }

                    journal = journalStore.update(
                        journal,
                        NpcExportJournalStore.State.ROLLED_BACK
                    )

                    cleanupWorkspace(root, File(journal.workspacePath))
                    journalStore.delete(root)

                    RecoveryResult(
                        success = true,
                        recovered = true,
                        message = "Незавершённый экспорт NPC успешно отменён. Исходные файлы восстановлены."
                    )
                }
            }
        } catch (error: Exception) {
            failure(
                "Ошибка восстановления экспорта NPC: ${error.message}"
            )
        }
    }

    private fun rollback(
        root: File,
        journal: NpcExportJournalStore.Journal
    ): List<String> {
        val errors = mutableListOf<String>()
        val workspace = File(journal.workspacePath)

        for (entry in journal.entries.asReversed()) {
            try {
                restoreEntry(root, workspace, entry)
            } catch (error: Exception) {
                errors += "${entry.targetPath}: ${error.message}"
            }
        }

        try {
            restoreManifest(root, workspace, journal)
        } catch (error: Exception) {
            errors += "манифест: ${error.message}"
        }

        return errors
    }

    private fun restoreEntry(
        root: File,
        workspace: File,
        entry: NpcExportJournalStore.Entry
    ) {
        val target = resolveTarget(root, entry.targetPath)
        validateNoSymlinkPath(root.toPath(), target.toPath())
        val targetExists = Files.exists(
            target.toPath(),
            LinkOption.NOFOLLOW_LINKS
        )

        if (targetExists) {
            validateNoSymlinkPath(root.toPath(), target.toPath())

            if (!target.isFile) {
                throw IOException("Целевой объект не является обычным файлом.")
            }
        }

        when (entry.action) {
            "ADD" -> {
                if (!targetExists) return

                val currentHash = sha256(target)

                if (currentHash != entry.sourceHash) {
                    throw IOException(
                        "Файл изменён после сбоя. Он сохранён без изменений."
                    )
                }

                Files.delete(target.toPath())
            }

            "UPDATE" -> {
                val backup = resolveWorkspaceFile(
                    workspace,
                    entry.backupPath
                        ?: throw IOException("Путь резервной копии отсутствует.")
                )

                verifyBackup(backup, entry.backupHash)

                if (targetExists) {
                    val currentHash = sha256(target)

                    if (currentHash == entry.backupHash) {
                        return
                    }

                    if (currentHash != entry.sourceHash) {
                        throw IOException(
                            "Файл изменён после сбоя. Он сохранён без изменений."
                        )
                    }
                }

                restoreFile(backup, target)
            }

            "REMOVE" -> {
                val backup = resolveWorkspaceFile(
                    workspace,
                    entry.backupPath
                        ?: throw IOException("Путь резервной копии отсутствует.")
                )

                verifyBackup(backup, entry.backupHash)

                if (targetExists) {
                    if (sha256(target) == entry.backupHash) {
                        return
                    }

                    throw IOException(
                        "На месте удалённого файла обнаружены сторонние изменения. Файл сохранён."
                    )
                }

                restoreFile(backup, target)
            }

            else -> throw IOException(
                "Неизвестное действие восстановления: ${entry.action}"
            )
        }
    }

    private fun restoreManifest(
        root: File,
        workspace: File,
        journal: NpcExportJournalStore.Journal
    ) {
        val manifest = File(root, MANIFEST)

        validateNoSymlinkPath(root.toPath(), manifest.toPath())

        val exists = Files.exists(
            manifest.toPath(),
            LinkOption.NOFOLLOW_LINKS
        )

        if (exists && !manifest.isFile) {
            throw IOException("Манифест является небезопасным объектом.")
        }

        if (journal.manifestExisted) {
            val backup = resolveWorkspaceFile(
                workspace,
                journal.manifestBackupPath
                    ?: throw IOException("Резервная копия манифеста отсутствует.")
            )

            verifyBackup(backup, journal.manifestBackupHash)

            if (exists) {
                val currentHash = sha256(manifest)

                if (currentHash == journal.manifestBackupHash) {
                    return
                }

                if (currentHash != journal.manifestNewHash) {
                    throw IOException(
                        "Манифест изменён после сбоя. Он сохранён без изменений."
                    )
                }
            }

            restoreFile(backup, manifest)
        } else {
            if (!exists) return

            if (sha256(manifest) != journal.manifestNewHash) {
                throw IOException(
                    "Новый манифест изменён после сбоя. Он сохранён без изменений."
                )
            }

            Files.delete(manifest.toPath())
        }
    }

    private fun verifyBackup(
        backup: File,
        expectedHash: String?
    ) {
        if (!backup.isFile || Files.isSymbolicLink(backup.toPath())) {
            throw IOException("Резервная копия отсутствует или небезопасна.")
        }

        if (expectedHash == null || sha256(backup) != expectedHash) {
            throw IOException("Контрольная сумма резервной копии не совпадает.")
        }
    }

    private fun restoreFile(
        backup: File,
        target: File
    ) {
        val parent = target.parentFile
            ?: throw IOException("У целевого файла отсутствует родительская папка.")

        if (!parent.exists() && !parent.mkdirs() && !parent.isDirectory) {
            throw IOException("Не удалось создать папку восстановления.")
        }

        if (Files.isSymbolicLink(target.toPath())) {
            throw IOException("Целевой файл является символической ссылкой.")
        }

        val temporary = File(
            parent,
            ".${target.name}.scriptfx-restore-${java.util.UUID.randomUUID()}.tmp"
        )

        try {
            Files.copy(
                backup.toPath(),
                temporary.toPath(),
                StandardCopyOption.COPY_ATTRIBUTES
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

            if (sha256(target) != sha256(backup)) {
                throw IOException("Контрольная сумма восстановленного файла не совпадает.")
            }
        } finally {
            if (temporary.exists()) {
                temporary.delete()
            }
        }
    }

    private fun resolveTarget(
        root: File,
        relativePath: String
    ): File {
        if (
            !relativePath.startsWith("npc/") ||
            relativePath.startsWith("/") ||
            relativePath.contains('\\') ||
            relativePath.split('/').any {
                it.isBlank() || it == "." || it == ".."
            }
        ) {
            throw IOException("Небезопасный путь целевого файла.")
        }

        val target = File(
            root,
            relativePath.removePrefix("npc/")
        )

        if (!isInside(root.toPath(), target.toPath())) {
            throw IOException("Целевой путь выходит за пределы папки NPC.")
        }

        return target
    }

    private fun resolveWorkspaceFile(
        workspace: File,
        relativePath: String
    ): File {
        if (
            relativePath.isBlank() ||
            relativePath.startsWith("/") ||
            relativePath.startsWith("\\") ||
            relativePath.contains('\\') ||
            relativePath.split('/').any {
                it.isBlank() || it == "." || it == ".."
            }
        ) {
            throw IOException("Небезопасный путь резервной копии.")
        }

        val file = File(workspace, relativePath)

        if (!isInside(workspace.toPath(), file.toPath())) {
            throw IOException("Путь резервной копии выходит за пределы транзакции.")
        }

        validateNoSymlinkPath(workspace.toPath(), file.toPath())

        return file
    }

    private fun validateWorkspace(
        root: File,
        workspace: File
    ) {
        val rootPath = root.toPath().toAbsolutePath().normalize()
        val workspacePath = workspace.toPath().toAbsolutePath().normalize()

        if (workspacePath.parent != rootPath) {
            throw IOException("Рабочая область находится вне папки экспорта.")
        }

        if (!workspace.name.startsWith(".scriptfx-npc-transaction-")) {
            throw IOException("Недопустимое имя рабочей области.")
        }

        if (Files.isSymbolicLink(workspacePath)) {
            throw IOException("Рабочая область является символической ссылкой.")
        }

        if (Files.exists(workspacePath, LinkOption.NOFOLLOW_LINKS) &&
            !Files.isDirectory(workspacePath, LinkOption.NOFOLLOW_LINKS)
        ) {
            throw IOException("Рабочая область не является папкой.")
        }
    }

    private fun validateNoSymlinkPath(
        root: Path,
        target: Path
    ) {
        val normalizedRoot = root.toAbsolutePath().normalize()
        val normalizedTarget = target.toAbsolutePath().normalize()

        if (!normalizedTarget.startsWith(normalizedRoot)) {
            throw IOException("Путь выходит за пределы разрешённой папки.")
        }

        var current = normalizedRoot

        if (Files.isSymbolicLink(current)) {
            throw IOException("Корневая папка является символической ссылкой.")
        }

        for (part in normalizedRoot.relativize(normalizedTarget)) {
            current = current.resolve(part)

            if (Files.isSymbolicLink(current)) {
                throw IOException("Путь содержит символическую ссылку.")
            }
        }
    }

    private fun isInside(
        root: Path,
        target: Path
    ): Boolean {
        return target.toAbsolutePath()
            .normalize()
            .startsWith(root.toAbsolutePath().normalize())
    }

    private fun cleanupWorkspace(
        root: File,
        workspace: File
    ) {
        validateWorkspace(root, workspace)

        if (!workspace.exists()) return

        Files.walkFileTree(
            workspace.toPath(),
            object : SimpleFileVisitor<Path>() {
                override fun visitFile(
                    file: Path,
                    attrs: BasicFileAttributes
                ): FileVisitResult {
                    Files.delete(file)
                    return FileVisitResult.CONTINUE
                }

                override fun postVisitDirectory(
                    dir: Path,
                    error: IOException?
                ): FileVisitResult {
                    if (error != null) throw error
                    Files.delete(dir)
                    return FileVisitResult.CONTINUE
                }
            }
        )
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")

        file.inputStream().use { input ->
            val buffer = ByteArray(8192)

            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                if (count > 0) digest.update(buffer, 0, count)
            }
        }

        return digest.digest().joinToString("") {
            "%02x".format(it)
        }
    }

    private fun failure(message: String): RecoveryResult {
        return RecoveryResult(
            success = false,
            recovered = false,
            message = message
        )
    }
}
