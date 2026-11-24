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
const val MALLETS_LINE = "举起双手：两只手各控制一只木槌，朝钟挥下去就能敲响。左手敲侧鼓，右手敲正鼓。"
const val MALLETS_SUB = "转头看向哪口钟，木槌就飞到哪口钟前；也可以看着钟捏合。"
const val PINCH_LINE = "也可以看着钟捏合：右手捏敲正鼓，左手捏敲侧鼓。"
/** v0.6.0: the same for the near rack, struck with mallets held in the hands. */
const val NEAR_LINE = "双手握拳，就拿起了两把木槌。朝面前的钟挥下去就能敲响：敲钟面中间是正鼓，敲两边是侧鼓。"
const val NEAR_SUB = "钟架就在面前，手臂不用伸直，手腕一甩就够；挥得越快越响。远近不合适，菜单里可以调。"
const val NEAR_OTHER = "菜单里也可以换回「乐堂大钟架」：转头选钟、隔空挥槌或看着钟捏合。"

/** The mallets' line for the rack played. */
fun malletsLine() = if (Game.nearRack) NEAR_LINE else MALLETS_LINE
private val Ink = Color(0xFF1B1408)
private val InkRed = Color(0xFF7A1E0E)
private val InkGreen = Color(0xFF14512E)

private fun handState(s: com.vrgames.bianzhong.core.RemoteMallet.Status) = if (Game.nearRack) when (s) {
    com.vrgames.bianzhong.core.RemoteMallet.Status.READY -> "✓ 拿着木槌"
    else -> "… 把手举到面前"
} else when (s) {
    com.vrgames.bianzhong.core.RemoteMallet.Status.READY -> "✓ 就位"
    com.vrgames.bianzhong.core.RemoteMallet.Status.CALIBRATING -> "… 校准中，先别动"
    else -> "… 未检测到"
}

/** The HUD's line: each mallet's hand and which part it strikes. */
private fun malletLine(): String {
    fun short(s: com.vrgames.bianzhong.core.RemoteMallet.Status) = when (s) {
        com.vrgames.bianzhong.core.RemoteMallet.Status.READY -> "✓"
        com.vrgames.bianzhong.core.RemoteMallet.Status.CALIBRATING -> "…校准"
        else -> "…举手"
    }
    if (Game.nearRack) return "木槌 左手${if (Game.malletL == com.vrgames.bianzhong.core.RemoteMallet.Status.READY) "✓" else "…举手"} 右手${if (Game.malletR == com.vrgames.bianzhong.core.RemoteMallet.Status.READY) "✓" else "…举手"}　敲中间＝正鼓（金） 敲边上＝侧鼓（蓝）"
    return "木槌 左手${short(Game.malletL)} 右手${short(Game.malletR)}　右＝正鼓（金） 左＝侧鼓（蓝）"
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
fun PhysicalLengthConverter.sz(meters: Float) = m(meters).value.sp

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
        Text("编钟乐坊", fontSize = c.sz(0.034f), color = Bronze)
        Text("你坐在一座先秦宫殿的乐堂里，一架编钟围在身边：上层小钟清脆，中层在眼前，下层大钟低沉。先把乱了的乐坊整理好，再为一场大典演奏。", fontSize = c.sz(0.016f), color = LabelInk)
        Text("怎么玩", fontSize = c.sz(0.018f), color = Jade)
        // v0.5.0: the mallets first (players did not know they had them), then the pinch.
        Text("· ${malletsLine()}", fontSize = c.sz(0.017f), color = Bronze)
        Text(
            "· ${if (Game.nearRack) NEAR_OTHER else PINCH_LINE}\n· 同一口钟，正鼓和侧鼓是两个音。钟还在响的时候再敲它一下，就是止音。\n· 演奏时光点会落到要敲的钟上，在它落下的那一刻敲：金色正鼓，蓝色侧鼓，白圈止音。",
            fontSize = c.sz(0.015f), color = LabelInk,
        )
        if (pr.stars > 0) Text("已得 ${pr.stars} / ${pr.maxStars} 颗星。", fontSize = c.sz(0.014f), color = Jade)
        Text("集齐星星，乐堂里有三座奖杯等着你。", fontSize = c.sz(0.013f), color = Dim)
        Row(horizontalArrangement = Arrangement.spacedBy(c.m(0.008f)), verticalAlignment = Alignment.CenterVertically) {
            CallToAction(c, if (pr.stars > 0) "继续 →" else "开始 →") { Game.start() }
            Pill(c, "自由演奏", Jade) { Game.free() }
            Pill(c, "认识三种编钟", Bronze) { Game.openExhibit() }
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
            Text("隐藏曲目", fontSize = c.sz(0.016f), color = Dim)
            Text(s.title, fontSize = c.sz(0.03f), color = Bronze)
            Text(malletsLine(), fontSize = c.sz(0.015f), color = Jade)
        }
        if (s != null) Text(s.about, fontSize = c.sz(0.014f), color = Dim)
        val best = l?.let { Game.progress.best[it.id] } ?: Game.progress.best["jingle"]
        if (best != null && best > 0) Text("最好成绩 ${stars(best)}", fontSize = c.sz(0.015f), color = Jade)
        Row(horizontalArrangement = Arrangement.spacedBy(c.m(0.008f)), verticalAlignment = Alignment.CenterVertically) {
            CallToAction(c, "开始 →") { Game.begin() }
            if (s != null) Pill(c, "先听一遍", Jade) { Game.listen() }
            if (s != null && (best ?: 0) > 0) Pill(c, "高手谱（快三成）", Cinnabar) { Game.begin(fast = true) }
            Pill(c, "返回") { Game.toCard() }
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
                Text("认识编钟　第 ${(t.at + 1).coerceAtMost(t.steps.size)} / ${t.steps.size} 步", fontSize = c.sz(0.02f), color = Bronze)
                Text("错了 ${t.mistakes} 次（不超过 1 次得三星）", fontSize = c.sz(0.014f), color = Dim)
                Text(malletLine(), fontSize = c.sz(0.014f), color = LabelInk)
                Row(horizontalArrangement = Arrangement.spacedBy(c.m(0.008f))) { CallToAction(c, "提示") { Game.hint() } }
            }
            Game.Phase.RESTORE -> {
                val r = Game.restore ?: return@PanelBox
                Text("乐坊复原　换了 ${r.swaps} 次", fontSize = c.sz(0.02f), color = Bronze)
                Text("最少 ${r.fewest} 次就能换好；不超过 ${r.fewest + 1} 次、不用提示得三星。", fontSize = c.sz(0.014f), color = Dim)
                Text(malletLine(), fontSize = c.sz(0.014f), color = LabelInk)
                Row(horizontalArrangement = Arrangement.spacedBy(c.m(0.008f))) {
                    CallToAction(c, "听示范（正确顺序）") { Game.demoScale() }
                    Pill(c, "提示", Bronze) { Game.hint() }
                }
            }
            Game.Phase.COUNTIN, Game.Phase.SONG -> {
                val s = Game.song ?: return@PanelBox
                val p = Game.perf
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(s.title + if (Game.speed > 1) "（高手谱）" else "", fontSize = c.sz(0.02f), color = Bronze)
                    Spacer(Modifier.weight(1f))
                    val j = Game.lastJudge
                    if (j != null) Text(j.label, fontSize = c.sz(0.024f), color = when (j) { Judge.PERFECT -> Jade; Judge.MISS -> Cinnabar; else -> Azure })
                }
                if (p != null) {
                    val played = p.judged.count { it != null }
                    // v0.4.0: the score and the combo's multiplier, large enough to see while playing.
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("得分 ${Game.score}", fontSize = c.sz(0.022f), color = Bronze)
                        Spacer(Modifier.width(c.m(0.02f)))
                        Text("连击 ${Game.combo}" + if (Game.combo >= 10) "（×${com.vrgames.bianzhong.core.Score.multiplier(Game.combo)}）" else "", fontSize = c.sz(0.02f), color = if (Game.combo >= 10) Jade else LabelInk)
                    }
                    Text("已奏 $played / ${p.notes.size}　准确 ${(p.accuracy() * 100).toInt()}%", fontSize = c.sz(0.014f), color = LabelInk)
                }
                // v0.5.0: each mallet's state and which hand strikes which part.
                Text(malletLine() + "　白圈止音", fontSize = c.sz(0.014f), color = LabelInk)
            }
            Game.Phase.SHOW -> {
                Text("自动演奏中……", fontSize = c.sz(0.02f), color = Bronze)
                Pill(c, "停止") { Game.toCard() }
            }
            else -> Unit
        }
        Pill(c, "乐谱", Bronze) { toggle(SCORE_ID) }
    }
}

@Composable
fun FreePanel(c: PhysicalLengthConverter) {
    @Suppress("UNUSED_VARIABLE") val v = Game.version
    Plaque(c, 0.46f, 0.16f) {
        Text("自由演奏", fontSize = c.sz(0.022f), color = Bronze)
        Text(if (Game.recordOn) "录音中：${Game.recording.size} 个音" else if (Game.recording.isNotEmpty()) "已录 ${Game.recording.size} 个音" else "随便敲，录下来再听。", fontSize = c.sz(0.015f), color = LabelInk)
        Row(horizontalArrangement = Arrangement.spacedBy(c.m(0.008f))) {
            CallToAction(c, if (Game.recordOn) "停止录音" else "录音") { Game.toggleRecord() }
            if (Game.recording.isNotEmpty() && !Game.recordOn) Pill(c, "回放", Jade) { Game.replay() }
            Pill(c, "离开") { Game.toCard() }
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
        val title = l?.title ?: Game.song?.title ?: "演奏"
        if (Game.resultStars > 0) {
            Text("$title　${stars(Game.resultStars)}", fontSize = c.sz(0.028f), color = Bronze)
        } else {
            Text("$title　没有过关", fontSize = c.sz(0.028f), color = Cinnabar)
            Text("准确率要到 ${(Performance.PASS * 100).toInt()}%。先「先听一遍」，记住旋律再来。", fontSize = c.sz(0.015f), color = LabelInk)
        }
        val p = Game.perf
        if (l?.kind == Levels.Kind.SONG || l == null && p != null) {
            if (p != null) Text(
                "准确率 ${(Game.resultAccuracy * 100).toInt()}%　正好 ${p.count(Judge.PERFECT)}　稍早稍晚 ${p.count(Judge.GOOD) + p.count(Judge.LATE)}　漏掉 ${p.count(Judge.MISS)}　最高连击 ${Game.bestCombo}",
                fontSize = c.sz(0.014f), color = LabelInk,
            )
            if (Game.resultStars in 1..2) Text("三星要 ${(Performance.THREE * 100).toInt()}% 以上。", fontSize = c.sz(0.013f), color = Dim)
            // v0.4.0: the run's score and grade, and the song's best.
            if (Game.resultGrade.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
                Text("评级 ${Game.resultGrade}", fontSize = c.sz(0.03f), color = if (Game.resultGrade == "S") Jade else Bronze)
                Spacer(Modifier.width(c.m(0.02f)))
                Text("得分 ${Game.resultScore}　" + if (Game.newRecord) "新纪录！" else "最高 ${Game.resultBest}", fontSize = c.sz(0.018f), color = if (Game.newRecord) Jade else LabelInk)
            }
        }
        val t = Game.trophies
        if (t > Game.trophiesBefore) {
            Text(
                when (t) {
                    1 -> "得到铜奖杯！五章全部完成。"
                    2 -> "得到银奖杯！解锁隐藏曲目「铃儿响叮当」。"
                    else -> "得到金奖杯！解锁「大典演出」和珍藏画「金声玉振」。"
                },
                fontSize = c.sz(0.017f), color = Jade,
            )
        }
        Text("总星数 ${pr.stars} / ${pr.maxStars}", fontSize = c.sz(0.014f), color = Dim)
        Row(horizontalArrangement = Arrangement.spacedBy(c.m(0.008f)), verticalAlignment = Alignment.CenterVertically) {
            if (pr.next() != null && Game.resultStars > 0) CallToAction(c, "下一关 →") { Game.next() }
            if (l != null) Pill(c, "再来一次") { Game.open(l) } else if (Game.song == Songs.JINGLE) Pill(c, "再来一次") { Game.openHidden() }
            Pill(c, "乐谱", Bronze) { toggle(SCORE_ID) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(c.m(0.008f))) {
            if (pr.silver) Pill(c, "隐藏曲目", Jade) { Game.openHidden() }
            if (pr.gold) Pill(c, "大典演出", Bronze) { Game.grandShow() }
            Pill(c, "自由演奏", Jade) { Game.free() }
            Pill(c, "认识三种编钟", Bronze) { Game.openExhibit() }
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
            Text("左手 ${handState(l)}", fontSize = c.sz(0.02f), color = if (l == ok) InkGreen else InkRed)
            Text("　/　", fontSize = c.sz(0.02f), color = Ink)
            Text("右手 ${handState(r)}", fontSize = c.sz(0.02f), color = if (r == ok) InkGreen else InkRed)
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
        Pill(c, "菜单", Bronze) { Game.menuOpen = true }
        return
    }
    val pr = Game.progress
    PanelBox(c, 0.27f) {
        Pill(c, if (Game.window == SCORE_ID) "收起乐谱" else "乐谱（选曲、奖杯）", Bronze) { toggle(SCORE_ID) }
        Pill(c, if (Game.window == GUIDE_ID) "收起编钟图鉴" else "编钟图鉴") { toggle(GUIDE_ID) }
        if (pr.freePlay) Pill(c, "自由演奏", Jade) { Game.menuOpen = false; Game.free() }
        if (pr.silver) Pill(c, "隐藏曲目", Jade) { Game.menuOpen = false; Game.openHidden() }
        if (pr.gold) Pill(c, "大典演出", Bronze) { Game.menuOpen = false; Game.grandShow() }
        Text("节奏校准 ${if (Game.calibMs > 0) "+" else ""}${Game.calibMs} 毫秒", fontSize = c.sz(0.013f), color = LabelInk)
        Row(horizontalArrangement = Arrangement.spacedBy(c.m(0.005f))) {
            Pill(c, "总是偏晚 −20") { Game.calibrate(-20) }
            Pill(c, "总是偏早 +20") { Game.calibrate(20) }
        }
        // v0.6.0: the rack played; the near one's distance; the remote mallets' follow only on the hall's.
        Pill(c, if (Game.nearRack) "钟架：面前的小钟架（手拿木槌）" else "钟架：乐堂大钟架（隔空木槌）", Jade) { Game.toggleNearRack() }
        if (Game.nearRack) {
            val cm = Math.round(Game.nearShiftM * 100).toInt()
            Text("小钟架远近 ${if (cm > 0) "远 $cm 厘米" else if (cm < 0) "近 ${-cm} 厘米" else "标准"}", fontSize = c.sz(0.013f), color = LabelInk)
            Row(horizontalArrangement = Arrangement.spacedBy(c.m(0.005f))) {
                Pill(c, "近一点") { Game.moveNearRack(-1) }
                Pill(c, "远一点") { Game.moveNearRack(1) }
            }
        } else Pill(c, if (Game.malletFollow) "演奏时木槌自动跟谱：开" else "演奏时木槌自动跟谱：关", if (Game.malletFollow) Jade else Dim) { Game.toggleMalletFollow() }
        Pill(c, "把编钟转到我正前方") { faceMe() }
        Pill(c, if (Game.musicOn) "背景声：开" else "背景声：关") { Game.toggleMusic() }
        RestartPill(c)
        Pill(c, "退出") { quit() }
        Text("进度自动保存。版本 $version", fontSize = c.sz(0.012f), color = Dim)
        Pill(c, "收起菜单") { Game.menuOpen = false }
    }
}

@Composable
private fun RestartPill(c: PhysicalLengthConverter) {
    if (Game.confirmRestart) {
        Row(horizontalArrangement = Arrangement.spacedBy(c.m(0.006f))) {
            Pill(c, "确定清空进度", Cinnabar) { Game.confirmRestart = false; Game.menuOpen = false; Game.restart() }
            Pill(c, "算了") { Game.confirmRestart = false }
        }
    } else {
        Pill(c, "清空进度从头开始") { Game.confirmRestart = true }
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
        Button(onClick = { Game.closeWindow(id) }) { Text("关闭", fontSize = 22.sp) }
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
            if (Game.speaking == t.id) CallToAction(c, "■ 停止讲解") { Game.stopNarration() } else CallToAction(c, "▶ 听讲解") { Game.speak(t.id) }
            Pill(c, "上一个") { Game.showTopic(Game.topicIndex - 1) }
            Pill(c, "下一个", Jade) { Game.showTopic(Game.topicIndex + 1) }
            Pill(c, "返回") { Game.closeExhibit() }
        }
        Text("捏一下台上的钟，可以听它的声音。", fontSize = c.sz(0.014f), color = Dim)
    }
}
