package net.foxmediax.app.npc

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

import net.foxmediax.app.npc.GeckoGeometryLoader.Geometry
import net.foxmediax.app.npc.GeckoGeometryLoader.Vec3

class GeckoGeometryEditorTest {

    @Test
    fun `updates only selected bone transform`() {
        val original = createGeometry()

        val updated = GeckoGeometryEditor.updateBoneTransform(
            geometry = original,
            boneName = "arm",
            pivot = Vec3(2f, 3f, 4f),
            rotation = Vec3(10f, 20f, 30f)
        )

        val originalArm = original.bones.first {
            it.name == "arm"
        }

        val updatedArm = updated.bones.first {
            it.name == "arm"
        }

        val updatedRoot = updated.bones.first {
            it.name == "root"
        }

        assertEquals(
            Vec3(2f, 3f, 4f),
            updatedArm.pivot
        )

        assertEquals(
            Vec3(10f, 20f, 30f),
            updatedArm.rotation
        )

        assertEquals(
            original.bones.first { it.name == "root" },
            updatedRoot
        )

        assertEquals(
            Vec3(1f, 2f, 3f),
            originalArm.pivot
        )

        assertNotEquals(original, updated)
    }

    @Test
    fun `zero bone rotation is normalized to null`() {
        val original = createGeometry()

        val updated = GeckoGeometryEditor.updateBoneTransform(
            geometry = original,
            boneName = "arm",
            pivot = Vec3(1f, 2f, 3f),
            rotation = Vec3.ZERO
        )

        val bone = updated.bones.first {
            it.name == "arm"
        }

        assertNull(bone.rotation)
    }

    @Test
    fun `restore returns original bone transform`() {
        val original = createGeometry()

        val modified = GeckoGeometryEditor.updateBoneTransform(
            geometry = original,
            boneName = "arm",
            pivot = Vec3(100f, 200f, 300f),
            rotation = Vec3(45f, 90f, 120f)
        )

        val restored = GeckoGeometryEditor.restoreBoneTransform(
            geometry = modified,
            originalGeometry = original,
            boneName = "arm"
        )

        val originalArm = original.bones.first {
            it.name == "arm"
        }

        val restoredArm = restored.bones.first {
            it.name == "arm"
        }

        assertEquals(originalArm.pivot, restoredArm.pivot)
        assertEquals(originalArm.rotation, restoredArm.rotation)
    }

    @Test
    fun `updates selected cube and preserves uv and mirror`() {
        val original = createGeometry()
        val originalCube = original.bones
            .first { it.name == "arm" }
            .cubes[0]

        val updated = GeckoGeometryEditor.updateCube(
            geometry = original,
            boneName = "arm",
            cubeIndex = 0,
            origin = Vec3(10f, 20f, 30f),
            size = Vec3(4f, 5f, 6f),
            pivot = Vec3(2f, 3f, 4f),
            rotation = Vec3(15f, 25f, 35f),
            inflate = 1.5f
        )

        val updatedBone = updated.bones.first {
            it.name == "arm"
        }

        val updatedCube = updatedBone.cubes[0]

        assertEquals(
            Vec3(10f, 20f, 30f),
            updatedCube.origin
        )

        assertEquals(
            Vec3(4f, 5f, 6f),
            updatedCube.size
        )

        assertEquals(
            Vec3(2f, 3f, 4f),
            updatedCube.pivot
        )

        assertEquals(
            Vec3(15f, 25f, 35f),
            updatedCube.rotation
        )

        assertEquals(1.5f, updatedCube.inflate)

        // UV и mirror не должны изменяться.
        assertEquals(originalCube.uv, updatedCube.uv)
        assertEquals(originalCube.mirror, updatedCube.mirror)

        // Исходный куб остаётся нетронутым.
        assertEquals(
            Vec3(2f, 0f, 0f),
            originalCube.origin
        )

        assertNotEquals(originalCube, updatedCube)
    }

    @Test
    fun `updates only requested cube`() {
        val original = createGeometry()

        val updated = GeckoGeometryEditor.updateCube(
            geometry = original,
            boneName = "arm",
            cubeIndex = 0,
            origin = Vec3(8f, 9f, 10f),
            size = Vec3(2f, 3f, 4f),
            pivot = null,
            rotation = null,
            inflate = null
        )

        val originalCubes = original.bones
            .first { it.name == "arm" }
            .cubes

        val updatedCubes = updated.bones
            .first { it.name == "arm" }
            .cubes

        assertEquals(
            originalCubes[1],
            updatedCubes[1]
        )

        assertEquals(
            originalCubes[1].origin,
            updatedCubes[1].origin
        )
    }

    @Test
    fun `zero cube rotation is normalized to null`() {
        val original = createGeometry()

        val updated = GeckoGeometryEditor.updateCube(
            geometry = original,
            boneName = "arm",
            cubeIndex = 0,
            origin = Vec3(2f, 0f, 0f),
            size = Vec3(1f, 3f, 1f),
            pivot = null,
            rotation = Vec3.ZERO,
            inflate = null
        )

        val cube = updated.bones
            .first { it.name == "arm" }
            .cubes[0]

        assertNull(cube.rotation)
    }

    @Test
    fun `restore returns original cube`() {
        val original = createGeometry()

        val modified = GeckoGeometryEditor.updateCube(
            geometry = original,
            boneName = "arm",
            cubeIndex = 0,
            origin = Vec3(100f, 200f, 300f),
            size = Vec3(10f, 20f, 30f),
            pivot = Vec3(5f, 5f, 5f),
            rotation = Vec3(90f, 90f, 90f),
            inflate = 3f
        )

        val restored = GeckoGeometryEditor.restoreCube(
            geometry = modified,
            originalGeometry = original,
            boneName = "arm",
            cubeIndex = 0
        )

        val originalCube = original.bones
            .first { it.name == "arm" }
            .cubes[0]

        val restoredCube = restored.bones
            .first { it.name == "arm" }
            .cubes[0]

        assertEquals(originalCube, restoredCube)
    }

    @Test
    fun `negative cube size is rejected`() {
        val geometry = createGeometry()

        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryEditor.updateCube(
                geometry = geometry,
                boneName = "arm",
                cubeIndex = 0,
                origin = Vec3.ZERO,
                size = Vec3(-1f, 2f, 3f),
                pivot = null,
                rotation = null,
                inflate = null
            )
        }
    }

    @Test
    fun `cube inflate outside allowed range is rejected`() {
        val geometry = createGeometry()

        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryEditor.updateCube(
                geometry = geometry,
                boneName = "arm",
                cubeIndex = 0,
                origin = Vec3.ZERO,
                size = Vec3(1f, 1f, 1f),
                pivot = null,
                rotation = null,
                inflate = 100f
            )
        }
    }

    @Test
    fun `unknown bone cannot be updated`() {
        val geometry = createGeometry()

        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryEditor.updateBoneTransform(
                geometry = geometry,
                boneName = "missing",
                pivot = Vec3.ZERO,
                rotation = null
            )
        }
    }

    @Test
    fun `unknown cube cannot be updated`() {
        val geometry = createGeometry()

        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryEditor.updateCube(
                geometry = geometry,
                boneName = "arm",
                cubeIndex = 100,
                origin = Vec3.ZERO,
                size = Vec3(1f, 1f, 1f),
                pivot = null,
                rotation = null,
                inflate = null
            )
        }
    }

    @Test
    fun `non finite coordinate is rejected`() {
        val geometry = createGeometry()

        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryEditor.updateBoneTransform(
                geometry = geometry,
                boneName = "arm",
                pivot = Vec3(Float.NaN, 0f, 0f),
                rotation = null
            )
        }
    }

    @Test
    fun `out of range coordinate is rejected`() {
        val geometry = createGeometry()

        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryEditor.updateBoneTransform(
                geometry = geometry,
                boneName = "arm",
                pivot = Vec3(2_000_000f, 0f, 0f),
                rotation = null
            )
        }
    }

    private fun createGeometry(): Geometry {
        val source = """
            {
              "minecraft:geometry": [
                {
                  "description": {
                    "identifier": "geometry.editor_test"
                  },
                  "bones": [
                    {
                      "name": "root",
                      "pivot": [0, 0, 0]
                    },
                    {
                      "name": "arm",
                      "parent": "root",
                      "pivot": [1, 2, 3],
                      "rotation": [5, 10, 15],
                      "mirror": true,
                      "cubes": [
                        {
                          "origin": [2, 0, 0],
                          "size": [1, 3, 1],
                          "uv": [0, 0]
                        },
                        {
                          "origin": [5, 0, 0],
                          "size": [2, 2, 2],
                          "uv": [8, 8]
                        }
                      ]
                    }
                  ]
                }
              ]
            }
        """.trimIndent()

        return GeckoGeometryLoader.parse(source)
            .geometries
            .single()
    }
}