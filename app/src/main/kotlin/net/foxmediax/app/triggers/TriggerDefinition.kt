
package net.foxmediax.app.triggers

import kotlinx.serialization.Serializable

/**
 * Типы триггеров ScriptFX.
 *
 * Названия полностью совпадают с TriggerKind в моде.
 */
@Serializable
enum class TriggerKind {
    ZONE,
    INTERACT,
    TIMER,
    WORLD_START
}

/**
 * Определение триггера ScriptFX.
 *
 * Формат совместим с TriggerRegistry из ScriptFX Mod.
 *
 * Имя проекта в JSON не записывается:
 * runtime определяет его по родительской папке.
 */
@Serializable
data class TriggerDefinition(
    var id: String = "",
    var title: String = "",
    var kind: TriggerKind = TriggerKind.ZONE,
    var x: Double = 0.0,
    var y: Double = 64.0,
    var z: Double = 0.0,
    var dimension: String = "overworld",
    var radius: Double = 10.0,
    var actionScript: String = "",
    var once: Boolean = true,
    var active: Boolean = true,
    var itemId: String? = null,
    var onExit: Boolean = false
) {

    /**
     * Проверяет данные перед сохранением.
     *
     * Неизвестные runtime-возможности не подменяются
     * собственной реализацией Studio.
     */
    fun validationIssues(): List<String> {
        val issues = mutableListOf<String>()

        if (!isValidId(id)) {
            issues +=
                "ID триггера должен содержать строчные латинские буквы, цифры, дефис и подчёркивание."
        }

        if (title.isBlank()) {
            issues += "Название триггера не может быть пустым."
        }

        if (title.length > MAX_TITLE_LENGTH) {
            issues +=
                "Название триггера не должно превышать $MAX_TITLE_LENGTH символов."
        }

        if (actionScript.length > MAX_ACTION_SCRIPT_LENGTH) {
            issues +=
                "Действие триггера не должно превышать $MAX_ACTION_SCRIPT_LENGTH символов."
        }

        if (active && actionScript.isBlank()) {
            issues +=
                "У активного триггера должно быть задано действие."
        }

        if (!x.isFinite()) {
            issues += "Некорректная координата X."
        }

        if (!y.isFinite()) {
            issues += "Некорректная координата Y."
        }

        if (!z.isFinite()) {
            issues += "Некорректная координата Z."
        }

        if (kind == TriggerKind.ZONE) {
            if (
                x.isFinite() &&
                x !in -MAX_HORIZONTAL_COORDINATE..MAX_HORIZONTAL_COORDINATE
            ) {
                issues += "Координата X выходит за допустимые границы мира."
            }

            if (
                z.isFinite() &&
                z !in -MAX_HORIZONTAL_COORDINATE..MAX_HORIZONTAL_COORDINATE
            ) {
                issues += "Координата Z выходит за допустимые границы мира."
            }

            if (dimension !in SUPPORTED_DIMENSIONS) {
                issues +=
                    "Неизвестный мир '$dimension'. Поддерживаются overworld, nether и end."
            }

            if (
                !radius.isFinite() ||
                radius <= 0.0 ||
                radius > MAX_RADIUS
            ) {
                issues +=
                    "Радиус зоны должен быть больше 0 и не превышать $MAX_RADIUS."
            }
        }

        if (kind == TriggerKind.INTERACT) {
            if (itemId.isNullOrBlank()) {
                issues +=
                    "Для триггера взаимодействия необходимо указать ID предмета."
            } else if (!isValidItemId(itemId!!)) {
                issues +=
                    "Некорректный ID предмета. Используй формат minecraft:stick или stick."
            }
        }

        return issues
    }

    /**
     * Предупреждения о возможностях runtime,
     * которые пока не поддерживаются.
     */
    fun compatibilityWarnings(): List<String> {
        return when (kind) {
            TriggerKind.TIMER -> listOf(
                "Тип TIMER пока не активируется runtime ScriptFX: TriggerRegistry.toRuntime() возвращает null."
            )

            else -> emptyList()
        }
    }

    companion object {
        const val MAX_TITLE_LENGTH = 128
        const val MAX_ACTION_SCRIPT_LENGTH = 8192

        const val MAX_HORIZONTAL_COORDINATE = 29_999_984.0
        const val MAX_RADIUS = 30_000_000.0

        private val ID_PATTERN =
            Regex("^[a-z0-9][a-z0-9_-]{0,47}$")

        private val ITEM_ID_PATTERN =
            Regex("^(?:[a-z0-9_.-]+:)?[a-z0-9/._-]+$")

        private val SUPPORTED_DIMENSIONS = setOf(
            "overworld",
            "nether",
            "end"
        )

        private val WINDOWS_RESERVED_NAMES = setOf(
            "con",
            "prn",
            "aux",
            "nul",
            "com1",
            "com2",
            "com3",
            "com4",
            "com5",
            "com6",
            "com7",
            "com8",
            "com9",
            "lpt1",
            "lpt2",
            "lpt3",
            "lpt4",
            "lpt5",
            "lpt6",
            "lpt7",
            "lpt8",
            "lpt9"
        )

        /**
         * Проверяет допустимость ID как имени JSON-файла.
         */
        fun isValidId(value: String): Boolean {
            return ID_PATTERN.matches(value) &&
                    value.lowercase() !in WINDOWS_RESERVED_NAMES
        }

        /**
         * Проверяет ID предмета Minecraft.
         *
         * Namespace необязателен:
         * stick == minecraft:stick в runtime.
         *
         * Разрешены:
         * - stick
         * - minecraft:stick
         * - modid:items/custom_item
         *
         * Запрещены:
         * - ../stick
         * - items/../stick
         * - items//stick
         * - /stick
         * - items/
         */
        fun isValidItemId(value: String): Boolean {
            if (!ITEM_ID_PATTERN.matches(value)) {
                return false
            }

            val path = value.substringAfter(':')

            if (
                path.startsWith('/') ||
                path.endsWith('/') ||
                path.contains("//")
            ) {
                return false
            }

            val segments = path.split('/')

            if (
                segments.any { segment ->
                    segment.isEmpty() ||
                            segment == "." ||
                            segment == ".."
                }
            ) {
                return false
            }

            return true
        }

        /**
         * Создаёт неактивный черновик нового триггера.
         *
         * Триггер нельзя случайно запустить до настройки действия.
         */
        fun create(
            id: String,
            title: String = id
        ): TriggerDefinition =
            TriggerDefinition(
                id = id,
                title = title,
                kind = TriggerKind.ZONE,
                x = 0.0,
                y = 64.0,
                z = 0.0,
                dimension = "overworld",
                radius = 10.0,
                actionScript = "",
                once = true,
                active = false,
                itemId = null,
                onExit = false
            )
    }
}
