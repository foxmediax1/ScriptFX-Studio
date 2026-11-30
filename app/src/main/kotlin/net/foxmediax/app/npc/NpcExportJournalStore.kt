
package net.foxmediax.app.npc

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption
import java.util.Base64
import java.util.Properties
import java.util.UUID

class NpcExportJournalStore {

    enum class State {
        PREPARING,
        STAGED,
        APPLYING,
        COMPLETED,
        ROLLBACK_REQUIRED,
        ROLLBACK_FAILED,
        ROLLED_BACK
    }

    data class Entry(
        val targetPath: String,
        val action: String,
        val stagedPath: String?,
        val backupPath: String?,
        val targetExisted: Boolean,
        val sourceHash: String?,
        val backupHash: String?
    )

    data class Journal(
        val operationId: String,
        val destinationRoot: String,
        val workspacePath: String,
        val state: State,
        val entries: List<Entry>,
        val manifestExisted: Boolean,
        val manifestBackupPath: String?,
        val manifestBackupHash: String?,
        val manifestNewHash: String,
        val startedAtMillis: Long,
        val updatedAtMillis: Long
    )

    companion object {
        const val JOURNAL_FILE =
            ".scriptfx-studio-npc-export-journal.properties"

        private const val FORMAT =
            "scriptfx-studio-npc-export-journal"

        private const val FORMAT_VERSION = 2
        private const val MAX_ENTRIES = 10_000
        private const val MAX_JOURNAL_SIZE = 8L * 1024L * 1024L

        private val HASH_PATTERN = Regex("^[0-9a-f]{64}$")

        private val UUID_PATTERN = Regex(
            "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-" +
                    "[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-" +
                    "[0-9a-fA-F]{12}$"
        )

        private val ENCODER = Base64.getUrlEncoder().withoutPadding()
        private val DECODER = Base64.getUrlDecoder()
    }

    @Synchronized
    fun create(
        destinationRoot: File,
        workspace: File,
        entries: List<Entry>,
        manifestExisted: Boolean,
        manifestNewHash: String,
        manifestBackupPath: String? = null,
        manifestBackupHash: String? = null
    ): Journal {
        val root = destinationRoot.canonicalFile

        if (!root.isDirectory) {
            throw IOException("Папка экспорта NPC не существует.")
        }

        if (entries.size > MAX_ENTRIES) {
            throw IOException("Превышено допустимое количество записей журнала.")
        }

        val journalFile = journalFile(root)

        if (Files.exists(journalFile.toPath(), LinkOption.NOFOLLOW_LINKS)) {
            throw IOException(
                "У экспорта NPC уже есть незавершённая транзакция."
            )
        }

        val normalizedWorkspace = workspace.absoluteFile
            .toPath()
            .normalize()
            .toFile()

        validateWorkspace(root, normalizedWorkspace)

        val now = System.currentTimeMillis()

        val journal = Journal(
            operationId = UUID.randomUUID().toString(),
            destinationRoot = root.path,
            workspacePath = normalizedWorkspace.path,
            state = State.PREPARING,
            entries = entries.toList(),
            manifestExisted = manifestExisted,
            manifestBackupPath = manifestBackupPath,
            manifestBackupHash = manifestBackupHash,
            manifestNewHash = manifestNewHash,
            startedAtMillis = now,
            updatedAtMillis = now
        )

        validateJournal(journal)
        write(journal)

        return journal
    }

    @Synchronized
    fun update(
        journal: Journal,
        state: State
    ): Journal {
        validateJournal(journal)

        val root = File(journal.destinationRoot).canonicalFile

        val persisted = read(root)
            ?: throw IOException("Журнал экспорта NPC отсутствует.")

        if (persisted != journal) {
            throw IOException(
                "Журнал экспорта устарел или изменён другой операцией."
            )
        }

        requireAllowedTransition(persisted.state, state)

        val updated = journal.copy(
            state = state,
            updatedAtMillis = System.currentTimeMillis()
        )

        validateJournal(updated)
        write(updated)

        return updated
    }

    private fun requireAllowedTransition(
        from: State,
        to: State
    ) {
        val allowed = when (from) {
            State.PREPARING -> setOf(
                State.STAGED,
                State.ROLLBACK_REQUIRED
            )

            State.STAGED -> setOf(
                State.APPLYING,
                State.ROLLBACK_REQUIRED
            )

            State.APPLYING -> setOf(
                State.COMPLETED,
                State.ROLLBACK_REQUIRED,
                State.ROLLBACK_FAILED
            )

            State.ROLLBACK_REQUIRED -> setOf(
                State.ROLLBACK_REQUIRED,
                State.ROLLBACK_FAILED,
                State.ROLLED_BACK
            )

            State.ROLLBACK_FAILED -> setOf(
                State.ROLLBACK_REQUIRED,
                State.ROLLBACK_FAILED
            )

            State.COMPLETED,
            State.ROLLED_BACK -> emptySet()
        }

        if (to !in allowed) {
            throw IOException(
                "Недопустимый переход журнала NPC: $from -> $to."
            )
        }
    }

    @Synchronized
    fun read(destinationRoot: File): Journal? {
        val root = destinationRoot.canonicalFile
        val file = journalFile(root)

        if (!Files.exists(file.toPath(), LinkOption.NOFOLLOW_LINKS)) {
            return null
        }

        if (Files.isSymbolicLink(file.toPath())) {
            throw IOException("Журнал NPC является символической ссылкой.")
        }

        if (!file.isFile) {
            throw IOException("Журнал NPC не является обычным файлом.")
        }

        if (file.length() > MAX_JOURNAL_SIZE) {
            throw IOException("Размер журнала NPC превышает допустимый лимит.")
        }

        try {
            val properties = Properties()

            file.inputStream().use {
                properties.load(it)
            }

            if (properties.getProperty("format") != FORMAT) {
                throw IOException("Неизвестный формат журнала NPC.")
            }

            val version = requiredInt(properties, "formatVersion")

            if (version != FORMAT_VERSION) {
                throw IOException(
                    "Неподдерживаемая версия журнала NPC: $version."
                )
            }

            val state = try {
                State.valueOf(required(properties, "state"))
            } catch (error: IllegalArgumentException) {
                throw IOException(
                    "Некорректное состояние журнала NPC.",
                    error
                )
            }

            val count = requiredInt(properties, "entryCount")

            if (count < 0 || count > MAX_ENTRIES) {
                throw IOException(
                    "Некорректное количество записей журнала NPC."
                )
            }

            val entries = (0 until count).map { index ->
                val prefix = "entry.$index."

                Entry(
                    targetPath = decode(
                        required(properties, prefix + "targetPath")
                    ),
                    action = required(properties, prefix + "action"),
                    stagedPath = decodeNullable(
                        properties.getProperty(prefix + "stagedPath")
                    ),
                    backupPath = decodeNullable(
                        properties.getProperty(prefix + "backupPath")
                    ),
                    targetExisted = requiredBoolean(
                        properties,
                        prefix + "targetExisted"
                    ),
                    sourceHash = properties
                        .getProperty(prefix + "sourceHash")
                        ?.takeIf { it.isNotBlank() },
                    backupHash = properties
                        .getProperty(prefix + "backupHash")
                        ?.takeIf { it.isNotBlank() }
                )
            }

            val journal = Journal(
                operationId = required(properties, "operationId"),
                destinationRoot = decode(
                    required(properties, "destinationRoot")
                ),
                workspacePath = decode(
                    required(properties, "workspacePath")
                ),
                state = state,
                entries = entries,
                manifestExisted = requiredBoolean(
                    properties,
                    "manifestExisted"
                ),
                manifestBackupPath = decodeNullable(
                    properties.getProperty("manifestBackupPath")
                ),
                manifestBackupHash = properties
                    .getProperty("manifestBackupHash")
                    ?.takeIf { it.isNotBlank() },
                manifestNewHash = required(
                    properties,
                    "manifestNewHash"
                ),
                startedAtMillis = requiredLong(
                    properties,
                    "startedAtMillis"
                ),
                updatedAtMillis = requiredLong(
                    properties,
                    "updatedAtMillis"
                )
            )

            validateJournal(journal)

            if (journal.destinationRoot != root.path) {
                throw IOException(
                    "Журнал NPC относится к другой папке экспорта."
                )
            }

            return journal
        } catch (error: IOException) {
            throw error
        } catch (error: Exception) {
            throw IOException(
                "Не удалось прочитать журнал экспорта NPC.",
                error
            )
        }
    }

    @Synchronized
    fun delete(destinationRoot: File): Boolean {
        val root = destinationRoot.canonicalFile
        val file = journalFile(root)

        if (!Files.exists(file.toPath(), LinkOption.NOFOLLOW_LINKS)) {
            return false
        }

        if (Files.isSymbolicLink(file.toPath()) || !file.isFile) {
            throw IOException("Небезопасный файл журнала NPC.")
        }

        val journal = read(root) ?: return false

        if (
            journal.state != State.COMPLETED &&
            journal.state != State.ROLLED_BACK
        ) {
            throw IOException(
                "Нельзя удалить журнал незавершённой транзакции NPC."
            )
        }

        if (!file.delete() && file.exists()) {
            throw IOException("Не удалось удалить журнал NPC.")
        }

        return true
    }

    private fun write(journal: Journal) {
        validateJournal(journal)

        val root = File(journal.destinationRoot).canonicalFile
        val destination = journalFile(root)
        val temporary = File(root, "$JOURNAL_FILE.tmp")

        if (Files.isSymbolicLink(destination.toPath())) {
            throw IOException("Журнал NPC является символической ссылкой.")
        }

        if (Files.isSymbolicLink(temporary.toPath())) {
            throw IOException(
                "Временный журнал NPC является символической ссылкой."
            )
        }

        val properties = Properties().apply {
            setProperty("format", FORMAT)
            setProperty("formatVersion", FORMAT_VERSION.toString())
            setProperty("operationId", journal.operationId)
            setProperty(
                "destinationRoot",
                encode(journal.destinationRoot)
            )
            setProperty(
                "workspacePath",
                encode(journal.workspacePath)
            )
            setProperty("state", journal.state.name)
            setProperty("entryCount", journal.entries.size.toString())
            setProperty(
                "manifestExisted",
                journal.manifestExisted.toString()
            )
            setProperty(
                "manifestBackupPath",
                encodeNullable(journal.manifestBackupPath)
            )
            setProperty(
                "manifestBackupHash",
                journal.manifestBackupHash.orEmpty()
            )
            setProperty(
                "manifestNewHash",
                journal.manifestNewHash
            )
            setProperty(
                "startedAtMillis",
                journal.startedAtMillis.toString()
            )
            setProperty(
                "updatedAtMillis",
                journal.updatedAtMillis.toString()
            )

            journal.entries.forEachIndexed { index, entry ->
                val prefix = "entry.$index."

                setProperty(
                    prefix + "targetPath",
                    encode(entry.targetPath)
                )
                setProperty(prefix + "action", entry.action)
                setProperty(
                    prefix + "stagedPath",
                    encodeNullable(entry.stagedPath)
                )
                setProperty(
                    prefix + "backupPath",
                    encodeNullable(entry.backupPath)
                )
                setProperty(
                    prefix + "targetExisted",
                    entry.targetExisted.toString()
                )
                setProperty(
                    prefix + "sourceHash",
                    entry.sourceHash.orEmpty()
                )
                setProperty(
                    prefix + "backupHash",
                    entry.backupHash.orEmpty()
                )
            }
        }

        try {
            temporary.outputStream().use {
                properties.store(
                    it,
                    "ScriptFX Studio NPC export journal"
                )
            }

            if (temporary.length() > MAX_JOURNAL_SIZE) {
                throw IOException(
                    "Размер журнала NPC превышает допустимый лимит."
                )
            }

            try {
                Files.move(
                    temporary.toPath(),
                    destination.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING
                )
            } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                Files.move(
                    temporary.toPath(),
                    destination.toPath(),
                    StandardCopyOption.REPLACE_EXISTING
                )
            }
        } finally {
            if (temporary.exists()) {
                temporary.delete()
            }
        }
    }

    private fun validateJournal(journal: Journal) {
        if (!UUID_PATTERN.matches(journal.operationId)) {
            throw IOException("Некорректный ID транзакции NPC.")
        }

        val root = File(journal.destinationRoot)

        if (!root.isAbsolute || root.canonicalPath != journal.destinationRoot) {
            throw IOException("Путь экспорта NPC не нормализован.")
        }

        validateWorkspace(
            root,
            File(journal.workspacePath)
        )

        if (journal.entries.size > MAX_ENTRIES) {
            throw IOException(
                "Превышено количество записей журнала NPC."
            )
        }

        if (
            journal.startedAtMillis <= 0L ||
            journal.updatedAtMillis < journal.startedAtMillis
        ) {
            throw IOException("Некорректное время в журнале NPC.")
        }

        val duplicatePaths = journal.entries
            .groupBy { it.targetPath }
            .filterValues { it.size > 1 }

        if (duplicatePaths.isNotEmpty()) {
            throw IOException(
                "Журнал NPC содержит повторяющиеся пути."
            )
        }

        for (entry in journal.entries) {
            if (!isValidTargetPath(entry.targetPath)) {
                throw IOException(
                    "Небезопасный путь NPC: ${entry.targetPath}"
                )
            }

            if (entry.action !in setOf("ADD", "UPDATE", "REMOVE")) {
                throw IOException(
                    "Неизвестное действие NPC: ${entry.action}"
                )
            }

            validateWorkspaceRelativePath(
                entry.stagedPath,
                "stagedPath"
            )

            validateWorkspaceRelativePath(
                entry.backupPath,
                "backupPath"
            )

            if (entry.action == "ADD" && entry.targetExisted) {
                throw IOException(
                    "ADD не может иметь существующий целевой файл."
                )
            }

            if (
                entry.action in setOf("UPDATE", "REMOVE") &&
                !entry.targetExisted
            ) {
                throw IOException(
                    "${entry.action} требует существующий целевой файл."
                )
            }

            if (entry.action == "REMOVE" && entry.stagedPath != null) {
                throw IOException(
                    "REMOVE не должен иметь подготовленный файл."
                )
            }

            if (
                entry.action in setOf("ADD", "UPDATE") &&
                entry.stagedPath == null
            ) {
                throw IOException(
                    "Для изменения отсутствует staged-файл."
                )
            }

            if (entry.targetExisted && entry.backupPath == null) {
                throw IOException(
                    "Для существующего файла отсутствует резервная копия."
                )
            }

            // ADD и UPDATE создают или заменяют файл,
            // поэтому для них обязателен хеш нового содержимого.
            if (entry.action in setOf("ADD", "UPDATE")) {
                validateHash(entry.sourceHash)
            } else if (entry.sourceHash != null) {
                throw IOException(
                    "REMOVE не должен содержать sourceHash."
                )
            }

            // Резервная копия нужна только для ранее существовавшего файла.
            if (entry.targetExisted) {
                validateHash(entry.backupHash)
            } else if (entry.backupHash != null) {
                throw IOException(
                    "Для нового файла не должна существовать резервная копия."
                )
            }
        }

        validateWorkspaceRelativePath(
            journal.manifestBackupPath,
            "manifestBackupPath"
        )

        validateHash(journal.manifestNewHash)

        if (journal.manifestExisted) {
            if (
                journal.manifestBackupPath == null ||
                journal.manifestBackupHash == null
            ) {
                throw IOException(
                    "Отсутствуют данные резервной копии манифеста."
                )
            }

            validateHash(journal.manifestBackupHash)
        } else if (
            journal.manifestBackupPath != null ||
            journal.manifestBackupHash != null
        ) {
            throw IOException(
                "Для отсутствовавшего манифеста не должно быть резервной копии."
            )
        }
    }

    private fun validateWorkspace(
        root: File,
        workspace: File
    ) {
        val rootPath = root.canonicalFile.toPath()
        val workspacePath = workspace.absoluteFile.toPath().normalize()

        if (!workspacePath.isAbsolute) {
            throw IOException(
                "Путь рабочей области не является абсолютным."
            )
        }

        if (workspacePath.parent != rootPath) {
            throw IOException(
                "Рабочая область транзакции должна находиться непосредственно в папке NPC."
            )
        }

        val expectedPrefix = ".scriptfx-npc-transaction-"

        if (!workspace.name.startsWith(expectedPrefix)) {
            throw IOException(
                "Недопустимое имя рабочей области NPC."
            )
        }

        val id = workspace.name.removePrefix(expectedPrefix)

        if (!UUID_PATTERN.matches(id)) {
            throw IOException(
                "Некорректный ID рабочей области NPC."
            )
        }

        if (Files.isSymbolicLink(workspace.toPath())) {
            throw IOException(
                "Рабочая область NPC является символической ссылкой."
            )
        }
    }

    private fun validateWorkspaceRelativePath(
        path: String?,
        field: String
    ) {
        if (path == null) return

        if (
            path.isBlank() ||
            path.startsWith("/") ||
            path.startsWith("\\") ||
            path.contains('\\') ||
            path.split('/').any {
                it.isBlank() || it == "." || it == ".."
            }
        ) {
            throw IOException(
                "Небезопасный $field в журнале NPC."
            )
        }
    }

    private fun isValidTargetPath(path: String): Boolean {
        if (path.isBlank()) return false
        if (!path.startsWith("npc/")) return false
        if (path.startsWith("/") || path.startsWith("\\")) return false
        if (path.contains('\\')) return false

        return path.split('/').none {
            it.isBlank() || it == "." || it == ".."
        }
    }

    private fun validateHash(hash: String?) {
        if (hash == null || !HASH_PATTERN.matches(hash)) {
            throw IOException(
                "Некорректный или отсутствующий SHA-256 в журнале NPC."
            )
        }
    }

    private fun journalFile(root: File): File {
        return File(root, JOURNAL_FILE)
    }

    private fun encode(value: String): String {
        return ENCODER.encodeToString(
            value.toByteArray(Charsets.UTF_8)
        )
    }

    private fun decode(value: String): String {
        return try {
            String(
                DECODER.decode(value),
                Charsets.UTF_8
            )
        } catch (error: Exception) {
            throw IOException(
                "Некорректное кодирование журнала NPC.",
                error
            )
        }
    }

    private fun encodeNullable(value: String?): String {
        return value?.let(::encode).orEmpty()
    }

    private fun decodeNullable(value: String?): String? {
        return value
            ?.takeIf { it.isNotBlank() }
            ?.let(::decode)
    }

    private fun required(
        properties: Properties,
        key: String
    ): String {
        return properties.getProperty(key)
            ?.takeIf { it.isNotBlank() }
            ?: throw IOException(
                "В журнале NPC отсутствует поле '$key'."
            )
    }

    private fun requiredInt(
        properties: Properties,
        key: String
    ): Int {
        return required(properties, key).toIntOrNull()
            ?: throw IOException(
                "Некорректное целое поле '$key' в журнале NPC."
            )
    }

    private fun requiredLong(
        properties: Properties,
        key: String
    ): Long {
        return required(properties, key).toLongOrNull()
            ?: throw IOException(
                "Некорректное числовое поле '$key' в журнале NPC."
            )
    }

    private fun requiredBoolean(
        properties: Properties,
        key: String
    ): Boolean {
        return when (required(properties, key)) {
            "true" -> true
            "false" -> false
            else -> throw IOException(
                "Некорректное логическое поле '$key'."
            )
        }
    }
}
