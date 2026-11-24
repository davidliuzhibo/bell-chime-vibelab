package com.vrgames.bianzhong.core

/**
 * v0.6.0: what the lessons and cards say, for the rack played. The hall's rack is struck by hand (the left mallet / left
 * pinch the 侧鼓, the right the 正鼓); on the near rack both held mallets strike either part, and WHERE on the face says
 * which: the middle the 正鼓, the sides the 侧鼓. Every hall line that speaks of hands or pinches has a near one here
 * (WordsTest checks none is left).
 */
object Words {
    private val NEAR = mapOf(
        // core/Lessons.kt: the tutorial.
        "看着发亮的这口钟，右手挥槌（或右手捏）：敲它的正面（正鼓）。" to "举起手里的木槌，敲发亮这口钟的钟面中间（正鼓）。",
        "再用右手敲这一口的正面。" to "再敲这一口钟面的中间。",
        "……再左手挥槌（或左手捏），敲它的侧面（侧鼓，蓝色光点）：同一口钟，换了一个音！这就是“一钟双音”。" to
            "……再敲它钟面的边上（侧鼓，蓝色光点）：同一口钟，换了一个音！这就是“一钟双音”。",
        "它还在响：趁着余音，再挥槌（或捏）它一下，就是用手掌按住，让声音停下（止音）。" to "它还在响：趁着余音再敲它一下，就是按住它，让声音停下（止音）。",
        "角（G 钟的侧面：左手）……" to "角（G 钟钟面的边上）……",
        // The practice before the restore chapter.
        "小练习：只有两口钟。先右手挥槌（或右手捏）敲发亮的左边这口，听它的音。金色柱子越高，音越高。" to
            "小练习：只有两口钟。先用木槌敲发亮的左边这口，听它的音。金色柱子越高，音越高。",
        // Level intros.
        "跟着亮光，学会右手敲正面、左手敲侧面，还有止音。" to "跟着亮光，学会敲钟面中间（正鼓）、敲钟面边上（侧鼓），还有止音。",
        "先做一个两口钟的小练习。中层有五口钟挂乱了，它们长得一模一样。敲一下钟（挥木槌或捏）就能听它的音：把它们从左到右按从低到高换回去。" to
            "先做一个两口钟的小练习。中层有五口钟挂乱了，它们长得一模一样。用木槌敲一下钟就能听它的音：把它们从左到右按从低到高换回去。",
        "光点落到哪口钟上，就在它落下的那一刻敲响。金色用右手敲正鼓，蓝色用左手敲侧鼓，白色的圈是止音。" to
            "光点落到哪口钟上，就在它落下的那一刻敲响。金色敲钟面中间（正鼓），蓝色敲钟面边上（侧鼓），白色的圈是止音。两只手都能敲。",
        "这首里的“3”是 G 钟的侧面：同一口钟，右手正鼓、左手侧鼓交替。" to "这首里的“3”是 G 钟的侧面：同一口钟，中间（正鼓）和边上（侧鼓）交替。",
        // game/Game.kt.
        "金色的光点：右手挥槌（或右手捏）敲正鼓；蓝色的：左手挥槌（或左手捏）敲侧鼓。连着敲准，连击越长得分越高。" to
            "金色的光点：敲钟面中间（正鼓）；蓝色的：敲钟面边上（侧鼓）。两只手都能敲。连着敲准，连击越长得分越高。",
        "敲一下钟（挥木槌或捏）听它的音，金色柱子会记下音高。再敲另一口，两口就换位置。要让柱子从左到右一级比一级高。" to
            "用木槌敲一下钟听它的音，金色柱子会记下音高。再敲另一口，两口就换位置。要让柱子从左到右一级比一级高。",
        "跟着光点：金色用右手敲正鼓，蓝色用左手敲侧鼓，白圈是止音。" to "跟着光点：金色敲钟面中间（正鼓），蓝色敲钟面边上（侧鼓），白圈是止音。",
        "这口钟对了：换左手（敲侧鼓）试试。" to "这口钟对了：这次敲钟面的边上（侧鼓）。",
        "这口钟对了：换右手（敲正鼓）试试。" to "这口钟对了：这次敲钟面的中间（正鼓）。",
    )

    /** [s] as said on the near rack ([near]) or the hall's (unchanged). Also inside a longer line (提示：…). */
    fun t(s: String, near: Boolean): String {
        if (!near) return s
        NEAR[s]?.let { return it }
        for ((k, v) in NEAR) if (s.contains(k)) return s.replace(k, v)
        return s
    }

    /** Words that only fit the hall's rack (hands, pinches). */
    val HALL_ONLY = listOf("左手", "右手", "捏", "挥槌")

    /** Every line the near words replace (for the test). */
    val hallLines: Set<String> get() = NEAR.keys
}
