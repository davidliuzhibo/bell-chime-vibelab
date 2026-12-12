package com.vrgames.bianzhong.core

/**
 * The three kinds of bell in the Marquis Yi of Zeng's set, and the two facts every visitor asks
 * about. [narration] is the text of the recorded clip narration/<id>.ogg (tools/make_narration.py).
 */
data class BellTopic(val id: String, val title: String, val subtitle: String, val narration: String, val kind: BellKind? = null)

enum class BellKind(val model: String, val label: String) { NIU("niu", "Niu bell"), YONG("yong", "Yong bell"), BO("bo", "Bo bell") }

object BellTopics {
    val ALL = listOf(
        BellTopic(
            "overview", "The bells of Marquis Yi", "65 bells · 19 Niu, 45 Yong and 1 Bo",
            "In 1978, archaeologists unearthed the bells of Marquis Yi in Suizhou. Over 2,400 years old, the L-shaped rack holds eight groups on three levels. The 19 Niu, 45 Yong and single Bo weigh over 2.5 tonnes together.",
        ),
        BellTopic(
            "niu", "Niu bell", "19 on top · Upright, square loop",
            "The smallest bells hang straight down from a square loop. All 19 bells in the top row are Niu bells. They sing with the highest, brightest voices.",
            BellKind.NIU,
        ),
        BellTopic(
            "yong", "Yong bell", "45 below · Angled, long stem",
            "A long stem called a yong holds these bells at an angle. The 45 in the middle and bottom rows form the core of the set. Raised studs called mei may help the sound fade cleanly.",
            BellKind.YONG,
        ),
        BellTopic(
            "bo", "Bo bell", "Just one · A flat rim",
            "Unlike the curved Niu and Yong, the Bo has a flat rim and a rich, deep tone. It hangs in the center of the bottom tier. Its inscription records a gift from King Hui of Chu to Marquis Yi.",
            BellKind.BO,
        ),
        BellTopic(
            "twotones", "One bell, two notes", "Two notes on one bell",
            "Each bell has a cross section like two curved tiles joined together. Striking the center and edge excites different vibrations, giving two notes usually a third apart. Try the bells in front of you.",
        ),
    )
    fun byId(id: String) = ALL.first { it.id == id }
}
