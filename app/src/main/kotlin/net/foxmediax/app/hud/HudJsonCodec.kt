package net.foxmediax.app.hud

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.contentOrNull

object HudJsonCodec {

    private val json = Json {
        prettyPrint = true
        isLenient = false
    }

    fun decode(
        content: String,
        sourceRelativePath: String? = null
    ): HudDefinition {
        try {
            val root = json.parseToJsonElement(content) as? JsonObject
                ?: throw IllegalArgumentException(
                    "Корень HUD JSON должен быть объектом."
                )

            val id = root.stringValue("id")
                ?: throw IllegalArgumentException(
                    "В HUD JSON отсутствует ID."
                )

            val elementsArray =
                root["elements"] as? JsonArray
                    ?: JsonArray(emptyList())

            val elements = elementsArray.map { value ->
                val element = value as? JsonObject
                    ?: throw IllegalArgumentException(
                        "Элемент HUD должен быть JSON-объектом."
                    )

                HudElement(
                    id = element.stringValue("id") ?: "element",
                    type = parseElementType(
                        element.stringValue("type")
                    ),
                    x = element.floatValue("x", 0f),
                    y = element.floatValue("y", 0f),
                    w = element.floatValue("w", 100f),
                    h = element.floatValue("h", 24f),
                    text = element.stringValue("text") ?: "",
                    color = element.intValue(
                        "color",
                        0xFFFFFFFF.toInt()
                    ),
                    fontSize = element.floatValue(
                        "fontSize",
                        12f
                    ),
                    imagePath = element.stringValue("imagePath") ?: "",
                    visible = element.booleanValue("visible", true)
                )
            }

            val definition = HudDefinition(
                id = id,
                title = root.stringValue("title") ?: id,
                width = root.floatValue("width", 220f),
                height = root.floatValue("height", 120f),
                anchor = parseAnchor(
                    root.stringValue("anchor")
                ),
                offsetX = root.floatValue("offsetX", 12f),
                offsetY = root.floatValue("offsetY", 12f),
                background = root.intValue(
                    "background",
                    0xCC12081F.toInt()
                ),
                elements = elements,
                showAnim = parseAnimation(
                    root["showAnim"],
                    HudAnimation("show", "fade", 250, 0f, 1f)
                ),
                hideAnim = parseAnimation(
                    root["hideAnim"],
                    HudAnimation("hide", "fade", 200, 1f, 0f)
                ),
                sourceRelativePath = sourceRelativePath,
                sourceContent = content,
                sourceIdentifier = id
            )

            val issues = definition.validationIssues()

            require(issues.isEmpty()) {
                issues.joinToString("\n")
            }

            return definition
        } catch (error: IllegalArgumentException) {
            throw error
        } catch (error: Exception) {
            throw IllegalArgumentException(
                "Не удалось прочитать HUD JSON: " +
                        (error.message ?: "неизвестная ошибка"),
                error
            )
        }
    }

    fun encode(
        definition: HudDefinition
    ): String {
        val issues = definition.validationIssues()

        require(issues.isEmpty()) {
            issues.joinToString("\n")
        }

        val sourceRoot = definition.sourceContent
            ?.let { source ->
                json.parseToJsonElement(source) as? JsonObject
                    ?: throw IllegalArgumentException(
                        "Исходный HUD JSON повреждён."
                    )
            }

        val root = sourceRoot?.toMutableMap()
            ?: linkedMapOf()

        root["id"] = JsonPrimitive(definition.id)
        root["title"] = JsonPrimitive(definition.title)
        root["width"] = JsonPrimitive(definition.width)
        root["height"] = JsonPrimitive(definition.height)
        root["anchor"] = JsonPrimitive(definition.anchor.name)
        root["offsetX"] = JsonPrimitive(definition.offsetX)
        root["offsetY"] = JsonPrimitive(definition.offsetY)
        root["background"] = JsonPrimitive(definition.background)

        val previousElements =
            sourceRoot?.get("elements") as? JsonArray
                ?: JsonArray(emptyList())

        val previousElementsById =
            previousElements.mapNotNull { value ->
                val element = value as? JsonObject ?: return@mapNotNull null
                val id = element.stringValue("id") ?: return@mapNotNull null
                id to element
            }.toMap()

        root["elements"] = JsonArray(
            definition.elements.map { element ->
                encodeElement(
                    element,
                    previousElementsById[element.id]
                )
            }
        )

        root["showAnim"] = encodeAnimation(
            definition.showAnim,
            sourceRoot?.get("showAnim") as? JsonObject
        )

        root["hideAnim"] = encodeAnimation(
            definition.hideAnim,
            sourceRoot?.get("hideAnim") as? JsonObject
        )

        return json.encodeToString(
            JsonElement.serializer(),
            JsonObject(root)
        )
    }

    private fun encodeElement(
        element: HudElement,
        previous: JsonObject?
    ): JsonObject {
        val values = previous?.toMutableMap()
            ?: linkedMapOf()

        values["id"] = JsonPrimitive(element.id)
        values["type"] = JsonPrimitive(element.type.name)
        values["x"] = JsonPrimitive(element.x)
        values["y"] = JsonPrimitive(element.y)
        values["w"] = JsonPrimitive(element.w)
        values["h"] = JsonPrimitive(element.h)
        values["text"] = JsonPrimitive(element.text)
        values["color"] = JsonPrimitive(element.color)
        values["fontSize"] = JsonPrimitive(element.fontSize)
        values["imagePath"] = JsonPrimitive(element.imagePath)
        values["visible"] = JsonPrimitive(element.visible)

        return JsonObject(values)
    }

    private fun encodeAnimation(
        animation: HudAnimation,
        previous: JsonObject?
    ): JsonObject {
        val values = previous?.toMutableMap()
            ?: linkedMapOf()

        values["id"] = JsonPrimitive(animation.id)
        values["type"] = JsonPrimitive(animation.type)
        values["durationMs"] = JsonPrimitive(animation.durationMs)
        values["from"] = JsonPrimitive(animation.from)
        values["to"] = JsonPrimitive(animation.to)

        return JsonObject(values)
    }

    private fun parseAnimation(
        value: JsonElement?,
        fallback: HudAnimation
    ): HudAnimation {
        val animation = value as? JsonObject
            ?: return fallback

        return HudAnimation(
            id = animation.stringValue("id") ?: fallback.id,
            type = animation.stringValue("type") ?: fallback.type,
            durationMs = animation.intValue(
                "durationMs",
                fallback.durationMs
            ),
            from = animation.floatValue("from", fallback.from),
            to = animation.floatValue("to", fallback.to)
        )
    }

    private fun parseAnchor(value: String?): HudAnchor {
        return runCatching {
            HudAnchor.valueOf(value ?: "")
        }.getOrDefault(HudAnchor.TOP_LEFT)
    }

    private fun parseElementType(value: String?): HudElementType {
        return runCatching {
            HudElementType.valueOf(value ?: "")
        }.getOrDefault(HudElementType.TEXT)
    }

    private fun JsonObject.stringValue(
        key: String
    ): String? {
        return (this[key] as? JsonPrimitive)?.contentOrNull
    }

    private fun JsonObject.floatValue(
        key: String,
        fallback: Float
    ): Float {
        return (this[key] as? JsonPrimitive)
            ?.floatOrNull
            ?: fallback
    }

    private fun JsonObject.intValue(
        key: String,
        fallback: Int
    ): Int {
        return (this[key] as? JsonPrimitive)
            ?.intOrNull
            ?: fallback
    }

    private fun JsonObject.booleanValue(
        key: String,
        fallback: Boolean
    ): Boolean {
        return (this[key] as? JsonPrimitive)
            ?.booleanOrNull
            ?: fallback
    }
}