package net.foxmediax.app.npc

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption
import java.util.UUID

/**
 * Экспортирует отредактированную GeckoLib-геометрию.
 *
 * Главный принцип:
 * не пересоздавать весь JSON из Kotlin-модели,
 * а изменять только те свойства, которые действительно
 * изменились в редакторе.
 *
 * Благодаря этому сохраняются:
 * - неизвестные поля JSON;
 * - дополнительные параметры геометрии;
 * - дополнительные параметры костей;
 * - дополнительные параметры кубов;
 * - оригинальная структура UV;
 * - остальные геометрии исходного файла;
 * - format_version и другие поля верхнего уровня.
 */
object GeckoGeometryExporter {

    private const val MAX_FILE_SIZE =
        32L * 1024L * 1024L

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        isLenient = false
    }

    /**
     * Сериализует изменения в исходный JSON.
     *
     * originalGeometry — геометрия, загруженная из файла.
     * updatedGeometry — геометрия после редактирования.
     *
     * Если исходная геометрия изменилась на диске после загрузки,
     * операция прекращается, чтобы не перезаписать внешние изменения.
     */
    fun serialize(
        sourceJson: String,
        originalGeometry: GeckoGeometryLoader.Geometry,
        updatedGeometry: GeckoGeometryLoader.Geometry
    ): String {
        require(sourceJson.isNotBlank()) {
            "Исходный JSON пуст."
        }

        require(
            sourceJson.toByteArray(Charsets.UTF_8).size <= MAX_FILE_SIZE
        ) {
            "Исходный JSON превышает лимит 32 MB."
        }

        if (originalGeometry == updatedGeometry) {
            return sourceJson
        }

        val root = try {
            json.parseToJsonElement(sourceJson).jsonObject
        } catch (error: Exception) {
            throw IOException(
                "Не удалось разобрать исходный JSON: ${error.message}",
                error
            )
        }

        val geometryKey = when {
            root["minecraft:geometry"] is JsonArray ->
                "minecraft:geometry"

            root["geometry"] is JsonArray ->
                "geometry"

            else -> throw IOException(
                "JSON не содержит массива геометрии."
            )
        }

        val sourceModel = try {
            GeckoGeometryLoader.parse(sourceJson)
        } catch (error: Exception) {
            throw IOException(
                "Исходная геометрия больше не проходит проверку: ${error.message}",
                error
            )
        }

        val matchingGeometries = sourceModel.geometries.filter {
            it.description.identifier ==
                    originalGeometry.description.identifier
        }

        if (matchingGeometries.size != 1) {
            throw IOException(
                "Не удалось однозначно определить геометрию " +
                        "'${originalGeometry.description.identifier}'."
            )
        }

        val latestGeometry = matchingGeometries.single()

        /*
         * Строгая проверка исходной геометрии.
         *
         * Если изменились кости, кубы или их параметры,
         * пользователь должен перезагрузить модель.
         *
         * Неизвестные поля JSON при этом могут отличаться:
         * они не входят в Kotlin-модель и будут сохранены.
         */
        if (latestGeometry != originalGeometry) {
            throw IOException(
                "Геометрия изменилась на диске после загрузки. " +
                        "Перезагрузи модель перед сохранением."
            )
        }

        validateStructure(
            original = originalGeometry,
            updated = updatedGeometry
        )

        val geometryArray = root[geometryKey]
            ?.jsonArray
            ?: throw IOException(
                "Массив '$geometryKey' недоступен."
            )

        val matchingIndices = geometryArray.indices.filter { index ->
            val element = geometryArray[index]
            val identifier = readIdentifier(element)

            identifier == originalGeometry.description.identifier
        }

        if (matchingIndices.size != 1) {
            throw IOException(
                "В исходном JSON не удалось однозначно найти геометрию."
            )
        }

        val geometryIndex = matchingIndices.single()

        val rawGeometry = try {
            geometryArray[geometryIndex].jsonObject
        } catch (error: Exception) {
            throw IOException(
                "Запись геометрии имеет некорректную структуру.",
                error
            )
        }

        val patchedGeometry = patchGeometry(
            source = rawGeometry,
            original = originalGeometry,
            updated = updatedGeometry
        )

        val updatedArray = geometryArray.toMutableList()
        updatedArray[geometryIndex] = patchedGeometry

        val updatedRoot = JsonObject(
            root.toMutableMap().apply {
                put(
                    geometryKey,
                    JsonArray(updatedArray)
                )
            }
        )

        return json.encodeToString(
            JsonElement.serializer(),
            updatedRoot
        )
    }

    /**
     * Записывает модель на диск.
     *
     * Сначала создаётся временный файл рядом с исходным.
     * После успешной записи выполняется замена оригинала.
     *
     * Возвращает файл, в который сохранена модель.
     */
    fun save(
        sourceFile: File,
        originalGeometry: GeckoGeometryLoader.Geometry,
        updatedGeometry: GeckoGeometryLoader.Geometry
    ): File {
        validateSourceFile(sourceFile)

        val sourceContent = sourceFile.readText(
            Charsets.UTF_8
        )

        val updatedContent = serialize(
            sourceJson = sourceContent,
            originalGeometry = originalGeometry,
            updatedGeometry = updatedGeometry
        )

        if (updatedContent == sourceContent) {
            return sourceFile
        }

        atomicWrite(
            destination = sourceFile,
            content = updatedContent
        )

        return sourceFile
    }

    private fun validateSourceFile(
        file: File
    ) {
        val path = file.toPath()

        if (Files.isSymbolicLink(path)) {
            throw IOException(
                "Символические ссылки для моделей запрещены."
            )
        }

        if (!Files.exists(path, LinkOption.NOFOLLOW_LINKS)) {
            throw IOException(
                "Исходный файл модели не найден: ${file.absolutePath}"
            )
        }

        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
            throw IOException(
                "Путь модели не является обычным файлом."
            )
        }

        if (file.length() <= 0L) {
            throw IOException(
                "Исходный файл модели пуст."
            )
        }

        if (file.length() > MAX_FILE_SIZE) {
            throw IOException(
                "Исходный файл модели превышает лимит 32 MB."
            )
        }

        val parent = file.parentFile
            ?: throw IOException(
                "У файла отсутствует родительская директория."
            )

        if (!parent.isDirectory) {
            throw IOException(
                "Директория модели недоступна."
            )
        }

        val canonicalParent = parent.canonicalFile.toPath()
        val canonicalFile = file.canonicalFile.toPath()

        if (!canonicalFile.startsWith(canonicalParent)) {
            throw SecurityException(
                "Путь модели выходит за пределы директории."
            )
        }
    }

    private fun atomicWrite(
        destination: File,
        content: String
    ) {
        val parent = destination.parentFile
            ?: throw IOException(
                "У файла отсутствует родительская директория."
            )

        val temporary = File(
            parent,
            ".${destination.name}.${UUID.randomUUID()}.tmp"
        )

        try {
            if (Files.isSymbolicLink(temporary.toPath())) {
                throw IOException(
                    "Временный файл не должен быть символической ссылкой."
                )
            }

            val bytes = content.toByteArray(Charsets.UTF_8)

            if (bytes.size.toLong() > MAX_FILE_SIZE) {
                throw IOException(
                    "Результирующий JSON превышает лимит 32 MB."
                )
            }

            Files.write(
                temporary.toPath(),
                bytes
            )

            try {
                Files.move(
                    temporary.toPath(),
                    destination.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(
                    temporary.toPath(),
                    destination.toPath(),
                    StandardCopyOption.REPLACE_EXISTING
                )
            }
        } finally {
            Files.deleteIfExists(
                temporary.toPath()
            )
        }
    }

    private fun readIdentifier(
        element: JsonElement
    ): String? {
        return runCatching {
            element.jsonObject["description"]
                ?.jsonObject
                ?.get("identifier")
                ?.jsonPrimitive
                ?.content
        }.getOrNull()
    }

    private fun validateStructure(
        original: GeckoGeometryLoader.Geometry,
        updated: GeckoGeometryLoader.Geometry
    ) {
        val originalNames = original.bones.map {
            it.name
        }.toSet()

        val updatedNames = updated.bones.map {
            it.name
        }.toSet()

        require(original.bones.size == updated.bones.size) {
            "Изменение количества костей пока не поддерживается экспортом."
        }

        require(originalNames.size == original.bones.size) {
            "Исходная геометрия содержит повторяющиеся имена костей."
        }

        require(updatedNames == originalNames) {
            "Добавление, удаление или переименование костей пока не поддерживается."
        }

        val originalByName = original.bones.associateBy {
            it.name
        }

        val updatedByName = updated.bones.associateBy {
            it.name
        }

        for (name in originalNames) {
            val originalBone = originalByName.getValue(name)
            val updatedBone = updatedByName.getValue(name)

            require(originalBone.cubes.size == updatedBone.cubes.size) {
                "Добавление и удаление кубов пока не поддерживается: '$name'."
            }
        }
    }

    private fun patchGeometry(
        source: JsonObject,
        original: GeckoGeometryLoader.Geometry,
        updated: GeckoGeometryLoader.Geometry
    ): JsonObject {
        val result = source.toMutableMap()

        val rawDescription = result["description"]
            ?.jsonObject
            ?: throw IOException(
                "У геометрии отсутствует description."
            )

        result["description"] = patchDescription(
            source = rawDescription,
            original = original.description,
            updated = updated.description
        )

        val rawBones = result["bones"]
            ?.jsonArray
            ?: throw IOException(
                "У геометрии отсутствует массив bones."
            )

        if (rawBones.size != original.bones.size) {
            throw IOException(
                "Количество исходных костей не совпадает."
            )
        }

        val originalByName = original.bones.associateBy {
            it.name
        }

        val updatedByName = updated.bones.associateBy {
            it.name
        }

        val patchedBones = rawBones.map { rawBoneElement ->
            val rawBone = rawBoneElement.jsonObject

            val name = rawBone["name"]
                ?.jsonPrimitive
                ?.content
                ?: throw IOException(
                    "У кости отсутствует name."
                )

            val originalBone = originalByName[name]
                ?: throw IOException(
                    "Исходная кость '$name' не найдена."
                )

            val updatedBone = updatedByName[name]
                ?: throw IOException(
                    "Изменённая кость '$name' не найдена."
                )

            patchBone(
                source = rawBone,
                original = originalBone,
                updated = updatedBone
            )
        }

        if (patchedBones != rawBones) {
            result["bones"] = JsonArray(patchedBones)
        }

        return JsonObject(result)
    }

    private fun patchDescription(
        source: JsonObject,
        original: GeckoGeometryLoader.GeometryDescription,
        updated: GeckoGeometryLoader.GeometryDescription
    ): JsonObject {
        val result = source.toMutableMap()

        patchValue(
            result,
            "identifier",
            original.identifier,
            updated.identifier,
            ::stringValue
        )

        patchValue(
            result,
            "texture_width",
            original.textureWidth,
            updated.textureWidth,
            ::intValue
        )

        patchValue(
            result,
            "texture_height",
            original.textureHeight,
            updated.textureHeight,
            ::intValue
        )

        patchNullableValue(
            result,
            "visible_bounds_width",
            original.visibleBoundsWidth,
            updated.visibleBoundsWidth,
            ::floatValue
        )

        patchNullableValue(
            result,
            "visible_bounds_height",
            original.visibleBoundsHeight,
            updated.visibleBoundsHeight,
            ::floatValue
        )

        patchNullableValue(
            result,
            "visible_bounds_offset",
            original.visibleBoundsOffset,
            updated.visibleBoundsOffset,
            ::vec3Value
        )

        return JsonObject(result)
    }

    private fun patchBone(
        source: JsonObject,
        original: GeckoGeometryLoader.Bone,
        updated: GeckoGeometryLoader.Bone
    ): JsonObject {
        val result = source.toMutableMap()

        patchNullableValue(
            result,
            "parent",
            original.parent,
            updated.parent,
            ::stringValue
        )

        patchValue(
            result,
            "pivot",
            original.pivot,
            updated.pivot,
            ::vec3Value
        )

        patchNullableValue(
            result,
            "rotation",
            original.rotation,
            updated.rotation,
            ::vec3Value
        )

        patchValue(
            result,
            "reset",
            original.reset,
            updated.reset,
            ::booleanValue
        )

        patchValue(
            result,
            "mirror",
            original.mirror,
            updated.mirror,
            ::booleanValue
        )

        patchValue(
            result,
            "inflate",
            original.inflate,
            updated.inflate,
            ::floatValue
        )

        val rawCubes = result["cubes"]
            ?.jsonArray
            ?: JsonArray(emptyList())

        if (rawCubes.size != original.cubes.size) {
            throw IOException(
                "Количество кубов кости '${original.name}' не совпадает."
            )
        }

        val patchedCubes = rawCubes.mapIndexed { index, rawCubeElement ->
            patchCube(
                source = rawCubeElement.jsonObject,
                originalBone = original,
                updatedBone = updated,
                original = original.cubes[index],
                updated = updated.cubes[index]
            )
        }

        if (patchedCubes != rawCubes) {
            result["cubes"] = JsonArray(patchedCubes)
        }

        return JsonObject(result)
    }

    private fun patchCube(
        source: JsonObject,
        originalBone: GeckoGeometryLoader.Bone,
        updatedBone: GeckoGeometryLoader.Bone,
        original: GeckoGeometryLoader.Cube,
        updated: GeckoGeometryLoader.Cube
    ): JsonObject {
        val result = source.toMutableMap()

        patchValue(
            result,
            "origin",
            original.origin,
            updated.origin,
            ::vec3Value
        )

        patchValue(
            result,
            "size",
            original.size,
            updated.size,
            ::vec3Value
        )

        patchNullableValue(
            result,
            "pivot",
            original.pivot,
            updated.pivot,
            ::vec3Value
        )

        patchNullableValue(
            result,
            "rotation",
            original.rotation,
            updated.rotation,
            ::vec3Value
        )

        patchNullableValue(
            result,
            "inflate",
            original.inflate,
            updated.inflate,
            ::floatValue
        )

        /*
         * Cube.mirror в загрузчике содержит эффективное значение:
         * либо собственное значение куба, либо наследование от кости.
         *
         * Поэтому новое значение записывается только тогда,
         * когда сам параметр куба действительно изменился.
         */
        if (original.mirror != updated.mirror) {
            if (
                source.containsKey("mirror") ||
                updated.mirror != updatedBone.mirror
            ) {
                result["mirror"] = booleanValue(
                    updated.mirror
                )
            } else {
                result.remove("mirror")
            }
        }

        val rawUv = result["uv"]
            ?: throw IOException(
                "У куба отсутствует UV."
            )

        if (original.uv != updated.uv) {
            result["uv"] = patchUv(
                source = rawUv,
                original = original.uv,
                updated = updated.uv
            )
        }

        return JsonObject(result)
    }

    /**
     * Обновляет UV, сохраняя неизвестные параметры граней.
     */
    private fun patchUv(
        source: JsonElement,
        original: GeckoGeometryLoader.CubeUv,
        updated: GeckoGeometryLoader.CubeUv
    ): JsonElement {
        if (updated.boxUv != null) {
            require(updated.faces.isEmpty()) {
                "UV не может одновременно содержать box UV и UV отдельных граней."
            }

            return vec2Value(updated.boxUv)
        }

        require(updated.faces.isNotEmpty()) {
            "UV геометрии не может быть пустым."
        }

        val sourceFaces = runCatching {
            source.jsonObject
        }.getOrDefault(JsonObject(emptyMap()))

        val result = linkedMapOf<String, JsonElement>()

        updated.faces.forEach { (faceName, updatedFace) ->
            val originalFace = original.faces[faceName]
            val rawFace = sourceFaces[faceName]

            result[faceName] = patchFaceUv(
                source = rawFace as? JsonObject,
                original = originalFace,
                updated = updatedFace
            )
        }

        return JsonObject(result)
    }

    private fun patchFaceUv(
        source: JsonObject?,
        original: GeckoGeometryLoader.CubeFaceUv?,
        updated: GeckoGeometryLoader.CubeFaceUv
    ): JsonObject {
        val result = source
            ?.toMutableMap()
            ?: mutableMapOf()

        if (original == null || original.uv != updated.uv) {
            result["uv"] = vec2Value(updated.uv)
        }

        if (original == null || original.uvSize != updated.uvSize) {
            result["uv_size"] = vec2Value(updated.uvSize)
        }

        if (original == null || original.uvRotation != updated.uvRotation) {
            if (updated.uvRotation == 0) {
                result.remove("uv_rotation")
            } else {
                result["uv_rotation"] = intValue(
                    updated.uvRotation
                )
            }
        }

        return JsonObject(result)
    }

    private fun <T : Any> patchValue(
        result: MutableMap<String, JsonElement>,
        key: String,
        original: T,
        updated: T,
        encoder: (T) -> JsonElement
    ) {
        if (original != updated) {
            result[key] = encoder(updated)
        }
    }

    private fun <T : Any> patchNullableValue(
        result: MutableMap<String, JsonElement>,
        key: String,
        original: T?,
        updated: T?,
        encoder: (T) -> JsonElement
    ) {
        if (original == updated) {
            return
        }

        if (updated == null) {
            result.remove(key)
        } else {
            result[key] = encoder(updated)
        }
    }

    private fun stringValue(
        value: String
    ): JsonElement = JsonPrimitive(value)

    private fun intValue(
        value: Int
    ): JsonElement = JsonPrimitive(value)

    private fun floatValue(
        value: Float
    ): JsonElement {
        require(value.isFinite()) {
            "JSON не может содержать NaN или Infinity."
        }

        return JsonPrimitive(value)
    }

    private fun booleanValue(
        value: Boolean
    ): JsonElement = JsonPrimitive(value)

    private fun vec2Value(
        value: GeckoGeometryLoader.Vec2
    ): JsonElement {
        return JsonArray(
            listOf(
                floatValue(value.x),
                floatValue(value.y)
            )
        )
    }

    private fun vec3Value(
        value: GeckoGeometryLoader.Vec3
    ): JsonElement {
        return JsonArray(
            listOf(
                floatValue(value.x),
                floatValue(value.y),
                floatValue(value.z)
            )
        )
    }
}