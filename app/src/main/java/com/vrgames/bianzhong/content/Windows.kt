package com.vrgames.bianzhong.content

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.Text
import com.vrgames.bianzhong.GUIDE_ID
import com.vrgames.bianzhong.SCORE_ID
import com.vrgames.bianzhong.core.Levels
import com.vrgames.bianzhong.core.Part
import com.vrgames.bianzhong.core.Song
import com.vrgames.bianzhong.game.Game

private val CardBg = Color(0x26F3EBDD)

/** 乐谱: the chapters and their stars (pick one to play), the score of the current tune, the trophies. */
@Composable
fun ScoreWindow() {
    com.vrgames.bianzhong.platform.AppExit.CloseWithStage(SCORE_ID)
    @Suppress("UNUSED_VARIABLE") val v = Game.version
    val pr = Game.progress
    val context = LocalContext.current
    val treasure: ImageBitmap? = remember {
        runCatching { context.assets.open("textures/treasure.jpg").use { BitmapFactory.decodeStream(it).asImageBitmap() } }.getOrNull()
    }
    Column(
        Modifier.fillMaxSize().background(WindowBg).padding(28.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        WindowHeader(SCORE_ID, "Songbook", 32.sp)
        Text("Stars ${pr.stars} / ${pr.maxStars}. Select any unlocked chapter to play or improve your score.", fontSize = 18.sp, color = Dim)
        for (l in Levels.ALL) {
            val open = pr.open(l)
            val s = pr.best[l.id] ?: 0
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(CardBg).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${Levels.CHAPTERS[l.chapter]}　${l.title}", fontSize = 20.sp, color = if (open) Bronze else Dim)
                    Text(if (!open) "Locked" else if (s > 0) "★".repeat(s) + "☆".repeat(3 - s) else "Unplayed", fontSize = 16.sp, color = LabelInk)
                }
                if (open) Button(onClick = { Game.open(l); Game.closeWindow(SCORE_ID) }) { Text(if (s > 0) "Restart" else "Start", fontSize = 20.sp) }
            }
        }
        if (pr.silver) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(CardBg).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Secret song · Jingle Bells", fontSize = 20.sp, color = Jade, modifier = Modifier.weight(1f))
            Button(onClick = { Game.openHidden(); Game.closeWindow(SCORE_ID) }) { Text("Perform", fontSize = 20.sp) }
        }
        Game.song?.let { JianPu(it) }
        Text("Awards", fontSize = 24.sp, color = Jade)
        Trophy("Bronze cup", "Complete all five chapters.", pr.bronze, "A small bronze bell.")
        Trophy("Silver cup", "Earn at least half the stars (${pr.maxStars / 2}).", pr.silver, "Unlock Jingle Bells.")
        Trophy("Gold cup", "Collect all ${pr.maxStars} stars.", pr.gold, "A golden bell, the ceremony and Harmony in Bronze.")
        if (pr.gold) {
            Button(onClick = { Game.grandShow(); Game.closeWindow(SCORE_ID) }) { Text("Watch ceremony", fontSize = 20.sp) }
            if (treasure != null) {
                Text("Artwork · Harmony in Bronze", fontSize = 22.sp, color = Bronze)
                Image(treasure, "Harmony in Bronze", Modifier.fillMaxWidth().height(420.dp).clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Fit)
            }
        }
    }
}

/** The tune in jianpu, a bar per line; side-tone notes in blue, damped ones marked with ✋. */
@Composable
private fun JianPu(s: Song) {
    Text("${s.title} · Numbered notation", fontSize = 24.sp, color = Jade)
    Text("Play blue notes on the edge. ✋ means mute.", fontSize = 16.sp, color = Dim)
    val strokes = s.notes.filter { !it.damp }
    val damps = s.notes.filter { it.damp }.map { it.time }.toSet()
    val bar = 4 * s.beat
    val lines = strokes.groupBy { (it.time / (bar * 2) + 1e-6).toInt() }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(CardBg).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for ((_, notes) in lines) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (n in notes) {
                    val ends = damps.any { it > n.time && it - n.time < 4.2 * s.beat && strokes.none { o -> o.time > n.time && o.time < it } }
                    Text(pretty(n.degree) + if (ends) "✋" else "", fontSize = 24.sp, color = if (n.part == Part.SIDE) Azure else LabelInk)
                }
            }
        }
    }
}

private fun pretty(d: String) = d.replace("'", "̇").replace("_", "̣")

@Composable
private fun Trophy(name: String, rule: String, got: Boolean, reward: String) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(CardBg).padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(if (got) "${name} · Earned" else "$name　？", fontSize = 20.sp, color = if (got) Bronze else Dim)
        Text(rule, fontSize = 16.sp, color = LabelInk)
        Text(if (got) reward else "Earn it to reveal.", fontSize = 16.sp, color = if (got) Jade else Dim)
    }
}

/** 编钟图鉴: true notes on the Marquis Yi of Zeng's bells and how bells work. */
@Composable
fun GuideWindow() {
    com.vrgames.bianzhong.platform.AppExit.CloseWithStage(GUIDE_ID)
    Column(
        Modifier.fillMaxSize().background(WindowBg).padding(28.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        WindowHeader(GUIDE_ID, "Bell guide", 32.sp)
        for ((title, text) in GUIDE) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(CardBg).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title, fontSize = 24.sp, color = Bronze)
                Text(text, fontSize = 18.sp, color = LabelInk)
            }
        }
        Text("The hall, bells and musicians are artistic reconstructions inspired by the bells of Marquis Yi of Zeng. The bell tones are synthesized. The arrangements use public-domain melodies.", fontSize = 15.sp, color = Dim)
    }
}

private val GUIDE = listOf(
    "The bells of Marquis Yi" to "Found in 1978 in the tomb of Marquis Yi in Suizhou, Hubei, these 65 bells date back over 2,400 years. Eight groups hang on three tiers of an L-shaped rack. Today they reside in the Hubei Provincial Museum.",
    "One bell, two notes" to "A strike at the center and one at the edge produce notes usually a third apart. The cross section resembles two curved tiles joined together. Striking different parts excites different vibrations.",
    "Twelve semitones" to "The set spans over five octaves. The middle octaves include all twelve semitones, so players can change keys and play many different tunes.",
    "Words cast in bronze" to "Thousands of characters on the bells and rack describe notes, pitches and how the scales of Zeng, Chu and other states corresponded. They offer a rare glimpse into ancient music theory.",
    "The bell stand" to "Bronze figures and pillars support beams fitted with bronze ornaments. Even after centuries underground, the frame could still hold the bells.",
    "Playing together" to "Musicians used T-shaped mallets on the upper and middle bells and long poles on the largest bells below. A performance took several players working together.",
    "Bells, stones and drums" to "Court ensembles combined bells, stone chimes and drums. A bell opened the music and a stone chime brought it to a close. This pairing came to symbolize mastery from start to finish.",
)
