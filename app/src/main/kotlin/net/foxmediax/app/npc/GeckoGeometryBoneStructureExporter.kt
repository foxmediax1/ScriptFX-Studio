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
 * Экспорт структурных изменений иерархии костей GeckoLib.
 *
 * Поддерживает:
 * - добавление корневых костей;
 * - добавление дочерних костей;
 * - удаление пустых костей;
 * - переименование;
 * - изменение родителя;
 * - изменение порядка костей;
 * - совместное изменение структуры костей и кубов.
 *
 * Неизвестные поля существующих костей и кубов сохраняются.
 *
 * Для сопоставления переименованных костей применяется
 * внутреннее поле Bone.sourceName.
 */
object GeckoGeometryBoneStructureExporter {

    private const val MAX_FILE_SIZE =
        32L * 1024L * 1024L

    private const val MAX_NAME_LENGTH = 256

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        isLenient = false
    }

    /**
     * Сериализует изменения геометрии.
     *
     * В отличие от обычного экспортёра, этот метод
     * разрешает структурные изменения списка bones.
     *
     * Проверка исходной геометрии выполняется до любых
     * преобразований, чтобы не потерять внешние изменения.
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

        validateSourceSnapshot(
            sourceJson = sourceJson,
            originalGeometry = originalGeometry
        )

        val updatedBySourceName = validateBoneStructure(
            original = originalGeometry,
            updated = updatedGeometry
        )

        /*
         * Существующий экспортёр умеет безопасно обновлять
         * свойства костей и выполнять структурные операции
         * над кубами, но пока требует прежний список имён костей.
         *
         * Поэтому создаём промежуточную геометрию:
         * - сохраняем исходные имена существующих костей;
         * - переносим изменённые свойства;
         * - новые кости пока не включаем;
         * - удалённые кости временно сохраняем исходными.
         *
         * Ссылки на переименованных родителей переводим
         * обратно на их исходные имена.
         *
         * Ссылки на новые кости временно убираем.
         * Финальные ссылки будут записаны после сборки массива.
         */
        val updatedByCurrentName = updatedGeometry.bones.associateBy {
            it.name
        }

        val sourceNameByCurrentName = updatedGeometry.bones
            .mapNotNull { bone ->
                bone.sourceName?.let { sourceName ->
                    bone.name to sourceName
                }
            }
            .toMap()

        val bridgeBones = originalGeometry.bones.map { originalBone ->
            val updatedBone = updatedBySourceName[originalBone.name]
                ?: return@map originalBone

            val bridgeParent = updatedBone.parent?.let { parentName ->
                sourceNameByCurrentName[parentName]
            }

            updatedBone.copy(
                name = originalBone.name,
                parent = bridgeParent,
                sourceName = originalBone.name
            )
        }

        val bridgeGeometry = updatedGeometry.copy(
            bones = bridgeBones
        )

        /*
         * Этот этап:
         * - обновляет поля существующих костей;
         * - сохраняет неизвестные поля;
         * - выполняет экспорт кубов;
         * - проверяет исходный JSON;
         * - сохраняет остальные геометрии файла.
         */
        val baseJson = GeckoGeometryCubeStructureExporter.serialize(
            sourceJson = sourceJson,
            originalGeometry = originalGeometry,
            updatedGeometry = bridgeGeometry
        )

        /*
         * Теперь собираем настоящий массив bones:
         * - существующие объекты берём из baseJson;
         * - переименовываем только поле name;
         * - восстанавливаем актуальные parent;
         * - новые кости сериализуем из модели;
         * - удалённые кости не добавляем;
         * - порядок берём из updatedGeometry.bones.
         */
        val result = rebuildBoneArray(
            sourceJson = baseJson,
            updatedGeometry = updatedGeometry
        )

        verifyResult(
            sourceJson = result,
            updatedGeometry = updatedGeometry
        )

        return result
    }

    /**
     * Сохраняет геометрию с атомарной заменой исходного файла.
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

    /**
     * Проверяет, что исходная геометрия на диске
     * не изменилась после загрузки в редактор.
     */
    private fun validateSourceSnapshot(
        sourceJson: String,
        originalGeometry: Geometry
    ) {
        val sourceModel = try {
            GeckoGeometryLoader.parse(sourceJson)
        } catch (error: Exception) {
            throw IOException(
                "Исходная геометрия не проходит проверку: ${error.message}",
                error
            )
        }

        val matches = sourceModel.geometries.filter {
            it.description.identifier ==
                    originalGeometry.description.identifier
        }

        if (matches.size != 1) {
            throw IOException(
                "Не удалось однозначно определить исходную геометрию."
            )
        }

        if (matches.single() != originalGeometry) {
            throw IOException(
                "Геометрия изменилась на диске после загрузки. " +
                        "Перезагрузи модель перед сохранением."
            )
        }
    }

    /**
     * Проверяет идентичность костей и допустимость изменений.
     *
     * Возвращает:
     * исходное имя -> актуальная версия кости.
     */
    private fun validateBoneStructure(
        original: Geometry,
        updated: Geometry
    ): Map<String, Bone> {
        require(original.bones.size <= GeckoGeometryLoader.MAX_BONES) {
            "Исходная геометрия превышает максимальное количество костей."
        }

        require(updated.bones.size <= GeckoGeometryLoader.MAX_BONES) {
            "Изменённая геометрия превышает максимальное количество костей."
        }

        val originalNames = original.bones.map {
            it.name
        }

        require(originalNames.size == originalNames.toSet().size) {
            "Исходная геометрия содержит повторяющиеся имена костей."
        }

        val originalByName = original.bones.associateBy {
            it.name
        }

        /*
         * Каждая исходная кость обязана иметь sourceName,
         * совпадающий с её именем в исходном JSON.
         */
        original.bones.forEach { bone ->
            require(bone.sourceName == bone.name) {
                "У исходной кости '${bone.name}' отсутствует корректный sourceName. " +
                        "Перезагрузи модель."
            }
        }

        val updatedNames = updated.bones.map {
            it.name
        }

        require(updatedNames.size == updatedNames.toSet().size) {
            "Изменённая геометрия содержит повторяющиеся имена костей."
        }

        val updatedBySourceName = linkedMapOf<String, Bone>()

        updated.bones.forEach { bone ->
            validateName(bone.name)

            val sourceName = bone.sourceName

            if (sourceName == null) {
                /*
                 * Новая кость не может ссылаться на старые кубы.
                 * Все её кубы должны быть созданы в редакторе.
                 */
                require(bone.cubes.all { it.sourceIndex == null }) {
                    "Новая кость '${bone.name}' содержит кубы с исходными индексами."
                }
            } else {
                val originalBone = originalByName[sourceName]
                    ?: throw IllegalArgumentException(
                        "Кость '${bone.name}' ссылается на неизвестную исходную кость '$sourceName'."
                    )

                require(!updatedBySourceName.containsKey(sourceName)) {
                    "Исходная кость '$sourceName' используется несколько раз."
                }

                updatedBySourceName[sourceName] = bone

                validateCubeIdentity(
                    original = originalBone,
                    updated = bone
                )
            }
        }

        /*
         * Проверяем удалённые кости.
         *
         * Нельзя случайно удалить кость вместе с кубами.
         * Также нельзя оставить дочернюю кость со ссылкой
         * на удалённого родителя.
         */
        val removedNames = originalNames.toSet() -
                updatedBySourceName.keys

        removedNames.forEach { removedName ->
            val removedBone = originalByName.getValue(
                removedName
            )

            require(removedBone.cubes.isEmpty()) {
                "Нельзя удалить кость '$removedName': сначала перемести или удали её кубы."
            }

            require(updated.bones.none { it.parent == removedName }) {
                "Нельзя удалить кость '$removedName': на неё всё ещё ссылаются дочерние кости."
            }
        }

        require(updated.cubeCount <= GeckoGeometryLoader.MAX_CUBES) {
            "Геометрия превышает максимальное количество кубов."
        }

        validateCurrentHierarchy(updated)

        return updatedBySourceName
    }

    /**
     * Проверяет индексы исходных кубов одной кости.
     */
    private fun validateCubeIdentity(
        original: Bone,
        updated: Bone
    ) {
        val expectedIndexes = original.cubes.mapIndexed {
                index,
                cube ->
            require(cube.sourceIndex == index) {
                "Исходные индексы кубов кости '${original.name}' некорректны. " +
                        "Перезагрузи модель."
            }

            index
        }.toSet()

        val usedIndexes = mutableSetOf<Int>()

        updated.cubes.forEach { cube ->
            val sourceIndex = cube.sourceIndex
                ?: return@forEach

            require(sourceIndex in expectedIndexes) {
                "Кость '${updated.name}' содержит неизвестный индекс куба $sourceIndex."
            }

            require(usedIndexes.add(sourceIndex)) {
                "Исходный куб с индексом $sourceIndex используется несколько раз."
            }
        }
    }

    /**
     * Проверяет актуальные имена, ссылки родителей и циклы.
     */
    private fun validateCurrentHierarchy(
        geometry: Geometry
    ) {
        val bonesByName = geometry.bones.associateBy {
            it.name
        }

        for (bone in geometry.bones) {
            val parentName = bone.parent ?: continue

            require(parentName in bonesByName) {
                "Кость '${bone.name}' ссылается на отсутствующего родителя '$parentName'."
            }

            require(parentName != bone.name) {
                "Кость '${bone.name}' не может быть родителем самой себя."
            }
        }

        for (bone in geometry.bones) {
            val visited = mutableSetOf<String>()
            var currentName: String? = bone.name

            while (currentName != null) {
                require(visited.add(currentName)) {
                    "Обнаружен цикл в иерархии костей: '$currentName'."
                }

                currentName = bonesByName[currentName]?.parent
            }
        }
    }

    /**
     * Собирает финальный массив костей.
     *
     * Существующие JSON-объекты берутся из промежуточного
     * результата, чтобы сохранить неизвестные поля.
     */
    private fun rebuildBoneArray(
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

        val geometryArray = root[geometryKey]
            ?.jsonArray
            ?: throw IOException(
                "Массив геометрии недоступен."
            )

        val matchingIndices = geometryArray.indices.filter { index ->
            readIdentifier(geometryArray[index]) ==
                    updatedGeometry.description.identifier
        }

        if (matchingIndices.size != 1) {
            throw IOException(
                "Не удалось однозначно найти изменённую геометрию."
            )
        }

        val geometryIndex = matchingIndices.single()

        val rawGeometry = geometryArray[geometryIndex].jsonObject

        val rawBones = rawGeometry["bones"]
            ?.jsonArray
            ?: throw IOException(
                "Геометрия не содержит массива bones."
            )

        val sourceBonesByName = linkedMapOf<String, JsonObject>()

        rawBones.forEach { element ->
            val boneObject = try {
                element.jsonObject
            } catch (error: Exception) {
                throw IOException(
                    "Элемент массива bones не является объектом.",
                    error
                )
            }

            val name = boneObject["name"]
                ?.jsonPrimitive
                ?.content
                ?: throw IOException(
                    "У исходной кости отсутствует name."
                )

            if (sourceBonesByName.put(name, boneObject) != null) {
                throw IOException(
                    "В промежуточном JSON обнаружено повторное имя кости '$name'."
                )
            }
        }

        val patchedBones = updatedGeometry.bones.map { bone ->
            val sourceName = bone.sourceName

            if (sourceName == null) {
                createBoneJson(bone)
            } else {
                val sourceBone = sourceBonesByName[sourceName]
                    ?: throw IOException(
                        "Исходная кость '$sourceName' не найдена в JSON."
                    )

                patchExistingBone(
                    source = sourceBone,
                    updated = bone
                )
            }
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

        return result
    }

    /**
     * Изменяет только известные структурные свойства
     * существующей кости.
     *
     * Неизвестные поля остаются нетронутыми.
     */
    private fun patchExistingBone(
        source: JsonObject,
        updated: Bone
    ): JsonObject {
        return JsonObject(
            source.toMutableMap().apply {
                put(
                    "name",
                    JsonPrimitive(updated.name)
                )

                if (updated.parent == null) {
                    remove("parent")
                } else {
                    put(
                        "parent",
                        JsonPrimitive(updated.parent)
                    )
                }
            }
        )
    }

    /**
     * Создаёт JSON новой кости.
     *
     * У новой кости нет неизвестных исходных полей,
     * поэтому объект формируется из текущей модели.
     */
    private fun createBoneJson(
        bone: Bone
    ): JsonObject {
        require(bone.sourceName == null) {
            "Новая кость не должна содержать sourceName."
        }

        val result = linkedMapOf<String, JsonElement>()

        result["name"] = JsonPrimitive(bone.name)
        result["pivot"] = vec3Value(bone.pivot)

        bone.parent?.let {
            result["parent"] = JsonPrimitive(it)
        }

        bone.rotation?.let {
            result["rotation"] = vec3Value(it)
        }

        if (bone.reset) {
            result["reset"] = JsonPrimitive(true)
        }

        if (bone.mirror) {
            result["mirror"] = JsonPrimitive(true)
        }

        if (bone.inflate != 0f) {
            result["inflate"] = floatValue(bone.inflate)
        }

        if (bone.cubes.isNotEmpty()) {
            result["cubes"] = JsonArray(
                bone.cubes.map { cube ->
                    createCubeJson(
                        cube = cube,
                        bone = bone
                    )
                }
            )
        }

        return JsonObject(result)
    }

    /**
     * Создаёт JSON нового куба новой кости.
     */
    private fun createCubeJson(
        cube: Cube,
        bone: Bone
    ): JsonObject {
        require(cube.sourceIndex == null) {
            "Новый куб не должен иметь исходный sourceIndex."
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

        if (cube.mirror != bone.mirror) {
            result["mirror"] = JsonPrimitive(cube.mirror)
        }

        return JsonObject(result)
    }

    /**
     * Сериализует Box UV или Per-face UV.
     */
    private fun uvValue(
        uv: CubeUv
    ): JsonElement {
        if (uv.boxUv != null) {
            require(uv.faces.isEmpty()) {
                "UV не может одновременно содержать Box UV и Per-face UV."
            }

            return vec2Value(uv.boxUv)
        }

        require(uv.faces.isNotEmpty()) {
            "UV нового куба не может быть пустым."
        }

        val result = linkedMapOf<String, JsonElement>()

        for ((faceName, face) in uv.faces) {
            val faceJson = linkedMapOf<String, JsonElement>()

            faceJson["uv"] = vec2Value(face.uv)
            faceJson["uv_size"] = vec2Value(face.uvSize)

            if (face.uvRotation != 0) {
                faceJson["uv_rotation"] = JsonPrimitive(
                    face.uvRotation
                )
            }

            result[faceName] = JsonObject(faceJson)
        }

        return JsonObject(result)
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

    /**
     * Проверяет семантическое равенство загруженного результата
     * и изменённой модели.
     *
     * sourceName, sourceIndex и sourceMirror являются временной
     * внутренней информацией редактора и не влияют на геометрию.
     */
    private fun verifyResult(
        sourceJson: String,
        updatedGeometry: Geometry
    ) {
        val model = try {
            GeckoGeometryLoader.parse(sourceJson)
        } catch (error: Exception) {
            throw IOException(
                "Результирующая геометрия не прошла проверку: ${error.message}",
                error
            )
        }

        val matches = model.geometries.filter {
            it.description.identifier ==
                    updatedGeometry.description.identifier
        }

        if (matches.size != 1) {
            throw IOException(
                "После экспорта не удалось однозначно найти геометрию."
            )
        }

        fun normalize(geometry: Geometry): Geometry {
            return geometry.copy(
                bones = geometry.bones.map { bone ->
                    bone.copy(
                        sourceName = null,
                        cubes = bone.cubes.map { cube ->
                            cube.copy(
                                sourceIndex = null,
                                sourceMirror = null
                            )
                        }
                    )
                }
            )
        }

        val loaded = matches.single()

        require(normalize(loaded) == normalize(updatedGeometry)) {
            "Результирующая геометрия не совпадает с изменённой моделью."
        }
    }

    private fun validateName(
        name: String
    ) {
        require(name.isNotBlank()) {
            "Имя кости не может быть пустым."
        }

        require(name.length <= MAX_NAME_LENGTH) {
            "Имя кости превышает допустимую длину $MAX_NAME_LENGTH символов."
        }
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