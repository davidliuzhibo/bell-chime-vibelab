package com.vrgames.bianzhong.render

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.math.Vector3
import com.vrgames.bianzhong.core.HeldMallet
import com.vrgames.bianzhong.core.MalletHold

/**
 * v0.6.0: the two T-shaped mallets (丁字槌) in the player's hands, for the near rack: a lacquered handle from the fist, a
 * crossbar of hide-wrapped wood across its end, a red cord where they meet. Drawn under the near rack's root (true
 * positions, core/RenderOffset), so a mallet is seen in the hand that holds it. A thin ring of light round the crossbar
 * (gold) keeps it visible against the dark bronze, and flares for a moment when it strikes.
 */
class HeldMalletView(private val parent: Entity) {
    private val stickMat = pbr(color(0.28f, 0.12f, 0.06f), roughness = 0.45f).shared()
    private val hideMat = pbr(color(0.80f, 0.68f, 0.52f), roughness = 0.85f).shared()
    private val cordMat = pbr(color(0.72f, 0.12f, 0.08f), roughness = 0.6f).shared()
    private val glowMat = glow(color(1f, 0.78f, 0.32f, 0.55f)).shared()
    private val flashMat = unlit(color(1f, 0.92f, 0.6f, 0.85f), BlendingMode.TRANSPARENT).shared()
    private val cyl = MeshResource.createCylinder(1f, 1f).shared()
    private val sphere = MeshResource.createSphere(1f).shared()
    private val torus = MeshResource.createTorus(1f, 0.86f).shared()

    private inner class One {
        val root = Entity().also { parent.addChild(it); it.enabled = false }
        val ring: Entity
        val flash: Entity
        var flashLeft = 0.0

        init {
            // Built along +y: the grip at 0, the crossbar's middle at LENGTH, the crossbar along x.
            val len = HeldMallet.LENGTH.toFloat()
            root.addChild(model(cyl, stickMat).apply {
                setPos(Vector3(0f, (len - GRIP) / 2, 0f))
                transform().setScaleVector(Vector3(0.0085f, len + GRIP, 0.0085f))
            })
            // A knob at the handle's end below the fist.
            root.addChild(model(sphere, stickMat).apply { setPos(Vector3(0f, -GRIP, 0f)); setScale(0.011f) })
            val bar = Entity().apply { setPos(Vector3(0f, len, 0f)); transform().eulerAngles = com.pico.spatial.core.math.EulerAngles(0f, 0f, 90f) }
            root.addChild(bar)
            bar.addChild(model(cyl, hideMat).apply { transform().setScaleVector(Vector3(BAR_R, BAR_L, BAR_R)) })
            for (end in listOf(-1f, 1f)) bar.addChild(model(sphere, hideMat).apply { setPos(Vector3(0f, end * BAR_L / 2, 0f)); setScale(BAR_R) })
            root.addChild(model(cyl, cordMat).apply {
                setPos(Vector3(0f, len - BAR_R * 1.1f, 0f))
                transform().setScaleVector(Vector3(0.0105f, 0.012f, 0.0105f))
            })
            ring = model(torus, glowMat).apply {
                setPos(Vector3(0f, len, 0f))
                // Round the crossbar's middle (the torus's own axis is y; turned onto the bar's x).
                transform().eulerAngles = com.pico.spatial.core.math.EulerAngles(0f, 0f, 90f)
                setScale(BAR_R * 1.9f)
            }
            root.addChild(ring)
            flash = model(sphere, flashMat).apply { setPos(Vector3(0f, len, 0f)); setScale(BAR_R * 2.2f); enabled = false }
            root.addChild(flash)
        }
    }

    private val ones = List(2) { One() }

    /** Mallet [k] (0 left, 1 right) held as [hold] (null or not [visible]: hidden). */
    fun show(k: Int, hold: MalletHold?, visible: Boolean, dt: Double) {
        val m = ones[k]
        if (hold == null || !visible) {
            if (m.root.enabled) m.root.enabled = false
            return
        }
        if (!m.root.enabled) m.root.enabled = true
        val y = hold.handle
        val x = hold.bar
        val z = x.cross(y).normalized()
        m.root.setPos(hold.grip)
        m.root.transform().quaternion = quatFromBasis(x, y, z)
        if (m.flashLeft > 0) {
            m.flashLeft -= dt
            val on = m.flashLeft > 0
            if (m.flash.enabled != on) m.flash.enabled = on
            if (on) m.flash.setScale((BAR_R * (2.2 + 2.5 * (1 - m.flashLeft / FLASH_S))).toFloat())
        }
    }

    /** Mallet [k] just struck: its head flares. */
    fun struck(k: Int) { ones[k].flashLeft = FLASH_S }

    /** Where mallet [k]'s head is drawn (its root, hall frame) — for logs. */
    fun shown(k: Int) = ones[k].root.enabled

    companion object {
        const val GRIP = 0.05f
        val BAR_R = HeldMallet.BAR_R.toFloat()
        val BAR_L = (HeldMallet.BAR_HALF * 2).toFloat()
        const val FLASH_S = 0.16
    }
}

