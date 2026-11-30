package com.vrgames.bianzhong.render

import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.EnvironmentLightingSettingsComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.HoverEffectComponent
import com.pico.spatial.core.ecs.ImageBasedLightComponent
import com.pico.spatial.core.ecs.ImageBasedLightReceiverComponent
import com.pico.spatial.core.ecs.ImageBasedLightSource
import com.pico.spatial.core.ecs.InteractableComponent
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.resource.Material
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.ecs.resource.PhysicsMaterialResource
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.vrgames.bianzhong.core.Bell
import com.vrgames.bianzhong.core.BellKind
import com.vrgames.bianzhong.core.Note
import com.vrgames.bianzhong.core.Part
import com.vrgames.bianzhong.core.Rack
import com.vrgames.bianzhong.core.RackLayout
import com.vrgames.bianzhong.core.Vec3
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin

/**
 * The music hall around the seated player (full immersion). Frame: the player's feet at the origin,
 * facing -z. The rack's three tiers stand in arcs in front (the middle row at eye height, the big
 * bells low, the small ones high), held up by bronze swordsmen and lacquered posts; a drummer and a
 * stone-chime player sit to either side. Each bell is three pinch targets: its face ("bell:<id>:m")
 * and its two sides ("bell:<id>:s"). Strokes swing the bell, flash and show a mallet; coming notes
 * fall as lights onto the bell and the part to strike.
 */
class HallView(val models: Map<String, Entity>, private val tex: Map<String, TextureResource>) {
    val root = Entity()
    /** The exhibit's pinch targets ("exhibit:<KIND>"); the racks keep their own. */
    private val hits = HashMap<Entity, String>()
    private val sphere = MeshResource.createSphere(1f).shared()
    private val iblSource = Entity().also { root.addChild(it) }

    private val lacquer = pbr(color(0.05f, 0.035f, 0.03f), roughness = 0.55f).shared()
    private val redTrim = pbr(color(0.62f, 0.1f, 0.07f), roughness = 0.4f).shared()
    private val floorMat = pbr(color(0.18f, 0.11f, 0.07f), roughness = 0.6f).shared()
    private var drummer: Entity? = null
    private var chimer: Entity? = null
    private var drumBob = 0.0
    private var chimeBob = 0.0
    private val exhibit = Entity().apply { enabled = false }
    private val exhibitBells = HashMap<BellKind, Entity>()
    private val exhibitRing = model(MeshResource.createTorus(1f, 0.97f), unlit(color(1f, 0.8f, 0.3f)).shared()).apply { enabled = false }
    private var exhibitSwing = HashMap<BellKind, Double>()
    private var clock = 0.0

    /** The hall's big rack (the remote mallets' and pinches'). */
    val hall: RackView
    /**
     * v0.6.0 (PICO 1124: 「眼手交互对仿乐器演奏类应用来说不太方便」): the small rack within the seat's reach, struck with
     * mallets held in the hands. It hangs under [nearRoot], which the stage puts at minus the headset's render offset
     * (core/RenderOffset), so it is seen where its numbers say and the hands can meet it.
     */
    val near: RackView
    val nearRoot = Entity()

    /** Which rack is played: the near one (default) or the hall's. */
    var nearMode = true
        private set
    private var nearShown = true
    private var nearAt = Vec3.ZERO

    /** The played rack. */
    val active: RackView get() = if (nearMode) near else hall

    /** Where every bell of the hall's rack can be struck now (the remote mallets). */
    val spots: List<com.vrgames.bianzhong.core.BellSpot> get() = hall.spots

    init {
        hall = RackView(models, RackLayout.HALL, 1.0, false, ::receive)
        near = RackView(models, RackLayout.NEAR, NEAR_FX, true, ::receive)
        build()
    }

    /** v0.7.0: the baked hall is there (the round floor of 0.6.1 is then only the mat's middle). */
    var hasShell = false; private set

    private fun build() {
        // v0.7.0 (PICO 1130: 「编钟好看，场景还能提升」): a real hall round the bells — a Chu music hall with lacquer
        // columns, bracket blocks and beams, lattice windows, a lacquer screen behind the bells, hangings, low tables and
        // bronze lamp stands, its light baked in (models/shell_yuefang.glb, tools/build_yuefang.py; drawn unlit). The
        // panorama on a sphere stays only as the stand-in for a missing model.
        val shell = models["shell_yuefang"]?.clone(Entity.CloneOptions(true, true))
        val shellTex = tex["shell_yuefang"]
        // Sky (the hall panorama) and floor.
        val skyTex = tex["hall"]
        val sky = if (shell != null && shellTex != null) null else models["sky"]?.clone(Entity.CloneOptions(true, true))
        if (shell != null && shellTex != null) {
            setMaterials(shell, UnlitMaterial.create().apply { setBaseColorTexture(shellTex); setCullingMode(MaterialCullingMode.NONE) })
            root.addChild(shell)
            hasShell = true
        } else if (sky != null && skyTex != null) {
            sky.setScale(SKY_R / 12f)
            sky.setPos(Vector3(0f, 1.2f, 0f))
            setMaterials(sky, UnlitMaterial.create().apply { setBaseColorTexture(skyTex) })
            root.addChild(sky)
        } else {
            root.addChild(model(sphere, unlit(color(0.12f, 0.07f, 0.05f)).apply { setCullingMode(MaterialCullingMode.FRONT) }).apply { setScale(SKY_R) })
        }
        buildExhibit()
        val floor = tex["floor"]?.let { t ->
            PhysicallyBasedMaterial.create().apply { setBaseColorTexture(t); setEmissiveTexture(t); setEmissiveColor(color(0.3f, 0.3f, 0.3f)); setRoughness(0.55f) }
        } ?: floorMat
        // (In the baked hall the floor is the hall's own: planks and a rush mat. The lacquer disc stays under the rack.)
        root.addChild(model(MeshResource.createCylinder(0.02f, if (hasShell) 2.45f else 3.2f), floor).apply { setPos(Vector3(0f, if (hasShell) 0.012f else -0.01f, 0f)) })
        // The rack's beams and posts are one baked model (tools/build_rack.py), a single draw call;
        // the bronze swordsmen hold the lowest beam at both ends.
        models["rack"]?.clone(Entity.CloneOptions(true, true))?.let { root.addChild(it) }
        val (r, spread, top) = TIERS[0]
        for (side in listOf(-1, 1)) {
            val a = Math.toRadians(side * (spread + 8))
            models["pillar"]?.clone(Entity.CloneOptions(true, true))?.let { man ->
                man.setScale(top.toFloat() + 0.06f)
                man.setPos(Vector3((r * sin(a)).toFloat(), 0f, (-r * cos(a)).toFloat()))
                man.transform().eulerAngles = EulerAngles(0f, -Math.toDegrees(a).toFloat(), 0f)
                root.addChild(man)
            }
        }
        root.addChild(hall.root)
        root.addChild(nearRoot)
        nearRoot.addChild(near.root)
        near.pinchable(false)
        // The musicians: a drummer on the left, a stone-chime player on the right.
        drummer = musician(-1)
        chimer = musician(1)
        receive(root)
    }

    private fun musician(side: Int): Entity {
        val a = Math.toRadians(side * 98.0)
        val r = 1.75
        val e = Entity().apply {
            setPos(Vector3((r * sin(a)).toFloat(), 0f, (-r * cos(a)).toFloat()))
            transform().eulerAngles = EulerAngles(0f, -side * 98f, 0f)
        }
        // The AI figure faces away along its z: turned round to face the player.
        models["musician"]?.clone(Entity.CloneOptions(true, true))?.let { it.setScale(0.75f); it.transform().eulerAngles = EulerAngles(0f, 180f, 0f); e.addChild(it) }
        val inst = models[if (side < 0) "drum" else "qing"]?.clone(Entity.CloneOptions(true, true))
        if (inst != null) {
            inst.setScale(if (side < 0) 1.05f else 0.8f)
            inst.setPos(Vector3(0f, 0f, 0.45f))
            // The drum's heads face along x: turned so one faces the player.
            inst.transform().eulerAngles = EulerAngles(0f, if (side < 0) 90f else 180f, 0f)
            e.addChild(inst)
        }
        root.addChild(e)
        return e
    }

    // ---- Which rack ----

    /**
     * Plays the near rack ([on]) or the hall's. The rack no longer played keeps its bells (and the restore chapter's
     * swaps) but drops its lights; the hall's takes pinches only while it is played.
     */
    fun setNearMode(on: Boolean) {
        if (on == nearMode) return
        active.quiet()
        nearMode = on
        hall.pinchable(pinchOn && !on)
        nearRoot.enabled = on && nearShown
    }

    /** Shows or hides the near rack (it goes while a card stands where it hangs). */
    fun showNear(visible: Boolean) {
        nearShown = visible
        val want = nearMode && visible
        if (nearRoot.enabled != want) nearRoot.enabled = want
    }

    /** Puts the near rack at [at] in the hall's frame (minus the render offset, plus the player's distance setting). */
    fun placeNear(at: Vec3) {
        if (at.distanceTo(nearAt) < 1e-4) return
        nearAt = at
        nearRoot.setPos(at)
    }

    /** Where the near rack's frame sits in the hall's frame. */
    val nearOffset: Vec3 get() = nearAt

    // ---- Layout ----

    /** The point to strike on bell [b] at [part] on the played rack, in the hall's frame (lights, sounds). */
    fun strikePoint(b: Bell, part: Part): Vec3 = if (nearMode) near.strikePoint(b, part) + nearAt else hall.strikePoint(b, part)

    // ---- The rack calls, to the played rack (swaps and look-alikes to both, so switching keeps them) ----

    fun showStuds(on: Boolean) { active.showStuds(on); (if (nearMode) hall else near).showStuds(false) }
    fun showPitchBar(b: Bell) = active.showPitchBar(b)
    fun clearPitchBars() { hall.clearPitchBars(); near.clearPitchBars() }
    fun lookAlike(ids: Set<Int>) { hall.lookAlike(ids); near.lookAlike(ids) }
    fun hangAt(bellId: Int, slotBell: Bell) { hall.hangAt(bellId, slotBell); near.hangAt(bellId, slotBell) }
    fun outline(targets: Map<Int, Part?>, selected: Int?) = active.outline(targets, selected)
    fun notes(upcoming: List<Note>, now: Double) = active.notes(upcoming, now)
    fun judgeBurst(b: Bell, part: Part, perfect: Boolean) = active.judgeBurst(b, part, perfect)
    fun comboBurst() = active.comboBurst()
    fun struck(b: Bell, part: Part, strong: Boolean = true, flash: Boolean = true) = active.struck(b, part, strong, flash && !nearMode)
    fun damped(b: Bell) = active.damped(b)
    fun celebrate() = active.celebrate()

    // ---- The exhibit: the three kinds of bell on stands, in front of the player ----

    private fun buildExhibit() {
        root.addChild(exhibit)
        exhibit.addChild(exhibitRing)
        var x = -0.42f
        for (kind in BellKind.values()) {
            val h = when (kind) { BellKind.NIU -> 0.26f; BellKind.YONG -> 0.36f; BellKind.BO -> 0.32f }
            val stand = Entity().apply { setPos(Vector3(x, EXHIBIT_FOOT, EXHIBIT_Z)) }
            stand.addChild(model(MeshResource.createCylinder(EXHIBIT_FOOT, 0.11f), lacquer).apply { setPos(Vector3(0f, -EXHIBIT_FOOT / 2, 0f)) })
            stand.addChild(model(MeshResource.createCylinder(0.012f, 0.13f), redTrim).apply { setPos(Vector3(0f, 0f, 0f)) })
            val swinging = Entity().apply { setPos(Vector3(0f, 0.01f, 0f)) }
            models[kind.model]?.clone(Entity.CloneOptions(true, true))?.let { it.setScale(h); swinging.addChild(it) }
            swinging.components.set(CollisionComponent(listOf(ShapeResource.createBox(Vector3(h * 0.9f, h * 1.1f, h * 0.7f)).offsetByTranslation(Vector3(0f, h * 0.5f, 0f))), PhysicsMaterialResource()))
            swinging.components.set(InteractableComponent())
            swinging.components.set(HoverEffectComponent())
            hits[swinging] = "exhibit:${kind.name}"
            stand.addChild(swinging)
            exhibit.addChild(stand)
            exhibitBells[kind] = swinging
            x += 0.42f
        }
    }

    fun showExhibit(on: Boolean, selected: BellKind?) {
        if (exhibit.enabled != on) exhibit.enabled = on
        val stand = selected?.let { exhibitBells[it] }?.getParent()
        exhibitRing.enabled = on && stand != null
        if (stand != null) {
            val p = stand.components[com.pico.spatial.core.ecs.TransformComponent::class.java]!!.position
            exhibitRing.setPos(Vector3(p.x, EXHIBIT_FOOT + 0.014f, p.z))
            exhibitRing.setScale(0.15f)
        }
    }

    fun exhibitStruck(kind: BellKind) { exhibitSwing[kind] = 1.0 }

    private var pinchOn = true

    /**
     * Whether the bells take pinches. Off while a card stands in front of the rack (device test 2026-11-12: pinching the
     * start button struck a bell of the bottom row behind it instead). v0.6.0: the near rack never does (it is struck with
     * the held mallets; a fist closing round a mallet must not also strike by gaze).
     */
    fun pinchable(on: Boolean) {
        pinchOn = on
        hall.pinchable(on && !nearMode)
        for (e in hits.keys) {
            if (on) e.components.set(InteractableComponent())
            else e.components.remove(InteractableComponent::class.java)
        }
    }

    fun hitOf(e: Entity?): String? {
        if (!pinchOn) return null
        var cur = e
        while (cur != null) {
            hits[cur]?.let { return it }
            cur = cur.getParent()
        }
        return hall.hitOf(e)
    }

    fun musicianBeat(drum: Boolean) {
        if (drum) drumBob = 1.0 else chimeBob = 1.0
    }

    fun frame(dt: Double) {
        clock += dt
        hall.frame(dt)
        if (nearRoot.enabled) near.frame(dt)
        for ((kind, s) in exhibitSwing) {
            if (s <= 0.001) continue
            val v = s * exp(-dt * 2.2)
            exhibitSwing[kind] = v
            exhibitBells[kind]?.transform()?.eulerAngles = EulerAngles((v * 3 * sin(clock * 9)).toFloat(), 0f, 0f)
        }
        drumBob = max(0.0, drumBob - dt * 5)
        chimeBob = max(0.0, chimeBob - dt * 5)
        drummer?.getChildren()?.firstOrNull()?.setPos(Vector3(0f, (0.015 * drumBob).toFloat(), 0f))
        chimer?.getChildren()?.firstOrNull()?.setPos(Vector3(0f, (0.015 * chimeBob).toFloat(), 0f))
    }

    // ---- Light from the panorama ----

    fun useIbl(t: TextureResource) {
        // v0.7.0: brighter round the bells (PICO 1120: the hall read dark; now it has windows and lamps to light it by).
        iblSource.components.set(ImageBasedLightComponent(ImageBasedLightSource.Single(t), if (hasShell) 9.45f else 9f))
        receive(root)
    }

    fun lightUp(e: Entity) = receive(e)

    private fun receive(e: Entity) {
        if (iblSource.components[ImageBasedLightComponent::class.java] == null) return
        if (e.components[ModelComponent::class.java] != null && e.components[ImageBasedLightReceiverComponent::class.java] == null) {
            e.components.set(ImageBasedLightReceiverComponent(iblSource))
            e.components.set(EnvironmentLightingSettingsComponent(0f))
        }
        e.getChildren().forEach(::receive)
    }

    companion object {
        /** Per tier: arc radius, half the spread (degrees), and the beam's height (core/RackLayout). */
        val TIERS = com.vrgames.bianzhong.core.RackLayout.TIERS
        /** A bell's width over its height (the 合瓦 shape, seen from the front). */
        const val WIDTH = com.vrgames.bianzhong.core.RackLayout.WIDTH
        /** How much smaller the near rack's lights, sparks and bars are than the hall's. */
        const val NEAR_FX = 0.45
        const val SKY_R = 9f
        const val EXHIBIT_FOOT = 0.62f
        const val EXHIBIT_Z = -0.78f

        fun setMaterials(e: Entity, m: Material) = RackView.setMaterials(e, m)
    }
}
