package com.vrgames.bianzhong.content

import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import com.pico.spatial.core.container.SpatialViewContent
import com.pico.spatial.core.ecs.DirectionalLightComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.ViewCoordinateSpace
import com.pico.spatial.core.ecs.event.SceneEvents
import com.pico.spatial.core.ecs.resource.TextureCreateOption
import com.pico.spatial.core.ecs.resource.TextureEncoding
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.lifecycle.Cancellable
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.tracking.DataProvider
import com.pico.spatial.tracking.hmd.HMDTrackingProvider
import com.pico.spatial.tracking.hand.HandJoint
import com.pico.spatial.tracking.hand.HandPose
import com.pico.spatial.tracking.hand.HandTrackingProvider
import com.vrgames.bianzhong.core.EyeHeight
import com.vrgames.bianzhong.core.HandJudge
import com.vrgames.bianzhong.core.HitGate
import com.vrgames.bianzhong.core.HandleFilter
import com.vrgames.bianzhong.core.HeldMallet
import com.vrgames.bianzhong.core.MalletHold
import com.vrgames.bianzhong.core.NearStrike
import com.vrgames.bianzhong.core.RenderOffset
import com.vrgames.bianzhong.core.RemoteMallet
import com.vrgames.bianzhong.core.RemoteMallets
import com.vrgames.bianzhong.core.Vec3
import com.vrgames.bianzhong.render.MalletView
import com.vrgames.bianzhong.render.HeldMalletView
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.content.SpatialViewAttachments
import com.pico.spatial.ui.foundation.content.toColor4
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.detectSpatialPointerEvent
import com.pico.spatial.ui.platform.LocalPhysicalLengthConverter
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import com.vrgames.bianzhong.GUIDE_ID
import com.vrgames.bianzhong.SCORE_ID
import com.vrgames.bianzhong.core.Part
import com.vrgames.bianzhong.game.AutoPilot
import com.vrgames.bianzhong.game.Game
import com.vrgames.bianzhong.render.HallView
import com.vrgames.bianzhong.render.Music
import com.vrgames.bianzhong.render.Sound
import com.vrgames.bianzhong.render.setPos
import com.vrgames.bianzhong.render.shared
import com.vrgames.bianzhong.render.transform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

/**
 * The music hall around the seated player (a full-immersion Stage). Every pinch on a bell counts
 * at the moment the fingers close (the raw finger-down event, with its own time), so the rhythm
 * judges the pinch itself and not when a gesture was recognized.
 */
@Composable
fun HallStage() {
    val context = LocalContext.current
    val converter = LocalPhysicalLengthConverter.current
    val navigator = LocalSpatialNavigator.current
    val main = remember { Handler(Looper.getMainLooper()) }
    val head = remember { HMDTrackingProvider() }
    val subscription = remember { arrayOfNulls<Cancellable>(1) }
    var view by remember { mutableStateOf<HallView?>(null) }
    val seat = remember { Seat() }
    // v0.3 (PICO 1118): a mallet for each hand; v0.5.0: they hover at the bells, worked from afar (core/RemoteMallet).
    val hands = remember { HandTrackingProvider() }
    val remote = remember { RemoteMallets() }
    // One stroke when a mallet and a pinch strike the same bell together.
    val gate = remember { HitGate() }
    // v0.6.0: the near rack's strokes, struck with mallets held in the hands.
    val nearStrike = remember { NearStrike() }
    val nearHands = remember { NearHands() }
    val fakes = remember { RemoteFakes() }
    val gone = remember { booleanArrayOf(false) }
    // v0.4.1: which hand pinched a bell (left 侧鼓, right 正鼓), told by the pinch event's own hand position.
    val bellHands = remember { BellHands(remote, gate) }
    val contentRef = remember { arrayOfNulls<SpatialViewContent>(1) }
    val panels = remember { HashMap<String, Entity>() }
    val appVersion = remember { runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty() }

    val toggleWindow: (String) -> Unit = { id ->
        val shown = Game.window
        if (shown != null) Game.closeWindow(shown)
        if (shown != id) {
            Game.windowShown(id)
            navigator.openWindowContainer(id)
        }
    }

    com.vrgames.bianzhong.platform.AppExit.TrackStage()
    DisposableEffect(Unit) {
        Game.init(context)
        com.vrgames.bianzhong.platform.AppExit.stageAlive = true
        Game.closeWindow = { id ->
            navigator.closeWindowContainer(id)
            Game.windowGone(id)
        }
        val hd = runCatching { head.start() }
        Log.i(TAG, "head tracking ${hd.getOrNull() ?: hd.exceptionOrNull()?.message}")
        AutoPilot.handHook = { bellHands.debugHand(it) }
        AutoPilot.handPinchHook = { spec -> bellHands.debugPinch(spec, readings(seat, latestHands(hands))) }
        // v0.5.0 test hooks: the head's aim, fake hands and synthetic swings into the remote mallets, the eyes measured again.
        AutoPilot.aimHook = { spec -> fakes.aim(spec, remote) }
        AutoPilot.rhandHook = { spec -> fakes.hand(spec, remote, bellHands) }
        AutoPilot.rswingHook = { spec ->
            fakes.swing(spec, remote) { h ->
                if (Game.malletsShown) malletHit(h, gate) else Log.i(INPUT_TAG, "mallet ${side(h.hand)} swing at bell ${h.bell} ignored: mallets are put away in ${Game.phase}")
            }
        }
        AutoPilot.replaceHook = { z -> seat.remeasure(z) }
        AutoPilot.nhandHook = { spec -> nearHands.debugHand(spec) }
        AutoPilot.nswingHook = { spec ->
            val hits = ArrayList<NearStrike.Event.Hit>()
            synchronized(nearStrike) { nearHands.debugSwing(spec, nearStrike) { hits += it } }
            for (h in hits) if (Game.malletsShown) heldHit(h, gate, nearHands) else Log.i(INPUT_TAG, "held mallet swing ignored: mallets are put away in ${Game.phase}")
        }
        onDispose {
            AutoPilot.nhandHook = null
            AutoPilot.nswingHook = null
            gone[0] = true
            AutoPilot.handHook = null
            AutoPilot.handPinchHook = null
            AutoPilot.aimHook = null
            AutoPilot.rhandHook = null
            AutoPilot.rswingHook = null
            AutoPilot.replaceHook = null
            com.vrgames.bianzhong.platform.AppExit.stageAlive = false
            runCatching { head.stop() }
            subscription[0]?.cancel()
            Game.closeWindow(SCORE_ID)
            Game.closeWindow(GUIDE_ID)
            Game.closeWindow = {}
        }
    }
    val lifecycle = androidx.compose.ui.platform.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val music = Music(context).also {
            it.muted = !Game.musicOn
            Game.music = it
        }
        val observer = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) music.resume() else if (e == androidx.lifecycle.Lifecycle.Event.ON_PAUSE) music.pause()
            // Home pressed mid-narration: the voice stops with the game (device test 2026-11-12). ON_STOP, as a window of
            // the game's own opening also pauses the stage.
            if (e == androidx.lifecycle.Lifecycle.Event.ON_STOP) Game.stopNarration()
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            music.release()
            Game.music = null
        }
    }
    LaunchedEffect(Game.faceRequest) { if (Game.faceRequest > 0) seat.again() }
    LaunchedEffect(Game.noteVersion) {
        val n = Game.note ?: return@LaunchedEffect
        kotlinx.coroutines.delay(if (n.length > 40) 9000 else 6000)
        if (Game.note == n) Game.note = null
    }
    // Panels: one explanation at a time.
    LaunchedEffect(Game.phase, Game.menuOpen, Game.note, Game.handsGuide, view) {
        fun show(id: String, on: Boolean) = panels[id]?.let { if (it.enabled != on) it.enabled = on }
        val ph = Game.phase
        show(PANEL_CARD, ph == Game.Phase.CARD)
        show(PANEL_INTRO, ph == Game.Phase.INTRO)
        show(PANEL_RESULT, ph == Game.Phase.RESULT)
        show(PANEL_HUD, ph == Game.Phase.TUTORIAL || ph == Game.Phase.RESTORE || ph == Game.Phase.COUNTIN || ph == Game.Phase.SONG || ph == Game.Phase.SHOW)
        show(PANEL_FREE, ph == Game.Phase.FREE)
        show(PANEL_EXHIBIT, ph == Game.Phase.EXHIBIT)
        view?.showStuds(ph == Game.Phase.FREE || ph == Game.Phase.TUTORIAL)
        // While a card is up in front of the rack, a pinch is for its buttons, never for a bell behind it.
        view?.pinchable(ph != Game.Phase.CARD && ph != Game.Phase.INTRO && ph != Game.Phase.RESULT)
        show(PANEL_NOTE, Game.note != null)
        show(PANEL_HANDS, Game.handsGuide)
        show(PANEL_MENU, true)
    }
    LaunchedEffect(Game.debugOpen) {
        when (Game.debugOpen ?: return@LaunchedEffect) {
            "score" -> if (Game.window != SCORE_ID) toggleWindow(SCORE_ID)
            "guide" -> if (Game.window != GUIDE_ID) toggleWindow(GUIDE_ID)
            "menu" -> Game.menuOpen = true
            "close" -> Game.window?.let { Game.closeWindow(it) }
        }
        Game.debugOpen = null
    }

    SpatialView(
        Modifier.pointerInput(Unit) {
            detectSpatialPointerEvent(context, TargetEntity.any()) { infos ->
                val v = view
                if (v != null) for (i in infos) {
                    if (!i.isDownEvent()) continue
                    val id = v.hitOf(i.targetedEntity) ?: continue
                    val f = id.split(":")
                    // v0.5.0: a pinch on a bell always counts, mallets or not (0.4.1 dropped every bell pinch while a hand
                    // was tracked, so with the tracker on nothing could ring); a mallet and a pinch together make one stroke.
                    if (f.size == 2 && f[0] == "exhibit") {
                        val at = i.uptimeMillis
                        main.post { Game.pinchExhibit(com.vrgames.bianzhong.core.BellKind.valueOf(f[1]), Part.MIDDLE, at) }
                    } else if (f.size == 3 && f[0] == "bell") {
                        val at = i.uptimeMillis
                        // v0.4.0 (PICO 1119: 「眼睛注视到一个编钟后，左手捏合是侧面，右手捏合为正面」): the hand that pinched says the
                        // part, wherever on the bell the eyes rest. v0.4.1: the hand is told by the event's own hand position
                        // (core/HandJudge), since the tracker's data can freeze; only when it cannot be told, the part looked at.
                        val now = android.os.SystemClock.uptimeMillis()
                        val raw = runCatching { i.inputDevicePose.rawPosition }.getOrNull()
                        val c = contentRef[0]
                        val conv = if (raw == null || c == null) null else runCatching {
                            c.convertPosition(Vector3(raw.x, raw.y, raw.z), ViewCoordinateSpace.Global, c.localSpatialCoordinateSpace)
                        }.getOrNull()
                        val rawHall = raw?.let { seat.toLocal(Vector3(it.x, it.y, it.z)) }
                        val convHall = conv?.let { seat.toLocal(it) }
                        val (l, r) = readings(seat, latestHands(hands))
                        val note = "$id id=${i.pointerId.value} kind=${runCatching { i.kind }.getOrNull()} raw=${raw?.let { "(%.3f,%.3f,%.3f)".format(it.x, it.y, it.z) }}"
                        main.post { bellHands.strike(now, f[1].toInt(), f[2] == "s", rawHall, convHall, l, r, at, note) }
                    }
                }
                false
            }
        },
        attachments = {
            AttachmentPanel(PANEL_CARD) { CardPanel(converter) }
            AttachmentPanel(PANEL_INTRO) { IntroPanel(converter) }
            AttachmentPanel(PANEL_HUD) { HudPanel(converter, toggleWindow) }
            AttachmentPanel(PANEL_FREE) { FreePanel(converter) }
            AttachmentPanel(PANEL_RESULT) { ResultPanel(converter, toggleWindow) }
            AttachmentPanel(PANEL_NOTE) { NotePanel(converter) }
            AttachmentPanel(PANEL_HANDS) { HandsPanel(converter) }
            AttachmentPanel(PANEL_EXHIBIT) { ExhibitPanel(converter) }
            AttachmentPanel(PANEL_MENU) {
                MenuPanel(converter, toggleWindow, faceMe = { Game.faceRequest++ }, quit = { com.vrgames.bianzhong.platform.AppExit.finishAll(context) }, version = appVersion)
            }
        },
        update = { _, attachments -> view?.let { attach(it, attachments, panels) } },
        initial = { content, attachments ->
            contentRef[0] = content
            runCatching {
                fun m(x: Float, y: Float, z: Float) = content.convertPosition(Vector3(x, y, z), ViewCoordinateSpace.Global, content.localSpatialCoordinateSpace)
                Log.i(INPUT_TAG, "view global -> scene: 0 ${m(0f, 0f, 0f)} x1000 ${m(1000f, 0f, 0f)} y1000 ${m(0f, 1000f, 0f)} z1000 ${m(0f, 0f, 1000f)}")
            }
            content.addEntity(Entity().apply {
                // v0.7.0: 950 lux (was 700): the bells stand in a hall with windows and lamps now, not in the dark.
                components.set(DirectionalLightComponent(Color(0xFFFFE2B8).toColor4(), 950f, false))
                components[TransformComponent::class.java]?.setEulerAngles(EulerAngles(-50f, -25f, 0f))
            })
            val tex = HashMap<String, TextureResource>()
            var ibl: TextureResource? = null
            withContext(Dispatchers.IO) {
                for (name in TEXTURES) {
                    runCatching { TextureResource.load("textures/$name.jpg", LoadType.FROM_ASSETS, TextureCreateOption()).shared() }
                        .onSuccess { tex[name] = it }
                        .onFailure { Log.i(TAG, "texture $name: ${it.message}") }
                }
                // v0.5.0: the hand icons over the remote mallets (tools/make_hand_icons.py).
                for (name in HAND_ICONS) {
                    runCatching { TextureResource.load("textures/$name.png", LoadType.FROM_ASSETS, TextureCreateOption()).shared() }
                        .onSuccess { tex[name] = it }
                        .onFailure { Log.i(TAG, "texture $name: ${it.message}") }
                }
                ibl = runCatching { TextureResource.load("textures/ibl_hall.ktx", LoadType.FROM_ASSETS, TextureCreateOption().apply { textureEncoding = TextureEncoding.LINEAR }).shared() }
                    .onFailure { Log.i(TAG, "ibl: ${it.message}") }.getOrNull()
            }
            val models = HashMap<String, Entity>()
            for (name in MODELS + PANEL_FRAMES.values.map { "panel_$it" }) {
                runCatching { Entity.loadSuspend("asset://models/$name.glb") }
                    .onSuccess { models[name] = it }
                    .onFailure { Log.i(TAG, "model $name: ${it.message}") }
            }
            val v = HallView(models, tex)
            ibl?.let { v.useIbl(it) }
            seat.root = v.root
            content.addEntity(v.root)
            attach(v, attachments, panels)
            Game.view = v
            val mallets = MalletView(v.root, tex)
            v.setNearMode(Game.nearRack)
            nearHands.view = HeldMalletView(v.nearRoot)
            var nearPanelKey = ""
            var nearPlacements = seat.placements
            Game.sound = Sound(v.root, v).also { it.load() }
            val started = runCatching { hands.start() }
            Log.i(INPUT_TAG, "hand tracking ${started.getOrNull() ?: started.exceptionOrNull()?.message}")
            val stamps = StampCheck()
            val lastPalms = arrayOfNulls<Vec3>(2)
            var placements = seat.placements
            view = v
            AutoPilot.ready()
            var lastOutline = ""
            fun frame(e: SceneEvents.Update) {
                val dt = e.deltaTime.toDouble().coerceIn(0.0, 0.1)
                val pose = runCatching { if (head.state == DataProvider.State.STARTED) head.latestData?.hmdPose else null }.getOrNull()
                seat.frame(pose?.position, pose?.rotation, e.deltaTime.toDouble().coerceIn(0.0, 1.0))
                Game.tick()
                // v0.5.0: the remote mallets. The head's forward ray picks the bell they wait at; each tracked hand swings
                // its mallet from afar (core/RemoteMallet). Everything here is in the hall's frame.
                val nowMs = android.os.SystemClock.uptimeMillis()
                val t = nowMs / 1000.0
                val data = runCatching { if (hands.state == DataProvider.State.STARTED) hands.latestData else null }.getOrNull()
                val hs = listOf(data?.left, data?.right)
                val palms = Array(2) { k -> runCatching { hs[k]?.joint(HandJoint.Index.PALM)?.position }.getOrNull()?.let { seat.toLocal(it) } }
                val moved = (0..1).any { k -> val a = palms[k]; val b = lastPalms[k]; a != null && (b == null || a.distanceTo(b) > RemoteMallet.SAME_M) }
                lastPalms[0] = palms[0]; lastPalms[1] = palms[1]
                val stamp = stamps.use(handStamp(data), moved)
                val eyeHall = pose?.position?.takeIf { EyeHeight.valid(it.x, it.y, it.z) }?.let { seat.toLocal(it) }
                val fwdHall = if (eyeHall == null) null else pose?.rotation?.let { seat.dirToLocal(it.rotateVector(Vector3(0f, 0f, -1f))) }
                val shown = Game.malletsShown
                // v0.6.0: the near rack hangs at minus the headset's render offset (core/RenderOffset), in the hall's frame,
                // pushed back by the player's 远一点/近一点; so it is seen where its numbers say and the hands meet it there.
                val nearMode = Game.nearRack
                val off = seat.dirToLocal(Vector3(RenderOffset.ROOM.x.toFloat(), RenderOffset.ROOM.y.toFloat(), RenderOffset.ROOM.z.toFloat()))
                val shift = Vec3(0.0, 0.0, -Game.nearShiftM)
                val nearAt = shift - off
                if (v.nearMode != nearMode) {
                    v.setNearMode(nearMode)
                    Game.sound?.relocate()
                    nearStrike.reset(0); nearStrike.reset(1)
                }
                if (v.nearOffset.distanceTo(nearAt) > 0.002) {
                    v.placeNear(nearAt)
                    Game.sound?.relocate()
                    Log.i(TAG, "near rack at ${HandJudge.fmt(nearAt)} (render offset in the hall ${HandJudge.fmt(off)}, distance setting ${"%.2f".format(Game.nearShiftM)} m)")
                }
                val nearVisible = Game.phase !in NEAR_HIDDEN
                v.showNear(nearVisible)
                val pk = "$nearMode|${HandJudge.fmt(nearAt)}|${panels.size}"
                if (pk != nearPanelKey) { nearPanelKey = pk; nearPanels(panels, nearMode, nearAt) }
                val outs = ArrayList<RemoteMallets.Outcome>()
                val poses = arrayOfNulls<com.vrgames.bianzhong.core.MalletPose>(2)
                val looks = arrayOfNulls<MalletView.Look>(2)
                val statuses = arrayOfNulls<RemoteMallet.Status>(2)
                var eyeUsedOrNull: Vec3? = null
                if (nearMode) synchronized(nearStrike) {
                    // The held mallets: each tracked hand's mallet, its head fed to the stroke detector (core/NearStrike).
                    nearStrike.spots = v.near.spots
                    // The hall placed again: the hands' readings jump in its frame; that is no swing.
                    if (seat.placements != nearPlacements) { nearPlacements = seat.placements; nearStrike.reset(0); nearStrike.reset(1) }
                    for (k in 0..1) {
                        val (st, hit) = nearHands.frame(k, t, hs[k], seat, shift, nearStrike, shown && nearVisible, dt)
                        statuses[k] = st
                        mallets.show(k, null, MalletView.Look(st, false), eyeHall ?: Vec3(0.0, 1.2, 0.0), t, false)
                        if (hit != null) main.post { heldHit(hit, gate, nearHands) }
                    }
                } else synchronized(remote) {
                    remote.spots = v.spots
                    // The hall was placed again (turned to the player, or lifted to the measured eyes): the hands' readings
                    // jump in its frame, so both rests are taken again rather than read as a swing.
                    if (seat.placements != placements) {
                        placements = seat.placements
                        outs += remote.recalibrate("the hall was placed again")
                    }
                    val eye = eyeHall ?: remote.eye
                    eyeUsedOrNull = eye
                    val fwd = fakes.aimDir(eye, remote) ?: fwdHall
                    remote.look(t, eye, fwd, Game.expectedBell(), Game.followBell())?.let { outs += it }
                    for (k in 0..1) {
                        if (fakes.has(k)) outs += fakes.feed(remote, k, t)
                        else remote.feed(k, t, palms[k], stamp)?.let { outs += it }
                        poses[k] = remote.pose(k, t)
                        val h = remote.hands[k]
                        looks[k] = MalletView.Look(h.status, h.handSpeed > TRAIL_SPEED)
                        statuses[k] = h.status
                    }
                }
                // Each hand's state for the panels (the guide card's live line, the HUD).
                if (statuses[0] != Game.malletL || statuses[1] != Game.malletR) main.post {
                    statuses[0]?.let { if (Game.malletL != it) Game.malletL = it }
                    statuses[1]?.let { if (Game.malletR != it) Game.malletR = it }
                }
                if (!nearMode) {
                    nearHands.hide()
                    for (k in 0..1) mallets.show(k, poses[k], looks[k]!!, eyeUsedOrNull ?: Vec3(0.0, 1.2, 0.0), t, shown)
                }
                for (o in outs) when (o) {
                    is RemoteMallets.Outcome.Hit -> if (shown) main.post { malletHit(o, gate) }
                        else Log.i(INPUT_TAG, "mallet ${side(o.hand)} swing at bell ${o.bell} ignored: mallets are put away in ${Game.phase}")
                    is RemoteMallets.Outcome.Touch -> if (shown) Log.i(INPUT_TAG, "mallet ${side(o.hand)} touched bell ${o.bell} too slow (${"%.2f".format(o.speed)} m/s < ${RemoteMallet.MIN_SPEED}) θ ${"%.1f".format(o.before)}->${"%.1f".format(o.after)}: silent")
                    is RemoteMallets.Outcome.State -> Log.i(INPUT_TAG, "mallet ${side(o.hand)} ${o.status} (${o.why})${o.rest?.let { " rest ${HandJudge.fmt(it)}" } ?: ""}")
                    is RemoteMallets.Outcome.Target -> Log.i(INPUT_TAG, "mallets -> bell ${o.to} (from ${o.from}, ${o.why}) flight ${"%.3f".format(o.flight)} s")
                }
                // v0.4.1: the tracker's readings for telling the hands of a pinch apart (fresh ones only count there).
                val ls = sampleOf(palms[0], data?.leftPinch)
                val rs = sampleOf(palms[1], data?.rightPinch)
                main.post { bellHands.frame(nowMs, eyeHall, ls, rs) }
                val (up, now) = Game.upcoming()
                v.notes(up, now)
                // Outlines: the lesson's next bell, the restore chapter's selection.
                val targets = HashMap<Int, Part?>()
                if (Game.phase == Game.Phase.TUTORIAL) Game.tutorial?.current?.let { targets[it.bell.id] = if (it.damp) null else it.part }
                if (Game.phase == Game.Phase.RESTORE) Game.restore?.let { r -> r.order.forEach { targets[it] = Part.MIDDLE } }
                if (Game.phase == Game.Phase.PRACTICE) Game.practice?.wanted?.let { targets[it] = Part.MIDDLE }
                val sel = if (Game.phase == Game.Phase.RESTORE || Game.phase == Game.Phase.PRACTICE) Game.selected else null
                val key = targets.entries.joinToString { "${it.key}${it.value}" } + "|$sel"
                if (key != lastOutline) {
                    lastOutline = key
                    v.outline(targets, sel)
                }
                v.frame(dt)
            }
            subscription[0] = content.subscribe(SceneEvents.Update::class.java) { e ->
                // After quitting, a frame already queued must not touch the destroyed hall.
                if (gone[0]) return@subscribe
                runCatching { frame(e) }.onFailure { Log.w(TAG, "frame: ${it.message}") }
            }
        },
    )
}

/** Textures loaded if present (see docs/素材来源.md). */
private val TEXTURES = listOf("hall", "floor", "shell_yuefang")
private val HAND_ICONS = listOf("hand_l", "hand_r", "hand_l_off", "hand_r_off")
/** Hand speed (m/s) above which the mallet head leaves a trail. */
private const val TRAIL_SPEED = 0.5
private val MODELS = listOf("sky", "shell_yuefang", "niu", "yong", "bo", "pillar", "rack", "drum", "qing", "mallet", "musician")
/** Thick bronze plaques behind the card panels (tools/panel3d); [PANEL_SIZES] are their insides. */
private val PANEL_FRAMES = mapOf(PANEL_CARD to "card", PANEL_INTRO to "intro", PANEL_RESULT to "result", PANEL_EXHIBIT to "exhibit", PANEL_FREE to "free")

private fun attach(v: HallView, a: SpatialViewAttachments, panels: HashMap<String, Entity>) {
    fun put(id: String, pos: Vector3, pitch: Float, yaw: Float = 0f) {
        val e = a.entity(id) ?: return
        if (panels[id] === e) return
        panels[id] = e
        v.root.addChild(e)
        e.setPos(pos)
        PANEL_FRAMES[id]?.let { name -> v.models["panel_$name"]?.let { frame -> frame.setPos(Vector3(0f, 0f, -0.006f)); e.addChild(frame); v.lightUp(frame) } }
        e.transform().eulerAngles = EulerAngles(pitch, yaw, 0f)
    }
    // Hall frame (the player's feet at the origin, facing -z). Cards at eye height in front of the
    // middle row; the hud low in front, tilted up, clear of the bells; notes above the middle row.
    put(PANEL_CARD, Vector3(0f, 1.18f, -0.85f), 0f)
    put(PANEL_INTRO, Vector3(0f, 1.18f, -0.85f), 0f)
    put(PANEL_RESULT, Vector3(0f, 1.18f, -0.85f), 0f)
    put(PANEL_HUD, Vector3(0f, 0.72f, -0.62f), -38f)
    put(PANEL_FREE, Vector3(0f, 0.72f, -0.62f), -38f)
    put(PANEL_NOTE, Vector3(0f, 1.66f, -1.05f), 8f)
    // v0.5.0: the 「举起双手」 card, 8 cm under the eyes (the hall's root is put at the measured eyes − 1.2 m), 0.75 m ahead.
    put(PANEL_HANDS, Vector3(0f, SEAT_EYE - 0.08f, -0.75f), 0f)
    put(PANEL_EXHIBIT, Vector3(0f, 1.28f, -0.92f), 0f)
    put(PANEL_MENU, Vector3(-0.42f, 0.7f, -0.5f), -40f, 30f)
}

/**
 * Where the player sits and which way the hall faces: turned once to the mean heading of the first second of tracking,
 * and again on 「把编钟转到我正前方」. v0.5.0: the hall's root (the floor of the hall frame) is put [SEAT_EYE] under the
 * eyes measured by core/EyeHeight (0.4.1 put it at the room origin's y 0, wrong whenever the origin is not the floor).
 */
private class Seat {
    var root: Entity? = null
    private var placed = false
    private val headings = ArrayList<Float>()
    private var started = 0L
    private var eyes = EyeHeight()
    private var eyeY: Float? = null
    /** Test hook ("replace"): the head reads all zeros until then, as a headset may right after tracking starts. */
    private var zeroUntil = 0L

    fun again() {
        placed = false
        headings.clear()
    }

    /** Test hook ("replace"): measure the eyes and place the hall again, the head reading zeros for [zeroS] seconds. */
    fun remeasure(zeroS: Double) {
        eyes = EyeHeight()
        eyeY = null
        zeroUntil = android.os.SystemClock.uptimeMillis() + (zeroS * 1000).toLong()
        again()
        Log.i(TAG, "eyes: measuring again, head reads zeros for $zeroS s")
    }

    private var placedAt = Vector3(0f, 0f, 0f)
    private var facing = 0f
    /** Counts every move of the hall's root (placed, turned again, lifted to the measured eyes). */
    @Volatile var placements = 0; private set

    /** The hall frame's floor: the measured eyes − [SEAT_EYE] (a seated eye until they are measured). */
    private fun floorY() = (eyeY ?: EyeHeight.FALLBACK) - SEAT_EYE

    /** A tracked point into the hall's frame (its root: under the eyes, turned to [facing]). */
    fun toLocal(p: Vector3): Vec3 {
        val dx = (p.x - placedAt.x).toDouble(); val dz = (p.z - placedAt.z).toDouble()
        val a = Math.toRadians(facing.toDouble())
        return Vec3(dx * cos(a) - dz * sin(a), (p.y - placedAt.y).toDouble(), dx * sin(a) + dz * cos(a))
    }

    /** v0.5.0: a direction (the head's forward) into the hall's frame. */
    fun dirToLocal(d: Vector3): Vec3 {
        val a = Math.toRadians(facing.toDouble())
        return Vec3(d.x * cos(a) - d.z * sin(a), d.y.toDouble(), d.x * sin(a) + d.z * cos(a))
    }

    fun frame(eyeRaw: Vector3?, rot: Quat?, dt: Double) {
        val eye = if (android.os.SystemClock.uptimeMillis() < zeroUntil) Vector3(0f, 0f, 0f) else eyeRaw
        if (eyes.feed(eye?.x, eye?.y, eye?.z, dt)) {
            eyeY = eyes.value
            if (placed) {
                placedAt = Vector3(placedAt.x, floorY(), placedAt.z)
                root?.setPos(placedAt)
                placements++
            }
            Log.i(TAG, "eyes at ${eyes.value} (${if (eyes.guessed) "fallback" else "measured"}): hall root y ${floorY()}, panels' eye line ${eyes.value} m (room)${if (placed) "" else ", hall not placed yet"}")
        }
        // Debug only: turn and lift the hall so the emulator's standing camera sees it as seated.
        val view = Game.debugView?.split(",")?.mapNotNull { it.trim().toFloatOrNull() }
        if (view != null && view.size >= 2) {
            root?.setPos(Vector3(placedAt.x, view[1], placedAt.z))
            root?.transform()?.eulerAngles = EulerAngles(0f, facing + view[0], 0f)
            return
        }
        val look = Game.debugLook
        if (look != null) {
            root?.transform()?.eulerAngles = EulerAngles(0f, look.first.toFloat(), 0f)
            return
        }
        if (placed || rot == null || eye == null) return
        // A pose of zeros says nothing about where the player sits or looks.
        if (!EyeHeight.valid(eye.x, eye.y, eye.z)) return
        val f = rot.rotateVector(Vector3(0f, 0f, -1f))
        if (hypot(f.x, f.z) < 0.2f) return
        if (headings.isEmpty()) started = android.os.SystemClock.uptimeMillis()
        headings += Math.toDegrees(atan2(-f.x, -f.z).toDouble()).toFloat()
        if (android.os.SystemClock.uptimeMillis() - started < 1000) return
        val s = headings.sumOf { sin(Math.toRadians(it.toDouble())) }
        val c = headings.sumOf { cos(Math.toRadians(it.toDouble())) }
        facing = Math.toDegrees(atan2(s, c)).toFloat()
        placed = true
        placements++
        placedAt = Vector3(eye.x, floorY(), eye.z)
        root?.let {
            it.setPos(placedAt)
            it.transform().eulerAngles = EulerAngles(0f, facing, 0f)
        }
        Log.i(TAG, "facing ${headings.size} samples, mean $facing, eye $eye, eye height ${eyeY ?: "not measured yet, ${EyeHeight.FALLBACK}"}: hall root y ${floorY()}")
    }
}

private fun android.content.Context.findActivity(): android.app.Activity? {
    var c: android.content.Context? = this
    while (c is android.content.ContextWrapper) {
        if (c is android.app.Activity) return c
        c = c.baseContext
    }
    return null
}

private const val TAG = "BellStage"
/** The hall frame puts the eyes this high over its floor (the seat's). */
private const val SEAT_EYE = 1.2f
/** Every pinch the stage sees (kept in release builds, for on-device reports). */
private const val INPUT_TAG = "BellInput"
/** v0.6.0: the near rack goes while a card stands where it hangs (and in the exhibit). */
private val NEAR_HIDDEN = setOf(Game.Phase.CARD, Game.Phase.INTRO, Game.Phase.RESULT, Game.Phase.EXHIBIT)

/**
 * v0.6.0: with the near rack, the panels that stood low in front (the HUD, free play's, the 「举起双手」 card) would hang in
 * its bells and in the mallets' way: they go above it, tilted to the eyes (true places, hall frame, + where the near
 * rack's frame sits). Back where they were with the hall's rack.
 */
private val NEAR_PANELS = mapOf(
    PANEL_HUD to (Vec3(0.0, 1.40, -0.72) to 12f),
    PANEL_FREE to (Vec3(0.0, 1.36, -0.72) to 12f),
    PANEL_HANDS to (Vec3(0.0, 1.40, -0.63) to 12f),
)
private val panelHomes = HashMap<String, Pair<Vector3, EulerAngles>>()

private fun nearPanels(panels: HashMap<String, Entity>, near: Boolean, at: Vec3) {
    for ((id, place) in NEAR_PANELS) {
        val e = panels[id] ?: continue
        val tr = e.transform()
        val home = panelHomes.getOrPut(id) { Vector3(tr.position.x, tr.position.y, tr.position.z) to tr.eulerAngles }
        if (near) {
            val p = place.first + at
            e.setPos(Vector3(p.x.toFloat(), p.y.toFloat(), p.z.toFloat()))
            tr.eulerAngles = EulerAngles(place.second, 0f, 0f)
        } else {
            e.setPos(home.first)
            tr.eulerAngles = home.second
        }
    }
}

/** v0.6.0: a held mallet's stroke on the near rack (main thread): through the gate, then [Game.pinch] like any stroke. */
private fun heldHit(h: NearStrike.Event.Hit, gate: HitGate, hands: NearHands) {
    val at = (h.at * 1000).toLong()
    if (!gate.pass(h.bell, at, HitGate.Source.MALLET)) {
        Log.i(INPUT_TAG, "held mallet ${side(h.hand)} stroke on bell ${h.bell} dropped: struck within ${HitGate.WINDOW_MS} ms (one stroke)")
        return
    }
    val vol = NearStrike.volume(h.speed)
    Log.i(INPUT_TAG, "held mallet ${side(h.hand)} strikes near bell ${h.bell} ${h.part} at ${"%.2f".format(h.speed)} m/s, ${"%.1f".format(h.lateral * 100)} cm off the middle, volume ${"%.2f".format(vol)} at=$at")
    Game.pinch(h.bell, h.part, at, HitGate.Source.MALLET, vol)
    Game.malletLanded()
    hands.view?.struck(h.hand)
}

/**
 * v0.6.0: both hands' held mallets: the joints read in the near rack's frame (hall frame minus the distance setting:
 * hands are where they truly are; the rack is drawn shifted by the render offset so it is too), the handle smoothed
 * (core/HandleFilter), the head fed to the stroke detector on each new tracker reading. A hand whose readings stop
 * changing for [FROZEN_S] is frozen: its mallet strikes nothing until they move again. Debug builds: a fake hand
 * (`nhand`) and synthetic swings (`nswing`).
 */
private class NearHands {
    var view: HeldMalletView? = null
    private val filters = Array(2) { HandleFilter() }
    private val lastPalm = arrayOfNulls<Vec3>(2)
    private val changedAt = DoubleArray(2)
    private val lastStatus = arrayOfNulls<RemoteMallet.Status>(2)
    /** Debug: a fake hand's palm (hall frame) and whether it is a left hand. */
    private val fakes = arrayOfNulls<Vec3>(2)
    private var wiggle = 0
    private var fedTo = DoubleArray(2)

    fun hide() { for (k in 0..1) view?.show(k, null, false, 0.0) }

    fun frame(k: Int, t: Double, pose: HandPose?, seat: Seat, shift: Vec3, strike: NearStrike, live: Boolean, dt: Double): Pair<RemoteMallet.Status, NearStrike.Event.Hit?> {
        val hold = fakes[k]?.let { fakeHold(k, it, shift) } ?: pose?.let { readHold(k, it, seat, shift) }
        val left = k == 0
        if (hold == null) {
            filters[k].reset()
            lastPalm[k] = null
            strike.feed(k, t, null)
            view?.show(k, null, false, dt)
            return status(k, RemoteMallet.Status.NO_HAND) to null
        }
        val palm = hold.grip
        val prev = lastPalm[k]
        val fresh = prev == null || prev.distanceTo(palm) > 1e-5
        if (fresh) { lastPalm[k] = palm; changedAt[k] = t }
        val frozen = t - changedAt[k] > FROZEN_S
        val h = filters[k].filter(t, hold.handle)
        val bar = (hold.bar - h * hold.bar.dot(h)).normalized().takeIf { it.length() > 0.5 } ?: hold.bar
        val shown = MalletHold(hold.grip, h, bar, hold.grip + h * HeldMallet.LENGTH)
        view?.show(k, shown, live, dt)
        if (!live || frozen) {
            strike.feed(k, t, null)
            return status(k, if (frozen) RemoteMallet.Status.FROZEN else RemoteMallet.Status.READY) to null
        }
        var hit: NearStrike.Event.Hit? = null
        if (fresh) when (val e = strike.feed(k, t, shown.head)) {
            is NearStrike.Event.Hit -> hit = e
            is NearStrike.Event.Touch -> Log.i(INPUT_TAG, "held mallet ${side(k)} touched near bell ${e.bell} too slowly (${"%.2f".format(e.speed)} < ${NearStrike.MIN_SPEED} m/s): silent")
            null -> {}
        }
        return status(k, RemoteMallet.Status.READY) to hit
    }

    private fun status(k: Int, s: RemoteMallet.Status): RemoteMallet.Status {
        if (lastStatus[k] != s) {
            Log.i(INPUT_TAG, "held mallet ${side(k)}: ${lastStatus[k]} -> $s")
            lastStatus[k] = s
        }
        return s
    }

    private fun readHold(k: Int, p: HandPose, seat: Seat, shift: Vec3): MalletHold? {
        fun j(i: HandJoint.Index) = runCatching { p.joint(i)?.position }.getOrNull()?.let { seat.toLocal(it) - shift }
        val palm = j(HandJoint.Index.PALM) ?: return null
        val wrist = j(HandJoint.Index.WRIST) ?: return null
        val index = j(HandJoint.Index.INDEX_PROXIMAL) ?: return null
        val middle = j(HandJoint.Index.MIDDLE_PROXIMAL) ?: return null
        val little = j(HandJoint.Index.LITTLE_PROXIMAL) ?: return null
        return HeldMallet.hold(palm, wrist, index, middle, little, k == 0)
    }

    /** A fake hand at [palm] (hall frame), thumb up, fingers ahead and a little down. */
    private fun fakeHold(k: Int, palm0: Vec3, shift: Vec3): MalletHold? {
        val palm = palm0 - shift + Vec3(if (wiggle++ % 2 == 0) 0.0002 else -0.0002, 0.0, 0.0)
        val f = Vec3(0.0, -0.35, -1.0).normalized()
        val n = if (k == 0) Vec3(1.0, 0.0, 0.0) else Vec3(-1.0, 0.0, 0.0)
        val a = if (k == 0) n.cross(f) else f.cross(n)
        return HeldMallet.hold(palm, palm - f * 0.07, palm + f * 0.035 + a * 0.035, palm + f * 0.04, palm + f * 0.03 - a * 0.04, k == 0)
    }

    /** Debug `nhand --es id "L|R,x,y,z|off"`: a fake hand at x, y, z from the eyes (hall frame: x right, y up, z back). */
    fun debugHand(spec: String) {
        val p = spec.split(",").map { it.trim() }
        if (p[0] == "off") { fakes.fill(null); Log.i(AutoPilot.TAG, "nhand fakes off"); return }
        val k = if (p[0].uppercase() == "L") 0 else 1
        if (p.getOrNull(1) == "off" || p.size < 4) { fakes[k] = null; Log.i(AutoPilot.TAG, "nhand ${side(k)} off"); return }
        fakes[k] = Vec3(p[1].toDouble(), SEAT_EYE + p[2].toDouble(), p[3].toDouble())
        Log.i(AutoPilot.TAG, "nhand ${side(k)} fake palm ${HandJudge.fmt(fakes[k]!!)} (hall frame)")
    }

    /**
     * Debug `nswing --es id "L|R,bell,m|s[,speed]"`: hand L or R's mallet head driven into that near bell's face (its
     * middle, or 0.7 of the way to its right edge) at speed m/s (0.8), from 12 cm in front to 3 cm through, in 5 ms
     * steps, through the same detector as the tracker's readings; logs what it gave.
     */
    fun debugSwing(spec: String, strike: NearStrike, hit: (NearStrike.Event.Hit) -> Unit) {
        val p = spec.split(",").map { it.trim() }
        val k = if (p[0].uppercase() == "L") 0 else 1
        val bell = p.getOrNull(1)?.toIntOrNull() ?: return
        val side = p.getOrNull(2) == "s"
        val speed = p.getOrNull(3)?.toDoubleOrNull() ?: 0.8
        val s = strike.spots.firstOrNull { it.bell == bell } ?: return
        val base = s.centre + s.right * (if (side) 0.7 * s.width / 2 else 0.0)
        var t = maxOf(android.os.SystemClock.uptimeMillis() / 1000.0, fedTo[k] + 0.2)
        strike.feed(k, t, null)
        var d = 0.12
        val got = ArrayList<NearStrike.Event>()
        while (d > -0.03) {
            strike.feed(k, t, base + s.facing * (d + HeldMallet.STRIKE_R))?.let { got += it }
            t += 0.005
            d -= speed * 0.005
        }
        strike.feed(k, t, null)
        fedTo[k] = t
        Log.i(AutoPilot.TAG, "nswing ${side(k)} bell $bell ${if (side) "side" else "middle"} at $speed m/s: ${got.joinToString { e -> when (e) { is NearStrike.Event.Hit -> "STRIKE bell ${e.bell} ${e.part} ${"%.2f".format(e.speed)} m/s"; is NearStrike.Event.Touch -> "touch bell ${e.bell} ${"%.2f".format(e.speed)} m/s" } }.ifEmpty { "nothing" }}")
        got.filterIsInstance<NearStrike.Event.Hit>().forEach(hit)
    }

    companion object {
        const val FROZEN_S = 0.25
    }
}

private fun latestHands(hands: HandTrackingProvider): com.pico.spatial.tracking.hand.HandTrackingData? =
    runCatching { if (hands.state == DataProvider.State.STARTED) hands.latestData else null }.getOrNull()

private fun sampleOf(palm: Vec3?, pinch: com.pico.spatial.tracking.hand.HandPinch?): HandJudge.HandSample? =
    if (palm == null && pinch == null) null else HandJudge.HandSample(palm, pinch?.pinchValue?.toDouble(), pinch?.isReady == true)

/** Both hands' readings in the hall's frame (palm, pinch strength, isReady). */
private fun readings(seat: Seat, h: com.pico.spatial.tracking.hand.HandTrackingData?): Pair<HandJudge.HandSample?, HandJudge.HandSample?> {
    fun palm(p: HandPose?) = runCatching { p?.joint(HandJoint.Index.PALM)?.position }.getOrNull()?.let { seat.toLocal(it) }
    return sampleOf(palm(h?.left), h?.leftPinch) to sampleOf(palm(h?.right), h?.rightPinch)
}

/**
 * v0.4.1: the hand of a pinch on a bell, through [HandJudge] (main thread only), in the hall's frame (the seat faces
 * -z there): left hand 侧鼓, right hand 正鼓, else the part looked at. Every decision is logged (tag BellInput). Debug
 * builds: fake hands from the test hook stand in for the tracker's, and a fake pinch goes through the same [strike].
 */
private class BellHands(private val remote: RemoteMallets, private val gate: HitGate) {
    val judge = HandJudge()
    private var eye: Vec3? = null
    private var lastSampleAt = 0L

    private class Fake(val palm: Vec3, val from: Double?, val to: Double?, val ready: Boolean, val live: Boolean)
    private val fakes = arrayOfNulls<Fake>(2)
    private var wiggle = 0

    fun frame(now: Long, eye: Vec3?, l: HandJudge.HandSample?, r: HandJudge.HandSample?) {
        this.eye = eye
        judge.body(eye, 0.0)
        sample(now, l, r)
    }

    private fun sample(now: Long, l: HandJudge.HandSample?, r: HandJudge.HandSample?, pinchOf: (Fake) -> Double? = { it.to }) {
        judge.sample(now, fakes[0]?.let { fake(it, pinchOf(it)) } ?: l, fakes[1]?.let { fake(it, pinchOf(it)) } ?: r)
        lastSampleAt = now
    }

    private fun fake(f: Fake, pinch: Double?): HandJudge.HandSample {
        // A followed hand never reads exactly the same twice; a frozen one always does.
        val p = if (f.live) f.palm + Vec3(if (wiggle++ % 2 == 0) 0.0 else 0.0005, 0.0, 0.0) else f.palm
        return HandJudge.HandSample(p, pinch, f.ready)
    }

    /**
     * A pinch on [bell] at [at] (the event's time), the eyes on its side if [gazeSide]: [raw] the event's hand
     * position as given and [conv] converted to the scene, both in the hall's frame; whichever is within reach is used.
     */
    fun strike(now: Long, bell: Int, gazeSide: Boolean, raw: Vec3?, conv: Vec3?, l: HandJudge.HandSample?, r: HandJudge.HandSample?, at: Long, note: String): Pair<HandJudge.Verdict, Part> {
        sample(now, l, r)
        val (pos, used) = when {
            conv != null && judge.reachable(conv) -> conv to "conv"
            raw != null && judge.reachable(raw) -> raw to "raw"
            else -> conv to "none"
        }
        val v = judge.which(now, pos)
        val gazePart = if (gazeSide) Part.SIDE else Part.MIDDLE
        val part = when (v.hand) { 0 -> Part.SIDE; 1 -> Part.MIDDLE; else -> gazePart }
        val rule = if (v.hand >= 0) v.rule.code else "gaze"
        val hand = when (v.hand) { 0 -> "left"; 1 -> "right"; else -> "?" }
        val t = now / 1000.0
        val speeds = synchronized(remote) { remote.hands.joinToString("/") { "%.2f".format(it.handSpeed) } }
        Log.i(INPUT_TAG, "pinch $note at=$at rule=$rule hand=$hand gazePart=$gazePart -> part=$part raw=${raw?.let { HandJudge.fmt(it) }} conv=${conv?.let { HandJudge.fmt(it) }} used=$used eye=${eye?.let { HandJudge.fmt(it) }} handSpeed L/R=$speeds ${v.detail}")
        if (v.hand >= 0) Game.handsSeen = true
        // v0.5.0: a fist closing in the middle of that hand's swing is not a pinch.
        if (synchronized(remote) { remote.pinchDuringSwing(v.hand, t) }) {
            Log.i(INPUT_TAG, "pinch on bell $bell dropped: the $hand hand was swinging its mallet (faster than ${RemoteMallet.FIST_SPEED} m/s within ${(RemoteMallet.FIST_WINDOW_S * 1000).toInt()} ms)")
            return v to part
        }
        if (!gate.pass(bell, at, HitGate.Source.PINCH)) {
            Log.i(INPUT_TAG, "pinch on bell $bell dropped: a mallet struck it within ${HitGate.WINDOW_MS} ms (one stroke)")
            return v to part
        }
        Game.pinch(bell, part, at)
        // Both mallets fly to the pinched bell and wait there a moment.
        synchronized(remote) { remote.force(t, bell, RemoteMallets.PINCH_HOLD_S) }?.let {
            Log.i(INPUT_TAG, "mallets -> bell ${it.to} (from ${it.from}, ${it.why}) flight ${"%.3f".format(it.flight)} s, held ${RemoteMallets.PINCH_HOLD_S} s")
        }
        return v to part
    }

    /** Debug: `hand --es id "L|R,x,y,z,pinch,ready|notready,live|frozen"` (x, y, z from the eyes: x right, y up, z back), pinch "0.55" or rising "0.2>0.8"; "L,off" or "off" to drop them. */
    fun debugHand(spec: String) {
        val p = spec.split(",").map { it.trim() }
        if (p[0] == "off") {
            fakes.fill(null)
            Log.i(AutoPilot.TAG, "hand fakes off")
            return
        }
        val k = if (p[0].uppercase() == "L") 0 else 1
        if (p.getOrNull(1) == "off" || p.size < 4) {
            fakes[k] = null
            Log.i(AutoPilot.TAG, "hand ${p[0]} fake off")
            return
        }
        val rel = Vec3(p[1].toDouble(), p[2].toDouble(), p[3].toDouble())
        val pinch = p.getOrNull(4)?.split(">")?.map { it.toDoubleOrNull() }
        val ready = p.getOrNull(5) != "notready"
        val live = p.getOrNull(6) != "frozen"
        val palm = HandJudge.fromSeat(eye ?: Vec3(0.0, 1.2, 0.0), 0.0, rel)
        fakes[k] = Fake(palm, pinch?.firstOrNull(), pinch?.lastOrNull(), ready, live)
        Log.i(AutoPilot.TAG, "hand ${if (k == 0) "L" else "R"} fake palm=${HandJudge.fmt(palm)} pinch=${pinch?.firstOrNull()}>${pinch?.lastOrNull()} ready=$ready ${if (live) "live" else "frozen"} (eye=${eye?.let { HandJudge.fmt(it) }})")
    }

    /**
     * Debug: `handpinch --es id "<bell>,m|s,x,y,z"`: a pinch on that bell with the eyes on its middle (m) or side (s),
     * by a hand at x, y, z from the eyes, through the same [strike] as a real one. The 200 ms before it are filled in
     * for fake hands first (the emulator draws about one frame a second).
     */
    fun debugPinch(spec: String, hands: Pair<HandJudge.HandSample?, HandJudge.HandSample?>) {
        val p = spec.split(",").map { it.trim() }
        val bell = p[0].toInt()
        val gazeSide = p.getOrNull(1) == "s"
        val rel = if (p.size >= 5) Vec3(p[2].toDouble(), p[3].toDouble(), p[4].toDouble()) else null
        val now = android.os.SystemClock.uptimeMillis()
        if (fakes.any { it != null }) {
            for (back in listOf(180L, 140L, 100L, 60L, 20L)) {
                val t = now - back
                if (t <= lastSampleAt) continue
                val u = 1.0 - back / 180.0
                sample(t, hands.first, hands.second) { f -> if (f.from == null || f.to == null) f.to else f.from + (f.to - f.from) * u }
            }
        }
        val pos = rel?.let { HandJudge.fromSeat(eye ?: Vec3(0.0, 1.2, 0.0), 0.0, it) }
        val (v, part) = strike(now, bell, gazeSide, null, pos, hands.first, hands.second, now, "bell:$bell:${if (gazeSide) "s" else "m"} kind=debug")
        Log.i(AutoPilot.TAG, "handpinch result bell=$bell rule=${if (v.hand >= 0) v.rule.code else "gaze"} hand=${when (v.hand) { 0 -> "L"; 1 -> "R"; else -> "-" }} part=$part")
    }
}

private fun side(hand: Int) = if (hand == 0) "L" else "R"

/** v0.5.0: a remote mallet's strike (main thread): through the gate, then the same [Game.pinch] as a pinch, louder the faster. */
private fun malletHit(h: RemoteMallets.Outcome.Hit, gate: HitGate) {
    val at = (h.at * 1000).toLong()
    if (!gate.pass(h.bell, at, HitGate.Source.MALLET)) {
        Log.i(INPUT_TAG, "mallet ${side(h.hand)} strike on bell ${h.bell} dropped: pinched within ${HitGate.WINDOW_MS} ms (one stroke)")
        return
    }
    val vol = RemoteMallet.volume(h.speed)
    Log.i(INPUT_TAG, "mallet ${side(h.hand)} strikes bell ${h.bell} ${h.part} at ${"%.2f".format(h.speed)} m/s${if (h.speed >= RemoteMallet.STRONG_SPEED) " (strong)" else ""} volume ${"%.2f".format(vol)} θ ${"%.1f".format(h.before)}->${"%.1f".format(h.after)}${if (h.inFlight) " during the flight" else ""} at=$at")
    Game.pinch(h.bell, h.part, at, HitGate.Source.MALLET, vol)
    Game.malletLanded()
}

/** The hand tracker's own time of its data, if this SDK gives it (an internal getter, read once by reflection). */
private val stampGetter: java.lang.reflect.Method? by lazy {
    runCatching { com.pico.spatial.tracking.hand.HandTrackingData::class.java.getMethod("getTimestamp\$tracking_release") }.getOrNull()
}

private fun handStamp(d: com.pico.spatial.tracking.hand.HandTrackingData?): Long? =
    if (d == null) null else runCatching { stampGetter?.invoke(d) as? Long }.getOrNull()

/**
 * Whether the tracker's time stamps can be trusted to tell a repeated reading: only once they have changed a few times,
 * and never again if a palm moved under an unchanged stamp.
 */
private class StampCheck {
    private var last: Long? = null
    private var changes = 0
    private var broken = false

    fun use(stamp: Long?, palmsMoved: Boolean): Long? {
        if (stamp == null || broken) return null
        val prev = last
        last = stamp
        if (prev != null && stamp == prev && palmsMoved) {
            broken = true
            Log.i(INPUT_TAG, "hand data time stamps unchanged while a palm moved: not used")
            return null
        }
        if (prev != null && stamp != prev) changes++
        return if (changes >= 3) stamp else null
    }
}

/**
 * Debug builds: fake hands for the remote mallets (`rhand`), synthetic swings (`rswing`) and the head's aim (`aim`), all
 * through the same [RemoteMallets] as the tracker's data. The emulator draws about a frame a second, so motion is fed
 * in small time steps within one call, and a live fake hand is filled in between frames.
 */
private class RemoteFakes {
    private class Fake(var palm: Vec3, val live: Boolean, var fedTo: Double)

    private val fakes = arrayOfNulls<Fake>(2)
    private var wiggle = 0
    /** `aim`: a bell to look at, or a direction (yaw right, pitch up, degrees). */
    private var aimBell: Int? = null
    private var aimYawPitch: Pair<Double, Double>? = null

    fun has(k: Int) = fakes[k] != null

    /** A live hand is never read exactly the same twice (0.2 mm apart); a frozen one always is. */
    private fun jitter(p: Vec3) = p + Vec3(if (wiggle++ % 2 == 0) 0.0002 else -0.0002, 0.0, 0.0)

    /** This frame's readings of fake hand [k]: a live one in 10 ms steps since the last, a frozen one its same palm. */
    fun feed(r: RemoteMallets, k: Int, t: Double): List<RemoteMallets.Outcome> {
        val f = fakes[k] ?: return emptyList()
        val out = ArrayList<RemoteMallets.Outcome>()
        if (!f.live) {
            r.feed(k, t, f.palm)?.let { out += it }
            return out
        }
        var s = max(f.fedTo, t - 10.0) + STEP_S
        while (s <= t + 1e-9) {
            r.feed(k, s, jitter(f.palm))?.let { out += it }
            f.fedTo = s
            s += STEP_S
        }
        return out
    }

    /** The head's forward ray the test asks for (null: the headset's own). */
    fun aimDir(eye: Vec3, r: RemoteMallets): Vec3? {
        aimBell?.let { b -> return r.spot(b)?.let { (it.centre - eye).normalized() } }
        return aimYawPitch?.let { (yaw, pitch) ->
            val y = Math.toRadians(yaw); val p = Math.toRadians(pitch)
            Vec3(sin(y) * cos(p), sin(p), -cos(y) * cos(p))
        }
    }

    /** `aim --es id "<bell>|yaw,pitch|off"`: the head's ray, then 0.3 s of frames (10 ms steps) for the picker; logs the target. */
    fun aim(spec: String, r: RemoteMallets) {
        val p = spec.split(",").map { it.trim() }
        when {
            p[0] == "off" -> { aimBell = null; aimYawPitch = null; Log.i(AutoPilot.TAG, "aim off: the headset's own ray again"); return }
            p.size >= 2 -> { aimBell = null; aimYawPitch = (p[0].toDoubleOrNull() ?: 0.0) to (p[1].toDoubleOrNull() ?: 0.0) }
            else -> { aimBell = p[0].toIntOrNull(); aimYawPitch = null }
        }
        synchronized(r) {
            val before = r.target
            val t0 = max(android.os.SystemClock.uptimeMillis() / 1000.0, r.hands.maxOf { it.clockNow() })
            val eye = r.eye
            val fwd = aimDir(eye, r) ?: return
            var sw: RemoteMallets.Outcome.Target? = null
            for (i in 1..30) r.look(t0 + i * 0.01, eye, fwd, Game.expectedBell(), Game.followBell())?.let { sw = it }
            val ang = r.spot(r.target)?.let { com.vrgames.bianzhong.core.TargetPicker.angleDeg(fwd, it.centre - eye) }
            val got = sw
            if (got != null) Log.i(AutoPilot.TAG, "aim $spec: target bell ${got.to} (was ${got.from}, ${got.why}), flight ${"%.3f".format(got.flight)} s, ${"%.1f".format(ang ?: -1.0)}° off the ray")
            else Log.i(AutoPilot.TAG, "aim $spec: target stays bell ${r.target} (was $before; expected ${Game.expectedBell()}, follow ${Game.followBell()}), ${"%.1f".format(ang ?: -1.0)}° off the ray")
        }
    }

    /**
     * `rhand --es id "L|R,x,y,z,live|frozen|off"`: a fake hand at x, y, z from the eyes (x right, y up, z back) into the
     * remote mallets (and the pinch judge). live: 0.4 s of still readings are fed at once (it should calibrate); frozen: the
     * same reading for 0.6 s (no strike, then the mallet rests); off: the tracker's own data again.
     */
    fun hand(spec: String, r: RemoteMallets, judge: BellHands) {
        val p = spec.split(",").map { it.trim() }
        val k = if (p[0].uppercase() == "L") 0 else 1
        if (p.getOrNull(1) == "off" || p.size < 4) {
            fakes[k] = null
            judge.debugHand("${side(k)},off")
            Log.i(AutoPilot.TAG, "rhand ${side(k)} off: the tracker's own data again")
            return
        }
        val live = p.getOrNull(4) != "frozen"
        synchronized(r) {
            val palm = HandJudge.fromSeat(r.eye, 0.0, Vec3(p[1].toDouble(), p[2].toDouble(), p[3].toDouble()))
            val h = r.hands[k]
            val t0 = max(android.os.SystemClock.uptimeMillis() / 1000.0, h.clockNow())
            if (live) {
                val f = Fake(palm, true, t0)
                fakes[k] = f
                val seen = ArrayList<String>()
                // A hand put somewhere new: its rest is taken again (as when a hand comes into view).
                (h.recalibrate("test hand placed") as? RemoteMallet.Event.Changed)?.let { seen += "${it.status}(${it.why})" }
                var s = t0 + STEP_S
                while (s <= t0 + 0.4 + 1e-9) {
                    (r.feed(k, s, jitter(palm)) as? RemoteMallets.Outcome.State)?.let { seen += "${it.status}(${it.why})" }
                    f.fedTo = s
                    s += STEP_S
                }
                Log.i(AutoPilot.TAG, "rhand ${side(k)} live palm=${HandJudge.fmt(palm)}: ${seen.joinToString(" -> ").ifEmpty { "no change" }}; now ${h.status} rest=${h.rest?.let { HandJudge.fmt(it) }} θ=${"%.1f".format(h.theta)}")
            } else {
                // A live fake hand is followed up to now first; then it freezes where it is (or at the given place).
                feed(r, k, t0)
                val at = if (fakes[k] != null) fakes[k]!!.palm else palm
                fakes[k] = Fake(at, false, t0)
                val notes = ArrayList<String>()
                for ((i, dt) in listOf(0.2, 0.5).withIndex()) {
                    var s = t0 + (if (i == 0) STEP_S else 0.2 + STEP_S)
                    while (s <= t0 + dt + 1e-9) {
                        (r.feed(k, s, at) as? RemoteMallets.Outcome.State)?.let { notes += "${it.status} at +${((s - t0) * 1000).toInt()} ms (${it.why})" }
                        s += STEP_S
                    }
                    notes += "+${(dt * 1000).toInt()} ms: ${h.status} θ=${"%.1f".format(h.theta)} strikes possible=${h.status == RemoteMallet.Status.READY && h.staleFor(t0 + dt) <= RemoteMallet.NO_STRIKE_S}"
                }
                Log.i(AutoPilot.TAG, "rhand ${side(k)} frozen palm=${HandJudge.fmt(at)}: ${notes.joinToString("; ")}")
            }
            judge.debugHand("${side(k)},${p[1]},${p[2]},${p[3]},0.1,ready,${if (live) "live" else "frozen"}")
        }
    }

    /**
     * `rswing --es id "L|R,dist_m,ms[,bell]"`: one swing of that hand, fed in 5 ms steps: still at its rest 60 ms, forward
     * and down along the swing axis by dist_m in ms, held 40 ms, back to the rest in 200 ms. With a bell, the mallets go
     * there first. Strikes go through the same path as the tracker's ([hit]); logs θ at the crossing, the speed and the
     * bell and part, or "too slow".
     */
    fun swing(spec: String, r: RemoteMallets, hit: (RemoteMallets.Outcome.Hit) -> Unit) {
        val p = spec.split(",").map { it.trim() }
        val k = if (p[0].uppercase() == "L") 0 else 1
        val dist = p.getOrNull(1)?.toDoubleOrNull() ?: 0.09
        val ms = p.getOrNull(2)?.toDoubleOrNull() ?: 150.0
        val bell = p.getOrNull(3)?.toIntOrNull()
        val hits = ArrayList<RemoteMallets.Outcome.Hit>()
        synchronized(r) {
            val h = r.hands[k]
            var t = max(android.os.SystemClock.uptimeMillis() / 1000.0, h.clockNow())
            // A live fake hand is followed up to now first (the emulator's frames can be seconds apart).
            if (fakes[k]?.live == true) feed(r, k, t)
            if (bell != null) r.force(t, bell, (ms + 800) / 1000.0, "test swing")?.let { Log.i(AutoPilot.TAG, "rswing: mallets -> bell ${it.to} (from ${it.from}) flight ${"%.3f".format(it.flight)} s") }
            // A live hand at its rest first.
            if (fakes[k]?.live != true || h.status != RemoteMallet.Status.READY) {
                val palm = fakes[k]?.palm ?: HandJudge.fromSeat(r.eye, 0.0, Vec3(if (k == 0) -0.16 else 0.16, -0.32, -0.30))
                fakes[k] = Fake(palm, true, t)
                var s = t + STEP_S
                while (s <= t + 0.4 + 1e-9) { r.feed(k, s, jitter(palm)); s += STEP_S }
                t = s
                Log.i(AutoPilot.TAG, "rswing ${side(k)}: hand placed at ${HandJudge.fmt(palm)}, ${h.status}")
            }
            val rest = h.rest ?: run { Log.i(AutoPilot.TAG, "rswing ${side(k)}: no rest (${h.status})"); return }
            val axis = r.axes().first
            val f = fakes[k]!!
            val outs = ArrayList<Pair<Double, RemoteMallets.Outcome>>()
            var minTheta = h.theta
            var s = t
            fun at(palm: Vec3) {
                s += SWING_STEP_S
                r.feed(k, s, palm)?.let { outs += (s - t) to it }
                if (h.theta < minTheta) minTheta = h.theta
            }
            repeat(12) { at(jitter(rest)) }
            val moveStart = s
            val n = (ms / 1000.0 / SWING_STEP_S).toInt().coerceAtLeast(1)
            for (i in 1..n) at(rest + axis * (dist * i / n))
            repeat(8) { at(rest + axis * dist + Vec3(if (it % 2 == 0) 0.0002 else -0.0002, 0.0, 0.0)) }
            for (i in 1..40) at(rest + axis * (dist * (1 - i / 40.0)))
            repeat(8) { at(jitter(rest)) }
            f.palm = rest
            f.fedTo = s
            val target = r.target
            val strike = outs.firstOrNull { it.second is RemoteMallets.Outcome.Hit }
            val touch = outs.firstOrNull { it.second is RemoteMallets.Outcome.Touch }
            val head = "rswing ${side(k)} ${"%.3f".format(dist)} m in ${ms.toInt()} ms (${"%.2f".format(dist / (ms / 1000))} m/s) at bell $target"
            when {
                strike != null -> {
                    val o = strike.second as RemoteMallets.Outcome.Hit
                    Log.i(AutoPilot.TAG, "$head: STRIKE bell ${o.bell} ${o.part} speed ${"%.2f".format(o.speed)} m/s θ at crossing ${"%.1f".format(o.before)}->${"%.1f".format(o.after)} at +${((o.at - moveStart) * 1000).toInt()} ms into the push${if (o.inFlight) " (during the flight)" else ""}; hits ${outs.count { it.second is RemoteMallets.Outcome.Hit }}")
                }
                touch != null -> {
                    val o = touch.second as RemoteMallets.Outcome.Touch
                    Log.i(AutoPilot.TAG, "$head: too slow (${"%.2f".format(o.speed)} m/s < ${RemoteMallet.MIN_SPEED}) θ ${"%.1f".format(o.before)}->${"%.1f".format(o.after)}: silent")
                }
                else -> Log.i(AutoPilot.TAG, "$head: no crossing (θ min ${"%.1f".format(minTheta)}, status ${h.status})")
            }
            outs.forEach { (_, o) -> if (o is RemoteMallets.Outcome.Hit) hits += o }
        }
        hits.forEach(hit)
    }

    companion object {
        const val STEP_S = 0.01
        const val SWING_STEP_S = 0.005
    }
}
