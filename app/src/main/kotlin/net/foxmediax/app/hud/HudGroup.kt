package net.foxmediax.app.hud

import kotlinx.serialization.Serializable

@Serializable
data class HudGroup(
    val id: String,
    val name: String,
    val elementIds: List<String> = emptyList()
)