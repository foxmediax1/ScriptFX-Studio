package net.foxmediax.app.npc

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import net.foxmediax.app.npc.GeckoGeometryLoader.Bone
import net.foxmediax.app.npc.GeckoGeometryLoader.Cube
import net.foxmediax.app.npc.GeckoGeometryLoader.CubeUv
import net.foxmediax.app.npc.GeckoGeometryLoader.Geometry
import net.foxmediax.app.npc.GeckoGeometryLoader.Vec2
import net.foxmediax.app.npc.GeckoGeometryLoader.Vec3
import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption
import java.util.UUID

/**
 * Экспортёр структурных изменений массива cubes.
 *
 * Поддерживает:
 * - добавление новых кубов;
 * - удаление любых кубов;
 * - дублирование кубов;
 * - изменение порядка существующих кубов;
 * - одновременное изменение параметров существующих кубов.
 *
 * Неизвестные поля существующих JSON-кубов сохраняются.
 */
object GeckoGeometryCubeStructureExporter {

    private const val MAX_FILE_SIZE =
        32L * 1024L * 1024L

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        isLenient = false
    }

    /**
     * Сериализует структурные изменения геометрии.
     *
     * originalGeometry обязательно должна быть получена
     * из исходного JSON через GeckoGeometryLoader.
     */
    fun serialize(
        sourceJson: String,
        originalGeometry: Geometry,
        updatedGeometry: Geometry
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

        validateBoneStructure(
            originalGeometry,
            updatedGeometry
        )

        validateCubeIdentity(
            originalGeometry,
            updatedGeometry
        )

        if (!hasStructuralChanges(originalGeometry, updatedGeometry)) {
            return GeckoGeometryExporter.serialize(
                sourceJson = sourceJson,
                originalGeometry = originalGeometry,
                updatedGeometry = updatedGeometry
            )
        }

        /*
         * Создаём промежуточную геометрию.
         *
         * Она сохраняет исходное количество кубов и исходный
         * порядок sourceIndex. Удалённые кубы временно остаются
         * без изменений, чтобы обычный экспортёр мог безопасно
         * применить изменения параметров остальных объектов.
         */
        val updatedByName = updatedGeometry.bones.associateBy {
            it.name
        }

        val bridgeBones = originalGeometry.bones.map { originalBone ->
            val updatedBone = updatedByName.getValue(
                originalBone.name
            )

            val updatedBySourceIndex = updatedBone.cubes
                .filter { it.sourceIndex != null }
                .associateBy { it.sourceIndex!! }

            val bridgeCubes = originalBone.cubes.map { originalCube ->
                val sourceIndex = originalCube.sourceIndex
                    ?: throw IllegalArgumentException(
                        "У исходного куба отсутствует sourceIndex."
                    )

                updatedBySourceIndex[sourceIndex]
                    ?: originalCube
            }

            updatedBone.copy(
                cubes = bridgeCubes
            )
        }

        val bridgeGeometry = updatedGeometry.copy(
            bones = bridgeBones
        )

        /*
         * Существующий экспортёр обновляет параметры
         * сохранённых кубов, не затрагивая дополнительные поля.
         */
        val baseJson = GeckoGeometryExporter.serialize(
            sourceJson = sourceJson,
            originalGeometry = originalGeometry,
            updatedGeometry = bridgeGeometry
        )

        /*
         * Теперь заменяем только массивы cubes,
         * используя sourceIndex для восстановления нужного порядка.
         */
        return rebuildCubeArrays(
            sourceJson = baseJson,
            updatedGeometry = updatedGeometry
        )
    }

    /**
     * Сохраняет результат на диск с атомарной заменой.
     */
    fun save(
        sourceFile: File,
        originalGeometry: Geometry,
        updatedGeometry: Geometry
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

    private fun validateBoneStructure(
        original: Geometry,
        updated: Geometry
    ) {
        require(original.bones.size == updated.bones.size) {
            "Добавление и удаление костей пока не поддерживается."
        }

        val originalNames = original.bones.map {
            it.name
        }

        val updatedNames = updated.bones.map {
            it.name
        }

        require(originalNames.toSet().size == originalNames.size) {
            "Исходная геометрия содержит повторяющиеся имена костей."
        }

        require(updatedNames.toSet().size == updatedNames.size) {
            "Изменённая геометрия содержит повторяющиеся имена костей."
        }

        require(originalNames.toSet() == updatedNames.toSet()) {
            "Добавление, удаление или переименование костей пока не поддерживается."
        }
    }

    /**
     * Проверяет происхождение каждого существующего куба.
     *
     * Удалённые индексы допустимы.
     * Повторное использование одного sourceIndex запрещено.
     * sourceIndex, отсутствующий в исходной геометрии, запрещён.
     */
    private fun validateCubeIdentity(
        original: Geometry,
        updated: Geometry
    ) {
        require(updated.cubeCount <= GeckoGeometryLoader.MAX_CUBES) {
            "Геометрия превышает максимальное количество кубов."
        }

        val originalByName = original.bones.associateBy {
            it.name
        }

        val updatedByName = updated.bones.associateBy {
            it.name
        }

        for ((boneName, originalBone) in originalByName) {
            val updatedBone = updatedByName.getValue(boneName)

            val expectedIndexes = originalBone.cubes.mapIndexed {
                    index,
                    cube ->
                require(cube.sourceIndex != null) {
                    "У исходного куба '$boneName[$index]' отсутствует sourceIndex. Перезагрузи модель."
                }

                cube.sourceIndex
            }

            require(expectedIndexes == originalBone.cubes.indices.toList()) {
                "Исходные индексы кубов кости '$boneName' некорректны."
            }

            val usedIndexes = mutableSetOf<Int>()

            updatedBone.cubes.forEach { cube ->
                val sourceIndex = cube.sourceIndex ?: return@forEach

                require(sourceIndex in expectedIndexes) {
                    "Куб кости '$boneName' ссылается на неизвестный исходный индекс $sourceIndex."
                }

                require(usedIndexes.add(sourceIndex)) {
                    "Исходный куб кости '$boneName' используется несколько раз."
                }
            }
        }
    }

    private fun hasStructuralChanges(
        original: Geometry,
        updated: Geometry
    ): Boolean {
        val updatedByName = updated.bones.associateBy {
            it.name
        }

        return original.bones.any { originalBone ->
            val updatedBone = updatedByName.getValue(
                originalBone.name
            )

            originalBone.cubes.map {
                it.sourceIndex
            } != updatedBone.cubes.map {
                it.sourceIndex
            }
        }
    }

    private fun rebuildCubeArrays(
        sourceJson: String,
        updatedGeometry: Geometry
    ): String {
        val root = try {
            json.parseToJsonElement(sourceJson).jsonObject
        } catch (error: Exception) {
            throw IOException(
                "Не удалось разобрать промежуточный JSON: ${error.message}",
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

        val geometryArray = root[geometryKey]?.jsonArray
            ?: throw IOException(
                "Массив геометрии недоступен."
            )

        val matchingIndices = geometryArray.indices.filter { index ->
            readIdentifier(geometryArray[index]) ==
                    updatedGeometry.description.identifier
        }

        if (matchingIndices.size != 1) {
            throw IOException(
                "Не удалось однозначно определить геометрию для записи."
            )
        }

        val geometryIndex = matchingIndices.single()

        val rawGeometry = geometryArray[geometryIndex].jsonObject

        val rawBones = rawGeometry["bones"]?.jsonArray
            ?: throw IOException(
                "Геометрия не содержит массива bones."
            )

        if (rawBones.size != updatedGeometry.bones.size) {
            throw IOException(
                "Количество костей в JSON не совпадает."
            )
        }

        val updatedByName = updatedGeometry.bones.associateBy {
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

            val updatedBone = updatedByName[name]
                ?: throw IOException(
                    "Изменённая кость '$name' не найдена."
                )

            val rawCubes = rawBone["cubes"]
                ?.jsonArray
                ?: JsonArray(emptyList())

            val updatedCubes = updatedBone.cubes.map { cube ->
                val sourceIndex = cube.sourceIndex

                if (sourceIndex == null) {
                    createCubeJson(
                        cube = cube,
                        bone = updatedBone
                    )
                } else {
                    rawCubes.getOrNull(sourceIndex)
                        ?: throw IOException(
                            "Исходный куб '$name[$sourceIndex]' не найден в JSON."
                        )
                }
            }

            JsonObject(
                rawBone.toMutableMap().apply {
                    put(
                        "cubes",
                        JsonArray(updatedCubes)
                    )
                }
            )
        }

        val patchedGeometry = JsonObject(
            rawGeometry.toMutableMap().apply {
                put(
                    "bones",
                    JsonArray(patchedBones)
                )
            }
        )

        val updatedGeometries = geometryArray.toMutableList()
        updatedGeometries[geometryIndex] = patchedGeometry

        val updatedRoot = JsonObject(
            root.toMutableMap().apply {
                put(
                    geometryKey,
                    JsonArray(updatedGeometries)
                )
            }
        )

        val result = json.encodeToString(
            JsonElement.serializer(),
            updatedRoot
        )

        require(
            result.toByteArray(Charsets.UTF_8).size <= MAX_FILE_SIZE
        ) {
            "Результирующий JSON превышает лимит 32 MB."
        }

        /*
         * Дополнительно проверяем, что полученный JSON
         * полностью проходит загрузчик GeckoLib.
         */
        val verified = try {
            GeckoGeometryLoader.parse(result)
        } catch (error: Exception) {
            throw IOException(
                "Результирующая геометрия не прошла проверку: ${error.message}",
                error
            )
        }

        require(
            verified.geometries.any {
                it.description.identifier ==
                        updatedGeometry.description.identifier
            }
        ) {
            "После экспорта целевая геометрия не найдена."
        }

        return result
    }

    /**
     * Создаёт JSON нового куба.
     *
     * Новые кубы не имеют неизвестных исходных полей,
     * поэтому их JSON формируется из текущей модели.
     */
    private fun createCubeJson(
        cube: Cube,
        bone: Bone
    ): JsonObject {
        require(cube.sourceIndex == null) {
            "Новый куб не должен иметь исходный индекс."
        }

        val result = linkedMapOf<String, JsonElement>()

        result["origin"] = vec3Value(cube.origin)
        result["size"] = vec3Value(cube.size)
        result["uv"] = uvValue(cube.uv)

        cube.pivot?.let {
            result["pivot"] = vec3Value(it)
        }

        cube.rotation?.let {
            result["rotation"] = vec3Value(it)
        }

        cube.inflate?.let {
            result["inflate"] = floatValue(it)
        }

        /*
         * Если mirror совпадает с наследуемым mirror кости,
         * собственное поле mirror не создаётся.
         */
        if (cube.mirror != bone.mirror) {
            result["mirror"] = JsonPrimitive(cube.mirror)
        }

        return JsonObject(result)
    }

    private fun uvValue(
        uv: CubeUv
    ): JsonElement {
        if (uv.boxUv != null) {
            require(uv.faces.isEmpty()) {
                "UV не может одновременно содержать box UV и UV отдельных граней."
            }

            return vec2Value(uv.boxUv)
        }

        require(uv.faces.isNotEmpty()) {
            "UV нового куба не может быть пустым."
        }

        val faces = linkedMapOf<String, JsonElement>()

        for ((faceName, face) in uv.faces) {
            val faceJson = linkedMapOf<String, JsonElement>()

            faceJson["uv"] = vec2Value(face.uv)
            faceJson["uv_size"] = vec2Value(face.uvSize)

            if (face.uvRotation != 0) {
                faceJson["uv_rotation"] = JsonPrimitive(
                    face.uvRotation
                )
            }

            faces[faceName] = JsonObject(faceJson)
        }

        return JsonObject(faces)
    }

    private fun vec2Value(
        value: Vec2
    ): JsonElement {
        return JsonArray(
            listOf(
                floatValue(value.x),
                floatValue(value.y)
            )
        )
    }

    private fun vec3Value(
        value: Vec3
    ): JsonElement {
        return JsonArray(
            listOf(
                floatValue(value.x),
                floatValue(value.y),
                floatValue(value.z)
            )
        )
    }

    private fun floatValue(
        value: Float
    ): JsonPrimitive {
        require(value.isFinite()) {
            "JSON не может содержать NaN или Infinity."
        }

        return JsonPrimitive(value)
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
}