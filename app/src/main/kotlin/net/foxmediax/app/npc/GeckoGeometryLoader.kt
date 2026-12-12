package net.foxmediax.app.npc

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.io.IOException

object GeckoGeometryLoader {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = false
    }

    const val MAX_JSON_BYTES: Long = 32L * 1024L * 1024L
    const val MAX_GEOMETRIES: Int = 64
    const val MAX_BONES: Int = 4096
    const val MAX_CUBES: Int = 100_000

    private const val MAX_NAME_LENGTH = 256
    private const val MAX_COORDINATE_ABS = 1_000_000f

    private val UV_FACE_NAMES = setOf(
        "north",
        "south",
        "east",
        "west",
        "up",
        "down"
    )

    data class Vec2(
        val x: Float,
        val y: Float
    )

    data class Vec3(
        val x: Float,
        val y: Float,
        val z: Float
    ) {
        companion object {
            val ZERO = Vec3(0f, 0f, 0f)
        }
    }

    data class TextureSize(
        val width: Int,
        val height: Int
    )

    data class GeometryDescription(
        val identifier: String,
        val textureWidth: Int,
        val textureHeight: Int,
        val visibleBoundsWidth: Float? = null,
        val visibleBoundsHeight: Float? = null,
        val visibleBoundsOffset: Vec3? = null
    )

    data class CubeFaceUv(
        val uv: Vec2,
        val uvSize: Vec2,
        val uvRotation: Int = 0
    )

    data class CubeUv(
        val boxUv: Vec2? = null,
        val faces: Map<String, CubeFaceUv> = emptyMap()
    )

    data class Cube(
        val origin: Vec3,
        val size: Vec3,
        val pivot: Vec3? = null,
        val rotation: Vec3? = null,
        val inflate: Float? = null,
        val mirror: Boolean = false,
        val uv: CubeUv,

        /**
         * Исходный индекс куба в JSON-массиве.
         *
         * null означает, что куб создан редактором
         * и ещё не был сохранён в исходном файле.
         *
         * После повторной загрузки из JSON индекс назначается заново.
         */
        val sourceIndex: Int? = null,

        /**
         * Явное значение mirror из исходного JSON.
         *
         * null означает, что куб наследует mirror родительской кости.
         * Значение Boolean означает, что в JSON у куба был собственный
         * параметр mirror, даже если он совпадал со значением кости.
         *
         * Поле нужно редактору, чтобы при переключении Mirror UV кости
         * не перезаписывать явные настройки отдельных кубов.
         */
        val sourceMirror: Boolean? = null
    )

    data class Bone(
        val name: String,
        val parent: String? = null,
        val pivot: Vec3 = Vec3.ZERO,
        val rotation: Vec3? = null,
        val cubes: List<Cube> = emptyList(),
        val reset: Boolean = false,
        val mirror: Boolean = false,
        val inflate: Float = 0f,

        /**
         * Исходное имя кости в JSON.
         *
         * null означает, что кость создана редактором.
         * После переименования сохраняет старое имя до экспорта.
         *
         * В JSON это поле не записывается.
         */
        val sourceName: String? = null
    )

    data class Geometry(
        val description: GeometryDescription,
        val bones: List<Bone>
    ) {
        val cubeCount: Int
            get() = bones.sumOf { it.cubes.size }

        val boneNames: Set<String>
            get() = bones.mapTo(linkedSetOf()) { it.name }
    }

    data class Model(
        val formatVersion: String?,
        val geometries: List<Geometry>
    )

    @Throws(IOException::class, IllegalArgumentException::class)
    fun load(file: File): Model {
        if (!file.exists()) {
            throw IOException(
                "Файл модели не найден: ${file.absolutePath}"
            )
        }

        if (!file.isFile) {
            throw IOException(
                "Путь модели не является файлом."
            )
        }

        if (file.length() > MAX_JSON_BYTES) {
            throw IOException(
                "Файл геометрии превышает лимит 32 MB."
            )
        }

        return parse(file.readText(Charsets.UTF_8))
    }

    fun parse(content: String): Model {
        require(content.isNotBlank()) {
            "JSON геометрии пуст."
        }

        require(
            content.toByteArray(Charsets.UTF_8).size <= MAX_JSON_BYTES
        ) {
            "JSON геометрии превышает лимит 32 MB."
        }

        val root = try {
            json.parseToJsonElement(content).jsonObject
        } catch (error: Exception) {
            throw IllegalArgumentException(
                "Некорректный JSON геометрии: ${error.message}",
                error
            )
        }

        val formatVersion =
            root["format_version"]?.stringOrNull("format_version")

        val rawGeometries = root["minecraft:geometry"]
            ?: root["geometry"]
            ?: throw IllegalArgumentException(
                "JSON не содержит массива 'minecraft:geometry'."
            )

        val geometryArray = rawGeometries as? JsonArray
            ?: throw IllegalArgumentException(
                "'minecraft:geometry' должен быть массивом."
            )

        require(geometryArray.isNotEmpty()) {
            "Массив геометрии пуст."
        }

        require(geometryArray.size <= MAX_GEOMETRIES) {
            "Слишком много геометрий в одном файле."
        }

        val geometries = geometryArray.mapIndexed { index, element ->
            parseGeometry(element, index)
        }

        return Model(
            formatVersion = formatVersion,
            geometries = geometries
        )
    }

    private fun parseGeometry(
        element: JsonElement,
        geometryIndex: Int
    ): Geometry {
        val geometryObject = element.asObject(
            "geometry[$geometryIndex]"
        )

        val descriptionObject = geometryObject["description"]?.asObject(
            "geometry[$geometryIndex].description"
        ) ?: throw IllegalArgumentException(
            "Геометрия [$geometryIndex] не содержит description."
        )

        val identifier = descriptionObject["identifier"]
            ?.stringOrNull("description.identifier")
            ?: throw IllegalArgumentException(
                "Не задан identifier геометрии [$geometryIndex]."
            )

        validateName(identifier, "identifier")

        val textureWidth = descriptionObject["texture_width"]
            ?.intOrNull("description.texture_width")
            ?: 64

        val textureHeight = descriptionObject["texture_height"]
            ?.intOrNull("description.texture_height")
            ?: 64

        require(textureWidth in 1..8192) {
            "texture_width должен находиться в диапазоне 1..8192."
        }

        require(textureHeight in 1..8192) {
            "texture_height должен находиться в диапазоне 1..8192."
        }

        val boundsWidth = descriptionObject["visible_bounds_width"]
            ?.floatOrNull("visible_bounds_width")
            ?.also {
                require(it in 0f..MAX_COORDINATE_ABS) {
                    "Некорректный visible_bounds_width."
                }
            }

        val boundsHeight = descriptionObject["visible_bounds_height"]
            ?.floatOrNull("visible_bounds_height")
            ?.also {
                require(it in 0f..MAX_COORDINATE_ABS) {
                    "Некорректный visible_bounds_height."
                }
            }

        val boundsOffset = descriptionObject["visible_bounds_offset"]
            ?.vec3("visible_bounds_offset")

        val description = GeometryDescription(
            identifier = identifier,
            textureWidth = textureWidth,
            textureHeight = textureHeight,
            visibleBoundsWidth = boundsWidth,
            visibleBoundsHeight = boundsHeight,
            visibleBoundsOffset = boundsOffset
        )

        val rawBones = geometryObject["bones"]?.asArray(
            "geometry[$geometryIndex].bones"
        ) ?: throw IllegalArgumentException(
            "Геометрия '$identifier' не содержит bones."
        )

        require(rawBones.size <= MAX_BONES) {
            "Геометрия '$identifier' превышает лимит костей."
        }

        val bones = rawBones.mapIndexed { boneIndex, boneElement ->
            parseBone(
                element = boneElement,
                geometryIdentifier = identifier,
                index = boneIndex
            )
        }

        validateBoneHierarchy(identifier, bones)

        val totalCubes = bones.sumOf { it.cubes.size }

        require(totalCubes <= MAX_CUBES) {
            "Геометрия '$identifier' превышает лимит кубов."
        }

        return Geometry(
            description = description,
            bones = bones
        )
    }

    private fun parseBone(
        element: JsonElement,
        geometryIdentifier: String,
        index: Int

    ): Bone {
        val obj = element.asObject("bone[$index]")

        val name = obj["name"]?.stringOrNull("bone[$index].name")
            ?: throw IllegalArgumentException(
                "У кости [$index] отсутствует name."
            )

        validateName(name, "bone.name")

        val parent = obj["parent"]
            ?.stringOrNull("bone[$index].parent")

        parent?.let {
            validateName(it, "bone.parent")
        }

        val pivot = obj["pivot"]
            ?.vec3("bone[$name].pivot")
            ?: Vec3.ZERO

        val rotation = obj["rotation"]
            ?.vec3("bone[$name].rotation")

        val inflate = obj["inflate"]
            ?.floatOrNull("bone[$name].inflate")
            ?: 0f

        require(inflate in -64f..64f) {
            "inflate кости '$name' выходит за допустимый диапазон."
        }

        val reset = obj["reset"]
            ?.booleanOrNull("bone[$name].reset")
            ?: false

        val mirror = obj["mirror"]
            ?.booleanOrNull("bone[$name].mirror")
            ?: false

        val rawCubes = obj["cubes"]?.asArray(
            "bone[$name].cubes"
        ) ?: JsonArray(emptyList())

        require(rawCubes.size <= MAX_CUBES) {
            "Кость '$name' содержит слишком много кубов."
        }

        val cubes = rawCubes.mapIndexed { cubeIndex, cubeElement ->
            parseCube(
                element = cubeElement,
                geometryIdentifier = geometryIdentifier,
                boneName = name,
                boneMirror = mirror,
                index = cubeIndex
            )
        }

        return Bone(
            name = name,
            parent = parent,
            pivot = pivot,
            rotation = rotation,
            cubes = cubes,
            reset = reset,
            mirror = mirror,
            inflate = inflate,
            sourceName = name
        )
    }

    private fun parseCube(
        element: JsonElement,
        geometryIdentifier: String,
        boneName: String,
        boneMirror: Boolean,
        index: Int
    ): Cube {
        val obj = element.asObject("cube[$index]")

        val origin = obj["origin"]
            ?.vec3("cube[$index].origin")
            ?: throw IllegalArgumentException(
                "У куба [$index] отсутствует origin."
            )

        val size = obj["size"]
            ?.vec3("cube[$index].size")
            ?: throw IllegalArgumentException(
                "У куба [$index] отсутствует size."
            )

        require(
            size.x >= 0f &&
                    size.y >= 0f &&
                    size.z >= 0f
        ) {
            "Размеры куба должны быть неотрицательными."
        }

        require(
            size.x <= MAX_COORDINATE_ABS &&
                    size.y <= MAX_COORDINATE_ABS &&
                    size.z <= MAX_COORDINATE_ABS
        ) {
            "Размер куба слишком большой."
        }

        val pivot = obj["pivot"]
            ?.vec3("cube[$index].pivot")

        val rotation = obj["rotation"]
            ?.vec3("cube[$index].rotation")

        val inflate = obj["inflate"]
            ?.floatOrNull("cube[$index].inflate")

        require(inflate == null || inflate in -64f..64f) {
            "inflate куба '$boneName[$index]' выходит за допустимый диапазон."
        }

        // Если у куба задан собственный mirror, он имеет приоритет.
        // Иначе используется значение mirror родительской кости.
        val sourceMirror = obj["mirror"]
            ?.booleanOrNull("cube[$index].mirror")

        val mirror = sourceMirror ?: boneMirror

        val uvElement = obj["uv"]
            ?: throw IllegalArgumentException(
                "У куба [$index] отсутствует uv."
            )

        val uv = parseUv(
            element = uvElement,
            path = "cube[$index].uv",
            cubeSize = size
        )

        return Cube(
            origin = origin,
            size = size,
            pivot = pivot,
            rotation = rotation,
            inflate = inflate,
            mirror = mirror,
            uv = uv,
            sourceIndex = index,
            sourceMirror = sourceMirror
        )
    }

    private fun parseUv(
        element: JsonElement,
        path: String,
        cubeSize: Vec3
    ): CubeUv {
        return when (element) {
            is JsonArray -> {
                require(element.size == 2) {
                    "$path должен содержать 2 координаты."
                }

                CubeUv(
                    boxUv = element.vec2(path),
                    faces = emptyMap()
                )
            }

            is JsonObject -> {
                val faces = linkedMapOf<String, CubeFaceUv>()

                for ((rawFaceName, faceElement) in element) {
                    val faceName = rawFaceName.lowercase()

                    require(faceName in UV_FACE_NAMES) {
                        "Неизвестная UV-грань '$rawFaceName' в $path."
                    }

                    require(faceName !in faces) {
                        "UV-грань '$faceName' указана несколько раз."
                    }

                    val face = faceElement.asObject(
                        "$path.$faceName"
                    )

                    val uv = face["uv"]?.vec2(
                        "$path.$faceName.uv"
                    ) ?: throw IllegalArgumentException(
                        "$path.$faceName не содержит uv."
                    )

                    val uvSize = face["uv_size"]?.vec2(
                        "$path.$faceName.uv_size"
                    ) ?: defaultFaceUvSize(
                        faceName,
                        cubeSize
                    )

                    val uvRotation = face["uv_rotation"]
                        ?.intOrNull("$path.$faceName.uv_rotation")
                        ?: 0

                    require(uvRotation in setOf(0, 90, 180, 270)) {
                        "$path.$faceName.uv_rotation должен быть 0, 90, 180 или 270."
                    }

                    faces[faceName] = CubeFaceUv(
                        uv = uv,
                        uvSize = uvSize,
                        uvRotation = uvRotation
                    )
                }

                require(faces.isNotEmpty()) {
                    "$path не содержит UV-граней."
                }

                CubeUv(
                    boxUv = null,
                    faces = faces
                )
            }

            else -> throw IllegalArgumentException(
                "$path должен быть массивом или объектом."
            )
        }
    }

    private fun defaultFaceUvSize(
        faceName: String,
        cubeSize: Vec3
    ): Vec2 {
        return when (faceName) {
            "north", "south" ->
                Vec2(cubeSize.x, cubeSize.y)

            "east", "west" ->
                Vec2(cubeSize.z, cubeSize.y)

            "up", "down" ->
                Vec2(cubeSize.x, cubeSize.z)

            else -> throw IllegalArgumentException(
                "Неизвестная UV-грань '$faceName'."
            )
        }
    }

    private fun validateBoneHierarchy(
        geometryIdentifier: String,
        bones: List<Bone>
    ) {
        val names = bones.map { it.name }

        require(names.size == names.toSet().size) {
            "Геометрия '$geometryIdentifier' содержит повторяющиеся имена костей."
        }

        val nameSet = names.toSet()

        for (bone in bones) {
            val parent = bone.parent ?: continue

            require(parent in nameSet) {
                "Кость '${bone.name}' ссылается на отсутствующего родителя '$parent'."
            }

            require(parent != bone.name) {
                "Кость '${bone.name}' не может быть родителем самой себя."
            }
        }

        val parents = bones.associate { it.name to it.parent }

        for (bone in bones) {
            val visited = mutableSetOf<String>()
            var current: String? = bone.name

            while (current != null) {
                require(visited.add(current)) {
                    "Обнаружен цикл в иерархии костей: '$current'."
                }

                current = parents[current]
            }
        }
    }

    private fun validateName(
        value: String,
        label: String
    ) {
        require(value.isNotBlank()) {
            "$label не может быть пустым."
        }

        require(value.length <= MAX_NAME_LENGTH) {
            "$label слишком длинный."
        }
    }

    private fun JsonElement.asObject(path: String): JsonObject =
        this as? JsonObject
            ?: throw IllegalArgumentException(
                "$path должен быть JSON-объектом."
            )

    private fun JsonElement.asArray(path: String): JsonArray =
        this as? JsonArray
            ?: throw IllegalArgumentException(
                "$path должен быть JSON-массивом."
            )

    private fun JsonElement.vec2(path: String): Vec2 {
        val array = asArray(path)

        require(array.size == 2) {
            "$path должен содержать ровно 2 числа."
        }

        return Vec2(
            array[0].floatOrNull("$path[0]"),
            array[1].floatOrNull("$path[1]")
        )
    }

    private fun JsonElement.vec3(path: String): Vec3 {
        val array = asArray(path)

        require(array.size == 3) {
            "$path должен содержать ровно 3 числа."
        }

        return Vec3(
            array[0].floatOrNull("$path[0]"),
            array[1].floatOrNull("$path[1]"),
            array[2].floatOrNull("$path[2]")
        )
    }

    private fun JsonElement.stringOrNull(path: String): String {
        val primitive = this as? JsonPrimitive
            ?: throw IllegalArgumentException(
                "$path должен быть строкой."
            )

        require(primitive.isString) {
            "$path должен быть строкой."
        }

        return primitive.content
    }

    private fun JsonElement.intOrNull(path: String): Int {
        val primitive = this as? JsonPrimitive
            ?: throw IllegalArgumentException(
                "$path должен быть числом."
            )

        return primitive.content.toIntOrNull()
            ?: throw IllegalArgumentException(
                "$path должен быть целым числом."
            )
    }

    private fun JsonElement.floatOrNull(path: String): Float {
        val primitive = this as? JsonPrimitive
            ?: throw IllegalArgumentException(
                "$path должен быть числом."
            )

        val value = primitive.content.toFloatOrNull()
            ?: throw IllegalArgumentException(
                "$path должен быть числом."
            )

        require(value.isFinite()) {
            "$path не может быть NaN или Infinity."
        }

        require(kotlin.math.abs(value) <= MAX_COORDINATE_ABS) {
            "$path превышает допустимый диапазон."
        }

        return value
    }

    private fun JsonElement.booleanOrNull(path: String): Boolean {
        val primitive = this as? JsonPrimitive
            ?: throw IllegalArgumentException(
                "$path должен быть boolean."
            )

        return primitive.content.toBooleanStrictOrNull()
            ?: throw IllegalArgumentException(
                "$path должен быть true или false."
            )
    }
}