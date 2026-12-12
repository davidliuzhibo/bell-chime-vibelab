package com.vrgames.bianzhong.content

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.platform.LengthUnit
import com.pico.spatial.ui.platform.PhysicalLengthConverter
import com.vrgames.bianzhong.GUIDE_ID
import com.vrgames.bianzhong.SCORE_ID
import com.vrgames.bianzhong.core.Judge
import com.vrgames.bianzhong.core.BellTopics
import com.vrgames.bianzhong.core.Levels
import com.vrgames.bianzhong.core.Performance
import com.vrgames.bianzhong.core.Songs
import com.vrgames.bianzhong.game.Game
import kotlin.math.roundToInt

const val PANEL_CARD = "card"
const val PANEL_INTRO = "intro"
const val PANEL_HUD = "hud"
const val PANEL_FREE = "free"
const val PANEL_RESULT = "result"
const val PANEL_MENU = "menu"
const val PANEL_NOTE = "note"
const val PANEL_EXHIBIT = "exhibit"
/** v0.5.0: the 「举起双手」 card in front at the start of a level, until the player has struck with a mallet. */
const val PANEL_HANDS = "hands"

/** v0.5.0: how the remote mallets are played (the card in front, the start card, the intro cards, the voice line). */
const val MALLETS_LINE = "Raise both hands. Swing down to strike. Left plays the edge, right the center."
const val MALLETS_SUB = "Turn toward a bell to aim, or look at it and pinch."
const val PINCH_LINE = "Look and pinch. Right plays the center, left the edge."
/** v0.6.0: the same for the near rack, struck with mallets held in the hands. */
const val NEAR_LINE = "Make two fists to hold the mallets. Strike the center or edge for different notes."
const val NEAR_SUB = "Flick your wrists. A faster swing sounds louder. Adjust the rack distance in the menu."
const val NEAR_OTHER = "Choose the hall rack to aim by turning your head. Swing or pinch to play."

/** The mallets' line for the rack played. */
fun malletsLine() = if (Game.nearRack) NEAR_LINE else MALLETS_LINE
private val Ink = Color(0xFF1B1408)
private val InkRed = Color(0xFF7A1E0E)
private val InkGreen = Color(0xFF14512E)

private fun handState(s: com.vrgames.bianzhong.core.RemoteMallet.Status) = if (Game.nearRack) when (s) {
    com.vrgames.bianzhong.core.RemoteMallet.Status.READY -> "✓ Mallet held"
    else -> "… Raise your hand"
} else when (s) {
    com.vrgames.bianzhong.core.RemoteMallet.Status.READY -> "✓ Ready"
    com.vrgames.bianzhong.core.RemoteMallet.Status.CALIBRATING -> "… Hold still"
    else -> "… Not detected"
}

/** The HUD's line: each mallet's hand and which part it strikes. */
private fun malletLine(): String {
    fun short(s: com.vrgames.bianzhong.core.RemoteMallet.Status) = when (s) {
        com.vrgames.bianzhong.core.RemoteMallet.Status.READY -> "✓"
        com.vrgames.bianzhong.core.RemoteMallet.Status.CALIBRATING -> "…Align"
        else -> "…Raise"
    }
    if (Game.nearRack) return "L ${if (Game.malletL == com.vrgames.bianzhong.core.RemoteMallet.Status.READY) "✓" else "…Raise"}  R ${if (Game.malletR == com.vrgames.bianzhong.core.RemoteMallet.Status.READY) "✓" else "…Raise"}   Center (gold) · Edge (blue)"
    return "L ${short(Game.malletL)}  R ${short(Game.malletR)}   Right (gold) · Left (blue)"
}

val LabelInk = Color(0xFFF3EBDD)
val Bronze = Color(0xFFE2B05A)
val Dim = Color(0xFFBDB2A0)
val Jade = Color(0xFF8FD3B0)
val Azure = Color(0xFF7FC8F0)
val Cinnabar = Color(0xFFE0603F)
private val PanelBg = Color(0xE6140F0B)
/** Window backdrop: the system glass can be light, and every text color here is meant for dark. */
val WindowBg = Color(0xF2140F0B)

@Composable
fun PhysicalLengthConverter.m(meters: Float): Dp = lengthToDp(meters, LengthUnit.Meters)

@Composable
fun PhysicalLengthConverter.sz(meters: Float) = (m(meters).value * 0.91f).sp

@Composable
private fun PanelBox(c: PhysicalLengthConverter, width: Float, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(c.m(0.014f))
    Column(
        Modifier.width(c.m(width)).clip(shape).background(PanelBg).border(c.m(0.0012f), Color(0x66E2B05A), shape).padding(c.m(0.014f)),
        verticalArrangement = Arrangement.spacedBy(c.m(0.007f)),
    ) { content() }
}

/** Text in the recess of a thick bronze plaque (the frame model is added by the stage); no flat box of its own. */
@Composable
private fun Plaque(c: PhysicalLengthConverter, width: Float, height: Float, content: @Composable () -> Unit) {
    // The plaque's size is fixed by its bronze frame. Its content is measured at full height first; when a line more
    // (the stars, a longer level text) makes it taller than the plaque, the whole column is scaled down to fit, so the
    // buttons along the bottom are never pushed out under the frame's edge.
    Layout(
        content = { Column(verticalArrangement = Arrangement.spacedBy(c.m(0.007f))) { content() } },
        modifier = Modifier.width(c.m(width)).height(c.m(height)).padding(horizontal = c.m(0.018f), vertical = c.m(0.008f)),
    ) { measurables, constraints ->
        val p = measurables[0].measure(constraints.copy(minWidth = 0, minHeight = 0, maxHeight = Constraints.Infinity))
        val s = if (p.height > constraints.maxHeight) constraints.maxHeight.toFloat() / p.height else 1f
        layout(constraints.maxWidth, constraints.maxHeight) {
            val x = ((constraints.maxWidth - p.width * s) / 2f).roundToInt().coerceAtLeast(0)
            val y = ((constraints.maxHeight - p.height * s) / 2f).roundToInt().coerceAtLeast(0)
            p.placeWithLayer(x, y) {
                scaleX = s
                scaleY = s
                transformOrigin = TransformOrigin(0f, 0f)
            }
        }
    }
}

/** The step that moves the game on, filled in bronze-gold with dark text. */
@Composable
fun CallToAction(c: PhysicalLengthConverter, text: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(c.m(0.012f))
    Text(
        text,
        Modifier.clip(shape).background(Bronze).border(c.m(0.002f), Color(0xFFFFF1C9), shape)
            .clickable { onClick() }.padding(horizontal = c.m(0.018f), vertical = c.m(0.01f)),
        fontSize = c.sz(0.02f),
        color = Color(0xFF1B1408),
    )
}

@Composable
fun Pill(c: PhysicalLengthConverter, text: String, color: Color = Dim, onClick: () -> Unit) {
    val shape = RoundedCornerShape(c.m(0.01f))
    Text(
        text,
        Modifier.clip(shape).border(c.m(0.0015f), color, shape).clickable { onClick() }.padding(horizontal = c.m(0.011f), vertical = c.m(0.007f)),
        fontSize = c.sz(0.015f),
        color = color,
    )
}

private fun stars(n: Int) = "★".repeat(n) + "☆".repeat(3 - n)

@Composable
fun CardPanel(c: PhysicalLengthConverter) {
    @Suppress("UNUSED_VARIABLE") val v = Game.version
    val pr = Game.progress
    Plaque(c, 0.52f, 0.34f) {
        Text("Bronze Bell Ensemble", fontSize = c.sz(0.034f), color = Bronze)
        Text("You sit in an ancient Chinese music hall. Bright little bells hang above you, the middle row at eye level, deep bells below. Restore the ensemble and perform at the ceremony.", fontSize = c.sz(0.016f), color = LabelInk)
        Text("How to play", fontSize = c.sz(0.018f), color = Jade)
        // v0.5.0: the mallets first (players did not know they had them), then the pinch.
        Text("· ${malletsLine()}", fontSize = c.sz(0.017f), color = Bronze)
        Text(
            "• ${if (Game.nearRack) NEAR_OTHER else PINCH_LINE}\n• Each bell has two notes. Strike a ringing bell again to mute it.\n• Play as the light lands. Gold means center, blue means edge. A white ring means mute.",
            fontSize = c.sz(0.015f), color = LabelInk,
        )
        if (pr.stars > 0) Text("Stars ${pr.stars} / ${pr.maxStars}.", fontSize = c.sz(0.014f), color = Jade)
        Text("Earn stars to claim three trophies.", fontSize = c.sz(0.013f), color = Dim)
        Row(horizontalArrangement = Arrangement.spacedBy(c.m(0.008f)), verticalAlignment = Alignment.CenterVertically) {
            CallToAction(c, if (pr.stars > 0) "Continue →" else "Start →") { Game.start() }
            Pill(c, "Free play", Jade) { Game.free() }
            Pill(c, "Meet the three bell types", Bronze) { Game.openExhibit() }
        }
    }
}

/** Before a level: its chapter, what to do, and the buttons to begin or listen first. */
@Composable
fun IntroPanel(c: PhysicalLengthConverter) {
    @Suppress("UNUSED_VARIABLE") val v = Game.version
    val l = Game.level
    val s = Game.song
    Plaque(c, 0.5f, 0.28f) {
        if (l != null) {
            Text(Levels.CHAPTERS[l.chapter], fontSize = c.sz(0.016f), color = Dim)
            Text(l.title, fontSize = c.sz(0.03f), color = Bronze)
            Text(com.vrgames.bianzhong.core.Words.t(l.intro, Game.nearRack), fontSize = c.sz(0.016f), color = LabelInk)
            Text(malletsLine(), fontSize = c.sz(0.015f), color = Jade)
        } else if (s != null) {
            Text("Secret song", fontSize = c.sz(0.016f), color = Dim)
            Text(s.title, fontSize = c.sz(0.03f), color = Bronze)
            Text(malletsLine(), fontSize = c.sz(0.015f), color = Jade)
        }
        if (s != null) Text(s.about, fontSize = c.sz(0.014f), color = Dim)
        val best = l?.let { Game.progress.best[it.id] } ?: Game.progress.best["jingle"]
        if (best != null && best > 0) Text("Best ${stars(best)}", fontSize = c.sz(0.015f), color = Jade)
        Row(horizontalArrangement = Arrangement.spacedBy(c.m(0.008f)), verticalAlignment = Alignment.CenterVertically) {
            CallToAction(c, "Start →") { Game.begin() }
            if (s != null) Pill(c, "Listen first", Jade) { Game.listen() }
            if (s != null && (best ?: 0) > 0) Pill(c, "Expert (+30% speed)", Cinnabar) { Game.begin(fast = true) }
            Pill(c, "Back") { Game.toCard() }
        }
    }
}

/** Low in front: what is going on now (the step, the swaps, the judge and combo of a song). */
@Composable
fun HudPanel(c: PhysicalLengthConverter, toggle: (String) -> Unit) {
    @Suppress("UNUSED_VARIABLE") val v = Game.version
    PanelBox(c, 0.42f) {
        when (Game.phase) {
            Game.Phase.TUTORIAL -> {
                val t = Game.tutorial ?: return@PanelBox
                Text("Meet the bells   ${(t.at + 1).coerceAtMost(t.steps.size)} / ${t.steps.size}", fontSize = c.sz(0.02f), color = Bronze)
                Text("${t.mistakes} mistakes (max 1 for 3 stars)", fontSize = c.sz(0.014f), color = Dim)
                Text(malletLine(), fontSize = c.sz(0.014f), color = LabelInk)
                Row(horizontalArrangement = Arrangement.spacedBy(c.m(0.008f))) { CallToAction(c, "Hint") { Game.hint() } }
            }
            Game.Phase.RESTORE -> {
                val r = Game.restore ?: return@PanelBox
                Text("Restore the rack   ${r.swaps} swaps", fontSize = c.sz(0.02f), color = Bronze)
                Text("Minimum ${r.fewest} swaps. Get 3 stars with ${r.fewest + 1} or fewer and no hints.", fontSize = c.sz(0.014f), color = Dim)
                Text(malletLine(), fontSize = c.sz(0.014f), color = LabelInk)
                Row(horizontalArrangement = Arrangement.spacedBy(c.m(0.008f))) {
                    CallToAction(c, "Hear correct order") { Game.demoScale() }
                    Pill(c, "Hint", Bronze) { Game.hint() }
                }
            }
            Game.Phase.COUNTIN, Game.Phase.SONG -> {
                val s = Game.song ?: return@PanelBox
                val p = Game.perf
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(s.title + if (Game.speed > 1) " (Expert)" else "", fontSize = c.sz(0.02f), color = Bronze)
                    Spacer(Modifier.weight(1f))
                    val j = Game.lastJudge
                    if (j != null) Text(j.label, fontSize = c.sz(0.024f), color = when (j) { Judge.PERFECT -> Jade; Judge.MISS -> Cinnabar; else -> Azure })
                }
                if (p != null) {
                    val played = p.judged.count { it != null }
                    // v0.4.0: the score and the combo's multiplier, large enough to see while playing.
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Score ${Game.score}", fontSize = c.sz(0.022f), color = Bronze)
                        Spacer(Modifier.width(c.m(0.02f)))
                        Text("Combo ${Game.combo}" + if (Game.combo >= 10) "（×${com.vrgames.bianzhong.core.Score.multiplier(Game.combo)}）" else "", fontSize = c.sz(0.02f), color = if (Game.combo >= 10) Jade else LabelInk)
                    }
                    Text("${played} / ${p.notes.size} played · ${(p.accuracy() * 100).toInt()}% accuracy", fontSize = c.sz(0.014f), color = LabelInk)
                }
                // v0.5.0: each mallet's state and which hand strikes which part.
                Text(malletLine() + "  White ring = mute", fontSize = c.sz(0.014f), color = LabelInk)
            }
            Game.Phase.SHOW -> {
                Text("Playing demo…", fontSize = c.sz(0.02f), color = Bronze)
                Pill(c, "Stop") { Game.toCard() }
            }
            else -> Unit
        }
        Pill(c, "Songbook", Bronze) { toggle(SCORE_ID) }
    }
}

@Composable
fun FreePanel(c: PhysicalLengthConverter) {
    @Suppress("UNUSED_VARIABLE") val v = Game.version
    Plaque(c, 0.46f, 0.16f) {
        Text("Free play", fontSize = c.sz(0.022f), color = Bronze)
        Text(if (Game.recordOn) "Recording · ${Game.recording.size} notes" else if (Game.recording.isNotEmpty()) "${Game.recording.size} notes saved" else "Play freely, record and listen.", fontSize = c.sz(0.015f), color = LabelInk)
        Row(horizontalArrangement = Arrangement.spacedBy(c.m(0.008f))) {
            CallToAction(c, if (Game.recordOn) "Stop recording" else "Record") { Game.toggleRecord() }
            if (Game.recording.isNotEmpty() && !Game.recordOn) Pill(c, "Play back", Jade) { Game.replay() }
            Pill(c, "Leave") { Game.toCard() }
        }
    }
}

/** After a level: its stars, a new trophy, and what next. */
@Composable
fun ResultPanel(c: PhysicalLengthConverter, toggle: (String) -> Unit) {
    @Suppress("UNUSED_VARIABLE") val v = Game.version
    val pr = Game.progress
    val l = Game.level
    Plaque(c, 0.5f, 0.36f) {
        val title = l?.title ?: Game.song?.title ?: "Perform"
        if (Game.resultStars > 0) {
            Text("$title　${stars(Game.resultStars)}", fontSize = c.sz(0.028f), color = Bronze)
        } else {
            Text("${title}   Try again", fontSize = c.sz(0.028f), color = Cinnabar)
            Text("Aim for ${(Performance.PASS * 100).toInt()}% accuracy. Listen to the tune first, then try again.", fontSize = c.sz(0.015f), color = LabelInk)
        }
        val p = Game.perf
        if (l?.kind == Levels.Kind.SONG || l == null && p != null) {
            if (p != null) Text(
                "${(Game.resultAccuracy * 100).toInt()}% accuracy · ${p.count(Judge.PERFECT)} perfect · ${p.count(Judge.GOOD) + p.count(Judge.LATE)} close · ${p.count(Judge.MISS)} missed · Best combo ${Game.bestCombo}",
                fontSize = c.sz(0.014f), color = LabelInk,
            )
            if (Game.resultStars in 1..2) Text("Reach ${(Performance.THREE * 100).toInt()}% for 3 stars.", fontSize = c.sz(0.013f), color = Dim)
            // v0.4.0: the run's score and grade, and the song's best.
            if (Game.resultGrade.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Rank ${Game.resultGrade}", fontSize = c.sz(0.03f), color = if (Game.resultGrade == "S") Jade else Bronze)
                Spacer(Modifier.width(c.m(0.02f)))
                Text("Score ${Game.resultScore}  " + if (Game.newRecord) "New record!" else "Best ${Game.resultBest}", fontSize = c.sz(0.018f), color = if (Game.newRecord) Jade else LabelInk)
            }
        }
        val t = Game.trophies
        if (t > Game.trophiesBefore) {
            Text(
                when (t) {
                    1 -> "Bronze trophy! All five chapters complete."
                    2 -> "Silver trophy! Jingle Bells unlocked."
                    else -> "Gold trophy! Ceremony and Harmony in Bronze unlocked."
                },
                fontSize = c.sz(0.017f), color = Jade,
            )
        }
        Text("Stars ${pr.stars} / ${pr.maxStars}", fontSize = c.sz(0.014f), color = Dim)
        Row(horizontalArrangement = Arrangement.spacedBy(c.m(0.008f)), verticalAlignment = Alignment.CenterVertically) {
            if (pr.next() != null && Game.resultStars > 0) CallToAction(c, "Next →") { Game.next() }
            if (l != null) Pill(c, "Try again") { Game.open(l) } else if (Game.song == Songs.JINGLE) Pill(c, "Try again") { Game.openHidden() }
            Pill(c, "Songbook", Bronze) { toggle(SCORE_ID) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(c.m(0.008f))) {
            if (pr.silver) Pill(c, "Secret song", Jade) { Game.openHidden() }
            if (pr.gold) Pill(c, "Grand ceremony", Bronze) { Game.grandShow() }
            Pill(c, "Free play", Jade) { Game.free() }
            Pill(c, "Meet the three bell types", Bronze) { Game.openExhibit() }
        }
    }
}

/**
 * v0.5.0 (device feedback: players did not realise they held mallets, nor where they were): bright, in front, 8 cm
 * under the eyes at every level's start, until the player has struck with a mallet: how the mallets are played, and
 * each hand's state live.
 */
@Composable
fun HandsPanel(c: PhysicalLengthConverter) {
    if (!Game.handsGuide) return
    val shape = RoundedCornerShape(c.m(0.016f))
    Column(
        Modifier.width(c.m(0.5f)).clip(shape).background(Bronze).border(c.m(0.003f), Color(0xFFFFF1C9), shape).padding(c.m(0.018f)),
        verticalArrangement = Arrangement.spacedBy(c.m(0.008f)),
    ) {
        Text(malletsLine(), fontSize = c.sz(0.026f), color = Ink)
        Text(if (Game.nearRack) NEAR_SUB else MALLETS_SUB, fontSize = c.sz(0.018f), color = Ink)
        Row(verticalAlignment = Alignment.CenterVertically) {
            val l = Game.malletL
            val r = Game.malletR
            val ok = com.vrgames.bianzhong.core.RemoteMallet.Status.READY
            Text("Left ${handState(l)}", fontSize = c.sz(0.02f), color = if (l == ok) InkGreen else InkRed)
            Text("　/　", fontSize = c.sz(0.02f), color = Ink)
            Text("Right ${handState(r)}", fontSize = c.sz(0.02f), color = if (r == ok) InkGreen else InkRed)
        }
    }
}

@Composable
fun NotePanel(c: PhysicalLengthConverter) {
    val n = Game.note ?: return
    val shape = RoundedCornerShape(c.m(0.012f))
    Text(n, Modifier.widthIn(max = c.m(0.56f)).clip(shape).background(PanelBg).padding(c.m(0.01f)), fontSize = c.sz(0.018f), color = Bronze)
}

@Composable
fun MenuPanel(c: PhysicalLengthConverter, toggle: (String) -> Unit, faceMe: () -> Unit, quit: () -> Unit, version: String) {
    @Suppress("UNUSED_VARIABLE") val v = Game.version
    if (!Game.menuOpen) {
        Pill(c, "Menu", Bronze) { Game.menuOpen = true }
        return
    }
    val pr = Game.progress
    PanelBox(c, 0.27f) {
        Pill(c, if (Game.window == SCORE_ID) "Close songbook" else "Songs & trophies", Bronze) { toggle(SCORE_ID) }
        Pill(c, if (Game.window == GUIDE_ID) "Close guide" else "Bell guide") { toggle(GUIDE_ID) }
        if (pr.freePlay) Pill(c, "Free play", Jade) { Game.menuOpen = false; Game.free() }
        if (pr.silver) Pill(c, "Secret song", Jade) { Game.menuOpen = false; Game.openHidden() }
        if (pr.gold) Pill(c, "Grand ceremony", Bronze) { Game.menuOpen = false; Game.grandShow() }
        Text("Timing ${if (Game.calibMs > 0) "+" else ""}${Game.calibMs} ms", fontSize = c.sz(0.013f), color = LabelInk)
        Row(horizontalArrangement = Arrangement.spacedBy(c.m(0.005f))) {
            Pill(c, "Late −20") { Game.calibrate(-20) }
            Pill(c, "Early +20") { Game.calibrate(20) }
        }
        // v0.6.0: the rack played; the near one's distance; the remote mallets' follow only on the hall's.
        Pill(c, if (Game.nearRack) "Near rack · Handheld mallets" else "Hall rack · Remote mallets", Jade) { Game.toggleNearRack() }
        if (Game.nearRack) {
            val cm = Math.round(Game.nearShiftM * 100).toInt()
            Text("Near rack distance ${if (cm > 0) "${cm} cm farther" else if (cm < 0) "${-cm} cm closer" else "Standard"}", fontSize = c.sz(0.013f), color = LabelInk)
            Row(horizontalArrangement = Arrangement.spacedBy(c.m(0.005f))) {
                Pill(c, "Closer") { Game.moveNearRack(-1) }
                Pill(c, "Farther") { Game.moveNearRack(1) }
            }
        } else Pill(c, if (Game.malletFollow) "Follow notes on" else "Follow notes off", if (Game.malletFollow) Jade else Dim) { Game.toggleMalletFollow() }
        Pill(c, "Center rack in front") { faceMe() }
        Pill(c, if (Game.musicOn) "Ambience on" else "Ambience off") { Game.toggleMusic() }
        RestartPill(c)
        Pill(c, "Exit") { quit() }
        Text("Autosaved · v${version}", fontSize = c.sz(0.012f), color = Dim)
        Pill(c, "Close menu") { Game.menuOpen = false }
    }
}

@Composable
private fun RestartPill(c: PhysicalLengthConverter) {
    if (Game.confirmRestart) {
        Row(horizontalArrangement = Arrangement.spacedBy(c.m(0.006f))) {
            Pill(c, "Confirm reset", Cinnabar) { Game.confirmRestart = false; Game.menuOpen = false; Game.restart() }
            Pill(c, "Cancel") { Game.confirmRestart = false }
        }
    } else {
        Pill(c, "Reset and restart") { Game.confirmRestart = true }
    }
}

@Composable
fun WindowHeader(id: String, title: String, size: TextUnit) {
    val copy = remember { Any() }
    DisposableEffect(copy) {
        Game.windowShown(id, copy)
        onDispose { Game.windowGone(id, copy) }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, fontSize = size, color = Bronze)
        Spacer(Modifier.weight(1f))
        Button(onClick = { Game.closeWindow(id) }) { Text("Close", fontSize = 22.sp) }
    }
}

/** The bell exhibit's plaque: what this kind of bell is, with the recording. */
@Composable
fun ExhibitPanel(c: PhysicalLengthConverter) {
    @Suppress("UNUSED_VARIABLE") val v = Game.version
    val t = Game.topic
    Plaque(c, 0.56f, 0.3f) {
        Text("${Game.topicIndex + 1} / ${BellTopics.ALL.size}　${t.subtitle}", fontSize = c.sz(0.015f), color = Dim)
        Text(t.title, fontSize = c.sz(0.032f), color = Bronze)
        Text(t.narration, fontSize = c.sz(0.0165f), color = LabelInk)
        Row(horizontalArrangement = Arrangement.spacedBy(c.m(0.008f)), verticalAlignment = Alignment.CenterVertically) {
            if (Game.speaking == t.id) CallToAction(c, "■ Stop narration") { Game.stopNarration() } else CallToAction(c, "▶ Listen") { Game.speak(t.id) }
            Pill(c, "Previous") { Game.showTopic(Game.topicIndex - 1) }
            Pill(c, "Next", Jade) { Game.showTopic(Game.topicIndex + 1) }
            Pill(c, "Back") { Game.closeExhibit() }
        }
        Text("Pinch a bell on the stand to hear it.", fontSize = c.sz(0.014f), color = Dim)
    }
}
