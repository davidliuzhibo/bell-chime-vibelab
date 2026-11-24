package com.vrgames.bianzhong.game

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import com.vrgames.bianzhong.core.Levels
import com.vrgames.bianzhong.core.Part

/**
 * Test hook, debug builds only: plays the chapters without hands, so every one can be checked on
 * the emulator. Results go to logcat (tag BellTest).
 *
 *   adb shell am broadcast -a com.vrgames.bianzhong.TEST -p com.vrgames.bianzhong --es cmd walk
 *
 * cmd: start · open --es id <level id> · begin · solve (the current lesson, restore or song, played
 * right) · walk (every level in order) · pinch --es id "<bell>,m|s" · grant --es id <stars> · show ·
 * free · hidden · listen · view --es id "turn,lift" · look --es id "yaw,pitch" · window --es id
 * score|guide|menu|close · reset · stop
 *
 * v0.4.1, which hand pinched (tags BellTest and BellInput):
 *   hand --es id "L|R,x,y,z,pinch,ready|notready,live|frozen"   a fake tracked hand (x, y, z metres from the eyes: x
 *        right, y up, z back; pinch "0.55" or rising "0.2>0.8"; frozen = the same reading every frame); "L,off" / "off"
 *   handpinch --es id "<bell>,m|s,x,y,z"   a pinch on that bell, eyes on its middle (m) or side (s), by a hand at x, y, z,
 *        through the same code as a real pinch; logs which part was struck
 *
 * v0.5.0, the remote mallets (tags BellTest and BellInput):
 *   aim --es id "<bell>|yaw,pitch|off"   the head's forward ray (at a bell, or yaw right / pitch up in degrees); logs the
 *        bell the mallets go to and the flight time
 *   rhand --es id "L|R,x,y,z,live|frozen|off"   a fake hand into the remote-mallet path (x, y, z from the eyes); logs
 *        calibrating / ready / rest, or for frozen that it stops striking and rests
 *   rswing --es id "L|R,dist_m,ms[,bell]"   one synthetic swing (5 ms steps within the call); logs θ at the crossing, the
 *        speed and the bell and part struck, or "too slow"
 *   replace --es id 2.5   measure the eye height again, the head reading zeros for that many seconds
 *   guide --es id pin|off   keep the 「举起双手」 card up (for a screenshot) / let it go
 *   follow   toggles 「演奏时木槌自动跟谱」
 */
object AutoPilot {
    const val ACTION = "com.vrgames.bianzhong.TEST"
    const val TAG = "BellTest"
    private val main = Handler(Looper.getMainLooper())
    var debug = false; private set
    /** v0.4.1: the stage's handlers of `hand` and `handpinch` (set while it is up). */
    var handHook: ((String) -> Unit)? = null
    var handPinchHook: ((String) -> Unit)? = null
    /** v0.5.0: the stage's handlers of `aim`, `rhand`, `rswing` and `replace`. */
    var aimHook: ((String) -> Unit)? = null
    var rhandHook: ((String) -> Unit)? = null
    var rswingHook: ((String) -> Unit)? = null
    var replaceHook: ((Double) -> Unit)? = null
    /** v0.6.0: a held mallet's swing into a near bell (`nswing`), a fake hand holding a mallet (`nhand`). */
    var nswingHook: ((String) -> Unit)? = null
    var nhandHook: ((String) -> Unit)? = null

    fun register(context: Context) {
        if (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0) return
        debug = true
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                // 2026-11-19: the menu's 退出, for the emulator test (every window of the app should go).
                if (i.getStringExtra("cmd") == "quit") { android.util.Log.i(TAG, "cmd quit"); com.vrgames.bianzhong.platform.AppExit.finishAll(c) }
                else command(i.getStringExtra("cmd") ?: "", i.getStringExtra("id"))
            }
        }
        ContextCompat.registerReceiver(context.applicationContext, receiver, IntentFilter(ACTION), ContextCompat.RECEIVER_EXPORTED)
        Log.i(TAG, "ready")
    }

    fun ready() = Log.i(TAG, "hall ready")

    private fun command(cmd: String, id: String?) {
        Log.i(TAG, "cmd $cmd ${id.orEmpty()}")
        when (cmd) {
            "aim" -> aimHook?.invoke(id ?: "off") ?: Log.w(TAG, "aim: no stage")
            "rhand" -> id?.let { s -> rhandHook?.invoke(s) ?: Log.w(TAG, "rhand: no stage") }
            "rswing" -> id?.let { s -> rswingHook?.invoke(s) ?: Log.w(TAG, "rswing: no stage") }
            "replace" -> replaceHook?.invoke(id?.toDoubleOrNull() ?: 0.0) ?: Log.w(TAG, "replace: no stage")
            "nswing" -> id?.let { s -> nswingHook?.invoke(s) ?: Log.w(TAG, "nswing: no stage") }
            "nhand" -> nhandHook?.invoke(id ?: "off") ?: Log.w(TAG, "nhand: no stage")
            // `near on|off|step <n>`: which rack is played, and the near one's distance.
            "near" -> android.os.Handler(android.os.Looper.getMainLooper()).post {
                val a = (id ?: "").split(" ", ",").filter { it.isNotBlank() }
                when (a.firstOrNull()) {
                    "on" -> if (!Game.nearRack) Game.toggleNearRack()
                    "off" -> if (Game.nearRack) Game.toggleNearRack()
                    "step" -> Game.moveNearRack((a.getOrNull(1)?.toIntOrNull() ?: 0) - Game.nearStep)
                }
                Log.i(TAG, "near: rack ${if (Game.nearRack) "near" else "hall"}, step ${Game.nearStep}")
            }
            "guide" -> Game.debugGuide(id != "off")
            "follow" -> Game.toggleMalletFollow()
            "start" -> Game.start()
            "open" -> Levels.ALL.firstOrNull { it.id == id }?.let { Game.open(it) }
            "begin" -> Game.begin()
            "solve" -> solve()
            "walk" -> {
                stop()
                walkAt = 0
                main.postDelayed(::walkStep, 300)
            }
            "hand" -> handHook?.invoke(id ?: "off") ?: Log.w(TAG, "hand: no stage")
            "handpinch" -> id?.let { s -> handPinchHook?.invoke(s) ?: Log.w(TAG, "handpinch: no stage") }
            "pinch" -> id?.split(",")?.let { (b, p) -> Game.pinch(b.toInt(), if (p == "s") Part.SIDE else Part.MIDDLE, SystemClock.uptimeMillis()) }
            "grant" -> Game.grant(id?.toIntOrNull() ?: 3)
            "show" -> Game.grandShow()
            "free" -> Game.free()
            "hidden" -> Game.openHidden()
            "listen" -> Game.listen()
            "view" -> Game.debugView = id?.takeIf { it != "reset" }
            "look" -> Game.debugLook = id?.split(",")?.mapNotNull { it.trim().toDoubleOrNull() }?.takeIf { it.size == 2 }?.let { it[0] to it[1] }
            "window" -> Game.debugOpen = id
            "reset" -> {
                stop()
                Game.restart()
            }
            "stop" -> stop()
            else -> Log.w(TAG, "unknown command $cmd")
        }
    }

    private var walkAt = 0

    private fun stop() {
        main.removeCallbacksAndMessages(null)
    }

    /** Plays whatever is in front: the lesson's steps, the right swaps, or the song in time. */
    private fun solve() {
        when (Game.phase) {
            Game.Phase.TUTORIAL -> {
                var k = 0
                fun nextStep() {
                    val t = Game.tutorial ?: return
                    val s = t.current ?: return
                    Game.pinch(s.bell.id, s.part, SystemClock.uptimeMillis())
                    if (++k < 40 && Game.phase == Game.Phase.TUTORIAL) main.postDelayed({ nextStep() }, 450)
                }
                nextStep()
            }
            Game.Phase.PRACTICE -> {
                // The two-bell practice comes first; when it is done the level moves on to the real restore.
                fun nextPinch() {
                    if (Game.phase != Game.Phase.PRACTICE) {
                        solve()
                        return
                    }
                    Game.practice?.wanted?.let { Game.pinch(it, Part.MIDDLE, SystemClock.uptimeMillis()) }
                    main.postDelayed({ nextPinch() }, 500)
                }
                nextPinch()
            }
            Game.Phase.RESTORE -> {
                fun nextSwap() {
                    val r = Game.restore ?: return
                    if (r.solved || Game.phase != Game.Phase.RESTORE) return
                    val i = r.order.indices.first { r.order[it] != r.goal[it] }
                    val j = r.order.indexOf(r.goal[i])
                    Game.pinch(r.order[i], Part.MIDDLE, SystemClock.uptimeMillis())
                    main.postDelayed({
                        Game.pinch(r.order[j], Part.MIDDLE, SystemClock.uptimeMillis())
                        main.postDelayed({ nextSwap() }, 500)
                    }, 400)
                }
                nextSwap()
            }
            Game.Phase.COUNTIN, Game.Phase.SONG -> Game.autoplay()
            else -> Log.i(TAG, "nothing to solve in ${Game.phase}")
        }
    }

    private fun walkStep() {
        if (walkAt >= Levels.ALL.size) {
            val pr = Game.progress
            Log.i(TAG, "walk done stars=${pr.stars}/${pr.maxStars} bronze=${pr.bronze} silver=${pr.silver} gold=${pr.gold}")
            return
        }
        val l = Levels.ALL[walkAt++]
        Game.open(l)
        main.postDelayed({
            Game.begin()
            main.postDelayed({
                solve()
                waitResult(l.id)
            }, 600)
        }, 800)
    }

    private fun waitResult(id: String) {
        if (Game.phase == Game.Phase.RESULT) {
            Log.i(TAG, "result $id stars=${Game.resultStars} acc=${"%.3f".format(Game.resultAccuracy)}")
            main.postDelayed(::walkStep, 1500)
        } else main.postDelayed({ waitResult(id) }, 500)
    }
}
