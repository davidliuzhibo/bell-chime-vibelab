package com.vrgames.bianzhong.game

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.vrgames.bianzhong.core.BellKind
import com.vrgames.bianzhong.core.BellTopics
import com.vrgames.bianzhong.core.Judge
import com.vrgames.bianzhong.core.HitGate
import com.vrgames.bianzhong.core.Practice
import com.vrgames.bianzhong.core.RemoteMallet
import com.vrgames.bianzhong.core.Levels
import com.vrgames.bianzhong.core.Note
import com.vrgames.bianzhong.core.Part
import com.vrgames.bianzhong.core.Performance
import com.vrgames.bianzhong.core.Progress
import com.vrgames.bianzhong.core.Rack
import com.vrgames.bianzhong.core.Restore
import com.vrgames.bianzhong.core.Song
import com.vrgames.bianzhong.core.Songs
import com.vrgames.bianzhong.core.Tutorial
import com.vrgames.bianzhong.render.HallView
import com.vrgames.bianzhong.render.Music
import com.vrgames.bianzhong.render.Sfx
import com.vrgames.bianzhong.render.Sound

/**
 * State the stage, its panels and both windows share (one process). Every pinch on a bell comes to
 * [pinch] with its time; what it means depends on the phase: a lesson step, a bell to swap, a stroke
 * judged against the song, or free playing. Songs run on the uptime clock from [songStart].
 */
object Game {
    private const val PREFS = "bianzhong"
    private const val TAG = "BellGame"

    enum class Phase { CARD, INTRO, TUTORIAL, PRACTICE, RESTORE, COUNTIN, SONG, RESULT, FREE, SHOW, EXHIBIT }

    val lock = Any()
    private val main = Handler(Looper.getMainLooper())
    private var prefs: android.content.SharedPreferences? = null
    var progress = Progress(); private set
    var level by mutableStateOf<Levels.Level?>(null); private set
    /** The song being played (a level's, or the hidden one). */
    var song by mutableStateOf<Song?>(null); private set
    var tutorial: Tutorial? = null; private set
    var restore: Restore? = null; private set
    var perf: Performance? = null; private set
    var songStart = 0L; private set
    var speed by mutableStateOf(1.0); private set

    var phase by mutableStateOf(Phase.CARD)
    /** The two-bell warm-up before the restore chapter. */
    var practice by mutableStateOf<Practice?>(null); private set
    /** Which topic the bell exhibit shows. */
    var topicIndex by mutableStateOf(0); private set
    val topic get() = BellTopics.ALL[topicIndex]
    /** The narration clip now playing, or null. */
    var speaking by mutableStateOf<String?>(null); private set
    private var narrator: android.media.MediaPlayer? = null
    private var appContext: android.content.Context? = null
    /** Strokes accept the right bell at either part; on by default, off for players who want it strict. */
    var partAssist by mutableStateOf(true)
    var version by mutableIntStateOf(0); private set
    var note by mutableStateOf<String?>(null)
    var noteVersion by mutableIntStateOf(0); private set
    var lastJudge by mutableStateOf<Judge?>(null)
    var combo by mutableIntStateOf(0)
    var bestCombo = 0
    /** v0.4.0: the run's points (Score), and what the result card shows. */
    var score by mutableIntStateOf(0); private set
    var resultScore = 0; private set
    var resultGrade = ""; private set
    var resultBest = 0; private set
    var newRecord = false; private set
    /** Best score of each song (level id, or "jingle"), saved. */
    private val bestScores = HashMap<String, Int>()
    /** v0.4.0: which hand pinched a bell, when the headset tracks hands (left = 侧鼓, right = 正鼓). */
    var handsSeen by mutableStateOf(false)
    var selected by mutableStateOf<Int?>(null)
    var menuOpen by mutableStateOf(false)
    var confirmRestart by mutableStateOf(false)
    var musicOn by mutableStateOf(true); private set
    /** The pinch latency correction (ms, added to the song's clock). */
    var calibMs by mutableIntStateOf(0); private set
    var trophiesBefore = 0
    var resultStars = 0
    var resultAccuracy = 0.0
    var music: Music? = null
    var sound: Sound? = null
    var view: HallView? = null

    /** Free play's recording: (ms from the first stroke, bell, part). */
    val recording = ArrayList<Triple<Long, Int, Part>>()
    var recordOn by mutableStateOf(false); private set
    private var recordStart = 0L

    /** Notes played by themselves (a demo, a replay, the gold show), from [autoStart]. */
    private var auto: List<Note> = emptyList()
    private var autoAt = 0
    private var autoStart = 0L
    private var autoMusicians = false
    private var autoEnd: (() -> Unit)? = null
    private var lastBeat = -1

    var window by mutableStateOf<String?>(null); private set
    private val windowCopies = HashMap<String, Any>()
    var closeWindow: (String) -> Unit = {}

    fun windowShown(id: String, copy: Any? = null) {
        if (copy != null) windowCopies[id] = copy
        window = id
    }

    fun windowGone(id: String, copy: Any? = null) {
        if (copy != null && windowCopies[id] !== copy) return
        windowCopies.remove(id)
        if (window == id) window = null
    }

    fun init(context: Context) {
        appContext = context.applicationContext
        if (prefs != null) return
        prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).also { p ->
            musicOn = p.getBoolean("music", true)
            calibMs = p.getInt("calib", 0)
            malletFollow = p.getBoolean("mallet_follow", false)
            nearRack = p.getBoolean("near_rack", true)
            nearStep = p.getInt("near_step", 0).coerceIn(-NEAR_STEPS, NEAR_STEPS)
            malletStrikes = p.getInt("mallet_strikes", 0)
            progress = Progress.load(p.getString("progress", null))
            p.getString("best_scores", "")!!.split(",").forEach { e -> val f = e.split(":"); if (f.size == 2) f[1].toIntOrNull()?.let { bestScores[f[0]] = it } }
            p.getString("recording", null)?.split(";")?.forEach { e ->
                val f = e.split(",")
                if (f.size == 3) runCatching { recording += Triple(f[0].toLong(), f[1].toInt(), Part.valueOf(f[2])) }
            }
        }
        AutoPilot.register(context)
    }

    val trophies get() = progress.let { if (it.gold) 3 else if (it.silver) 2 else if (it.bronze) 1 else 0 }

    fun say(text: String?) {
        note = text?.let { com.vrgames.bianzhong.core.Words.t(it, nearRack) }
        noteVersion++
    }

    fun changed() {
        version++
    }

    fun start() {
        open(progress.next() ?: Levels.ALL.last())
    }

    /** Shows a level's intro card (its first step waits for 开始). */
    fun open(l: Levels.Level) {
        if (!progress.open(l)) {
            say("Finish the earlier chapters first.")
            return
        }
        stopAuto()
        level = l
        song = l.song
        speed = 1.0
        selected = null
        view?.lookAlike(emptySet())
        resetHang()
        phase = Phase.INTRO
        if (l.kind == Levels.Kind.SONG) introVoice(l.id)
        version++
    }

    /** The hidden tune (silver trophy). */
    fun openHidden() {
        if (!progress.silver && !AutoPilot.debug) return
        stopAuto()
        level = null
        song = Songs.JINGLE
        speed = 1.0
        phase = Phase.INTRO
        introVoice("jingle")
        version++
    }

    /** From an intro card: begin the level (or the hidden tune), [fast] for the 高手谱. */
    fun begin(fast: Boolean = false) {
        stopAuto()
        val l = level
        combo = 0
        bestCombo = 0
        score = 0
        newRecord = false
        lastJudge = null
        when (l?.kind) {
            Levels.Kind.TUTORIAL -> {
                tutorial = Tutorial()
                phase = Phase.TUTORIAL
                say(tutorial!!.current!!.say)
                showHandsGuide()
            }
            Levels.Kind.RESTORE -> {
                val r = Restore()
                restore = r
                view?.lookAlike(r.goal.toSet())
                view?.clearPitchBars()
                if (progress.cleared(l.id)) startRestore() else {
                    // Two bells of the five, in the row's middle, the others hanging where they belong.
                    val p = Practice(r.goal[1], r.goal[2])
                    practice = p
                    hangPractice()
                    phase = Phase.PRACTICE
                    say(p.say)
                }
                showHandsGuide()
            }
            else -> {
                val s = song ?: return
                speed = if (fast) 1.3 else 1.0
                perf = Performance(s, speed)
                songStart = SystemClock.uptimeMillis() + (COUNT_BEATS * s.beat / speed * 1000).toLong()
                lastBeat = -COUNT_BEATS - 1
                phase = Phase.COUNTIN
                // v0.5.0: no voice during the count-in (the mallets' line is said on the song's intro card instead).
                if (speaking == "mallets") stopNarration()
                // v0.4.0: the first song tells the two hands and the scoring once.
                val told = prefs?.getBoolean("lr_told", false) == true
                if (!told) {
                    prefs?.edit()?.putBoolean("lr_told", true)?.apply()
                    say("Gold means right hand on the center, blue means left on the edge. Build a combo for more points.")
                } else say(if (fast) "Expert · 30% faster!" else "Get ready…")
                showHandsGuide()
            }
        }
        version++
    }

    private fun startRestore() {
        practice = null
        view?.clearPitchBars()
        hangRestore()
        phase = Phase.RESTORE
        say("Swing or pinch to hear a bell. Its gold bar shows pitch. Play another to swap them. Make the bars rise from left to right.")
    }

    private fun hangPractice() {
        val p = practice ?: return
        val v = view ?: return
        val r = restore ?: return
        r.goal.forEachIndexed { k, id -> v.hangAt(id, Rack.tierOf(1).first { it.slot == r.slots[k] }) }
        val a = r.slots[1]
        val b = r.slots[2]
        v.hangAt(p.order[0], Rack.tierOf(1).first { it.slot == a })
        v.hangAt(p.order[1], Rack.tierOf(1).first { it.slot == b })
    }

    // ---- The bell exhibit ----

    fun openExhibit() {
        stopAuto()
        level = null
        song = null
        phase = Phase.EXHIBIT
        topicIndex = 0
        view?.showExhibit(true, topic.kind)
        speak(topic.id)
        version++
    }

    fun showTopic(i: Int) {
        topicIndex = (i + BellTopics.ALL.size) % BellTopics.ALL.size
        view?.showExhibit(true, topic.kind)
        speak(topic.id)
        version++
    }

    fun closeExhibit() {
        stopNarration()
        view?.showExhibit(false, null)
        toCard()
    }

    /** A bell on the exhibit stand was pinched: sound it, and turn to its page. */
    fun pinchExhibit(kind: BellKind, part: Part, at: Long) {
        val b = Rack.BELLS.first { Rack.kind(it) == kind && (kind != BellKind.YONG || it.tier == 1) }
        sound?.strike(b, part, at)
        view?.exhibitStruck(kind)
        val i = BellTopics.ALL.indexOfFirst { it.kind == kind }
        if (i >= 0 && i != topicIndex) showTopic(i)
    }

    fun speak(id: String) {
        stopNarration()
        val c = appContext ?: return
        runCatching {
            val fd = c.assets.openFd("narration/$id.ogg")
            narrator = android.media.MediaPlayer().apply {
                setDataSource(fd.fileDescriptor, fd.startOffset, fd.length)
                fd.close()
                setOnCompletionListener { stopNarration() }
                prepare()
                start()
            }
            speaking = id
            music?.ducked = true
            Log.i(TAG, "narration $id")
        }.onFailure { android.util.Log.i("BellStage", "narration $id: ${it.message}") }
    }

    fun stopNarration() {
        if (speaking != null) Log.i(TAG, "narration $speaking stopped")
        runCatching { narrator?.stop() }
        runCatching { narrator?.release() }
        narrator = null
        speaking = null
        music?.ducked = false
    }

    // ---- Pinches ----

    /**
     * A stroke on bell [id] at [part], at uptime [at] (ms): a pinch, or (v0.5.0) a remote mallet's strike ([src]) at
     * [volume] (from the swing's speed; full-voiced at 1).
     */
    fun pinch(id: Int, part: Part, at: Long, src: HitGate.Source = HitGate.Source.PINCH, volume: Float = 1f) {
        val b = Rack.BELLS.getOrNull(id) ?: return
        val s = sound
        val now = SystemClock.uptimeMillis()
        val flash = src == HitGate.Source.PINCH
        val hard = flash || volume >= 0.999f
        // The bell sounds (at the swing's loudness) and swings; only a pinch shows the flash of a mallet.
        fun ring(p: Part, strong: Boolean = true) {
            s?.strike(b, p, now, volume)
            view?.struck(b, p, strong && hard, flash)
        }
        when (phase) {
            Phase.TUTORIAL -> {
                val t = tutorial ?: return
                val step = t.current ?: return
                val ringing = s?.ringing(b, now) ?: true
                val ok = t.pinch(b, part, ringing)
                if (ok && step.damp) {
                    s?.damp(b); view?.damped(b)
                } else ring(part)
                if (!ok) say(if (step.bell.id != b.id) "Try the glowing bell." else if (step.damp) "Hit again while it still rings." else "Correct bell! Try ${if (step.part == Part.SIDE) "left hand on edge" else "right hand on center"}.")
                else if (t.done) finish(t.stars(), 1.0) else say(t.current!!.say)
            }
            Phase.PRACTICE -> {
                val p = practice ?: return
                ring(Part.MIDDLE, false)
                if (id in p.order) view?.showPitchBar(b)
                if (!p.pinch(id)) {
                    say("Strike the glowing bell.")
                    return
                }
                selected = if (p.step == Practice.Step.PICK_HIGH) id else null
                if (p.done) {
                    hangPractice()
                    s?.play(Sfx.SWAP)
                    say(p.say)
                    main.postDelayed({ if (phase == Phase.PRACTICE) startRestore() }, 3500)
                } else say(p.say)
            }
            Phase.RESTORE -> {
                val r = restore ?: return
                ring(Part.MIDDLE, false)
                if (id in r.order) view?.showPitchBar(b)
                val i = r.order.indexOf(id)
                if (i < 0) {
                    say("This bell is in place. Swap the five glowing bells in the middle row.")
                    return
                }
                val sel = selected
                when {
                    sel == null -> selected = id
                    sel == id -> selected = null
                    else -> {
                        val j = r.order.indexOf(sel)
                        r.swap(i, j)
                        hangRestore()
                        s?.play(Sfx.SWAP)
                        selected = null
                        if (r.solved) finish(r.stars(), 1.0)
                    }
                }
            }
            Phase.SONG, Phase.COUNTIN -> {
                val p = perf ?: return
                val t = (at - songStart + calibMs) / 1000.0
                when (val h = p.hit(t, b, part, partAssist, mallet = src == HitGate.Source.MALLET)) {
                    is Performance.Hit.Struck -> {
                        val played = p.notes[h.index].part
                        ring(played)
                        view?.judgeBurst(b, played, h.judge == Judge.PERFECT)
                        judged(h.judge)
                    }
                    is Performance.Hit.Damped -> {
                        s?.damp(b); view?.damped(b)
                        judged(h.judge)
                    }
                    is Performance.Hit.Stray -> {
                        ring(part, false)
                        combo = 0
                        h.why?.let { lastJudge = null; say(it) }
                    }
                }
            }
            Phase.FREE -> {
                if (recordOn) {
                    if (recording.isEmpty()) recordStart = at
                    recording += Triple(at - recordStart, id, part)
                }
                ring(part)
            }
            else -> ring(part, false)
        }
        version++
    }

    private fun judged(j: Judge) {
        lastJudge = j
        if (j == Judge.MISS) combo = 0 else {
            combo++
            if (combo > bestCombo) bestCombo = combo
            score += com.vrgames.bianzhong.core.Score.points(j, combo)
            if (com.vrgames.bianzhong.core.Score.milestone(combo)) {
                view?.comboBurst()
                sound?.play(Sfx.QING, QING_AT)
                say("${combo} combo! Score ×${com.vrgames.bianzhong.core.Score.multiplier(combo)}")
            }
        }
    }

    /** Puts the restore chapter's bells where [Restore.order] says. */
    private fun hangRestore() {
        val r = restore ?: return
        val v = view ?: return
        r.order.forEachIndexed { k, id -> v.hangAt(id, Rack.tierOf(1).first { it.slot == r.slots[k] }) }
    }

    private fun resetHang() {
        val v = view ?: return
        for (b in Rack.tierOf(1)) v.hangAt(b.id, b)
    }

    fun hint() {
        when (phase) {
            Phase.RESTORE -> restore?.hint()?.let { (i, j) ->
                val r = restore!!
                selected = r.order[i]
                say("The green bell belongs in position ${r.slots[j] + 1} from the left.")
            }
            Phase.TUTORIAL -> tutorial?.current?.let { say("Hint · ${it.say}") }
            else -> say("Gold = right at center. Blue = left at edge. White ring = mute.")
        }
        version++
    }

    /** Plays the restore chapter's five bells in the right order, as a model to compare. */
    fun demoScale() {
        val r = restore ?: return
        val bells = r.goal.map { Rack.BELLS[it] }
        playAuto(bells.mapIndexed { k, b -> Note(k * 0.6, b, Part.MIDDLE) }, musicians = false) {}
    }

    // ---- Frame ----

    // ---- v0.5.0: remote mallets (device feedback on 0.4.1) ------------------------------------------------------------
    /** Each hand's mallet: no hand, calibrating, ready, frozen (set by the stage when it changes). */
    var malletL by mutableStateOf(RemoteMallet.Status.NO_HAND)
    var malletR by mutableStateOf(RemoteMallet.Status.NO_HAND)
    /** 「演奏时木槌自动跟谱」: in songs the mallets wait at the next note's bell (saved; off by default). */
    var malletFollow by mutableStateOf(false); private set
    /** Mallet strikes ever landed (saved): the 「举起双手」 card shows at every level until [GUIDE_UNTIL]. */
    var malletStrikes = 0; private set
    /** The 「举起双手」 card (PANEL_HANDS) is up. */
    var handsGuide by mutableStateOf(false); private set
    private var handsGuideAt = 0L
    private var guideStruck = false
    private var malletsSpoken = false
    private val introSpoken = HashSet<String>()
    private val MALLET_PHASES = setOf(Phase.TUTORIAL, Phase.PRACTICE, Phase.RESTORE, Phase.COUNTIN, Phase.SONG, Phase.FREE)

    /** The mallets show and strike only while the player plays (not on cards, results, the exhibit, or playing by itself). */
    val malletsShown: Boolean get() = phase in MALLET_PHASES && auto.isEmpty()

    // ---- v0.6.0: the near rack and the mallets held in the hands (PICO 1124: 「眼手交互对仿乐器演奏类应用来说不太方便」) ----
    /** Which rack is played: the small one within reach, struck with held mallets (default), or the hall's (saved). */
    var nearRack by mutableStateOf(true); private set
    /** The near rack nearer (-) or further (+) than measured, in steps of [NEAR_STEP_M] (saved). */
    var nearStep by mutableIntStateOf(0); private set
    val nearShiftM: Double get() = nearStep * NEAR_STEP_M
    /** The line that tells how the mallets work, for the rack played. */
    val malletsClip: String get() = if (nearRack) "mallets_near" else "mallets"

    fun toggleNearRack() {
        nearRack = !nearRack
        prefs?.edit()?.putBoolean("near_rack", nearRack)?.apply()
        view?.setNearMode(nearRack)
        sound?.relocate()
        Log.i(TAG, "rack: ${if (nearRack) "near (held mallets)" else "hall (remote mallets and pinches)"}")
        version++
    }

    /** The near rack further ([by] > 0) or nearer, within NEAR_STEPS steps either way. */
    fun moveNearRack(by: Int) {
        nearStep = (nearStep + by).coerceIn(-NEAR_STEPS, NEAR_STEPS)
        prefs?.edit()?.putInt("near_step", nearStep)?.apply()
        Log.i(TAG, "near rack step $nearStep (${"%.2f".format(nearShiftM)} m)")
        version++
    }

    fun toggleMalletFollow() {
        malletFollow = !malletFollow
        prefs?.edit()?.putBoolean("mallet_follow", malletFollow)?.apply()
        Log.i(TAG, "mallet follow ${if (malletFollow) "on" else "off"}")
        version++
    }

    /** A remote mallet's strike sounded (after the gate): counted, saved, and the guide card may go. */
    fun malletLanded() {
        malletStrikes++
        guideStruck = true
        prefs?.edit()?.putInt("mallet_strikes", malletStrikes)?.apply()
    }

    private fun showHandsGuide() {
        if (malletStrikes >= GUIDE_UNTIL) return
        handsGuide = true
        handsGuideAt = SystemClock.uptimeMillis()
        guideStruck = false
        Log.i(TAG, "hands guide shown in $phase (mallet strikes so far $malletStrikes)")
        // The line once per launch when the card first shows, never over the count-in.
        if (!malletsSpoken && phase != Phase.COUNTIN) {
            malletsSpoken = true
            speak(malletsClip)
        }
    }

    /** A song's intro card: the mallets' line, while the player still needs it (once per song per launch). */
    private fun introVoice(id: String) {
        if (malletStrikes >= GUIDE_UNTIL || !introSpoken.add(id)) return
        malletsSpoken = true
        speak(malletsClip)
    }

    /** Debug (`guide pin|off`): the card stays up whatever the count (for a screenshot), or goes. */
    private var guidePinned = false
    fun debugGuide(pin: Boolean) {
        guidePinned = pin
        handsGuide = pin
        handsGuideAt = SystemClock.uptimeMillis()
        Log.i(TAG, "hands guide ${if (pin) "pinned up" else "let go"} in $phase")
    }

    private fun guideTick(now: Long) {
        if (!handsGuide || guidePinned) return
        val ready = malletL == RemoteMallet.Status.READY && malletR == RemoteMallet.Status.READY
        val why = when {
            ready && guideStruck -> "both hands ready and a mallet struck"
            // Not before the card's own voice line (about 11 s) has finished.
            now - handsGuideAt > GUIDE_MS && speaking != malletsClip -> "10 s up"
            phase == Phase.SONG -> "the performance started"
            phase !in MALLET_PHASES -> "left the level ($phase)"
            else -> return
        }
        handsGuide = false
        Log.i(TAG, "hands guide hidden: $why")
    }

    /** The bell the player is expected to strike now (the lesson's, the practice's, a song note within 1.2 s), or null. */
    fun expectedBell(): Int? = when (phase) {
        Phase.TUTORIAL -> tutorial?.current?.bell?.id
        Phase.PRACTICE -> practice?.wanted
        Phase.COUNTIN, Phase.SONG -> nextNote(EXPECT_S)?.bell?.id
        else -> null
    }

    /** With 「木槌自动跟谱」 on, in a song: the next note's bell (the mallets wait there). */
    fun followBell(): Int? = if (malletFollow && (phase == Phase.COUNTIN || phase == Phase.SONG)) nextNote(null)?.bell?.id else null

    private fun nextNote(within: Double?): Note? {
        val p = perf ?: return null
        val t = (SystemClock.uptimeMillis() - songStart) / 1000.0
        for (i in p.notes.indices) {
            if (p.judged[i] != null) continue
            val n = p.notes[i]
            if (n.time - t < -Performance.GOOD_S) continue
            return if (within == null || n.time - t <= within) n else null
        }
        return null
    }

    /** Advances the clock-driven parts (main thread, every frame). */
    fun tick() {
        val now = SystemClock.uptimeMillis()
        runAuto(now)
        guideTick(now)
        if (phase != Phase.COUNTIN && phase != Phase.SONG) return
        val p = perf ?: return
        val s = song ?: return
        val t = (now - songStart) / 1000.0
        val beatLen = s.beat / speed
        val beat = kotlin.math.floor(t / beatLen).toInt()
        if (beat != lastBeat) {
            lastBeat = beat
            if (beat < 0) sound?.play(Sfx.COUNT)
            else if (level?.musicians == true && t < p.length) {
                if (beat % 2 == 0) { sound?.play(Sfx.DRUM, DRUM_AT); view?.musicianBeat(true) } else { sound?.play(Sfx.QING, QING_AT); view?.musicianBeat(false) }
            }
        }
        if (phase == Phase.COUNTIN && t >= 0) {
            phase = Phase.SONG
            say(null)
        }
        val missed = p.advance(t + calibMs / 1000.0)
        if (missed.isNotEmpty()) {
            lastJudge = Judge.MISS
            combo = 0
            version++
        }
        if (p.done(t)) {
            val acc = p.accuracy()
            Log.i(TAG, "song ${s.id} done acc=${"%.3f".format(acc)} perfect=${p.count(Judge.PERFECT)} good=${p.count(Judge.GOOD) + p.count(Judge.LATE)} miss=${p.count(Judge.MISS)} strays=${p.strays}")
            finish(Performance.stars(acc), acc)
        }
    }

    /** The notes to light now: the coming ones within the lead, for the view. */
    fun upcoming(): Pair<List<Note>, Double> {
        val p = perf ?: return emptyList<Note>() to 0.0
        if (phase != Phase.SONG && phase != Phase.COUNTIN) return emptyList<Note>() to 0.0
        val t = (SystemClock.uptimeMillis() - songStart) / 1000.0
        return p.notes.filterIndexed { i, n -> p.judged[i] == null && n.time - t < com.vrgames.bianzhong.render.RackView.LEAD && n.time - t > -0.3 }.take(8) to t
    }

    private fun finish(stars: Int, accuracy: Double) {
        trophiesBefore = trophies
        resultStars = stars
        resultAccuracy = accuracy
        val l = level
        // v0.4.0: a song's score, grade and best (only songs are scored).
        if (perf != null && (phase == Phase.SONG || phase == Phase.COUNTIN)) {
            val key = l?.id ?: "jingle"
            resultScore = score
            resultGrade = com.vrgames.bianzhong.core.Score.grade(accuracy)
            val before = bestScores[key] ?: 0
            newRecord = score > before && score > 0
            if (newRecord) bestScores[key] = score
            resultBest = maxOf(before, score)
            prefs?.edit()?.putString("best_scores", bestScores.entries.joinToString(",") { "${it.key}:${it.value}" })?.apply()
            Log.i(TAG, "score $score grade $resultGrade best $resultBest record=$newRecord combo=$bestCombo")
        } else { resultScore = 0; resultGrade = "" }
        if (stars > 0) {
            if (l != null) progress.record(l.id, stars) else progress.record("jingle", stars)
            save()
        }
        stopAuto()
        selected = null
        view?.lookAlike(emptySet())
        if (phase == Phase.RESTORE) resetHang()
        phase = Phase.RESULT
        sound?.play(if (stars > 0) Sfx.FANFARE else Sfx.WRONG)
        if (trophies > trophiesBefore) main.postDelayed({ sound?.play(Sfx.GONG) }, 900)
        if (stars > 0) view?.celebrate()
        Log.i(TAG, "finish ${l?.id ?: song?.id} stars=$stars")
        version++
    }

    fun next() {
        val n = progress.next()
        if (n != null) open(n) else {
            say("All five chapters complete! Replay any song in the songbook to earn all the stars.")
            phase = Phase.RESULT
            version++
        }
    }

    // ---- Playing by itself ----

    /** Listen first: the level's song played by itself (no score). */
    fun listen() {
        val s = song ?: return
        playAuto(s.notes, level?.musicians == true) { phase = Phase.INTRO; version++ }
        phase = Phase.SHOW
        version++
    }

    /** The gold trophy's 大典: the joy, then the jingle, played by the rack and the musicians. */
    fun grandShow() {
        if (!progress.gold && !AutoPilot.debug) return
        sound?.play(Sfx.GONG)
        say("The curtain rises. The musicians are ready…")
        val joy = Songs.JOY.notes
        val gap = Songs.JOY.length + 2.0
        val all = joy.map { it.copy(time = it.time + 2.0) } + Songs.JINGLE.notes.map { it.copy(time = it.time * 1.0 + gap + 2.0) }
        level = null
        song = Songs.JOY
        playAuto(all, musicians = true) {
            phase = Phase.RESULT
            say("Ceremony complete!")
            view?.celebrate()
            version++
        }
        phase = Phase.SHOW
        version++
    }

    fun free() {
        if (!progress.freePlay && !AutoPilot.debug) return
        stopAuto()
        level = null
        song = null
        phase = Phase.FREE
        say("Play freely. Select Record, then Play back to hear your music.")
        showHandsGuide()
        version++
    }

    fun toggleRecord() {
        if (recordOn) {
            recordOn = false
            saveRecording()
            say("Saved ${recording.size} notes. Select Play back to listen.")
        } else {
            recording.clear()
            recordOn = true
            say("Recording every note you play.")
        }
        version++
    }

    fun replay() {
        if (recording.isEmpty()) {
            say("Nothing recorded yet.")
            return
        }
        recordOn = false
        playAuto(recording.map { (ms, id, part) -> Note(ms / 1000.0 + 0.5, Rack.BELLS[id], part) }, musicians = false) {
            say("Playback finished.")
        }
    }

    private fun playAuto(notes: List<Note>, musicians: Boolean, end: () -> Unit) {
        auto = notes.sortedBy { it.time }
        autoAt = 0
        autoStart = SystemClock.uptimeMillis()
        autoMusicians = musicians
        autoEnd = end
        lastBeat = -1
    }

    private fun stopAuto() {
        auto = emptyList()
        autoEnd = null
    }

    private fun runAuto(now: Long) {
        if (auto.isEmpty()) return
        val t = (now - autoStart) / 1000.0
        while (autoAt < auto.size && auto[autoAt].time <= t) {
            val n = auto[autoAt++]
            if (n.damp) { sound?.damp(n.bell); view?.damped(n.bell) } else { sound?.strike(n.bell, n.part, now); view?.struck(n.bell, n.part) }
        }
        if (autoMusicians) {
            val beat = kotlin.math.floor(t / Songs.JOY.beat).toInt()
            if (beat != lastBeat && t < (auto.lastOrNull()?.time ?: 0.0)) {
                lastBeat = beat
                if (beat % 2 == 0) { sound?.play(Sfx.DRUM, DRUM_AT); view?.musicianBeat(true) } else { sound?.play(Sfx.QING, QING_AT); view?.musicianBeat(false) }
            }
        }
        if (autoAt >= auto.size && t > (auto.lastOrNull()?.time ?: 0.0) + 1.5) {
            val e = autoEnd
            auto = emptyList()
            autoEnd = null
            e?.invoke()
        }
    }

    fun toCard() {
        stopNarration()
        view?.showExhibit(false, null)
        view?.clearPitchBars()
        practice = null
        stopAuto()
        phase = Phase.CARD
        version++
    }

    // ---- Settings ----

    fun calibrate(by: Int) {
        calibMs = (calibMs + by).coerceIn(-200, 200)
        prefs?.edit()?.putInt("calib", calibMs)?.apply()
        version++
    }

    private fun save() {
        prefs?.edit()?.putString("progress", progress.save())?.apply()
    }

    private fun saveRecording() {
        prefs?.edit()?.putString("recording", recording.joinToString(";") { "${it.first},${it.second},${it.third.name}" })?.apply()
    }

    fun restart() {
        stopAuto()
        progress = Progress()
        save()
        // v0.5.0: starting over shows the 「举起双手」 card again.
        malletStrikes = 0
        introSpoken.clear()
        prefs?.edit()?.putInt("mallet_strikes", 0)?.apply()
        level = null
        song = null
        phase = Phase.CARD
        note = null
        version++
    }

    fun toggleMusic() {
        musicOn = !musicOn
        music?.muted = !musicOn
        prefs?.edit()?.putBoolean("music", musicOn)?.apply()
    }

    fun grant(stars: Int) {
        for (l in Levels.ALL) progress.best[l.id] = stars
        save()
        version++
    }

    /** Debug: plays the current song perfectly by itself, as judged pinches. */
    fun autoplay() {
        val p = perf ?: return
        p.notes.forEach { n ->
            val at = songStart + (n.time * 1000).toLong() - calibMs
            main.postAtTime({ if (perf === p) pinch(n.bell.id, n.part, at) }, at)
        }
    }

    const val COUNT_BEATS = 4
    /** v0.5.0: the guide card until this many mallet strikes; it hides after [GUIDE_MS]; a song note this near is expected. */
    const val GUIDE_UNTIL = 3
    /** The near rack's distance setting: steps of 4 cm, at most 3 either way. */
    const val NEAR_STEP_M = 0.04
    const val NEAR_STEPS = 3
    const val GUIDE_MS = 10_000L
    const val EXPECT_S = 1.2
    private val DRUM_AT = com.vrgames.bianzhong.core.Vec3(-1.7, 0.8, -0.3)
    private val QING_AT = com.vrgames.bianzhong.core.Vec3(1.7, 0.8, -0.3)

    // Debug hooks (AutoPilot).
    var debugOpen by mutableStateOf<String?>(null)
    var debugLook by mutableStateOf<Pair<Double, Double>?>(null)
    var debugView by mutableStateOf<String?>(null)
    var faceRequest by mutableIntStateOf(0)
}
