package net.foxmediax.app.npc

import net.foxmediax.app.npc.GeckoGeometryLoader.Vec3
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Проекция мировых Pivot костей на экранные координаты viewport.
 *
 * При наличии кубов использует их границы — так маркеры
 * совпадают с текущей камерой и масштабом модели.
 *
 * Если кубов нет, рамка рассчитывается по Pivot костей.
 */
object NpcBonePivotViewportProjection {

    data class ProjectedPivot(
        val boneName: String,
        val x: Float,
        val y: Float,
        val depth: Float
    )

    fun project(
        bones: List<GeckoBonePivotTransform.TransformedBone>,
        cubeVertices: List<Vec3>,
        viewportWidth: Float,
        viewportHeight: Float,
        yaw: Float,
        pitch: Float,
        zoom: Float
    ): List<ProjectedPivot> {
        if (
            bones.isEmpty() ||
            viewportWidth <= 0f ||
            viewportHeight <= 0f ||
            !viewportWidth.isFinite() ||
            !viewportHeight.isFinite() ||
            !yaw.isFinite() ||
            !pitch.isFinite() ||
            !zoom.isFinite() ||
            zoom <= 0f
        ) {
            return emptyList()
        }

        val framePoints = if (cubeVertices.isNotEmpty()) {
            cubeVertices
        } else {
            bones.map { it.pivot }
        }

        if (framePoints.isEmpty() || framePoints.any { !it.isFinite() }) {
            return emptyList()
        }

        val minX = framePoints.minOf { it.x }
        val minY = framePoints.minOf { it.y }
        val minZ = framePoints.minOf { it.z }

        val maxX = framePoints.maxOf { it.x }
        val maxY = framePoints.maxOf { it.y }
        val maxZ = framePoints.maxOf { it.z }

        val centerX = (minX + maxX) * 0.5f
        val centerY = (minY + maxY) * 0.5f
        val centerZ = (minZ + maxZ) * 0.5f

        val extent = max(
            maxX - minX,
            max(
                maxY - minY,
                maxZ - minZ
            )
        ).coerceAtLeast(1f)

        val scale = min(
            viewportWidth,
            viewportHeight
        ) * 0.62f / extent * zoom

        val cameraDistance = extent * 4.5f

        val yawRadians = Math.toRadians(
            yaw.toDouble()
        ).toFloat()

        val pitchRadians = Math.toRadians(
            pitch.toDouble()
        ).toFloat()

        return bones.map { bone ->
            projectPoint(
                boneName = bone.boneName,
                point = bone.pivot,
                centerX = centerX,
                centerY = centerY,
                centerZ = centerZ,
                yaw = yawRadians,
                pitch = pitchRadians,
                scale = scale,
                cameraDistance = cameraDistance,
                screenCenterX = viewportWidth * 0.5f,
                screenCenterY = viewportHeight * 0.56f
            )
        }
    }

    private fun projectPoint(
        boneName: String,
        point: Vec3,
        centerX: Float,
        centerY: Float,
        centerZ: Float,
        yaw: Float,
        pitch: Float,
        scale: Float,
        cameraDistance: Float,
        screenCenterX: Float,
        screenCenterY: Float
    ): ProjectedPivot {
        val x = point.x - centerX
        val y = point.y - centerY
        val z = point.z - centerZ

        val yawX = x * cos(yaw) - z * sin(yaw)
        val yawZ = x * sin(yaw) + z * cos(yaw)

        val pitchY = y * cos(pitch) - yawZ * sin(pitch)
        val pitchZ = y * sin(pitch) + yawZ * cos(pitch)

        val denominator = (
                cameraDistance - pitchZ
                ).coerceAtLeast(cameraDistance * 0.25f)

        val perspective = cameraDistance / denominator

        return ProjectedPivot(
            boneName = boneName,
            x = screenCenterX + yawX * scale * perspective,
            y = screenCenterY - pitchY * scale * perspective,
            depth = pitchZ
        )
    }

    private fun Vec3.isFinite(): Boolean {
        return x.isFinite() &&
                y.isFinite() &&
                z.isFinite()
    }
}