package net.foxmediax.app.npc

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import net.foxmediax.app.npc.GeckoGeometryLoader.Bone
import net.foxmediax.app.npc.GeckoGeometryLoader.Cube
import net.foxmediax.app.npc.GeckoGeometryLoader.CubeUv
import net.foxmediax.app.npc.GeckoGeometryLoader.Geometry
import net.foxmediax.app.npc.GeckoGeometryLoader.GeometryDescription
import net.foxmediax.app.npc.GeckoGeometryLoader.Vec2
import net.foxmediax.app.npc.GeckoGeometryLoader.Vec3

class GeckoGeometryEmptyBranchEditorTest {

    @Test
    fun `removes selected branch and all descendants`() {
        val original = createGeometry()

        val updated = GeckoGeometryEmptyBranchEditor.removeEmptyBranch(
            geometry = original,
            rootBoneName = "arm"
        )

        assertEquals(
            listOf("root", "leg"),
            updated.bones.map { it.name }
        )

        assertEquals(
            listOf("root", "arm", "hand", "finger", "leg"),
            original.bones.map { it.name }
        )
    }

    @Test
    fun `preserves sibling branch and its hierarchy`() {
        val original = createGeometry()

        val updated = GeckoGeometryEmptyBranchEditor.removeEmptyBranch(
            geometry = original,
            rootBoneName = "arm"
        )

        val leg = updated.bones.first {
            it.name == "leg"
        }

        assertEquals("root", leg.parent)

        assertEquals(
            Vec3(4f, 5f, 6f),
            leg.pivot
        )
    }

    @Test
    fun `returns branch names in original bone order`() {
        val original = createGeometry()

        val names = GeckoGeometryEmptyBranchEditor.branchBoneNames(
            bones = original.bones,
            rootBoneName = "arm"
        )

        assertEquals(
            listOf("arm", "hand", "finger"),
            names
        )
    }

    @Test
    fun `allows removing empty leaf branch`() {
        val original = createGeometry()

        assertTrue(
            GeckoGeometryEmptyBranchEditor.canRemoveEmptyBranch(
                bones = original.bones,
                rootBoneName = "finger"
            )
        )
    }

    @Test
    fun `allows removing empty branch with descendants`() {
        val original = createGeometry()

        assertTrue(
            GeckoGeometryEmptyBranchEditor.canRemoveEmptyBranch(
                bones = original.bones,
                rootBoneName = "arm"
            )
        )
    }

    @Test
    fun `rejects branch if descendant contains cubes`() {
        val original = createGeometry(
            bones = listOf(
                Bone(name = "root"),
                Bone(
                    name = "arm",
                    parent = "root"
                ),
                Bone(
                    name = "hand",
                    parent = "arm",
                    cubes = listOf(createCube())
                ),
                Bone(
                    name = "leg",
                    parent = "root"
                )
            )
        )

        assertFalse(
            GeckoGeometryEmptyBranchEditor.canRemoveEmptyBranch(
                bones = original.bones,
                rootBoneName = "arm"
            )
        )

        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryEmptyBranchEditor.removeEmptyBranch(
                geometry = original,
                rootBoneName = "arm"
            )
        }
    }

    @Test
    fun `rejects branch if selected bone contains cubes`() {
        val original = createGeometry(
            bones = listOf(
                Bone(
                    name = "root",
                    cubes = listOf(createCube())
                ),
                Bone(
                    name = "arm",
                    parent = "root"
                ),
                Bone(name = "leg")
            )
        )

        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryEmptyBranchEditor.removeEmptyBranch(
                geometry = original,
                rootBoneName = "root"
            )
        }
    }

    @Test
    fun `rejects removing the last remaining branch`() {
        val original = createGeometry(
            bones = listOf(
                Bone(name = "root"),
                Bone(
                    name = "arm",
                    parent = "root"
                )
            )
        )

        assertFalse(
            GeckoGeometryEmptyBranchEditor.canRemoveEmptyBranch(
                bones = original.bones,
                rootBoneName = "root"
            )
        )

        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryEmptyBranchEditor.removeEmptyBranch(
                geometry = original,
                rootBoneName = "root"
            )
        }
    }

    @Test
    fun `rejects unknown root bone`() {
        val original = createGeometry()

        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryEmptyBranchEditor.removeEmptyBranch(
                geometry = original,
                rootBoneName = "missing"
            )
        }
    }

    @Test
    fun `rejects invalid hierarchy with missing parent`() {
        val original = createGeometry(
            bones = listOf(
                Bone(
                    name = "arm",
                    parent = "missing"
                ),
                Bone(name = "root")
            )
        )

        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryEmptyBranchEditor.removeEmptyBranch(
                geometry = original,
                rootBoneName = "arm"
            )
        }
    }

    @Test
    fun `rejects cyclic hierarchy`() {
        val original = createGeometry(
            bones = listOf(
                Bone(
                    name = "root",
                    parent = "arm"
                ),
                Bone(
                    name = "arm",
                    parent = "root"
                ),
                Bone(name = "leg")
            )
        )

        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryEmptyBranchEditor.removeEmptyBranch(
                geometry = original,
                rootBoneName = "root"
            )
        }
    }

    @Test
    fun `does not mutate original geometry`() {
        val original = createGeometry()
        val originalBones = original.bones

        GeckoGeometryEmptyBranchEditor.removeEmptyBranch(
            geometry = original,
            rootBoneName = "arm"
        )

        assertEquals(
            originalBones,
            original.bones
        )
    }

    private fun createGeometry(
        bones: List<Bone> = listOf(
            Bone(name = "root"),
            Bone(
                name = "arm",
                parent = "root",
                pivot = Vec3(1f, 2f, 3f)
            ),
            Bone(
                name = "hand",
                parent = "arm",
                pivot = Vec3(2f, 3f, 4f)
            ),
            Bone(
                name = "finger",
                parent = "hand",
                pivot = Vec3(3f, 4f, 5f)
            ),
            Bone(
                name = "leg",
                parent = "root",
                pivot = Vec3(4f, 5f, 6f)
            )
        )
    ): Geometry {
        return Geometry(
            description = GeometryDescription(
                identifier = "geometry.empty_branch_test",
                textureWidth = 64,
                textureHeight = 64
            ),
            bones = bones
        )
    }

    private fun createCube(): Cube {
        return Cube(
            origin = Vec3.ZERO,
            size = Vec3(1f, 1f, 1f),
            uv = CubeUv(
                boxUv = Vec2(0f, 0f)
            )
        )
    }
}

@Test
fun `exports deletion of an empty branch with descendants`() {
    val sourceJson = """
        {
          "format_version": "1.12.0",
          "minecraft:geometry": [
            {
              "description": {
                "identifier": "geometry.empty_branch_export_test",
                "texture_width": 64,
                "texture_height": 64
              },
              "bones": [
                {
                  "name": "root",
                  "pivot": [0, 0, 0]
                },
                {
                  "name": "arm",
                  "parent": "root",
                  "pivot": [1, 0, 0]
                },
                {
                  "name": "hand",
                  "parent": "arm",
                  "pivot": [2, 0, 0]
                },
                {
                  "name": "finger",
                  "parent": "hand",
                  "pivot": [3, 0, 0]
                },
                {
                  "name": "leg",
                  "parent": "root",
                  "pivot": [0, 1, 0]
                }
              ]
            }
          ]
        }
    """.trimIndent()

    val original = GeckoGeometryLoader.parse(sourceJson)
        .geometries
        .single()

    val updated = GeckoGeometryEmptyBranchEditor.removeEmptyBranch(
        geometry = original,
        rootBoneName = "arm"
    )

    val exported = GeckoGeometryBoneStructureExporter.serialize(
        sourceJson = sourceJson,
        originalGeometry = original,
        updatedGeometry = updated
    )

    val reloaded = GeckoGeometryLoader.parse(exported)
        .geometries
        .single()

    assertEquals(
        listOf("root", "leg"),
        reloaded.bones.map { it.name }
    )

    assertEquals(
        "root",
        reloaded.bones.first { it.name == "leg" }.parent
    )
}