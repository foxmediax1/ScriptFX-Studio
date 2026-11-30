package net.foxmediax.app.npc

import kotlinx.serialization.Serializable

enum class NpcMode(
    val id: String,
    val label: String
) {
    DIALOG("dialog", "Диалог"),
    TRADING("traiding", "Торговля"),
    INTERACT("interact", "Взаимодействие");

    companion object {
        fun from(raw: String?): NpcMode =
            entries.firstOrNull {
                it.id.equals(raw, ignoreCase = true)
            } ?: INTERACT
    }
}

enum class NpcModelPreset(
    val label: String,
    val model: String,
    val texture: String,
    val animation: String
) {
    FEMALE(
        label = "Женская модель",
        model = "scriptfx:female_models",
        texture = "scriptfx:textures/npc/temple_female_skin.png",
        animation = "scriptfx:female_models"
    ),

    MALE(
        label = "Мужская модель",
        model = "scriptfx:male_models",
        texture = "scriptfx:textures/npc/temple_male_skin.png",
        animation = "scriptfx:male_models"
    ),

    MALE_SLIM(
        label = "Мужская модель (Slim)",
        model = "scriptfx:male_slim_models",
        texture = "scriptfx:textures/npc/temple_male_slim_skin.png",
        animation = "scriptfx:male_slim_models"
    );

    companion object {
        fun fromModelPath(model: String?): NpcModelPreset? =
            entries.firstOrNull {
                it.model.equals(model, ignoreCase = true)
            }
    }
}

@Serializable
data class NpcDefinition(
    val id: String,

    val displayName: String = id,

    val model: String = NpcModelPreset.FEMALE.model,

    val texture: String = NpcModelPreset.FEMALE.texture,

    val animation: String = NpcModelPreset.FEMALE.animation,

    val defaultAnim: String = "idle",

    val defaultMode: String = NpcMode.INTERACT.id,

    val maxHealth: Float = 20f,

    val invulnerable: Boolean = false,

    val lookAtPlayer: Boolean = true,

    val gravity: Boolean = true,

    val collide: Boolean = true,

    val nametag: Boolean = true,

    val silent: Boolean = false,

    val speed: Float = 0.25f,

    val onInteractScript: String = "",

    val interactKey: String = "X"
) {

    fun mode(): NpcMode =
        NpcMode.from(defaultMode)

    fun validationIssues(): List<String> {
        val issues = mutableListOf<String>()

        if (!ID_PATTERN.matches(id)) {
            issues +=
                "ID должен содержать только строчные латинские буквы, цифры, дефис и подчёркивание."
        }

        if (displayName.isBlank()) {
            issues += "Отображаемое имя не может быть пустым."
        }

        if (displayName.length > 128) {
            issues += "Отображаемое имя слишком длинное."
        }

        if (model.isBlank() || model.length > 256) {
            issues += "Некорректный путь модели."
        }

        if (texture.isBlank() || texture.length > 256) {
            issues += "Некорректный путь текстуры."
        }

        if (animation.isBlank() || animation.length > 256) {
            issues += "Некорректный путь анимации."
        }

        if (defaultAnim.isBlank() || defaultAnim.length > 128) {
            issues += "Некорректное имя анимации по умолчанию."
        }

        if (NpcMode.entries.none { it.id == defaultMode }) {
            issues += "Неизвестный режим NPC: $defaultMode"
        }

        if (!maxHealth.isFinite() || maxHealth !in 0.1f..2048f) {
            issues += "Здоровье должно находиться в диапазоне от 0.1 до 2048."
        }

        if (!speed.isFinite() || speed !in 0f..1.5f) {
            issues += "Скорость должна находиться в диапазоне от 0 до 1.5."
        }

        if (interactKey.length > 32) {
            issues += "Название клавиши взаимодействия слишком длинное."
        }

        if (onInteractScript.length > 256) {
            issues += "Имя сценария взаимодействия слишком длинное."
        }

        return issues
    }

    companion object {

        private val ID_PATTERN =
            Regex("^[a-z0-9][a-z0-9_-]{0,47}$")

        fun create(
            id: String,
            preset: NpcModelPreset = NpcModelPreset.FEMALE
        ): NpcDefinition {
            return NpcDefinition(
                id = id,
                displayName = id,
                model = preset.model,
                texture = preset.texture,
                animation = preset.animation
            )
        }

        fun createCustom(
            id: String,
            assetName: String
        ): NpcDefinition {
            val name = assetName.trim().ifBlank { id }

            return NpcDefinition(
                id = id,
                displayName = id,
                model = "customs:$name",
                texture = "customs:$name",
                animation = "customs:$name"
            )
        }
    }
}