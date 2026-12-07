
package net.foxmediax.app.npc

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame

import net.foxmediax.app.npc.GeckoGeometryLoader.Bone
import net.foxmediax.app.npc.GeckoGeometryLoader.Cube
import net.foxmediax.app.npc.GeckoGeometryLoader.CubeUv
import net.foxmediax.app.npc.GeckoGeometryLoader.Geometry
import net.foxmediax.app.npc.GeckoGeometryLoader.GeometryDescription
import net.foxmediax.app.npc.GeckoGeometryLoader.Vec2
import net.foxmediax.app.npc.GeckoGeometryLoader.Vec3

class GeckoGeometryBoneStructureEditorTest {

    @Test
    fun `adds root bone`() {
        val original = createGeometry()

        val updated = GeckoGeometryBoneStructureEditor.addBone(
            geometry = original,
            name = "helper"
        )

        assertEquals(
            listOf("root", "arm", "hand", "leg", "helper"),
            updated.bones.map { it.name }
        )

        val added = updated.bones.last()

        assertEquals(null, added.parent)
        assertEquals(Vec3.ZERO, added.pivot)
        assertEquals(emptyList(), added.cubes)
    }

    @Test
    fun `adds child bone under existing parent`() {
        val original = createGeometry()

        val updated = GeckoGeometryBoneStructureEditor.addBone(
            geometry = original,
            name = "finger",
            parentName = "hand",
            pivot = Vec3(1f, 2f, 3f)
        )

        val added = updated.bones.last()

        assertEquals("finger", added.name)
        assertEquals("hand", added.parent)
        assertEquals(
            Vec3(1f, 2f, 3f),
            added.pivot
        )
    }

    @Test
    fun `add bone preserves original geometry`() {
        val original = createGeometry()

        GeckoGeometryBoneStructureEditor.addBone(
            geometry = original,
            name = "helper"
        )

        assertEquals(4, original.bones.size)
        assertEquals(
            listOf("root", "arm", "hand", "leg"),
            original.bones.map { it.name }
        )
    }

    @Test
    fun `rejects duplicate bone name`() {
        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryBoneStructureEditor.addBone(
                geometry = createGeometry(),
                name = "arm"
            )
        }
    }

    @Test
    fun `rejects blank bone name`() {
        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryBoneStructureEditor.addBone(
                geometry = createGeometry(),
                name = "   "
            )
        }
    }

    @Test
    fun `rejects oversized bone name`() {
        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryBoneStructureEditor.addBone(
                geometry = createGeometry(),
                name = "a".repeat(257)
            )
        }
    }

    @Test
    fun `rejects unknown parent when adding bone`() {
        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryBoneStructureEditor.addBone(
                geometry = createGeometry(),
                name = "finger",
                parentName = "missing"
            )
        }
    }

    @Test
    fun `rejects invalid pivot when adding bone`() {
        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryBoneStructureEditor.addBone(
                geometry = createGeometry(),
                name = "helper",
                pivot = Vec3(
                    Float.NaN,
                    0f,
                    0f
                )
            )
        }
    }

    @Test
    fun `rejects bone count above maximum`() {
        val geometry = createGeometry(
            bones = List(GeckoGeometryLoader.MAX_BONES) { index ->
                Bone(
                    name = "bone_$index"
                )
            }
        )

        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryBoneStructureEditor.addBone(
                geometry = geometry,
                name = "extra"
            )
        }
    }

    @Test
    fun `renames bone and updates direct children`() {
        val original = createGeometry()

        val updated = GeckoGeometryBoneStructureEditor.renameBone(
            geometry = original,
            currentName = "arm",
            newName = "left_arm"
        )

        assertEquals(
            listOf("root", "left_arm", "hand", "leg"),
            updated.bones.map { it.name }
        )

        assertEquals(
            "left_arm",
            updated.bones.first { it.name == "hand" }.parent
        )

        assertEquals(
            "root",
            updated.bones.first { it.name == "leg" }.parent
        )
    }

    @Test
    fun `rename preserves bone data`() {
        val original = createGeometry()
        val originalArm = original.bones.first {
            it.name == "arm"
        }

        val updated = GeckoGeometryBoneStructureEditor.renameBone(
            geometry = original,
            currentName = "arm",
            newName = "left_arm"
        )

        val renamed = updated.bones.first {
            it.name == "left_arm"
        }

        assertEquals(originalArm.pivot, renamed.pivot)
        assertEquals(originalArm.rotation, renamed.rotation)
        assertEquals(originalArm.cubes, renamed.cubes)
        assertEquals(originalArm.mirror, renamed.mirror)
        assertEquals(originalArm.inflate, renamed.inflate)
        assertEquals(originalArm.reset, renamed.reset)
    }

    @Test
    fun `renaming a bone to the same name is a no op`() {
        val original = createGeometry()

        val updated = GeckoGeometryBoneStructureEditor.renameBone(
            geometry = original,
            currentName = "arm",
            newName = "arm"
        )

        assertSame(original, updated)
    }

    @Test
    fun `rejects renaming to existing bone name`() {
        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryBoneStructureEditor.renameBone(
                geometry = createGeometry(),
                currentName = "arm",
                newName = "leg"
            )
        }
    }

    @Test
    fun `rejects renaming unknown bone`() {
        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryBoneStructureEditor.renameBone(
                geometry = createGeometry(),
                currentName = "missing",
                newName = "renamed"
            )
        }
    }

    @Test
    fun `reparents bone to another branch`() {
        val original = createGeometry()

        val updated = GeckoGeometryBoneStructureEditor.reparentBone(
            geometry = original,
            boneName = "hand",
            parentName = "leg"
        )

        assertEquals(
            "leg",
            updated.bones.first { it.name == "hand" }.parent
        )

        assertEquals(
            "arm",
            original.bones.first { it.name == "hand" }.parent
        )
    }

    @Test
    fun `reparenting to null makes bone a root`() {
        val updated = GeckoGeometryBoneStructureEditor.reparentBone(
            geometry = createGeometry(),
            boneName = "arm",
            parentName = null
        )

        assertEquals(
            null,
            updated.bones.first { it.name == "arm" }.parent
        )
    }

    @Test
    fun `reparenting to the same parent is a no op`() {
        val original = createGeometry()

        val updated = GeckoGeometryBoneStructureEditor.reparentBone(
            geometry = original,
            boneName = "hand",
            parentName = "arm"
        )

        assertSame(original, updated)
    }

    @Test
    fun `rejects assigning bone as its own parent`() {
        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryBoneStructureEditor.reparentBone(
                geometry = createGeometry(),
                boneName = "arm",
                parentName = "arm"
            )
        }
    }

    @Test
    fun `rejects assigning descendant as parent`() {
        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryBoneStructureEditor.reparentBone(
                geometry = createGeometry(),
                boneName = "root",
                parentName = "hand"
            )
        }
    }

    @Test
    fun `rejects unknown parent when reparenting`() {
        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryBoneStructureEditor.reparentBone(
                geometry = createGeometry(),
                boneName = "hand",
                parentName = "missing"
            )
        }
    }

    @Test
    fun `rejects reparenting unknown bone`() {
        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryBoneStructureEditor.reparentBone(
                geometry = createGeometry(),
                boneName = "missing",
                parentName = "root"
            )
        }
    }

    @Test
    fun `removes empty leaf bone`() {
        val original = createGeometry()

        val updated = GeckoGeometryBoneStructureEditor.removeBone(
            geometry = original,
            boneName = "hand"
        )

        assertEquals(
            listOf("root", "arm", "leg"),
            updated.bones.map { it.name }
        )
    }

    @Test
    fun `rejects removing bone with children`() {
        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryBoneStructureEditor.removeBone(
                geometry = createGeometry(),
                boneName = "arm"
            )
        }
    }

    @Test
    fun `rejects removing bone with cubes`() {
        val original = createGeometry(
            bones = listOf(
                Bone(
                    name = "root",
                    cubes = listOf(createCube())
                )
            )
        )

        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryBoneStructureEditor.removeBone(
                geometry = original,
                boneName = "root"
            )
        }
    }

    @Test
    fun `rejects removing unknown bone`() {
        assertFailsWith<IllegalArgumentException> {
            GeckoGeometryBoneStructureEditor.removeBone(
                geometry = createGeometry(),
                boneName = "missing"
            )
        }
    }

    private fun createGeometry(
        bones: List<Bone> = listOf(
            Bone(
                name = "root"
            ),
            Bone(
                name = "arm",
                parent = "root",
                pivot = Vec3(1f, 2f, 3f),
                rotation = Vec3(5f, 10f, 15f),
                mirror = true,
                inflate = 0.25f
            ),
            Bone(
                name = "hand",
                parent = "arm",
                pivot = Vec3(4f, 5f, 6f)
            ),
            Bone(
                name = "leg",
                parent = "root"
            )
        )
    ): Geometry {
        return Geometry(
            description = GeometryDescription(
                identifier = "geometry.bone_structure_test",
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
