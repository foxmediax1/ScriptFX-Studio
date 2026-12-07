
package net.foxmediax.app.npc

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import net.foxmediax.app.npc.GeckoGeometryLoader.Bone
import net.foxmediax.app.npc.GeckoGeometryLoader.Vec3

class GeckoBoneTreeBuilderTest {

    private fun bone(
        name: String,
        parent: String? = null
    ) = Bone(
        name = name,
        parent = parent,
        pivot = Vec3.ZERO
    )

    @Test
    fun `flatten preserves hierarchy and source order`() {
        val bones = listOf(
            bone("arm", "body"),
            bone("body"),
            bone("hand", "arm"),
            bone("leg", "body"),
            bone("second_root")
        )

        val result = GeckoBoneTreeBuilder.flatten(bones)

        assertEquals(
            listOf(
                "body",
                "arm",
                "hand",
                "leg",
                "second_root"
            ),
            result.map { it.bone.name }
        )

        assertEquals(
            listOf(0, 1, 2, 1, 0),
            result.map { it.depth }
        )
    }

    @Test
    fun `collapsed branch hides only its descendants`() {
        val bones = listOf(
            bone("root"),
            bone("body", "root"),
            bone("head", "body"),
            bone("left_arm", "body"),
            bone("other_root")
        )

        val result = GeckoBoneTreeBuilder.flatten(
            bones = bones,
            collapsedBoneNames = setOf("body")
        )

        assertEquals(
            listOf(
                "root",
                "body",
                "other_root"
            ),
            result.map { it.bone.name }
        )
    }

    @Test
    fun `bone with unknown parent is displayed as root`() {
        val bones = listOf(
            bone("orphan", "missing_parent"),
            bone("root")
        )

        val result = GeckoBoneTreeBuilder.flatten(bones)

        assertEquals(
            listOf("orphan", "root"),
            result.map { it.bone.name }
        )

        assertTrue(result.all { it.depth == 0 })
    }

    @Test
    fun `cyclic hierarchy does not cause infinite traversal`() {
        val bones = listOf(
            bone("first", "second"),
            bone("second", "first")
        )

        val result = GeckoBoneTreeBuilder.flatten(bones)

        assertEquals(2, result.size)
        assertEquals(
            setOf("first", "second"),
            result.map { it.bone.name }.toSet()
        )
    }

    @Test
    fun `descendant check follows parent chain`() {
        val bones = listOf(
            bone("root"),
            bone("body", "root"),
            bone("arm", "body"),
            bone("hand", "arm"),
            bone("other_root")
        )

        assertTrue(
            GeckoBoneTreeBuilder.isDescendant(
                candidateName = "hand",
                ancestorName = "body",
                bones = bones
            )
        )

        assertFalse(
            GeckoBoneTreeBuilder.isDescendant(
                candidateName = "other_root",
                ancestorName = "body",
                bones = bones
            )
        )

        assertFalse(
            GeckoBoneTreeBuilder.isDescendant(
                candidateName = "body",
                ancestorName = "body",
                bones = bones
            )
        )
    }
}
