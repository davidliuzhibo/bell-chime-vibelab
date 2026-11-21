package com.vrgames.bianzhong.render

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.BoundingBox
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.MeshModel
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.core.math.Vector4
import com.vrgames.bianzhong.core.MalletGeometry
import com.vrgames.bianzhong.core.MalletPose
import com.vrgames.bianzhong.core.RemoteMallet
import com.vrgames.bianzhong.core.Vec3
import kotlin.math.PI
import kotlin.math.sin

/**
 * The two wooden mallets — a lacquered stick, a head wrapped in deer-hide under a red cord, as the 曾侯乙 players'
 * mallets are drawn. v0.5.0: they hover at the bell the player looks at (core/RemoteMallet), hanging from a pivot where a
 * hand icon shows whose hand works it. Built along their own +y (the pivot at 0, the head's middle at
 * [MalletGeometry.BASE_LENGTH]); the head's drum lies along +z, so its flat face meets the bell (0.4.1 had it across,
 * along x: the face pointed sideways). Left mallet blue, right gold, as the score's lights (蓝 = 侧鼓, 金 = 正鼓).
 */
class MalletView(private val parent: Entity, icons: Map<String, TextureResource>) {
    /** What a mallet shows: its hand's [status], and whether the hand moves fast (the trail). */
    data class Look(val status: RemoteMallet.Status, val fast: Boolean)

    private val stickMat = pbr(color(0.28f, 0.12f, 0.06f), roughness = 0.45f).shared()
    private val hideMat = pbr(color(0.78f, 0.66f, 0.5f), roughness = 0.85f).shared()
    private val cordMat = pbr(color(0.72f, 0.12f, 0.08f), roughness = 0.6f).shared()
    private val ghostStickMat = unlit(color(0.6f, 0.4f, 0.25f, 0.32f), BlendingMode.TRANSPARENT).shared()
    private val ghostHeadMat = unlit(color(0.95f, 0.88f, 0.75f, 0.3f), BlendingMode.TRANSPARENT).shared()
    private val cyl = MeshResource.createCylinder(1f, 1f).shared()
    private val torus = MeshResource.createTorus(1f, 0.82f).shared()
    private val quad = quad(ICON_M, ICON_M)
    private val tints = listOf(Triple(0.35f, 0.72f, 1f), Triple(1f, 0.74f, 0.25f))
    private val ringMats = List(2) { k -> tints[k].let { (r, g, b) -> glow(color(r, g, b, 0.95f)).shared() } }
    private val trailMats = List(2) { k -> List(TRAILS) { j -> tints[k].let { (r, g, b) -> glow(color(r, g, b, 0.5f - 0.13f * j)).shared() } } }
    private val iconMats = List(2) { k ->
        listOf("", "_off").map { suffix ->
            icons["hand_${if (k == 0) "l" else "r"}$suffix"]?.let { t ->
                UnlitMaterial.create(BlendingMode.MASKED).apply {
                    setBaseColorTexture(t)
                    setOpacityThreshold(0.3f)
                    setCullingMode(MaterialCullingMode.NONE)
                }.shared()
            }
        }
    }

    private inner class One(val k: Int) {
        val root = Entity().also { parent.addChild(it); it.enabled = false }
        val body = Entity().also { root.addChild(it) }
        val ghost = Entity().also { root.addChild(it); it.enabled = false }
        val ring: Entity
        val trails: List<Entity>
        val iconOn: Entity?
        val iconOff: Entity?
        val history = ArrayDeque<Triple<Double, Vec3, Pair<Quat, Float>>>()

        init {
            val len = MalletGeometry.BASE_LENGTH.toFloat()
            body.addChild(stick(stickMat, len))
            body.addChild(head(hideMat, len))
            // The red cord round the head's middle.
            body.addChild(model(cyl, cordMat).apply {
                setPos(Vector3(0f, len, 0f))
                transform().eulerAngles = ALONG_Z
                transform().setScaleVector(Vector3(HEAD_R * 1.06f, 0.012f, HEAD_R * 1.06f))
            })
            ghost.addChild(stick(ghostStickMat, len))
            ghost.addChild(head(ghostHeadMat, len))
            // A glowing ring round the head: blue left, gold right.
            ring = model(torus, ringMats[k]).apply {
                setPos(Vector3(0f, len, 0f))
                transform().eulerAngles = ALONG_Z
                setScale(HEAD_R * 1.45f)
            }
            root.addChild(ring)
            trails = List(TRAILS) { j ->
                Entity().also { c ->
                    c.enabled = false
                    c.addChild(model(cyl, trailMats[k][j]).apply {
                        transform().eulerAngles = ALONG_Z
                        transform().setScaleVector(Vector3(HEAD_R, HEAD_L, HEAD_R))
                    })
                    parent.addChild(c)
                }
            }
            iconOn = iconMats[k][0]?.let { m -> model(quad, m).also { it.enabled = false; parent.addChild(it) } }
            iconOff = iconMats[k][1]?.let { m -> model(quad, m).also { it.enabled = false; parent.addChild(it) } }
        }

        fun hide() {
            if (root.enabled) root.enabled = false
            trails.forEach { if (it.enabled) it.enabled = false }
            iconOn?.let { if (it.enabled) it.enabled = false }
            iconOff?.let { if (it.enabled) it.enabled = false }
            history.clear()
        }
    }

    private fun stick(m: com.pico.spatial.core.ecs.resource.Material, len: Float) = model(cyl, m).apply {
        // From a little above the pivot (the grip's end) to the head's middle.
        setPos(Vector3(0f, (len - GRIP) / 2, 0f))
        transform().setScaleVector(Vector3(0.009f, len + GRIP, 0.009f))
    }

    /** The head: a short thick drum across the stick's end, its axis along +z (its flat faces toward and away from the bell). */
    private fun head(m: com.pico.spatial.core.ecs.resource.Material, len: Float) = model(cyl, m).apply {
        setPos(Vector3(0f, len, 0f))
        transform().eulerAngles = ALONG_Z
        transform().setScaleVector(Vector3(HEAD_R, HEAD_L, HEAD_R))
    }

    private val ones = List(2) { One(it) }

    /** Mallet [k] (0 left, 1 right) at [pose] (null or [visible] false: hidden), drawn as [look] says, at time [t]. */
    fun show(k: Int, pose: MalletPose?, look: Look, eye: Vec3, t: Double, visible: Boolean) {
        val m = ones[k]
        if (pose == null || !visible) {
            m.hide()
            return
        }
        if (!m.root.enabled) m.root.enabled = true
        val (x, y, z) = pose.axes
        val q = quatFromBasis(x, y, z)
        val s = pose.scale.toFloat()
        m.root.setPos(pose.pivot)
        m.root.transform().quaternion = q
        m.root.setScale(s)
        val st = look.status
        val dim = st == RemoteMallet.Status.NO_HAND || st == RemoteMallet.Status.FROZEN
        if (m.body.enabled == dim) m.body.enabled = !dim
        if (m.ghost.enabled != dim) m.ghost.enabled = dim
        if (m.ring.enabled == dim) m.ring.enabled = !dim
        // Calibrating: the ring pulses (hold the hand still).
        val pulse = if (st == RemoteMallet.Status.CALIBRATING) 1f + 0.3f * sin(t * 2 * PI * 2.5).toFloat() else 1f
        m.ring.setScale(HEAD_R * 1.45f * pulse)
        // The hand icon above the pivot, a little outward, turned to the eyes.
        val out = if (k == 0) -1.0 else 1.0
        val ip = pose.pivot + Vec3.UP * (0.035 * s) + pose.right * (out * 0.03 * s)
        val zf = (eye - ip).normalized().takeIf { it.length() > 0.5 } ?: pose.facing
        val xf = Vec3.UP.cross(zf).normalized().takeIf { it.length() > 0.5 } ?: pose.right
        val iq = quatFromBasis(xf, zf.cross(xf), zf)
        val blinkOn = ((t * 4).toLong() % 2L) == 0L
        val onShown = st == RemoteMallet.Status.READY || (st == RemoteMallet.Status.CALIBRATING && blinkOn)
        for ((icon, shown) in listOf(m.iconOn to onShown, m.iconOff to dim)) {
            icon ?: continue
            if (icon.enabled != shown) icon.enabled = shown
            if (!shown) continue
            icon.setPos(ip + zf * 0.004)
            icon.transform().quaternion = iq
            icon.setScale(s.coerceIn(0.85f, 1.15f))
        }
        // The trail: where the head was 25, 50 and 75 ms ago, while the hand swings fast.
        m.history.addLast(Triple(t, pose.head, q to s))
        while (m.history.size > 2 && m.history.first().first < t - 0.12) m.history.removeFirst()
        for (j in 0 until TRAILS) {
            val e = m.trails[j]
            val back = t - 0.025 * (j + 1)
            val h = if (look.fast && !dim) m.history.lastOrNull { it.first <= back } else null
            val on = h != null && h.second.distanceTo(pose.head) > 0.01
            if (e.enabled != on) e.enabled = on
            if (!on) continue
            e.setPos(h!!.second)
            e.transform().quaternion = h.third.first
            e.setScale(h.third.second * (1f - 0.12f * j))
        }
    }

    /** A flat square [w] x [h] facing +z (the icon); a picture's first row at v = 1, so v runs up the quad. */
    private fun quad(w: Float, h: Float): MeshResource {
        val x = w / 2; val y = h / 2
        val pos = listOf(Vector3(-x, -y, 0f), Vector3(x, -y, 0f), Vector3(x, y, 0f), Vector3(-x, y, 0f))
        val uv = listOf(Vector2(0f, 0f), Vector2(1f, 0f), Vector2(1f, 1f), Vector2(0f, 1f))
        return MeshResource.createWithMeshModel(
            MeshModel(pos, listOf(0, 1, 2, 0, 2, 3), List(4) { Vector3(0f, 0f, 1f) }, List(4) { Vector4(1f, 0f, 0f, 1f) }, uv),
            BoundingBox(Vector3(0f, 0f, 0f), Vector3(x, y, 0.001f)), "mallet_icon",
        ).shared()
    }

    companion object {
        /** The head drum along the mallet's +z (the cylinder's own axis is y): pitch 90°. */
        val ALONG_Z = EulerAngles(90f, 0f, 0f)
        val HEAD_R = MalletGeometry.HEAD_RADIUS.toFloat()
        val HEAD_L = (MalletGeometry.HEAD_HALF * 2).toFloat()
        const val GRIP = 0.04f
        const val TRAILS = 3
        /** The hand icon's size (metres). */
        const val ICON_M = 0.06f
    }
}
