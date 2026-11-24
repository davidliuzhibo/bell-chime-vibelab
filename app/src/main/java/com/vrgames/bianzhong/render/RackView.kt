package com.vrgames.bianzhong.render

import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.HoverEffectComponent
import com.pico.spatial.core.ecs.InteractableComponent
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.Material
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicsMaterialResource
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.vrgames.bianzhong.core.Bell
import com.vrgames.bianzhong.core.BellSpot
import com.vrgames.bianzhong.core.Note
import com.vrgames.bianzhong.core.Part
import com.vrgames.bianzhong.core.Rack
import com.vrgames.bianzhong.core.RackGeometry
import com.vrgames.bianzhong.core.RackLayout
import com.vrgames.bianzhong.core.Vec3
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/**
 * One rack of 18 bells and everything that happens on it (moved out of HallView in v0.6.0, so the hall's big rack and
 * the small one within the seat's reach are the same code): the bells hanging by [geometry], their pinch targets, the
 * swing of a struck bell, outlines, the falling lights of coming notes, judge bursts, pitch bars, the restore chapter's
 * look-alikes and swaps. [fx] scales the effects to the rack's size (1 for the hall's). [frame] builds a lacquered stand
 * of beams and posts (the hall's beams are one baked model, added by HallView). Everything hangs under [root].
 */
class RackView(
    private val models: Map<String, Entity>,
    val geometry: RackGeometry,
    private val fx: Double,
    frame: Boolean,
    private val lightUp: (Entity) -> Unit,
) {
    val root = Entity()
    private val hits = HashMap<Entity, String>()
    private val sphere = MeshResource.createSphere(1f).shared()
    private val sparkle = Sparks("sparkle", 200, sphere, glow(color(1f, 0.82f, 0.45f, 1f)).shared()).also { root.addChild(it.entity) }
    private val holders = HashMap<Int, Entity>()
    private val swing = HashMap<Int, Double>()
    private val shells = HashMap<Int, Entity>()
    private var clock = 0.0

    private val lacquer = pbr(color(0.05f, 0.035f, 0.03f), roughness = 0.55f).shared()
    private val redTrim = pbr(color(0.62f, 0.1f, 0.07f), roughness = 0.4f).shared()
    private val bronze = pbr(color(0.45f, 0.5f, 0.38f), metallic = 0.8f, roughness = 0.45f).shared()
    private val goldOrb = unlit(color(1f, 0.72f, 0.18f)).shared()
    private val sideOrb = unlit(color(0.25f, 0.7f, 1f)).shared()
    private val dampOrb = unlit(color(0.95f, 0.95f, 1f, 0.55f), BlendingMode.TRANSPARENT).shared()
    private val targetMat = rim(color(1f, 0.8f, 0.35f, 0.9f)).shared()
    private val sideTargetMat = rim(color(0.4f, 0.8f, 1f, 0.9f)).shared()
    private val selectMat = rim(color(0.6f, 1f, 0.7f, 0.9f)).shared()
    private val orbs = ArrayList<Entity>()
    private val mallets = ArrayList<Pair<Entity, Double>>()
    private val trails = ArrayList<List<Entity>>()
    private val goldTrail = unlit(color(1f, 0.72f, 0.18f, 0.45f), BlendingMode.TRANSPARENT).shared()
    private val sideTrail = unlit(color(0.25f, 0.7f, 1f, 0.45f), BlendingMode.TRANSPARENT).shared()
    private val ringMat = unlit(color(1f, 0.85f, 0.35f, 0.8f), BlendingMode.TRANSPARENT).shared()
    private val ringMesh = MeshResource.createTorus(1f, 0.9f).shared()
    private val rings: MutableList<Pair<Entity, Double>> by lazy {
        MutableList(4) { (model(ringMesh, ringMat).also { it.enabled = false; root.addChild(it) }) to -1.0 }
    }
    private val uniform = HashSet<Int>()
    private val pitchMat = unlit(color(1f, 0.78f, 0.25f)).shared()
    private val studMat = unlit(color(0.75f, 0.58f, 0.25f)).shared()
    private val sideStudMat = unlit(color(0.3f, 0.6f, 0.85f)).shared()
    private val cube = MeshResource.createBox(Vector3(1f, 1f, 1f)).shared()
    private val pitchBars = HashMap<Int, Entity>()
    /** Small dots on each bell's middle and sides; hovering one lights it, so the aimed part is visible. */
    private val studs = ArrayList<Entity>()
    /** Which slot's place each bell hangs at now (the restore chapter's swaps); absent = its own. */
    private val hungAt = HashMap<Int, Bell>()

    /** Where every bell can be struck now, as it hangs. Read from the frame callback: replaced whole, never in place. */
    @Volatile var spots: List<BellSpot> = geometry.home
        private set

    private var studsOn = false
    private var pinchOn = true

    init {
        if (frame) buildFrame()
        for (b in Rack.BELLS) buildBell(b)
    }

    // ---- Layout ----

    fun anchor(b: Bell): Pair<Vec3, Double> = geometry.anchor(b)

    /** The point to strike on bell [b] at [part] (rack frame), for lights and sounds (the 侧鼓 light on the right side). */
    fun strikePoint(b: Bell, part: Part): Vec3 {
        val s = geometry.spot(b, b, bellHeight(b))
        return if (part == Part.MIDDLE) s.centre else s.rightSide
    }

    private fun respot() {
        spots = Rack.BELLS.map { b -> geometry.spot(b, hungAt[b.id] ?: b, bellHeight(b)) }
    }

    private fun bellHeight(b: Bell) = if (b.id in uniform) geometry.height(Rack.tierOf(1).first { it.slot == 4 }) else geometry.height(b)

    /**
     * The near rack's stand: per tier a curved beam (lacquer, a red band on its front) on two posts that go down to the
     * floor, bronze caps on the posts, and a low base joining the feet.
     */
    private fun buildFrame() {
        val beamR = 0.012f
        val segs = 10
        for ((t, tier) in geometry.tiers.withIndex()) {
            val (r, spread, top) = tier
            val reach = spread + 9.0
            fun at(az: Double, y: Double) = Vec3(r * sin(Math.toRadians(az)), y, -r * cos(Math.toRadians(az)))
            for (i in 0 until segs) {
                val a0 = -reach + 2 * reach * i / segs
                val a1 = -reach + 2 * reach * (i + 1) / segs
                val p0 = at(a0, top + 0.012); val p1 = at(a1, top + 0.012)
                val mid = (p0 + p1) * 0.5
                val len = p0.distanceTo(p1).toFloat() + 0.004f
                val yaw = -(a0 + a1) / 2
                root.addChild(model(cube, lacquer).apply {
                    setPos(mid)
                    transform().eulerAngles = EulerAngles(0f, yaw.toFloat(), 0f)
                    transform().setScaleVector(Vector3(len, beamR * 2.2f, beamR * 2f))
                })
                // A red band along the beam's front.
                root.addChild(model(cube, redTrim).apply {
                    // Toward the player (as a bell's face at this bearing).
                    val face = Vec3(sin(Math.toRadians(yaw)), 0.0, cos(Math.toRadians(yaw)))
                    setPos(mid + face * (beamR.toDouble() * 1.05))
                    transform().eulerAngles = EulerAngles(0f, yaw.toFloat(), 0f)
                    transform().setScaleVector(Vector3(len, beamR * 0.9f, 0.002f))
                })
            }
            for (side in listOf(-1.0, 1.0)) {
                val foot = at(side * reach, 0.0)
                val h = top + 0.03
                root.addChild(model(MeshResource.createCylinder(h.toFloat(), 0.011f), lacquer).apply { setPos(foot + Vec3(0.0, h / 2, 0.0)) })
                root.addChild(model(sphere, bronze).apply { setPos(foot + Vec3(0.0, h + 0.006, 0.0)); setScale(0.017f) })
                root.addChild(model(MeshResource.createCylinder(0.02f, 0.03f), bronze).apply { setPos(foot + Vec3(0.0, 0.01, 0.0)) })
            }
        }
        lightUp(root)
    }

    private fun buildBell(b: Bell) {
        // The pitch bar hangs on the holder and is destroyed with it: forget it too, or the next show or clear would touch
        // a destroyed entity (the crash after the restore level on the headset).
        holders[b.id]?.let { old -> hits.keys.removeAll { hitOwnedBy(it, old) }; pitchBars.remove(b.id); old.destroy() }
        val (top, yaw) = anchor(b)
        val h = bellHeight(b).toFloat()
        val w = h * RackLayout.WIDTH.toFloat()
        hungAt.remove(b.id)
        val holder = Entity().apply {
            setPos(Vector3(top.x.toFloat(), top.y.toFloat(), top.z.toFloat()))
            transform().eulerAngles = EulerAngles(0f, yaw.toFloat(), 0f)
        }
        // A short cord from the beam.
        holder.addChild(model(MeshResource.createCylinder((0.05 * fx).toFloat(), (0.006 * fx.coerceAtLeast(0.6)).toFloat()), lacquer).apply { setPos(Vector3(0f, (0.01 * fx).toFloat(), 0f)) })
        val body = bellModel(b)
        val swingRoot = Entity()
        if (body != null) {
            // The model stands on its rim, its shank up: hang it so the shank's top meets the cord.
            body.setScale(h)
            body.setPos(Vector3(0f, -h, 0f))
            swingRoot.addChild(body)
        } else {
            swingRoot.addChild(model(MeshResource.createBox(Vector3(w, h * 0.8f, w * 0.6f), 0.02f), bronze).apply { setPos(Vector3(0f, -h * 0.6f, 0f)) })
        }
        holder.addChild(swingRoot)
        // Pinch targets, wider and taller than the bell itself so a gaze slightly off still lands:
        // the middle part and the two sides, each with a dot that lights when it is aimed at.
        fun target(id: String, x: Float, width: Float, side: Boolean) = Entity().also {
            it.setPos(Vector3(x, -h * 0.6f, w * 0.2f))
            it.components.set(CollisionComponent(listOf(ShapeResource.createBox(Vector3(width, h * 1.08f, w * 0.8f))), PhysicsMaterialResource()))
            if (pinchOn) it.components.set(InteractableComponent())
            it.components.set(HoverEffectComponent())
            hits[it] = id
            swingRoot.addChild(it)
            val stud = model(sphere, if (side) sideStudMat else studMat).apply {
                setPos(Vector3(if (side) (if (x < 0) w * 0.1f else -w * 0.1f) else 0f, 0f, w * 0.26f))
                setScale(((if (side) 0.0075 else 0.009) * fx.coerceAtLeast(0.6)).toFloat())
                enabled = studsOn
            }
            it.addChild(stud)
            studs += stud
        }
        target("bell:${b.id}:m", 0f, w * 0.44f, false)
        target("bell:${b.id}:s", -w * 0.42f, w * 0.40f, true)
        target("bell:${b.id}:s", w * 0.42f, w * 0.40f, true)
        root.addChild(holder)
        holders[b.id] = holder
        swing[b.id] = 0.0
        lightUp(holder)
        respot()
    }

    /** The model for a bell: which kind it is on the original rack. Stands on its rim, height 1. */
    private fun bellModel(b: Bell): Entity? =
        (models[Rack.kind(b).model] ?: models["yong"])?.clone(Entity.CloneOptions(true, true))

    /** The aim dots matter when the part struck matters and no light is falling on it. */
    fun showStuds(on: Boolean) {
        if (on == studsOn) return
        studsOn = on
        studs.forEach { it.enabled = on }
    }

    // ---- Pitch bars (the ladder that makes hearing visible) ----

    /** Under a bell just heard: a gold bar whose height is its pitch. It hangs with the bell when swapped. */
    fun showPitchBar(b: Bell) {
        val holder = holders[b.id] ?: return
        val bar = pitchBars.getOrPut(b.id) { model(cube, pitchMat).also { holder.addChild(it) } }
        val k = fx.toFloat()
        val height = (0.05 + (b.main - 67) * 0.012).toFloat().coerceIn(0.03f, 0.24f) * k
        bar.transform().setScaleVector(Vector3(0.05f * k, height, 0.05f * k))
        bar.setPos(Vector3(0f, PITCH_BAR_FOOT * k + height / 2, 0.14f * k))
        bar.enabled = true
    }

    fun clearPitchBars() = pitchBars.values.forEach { it.enabled = false }

    private fun hitOwnedBy(e: Entity, owner: Entity): Boolean {
        var cur: Entity? = e
        while (cur != null) {
            if (cur === owner) return true
            cur = cur.getParent()
        }
        return false
    }

    /** Whether the bells take pinches (off behind a card, and for the near rack, struck with held mallets). */
    fun pinchable(on: Boolean) {
        if (on == pinchOn) return
        pinchOn = on
        for (e in hits.keys) {
            if (on) e.components.set(InteractableComponent())
            else e.components.remove(InteractableComponent::class.java)
        }
    }

    /** The pinch target [e] belongs to ("bell:<id>:m|s"), or null. */
    fun hitOf(e: Entity?): String? {
        if (!pinchOn) return null
        var cur = e
        while (cur != null) {
            hits[cur]?.let { return it }
            cur = cur.getParent()
        }
        return null
    }

    /** Hangs [ids] at the middle row's middle size (the look-alike bells of the restore chapter), or back. */
    fun lookAlike(ids: Set<Int>) {
        if (ids == uniform) return
        val changed = (ids + uniform) - (ids intersect uniform)
        uniform.clear()
        uniform.addAll(ids)
        for (b in Rack.BELLS) if (b.id in changed) buildBell(b)
    }

    /** Hangs bell [bellId] at the place of [slotBell] (the restore chapter's swaps). */
    fun hangAt(bellId: Int, slotBell: Bell) {
        val holder = holders[bellId] ?: return
        val (top, yaw) = anchor(slotBell)
        holder.setPos(Vector3(top.x.toFloat(), top.y.toFloat(), top.z.toFloat()))
        holder.transform().eulerAngles = EulerAngles(0f, yaw.toFloat(), 0f)
        if (slotBell.id == bellId) hungAt.remove(bellId) else hungAt[bellId] = slotBell
        respot()
    }

    // ---- Lights ----

    /** Outlines: the bells to strike next (gold for the face, blue for the side) and a selected one (green). */
    fun outline(targets: Map<Int, Part?>, selected: Int?) {
        val want = HashMap<Int, Material>()
        for ((id, part) in targets) want[id] = if (part == Part.SIDE) sideTargetMat else targetMat
        selected?.let { want[it] = selectMat }
        for ((id, e) in shells.toList()) if (id !in want) { e.destroy(); shells.remove(id) }
        for ((id, m) in want) {
            shells[id]?.destroy()
            val holder = holders[id] ?: continue
            val b = Rack.BELLS[id]
            val h = bellHeight(b).toFloat()
            val body = bellModel(b)
            val shell = if (body != null) {
                body.setScale(h * 1.06f)
                body.setPos(Vector3(0f, -h * 1.03f, 0f))
                setMaterials(body, m)
                body
            } else model(MeshResource.createBox(Vector3(h * 0.7f, h * 0.85f, h * 0.45f), 0.02f), m).apply { setPos(Vector3(0f, -h * 0.6f, 0f)) }
            holder.getChildren().getOrNull(1)?.addChild(shell)
            shells[id] = shell
        }
    }

    /**
     * The lights of coming notes: each falls from above onto its strike point, landing at its time.
     * [now] is the song time; notes within [LEAD] seconds are drawn.
     */
    fun notes(upcoming: List<Note>, now: Double) {
        while (orbs.size < upcoming.size) {
            orbs += model(sphere, goldOrb).also { root.addChild(it) }
            // v0.4.0 (PICO 1119: 「乐谱光点也可以考虑优化，比如增加特效」): each light trails two fading motes.
            trails += List(2) { model(sphere, goldTrail).also { root.addChild(it) } }
        }
        val fall = FALL * fx
        for (i in orbs.indices) {
            val o = orbs[i]
            val n = upcoming.getOrNull(i)
            val tr = trails[i]
            if (n == null) {
                if (o.enabled) o.enabled = false
                tr.forEach { if (it.enabled) it.enabled = false }
                continue
            }
            val left = (n.time - now).coerceIn(0.0, LEAD)
            // From the player's side straight into the bell's face, landing at the note's time.
            val (_, yaw) = anchor(n.bell)
            val y = Math.toRadians(yaw)
            val k = left / LEAD
            val p = strikePoint(n.bell, n.part) + Vec3(sin(y), 0.0, cos(y)) * ((0.06 + k * fall) * fx.coerceAtLeast(0.5)) + Vec3(0.0, k * 0.08 * fx, 0.0)
            o.enabled = true
            o.setPos(p)
            val s = (if (n.damp) 0.03 else 0.022) * (1 + 0.6 * (1 - left / LEAD)) * orbScale()
            o.setScale(s.toFloat())
            val m = if (n.damp) dampOrb else if (n.part == Part.SIDE) sideOrb else goldOrb
            o.components[ModelComponent::class.java]?.materials?.let { mats -> if (mats.size > 0 && mats[0] !== m) mats[0] = m }
            // The trail: where this light was a moment ago, smaller and fainter.
            val tm = if (n.damp) dampOrb else if (n.part == Part.SIDE) sideTrail else goldTrail
            tr.forEachIndexed { j, t ->
                val back = ((n.time - now) + 0.07 * (j + 1)).coerceIn(0.0, LEAD)
                val kb = back / LEAD
                val q = strikePoint(n.bell, n.part) + Vec3(sin(y), 0.0, cos(y)) * ((0.06 + kb * fall) * fx.coerceAtLeast(0.5)) + Vec3(0.0, kb * 0.08 * fx, 0.0)
                t.enabled = left > 0.02
                t.setPos(q)
                t.setScale((s * (0.7 - 0.2 * j)).toFloat())
                t.components[ModelComponent::class.java]?.materials?.let { mats -> if (mats.size > 0 && mats[0] !== tm) mats[0] = tm }
            }
        }
    }

    /** The lights shrink with the rack, but not below what reads at arm's length. */
    private fun orbScale() = fx.coerceAtLeast(0.55)

    /** A judged stroke on [b] at [part]: a burst of light, and a gold ring spreading from it on a perfect. */
    fun judgeBurst(b: Bell, part: Part, perfect: Boolean) {
        val p = strikePoint(b, part)
        val k = orbScale().toFloat()
        sparkle.emit(p + Vec3(0.0, 0.0, 0.03 * fx), if (perfect) 26 else 10, (if (perfect) 0.5 else 0.3) * fx.coerceAtLeast(0.5), 0.7, (if (perfect) 0.009f else 0.006f) * k)
        if (!perfect) return
        val ring = rings.firstOrNull { it.second < 0 } ?: rings.minByOrNull { -it.second } ?: return
        val i = rings.indexOf(ring)
        val (_, yaw) = anchor(b)
        ring.first.setPos(p + Vec3(sin(Math.toRadians(yaw)), 0.0, cos(Math.toRadians(yaw))) * (0.04 * fx))
        ring.first.transform().eulerAngles = EulerAngles(90f, yaw.toFloat(), 0f)
        ring.first.enabled = true
        rings[i] = ring.first to 0.0
    }

    /** A combo milestone: light rains over the top row. */
    fun comboBurst() {
        for (b in Rack.tierOf(2)) sparkle.emit(strikePoint(b, Part.MIDDLE) + Vec3(0.0, 0.25 * fx, 0.0), 10, 0.45 * fx.coerceAtLeast(0.5), 1.3, 0.008f * orbScale().toFloat(), Vec3(0.0, 0.1 * fx, 0.0))
    }

    // ---- Strokes ----

    /**
     * A stroke on [b] at [part]: the bell swings, light flashes, and for a pinch ([flash]) a mallet shows where it was
     * struck. A mallet's own strike shows no second mallet ([flash] false).
     */
    fun struck(b: Bell, part: Part, strong: Boolean = true, flash: Boolean = true) {
        swing[b.id] = if (strong) 1.0 else 0.5
        val p = strikePoint(b, part)
        sparkle.emit(p + Vec3(0.0, 0.0, 0.03 * fx), if (strong) 14 else 6, 0.35 * fx.coerceAtLeast(0.5), 0.6, 0.007f * orbScale().toFloat())
        if (!flash) return
        val (_, yaw) = anchor(b)
        val mallet = models["mallet"]?.clone(Entity.CloneOptions(true, true))?.also { it.setScale((0.32 * fx).toFloat()) }
            ?: model(MeshResource.createCylinder((0.3 * fx).toFloat(), 0.012f), redTrim)
        val holder = Entity().apply {
            val y = Math.toRadians(yaw)
            setPos(Vector3((p.x + sin(y) * 0.12 * fx).toFloat(), p.y.toFloat(), (p.z + cos(y) * 0.12 * fx).toFloat()))
            transform().eulerAngles = EulerAngles(0f, yaw.toFloat() + 90f, 0f)
            addChild(mallet)
        }
        root.addChild(holder)
        mallets += holder to 0.0
    }

    /** A damp: a soft white flash where the palm stops the bell. */
    fun damped(b: Bell) {
        swing[b.id] = 0.0
        sparkle.emit(strikePoint(b, Part.MIDDLE), 5, 0.12 * fx.coerceAtLeast(0.5), 0.4, 0.005f * orbScale().toFloat())
    }

    fun celebrate() {
        for (b in Rack.tierOf(1)) sparkle.emit(strikePoint(b, Part.MIDDLE) + Vec3(0.0, 0.3 * fx, 0.0), 8, 0.4 * fx.coerceAtLeast(0.5), 1.2, 0.008f * orbScale().toFloat(), Vec3(0.0, 0.2 * fx, 0.0))
    }

    /** Hides what a song or lesson left lit (lights, outlines), e.g. when this rack stops being the one played. */
    fun quiet() {
        notes(emptyList(), 0.0)
        outline(emptyMap(), null)
    }

    fun frame(dt: Double) {
        clock += dt
        for ((id, s) in swing) {
            if (s <= 0.001) continue
            val v = s * exp(-dt * 2.2)
            swing[id] = v
            // A small bell swings a little faster.
            val rate = 9 / fx.coerceIn(0.4, 1.0).let { kotlin.math.sqrt(it) }
            holders[id]?.getChildren()?.getOrNull(1)?.transform()?.eulerAngles = EulerAngles((v * 4 * sin(clock * rate)).toFloat(), 0f, 0f)
        }
        val keep = ArrayList<Pair<Entity, Double>>()
        for ((e, age) in mallets) {
            val a = age + dt
            if (a > 0.35) e.destroy() else {
                e.getChildren().firstOrNull()?.transform()?.eulerAngles = EulerAngles(0f, 0f, (-40 * (1 - a / 0.35)).toFloat())
                keep += e to a
            }
        }
        mallets.clear()
        mallets.addAll(keep)
        // Perfect rings: spread to 4x in 0.4 s and are gone.
        for (i in rings.indices) {
            val (e, age) = rings[i]
            if (age < 0) continue
            val a = age + dt
            if (a > 0.4) { e.enabled = false; rings[i] = e to -1.0; continue }
            e.setScale(((0.03 + 0.12 * a / 0.4) * fx.coerceAtLeast(0.5)).toFloat())
            rings[i] = e to a
        }
        sparkle.update(dt)
    }

    companion object {
        const val LEAD = 1.6
        const val FALL = 0.6
        /** Where a pitch bar's foot sits, relative to the top of the bell it belongs to (scaled with the rack). */
        const val PITCH_BAR_FOOT = -0.62f

        fun setMaterials(e: Entity, m: Material) {
            e.components[ModelComponent::class.java]?.materials?.let { mats -> for (i in 0 until mats.size) mats[i] = m }
            e.getChildren().forEach { setMaterials(it, m) }
        }
    }
}
