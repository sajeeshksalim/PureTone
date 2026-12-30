package com.sajeesh.puretone.carsound

/** A sound profile: ten-band curve plus how much Richness (multi-band levelling) goes with it. */
data class Preset(val name: String, val note: String, val richness: Float, val gains: List<Float>)

data class Group(val name: String, val presets: List<Preset>)

object Presets {
    private fun p(name: String, note: String, richness: Float, vararg g: Float) =
        Preset(name, note, richness, g.toList())

    //                                                            31   62   125   250   500   1k    2k   4k    8k    16k
    val GROUPS = listOf(
        Group("Luxury", listOf(
            p("CLA Style", "Warm, tight bass and a clean, open top", .3f, 4f, 4.5f, 2.5f, -.5f, -1f, 0f, 1f, 1.5f, 2.5f, 3.5f),
            p("CLA Deep Bass", "The same character with a heavier low end", .35f, 7f, 7f, 4f, -.5f, -1.5f, 0f, 1f, 1.5f, 2.5f, 3.5f),
            p("CLA Vocal", "Singers step forward", .3f, 2.5f, 3f, 1f, -1f, 0f, 1.5f, 2.5f, 2f, 2f, 2.5f),
        )),
        Group("World Class", listOf(
            p("Burmester High-End", "After Mercedes S-Class and Maybach: deep, tight bass and airy highs", .3f, 5f, 5f, 3f, 0f, -.5f, 0f, .5f, 1.5f, 3f, 4.5f),
            p("Bowers & Wilkins Diamond", "After BMW 7 Series and Volvo: crisp, detailed and clean", .2f, 3.5f, 4f, 2f, -.5f, -1f, 0f, 1f, 2f, 3f, 4f),
            p("Mark Levinson Reference", "After Lexus: true to the recording, clear and lively", .15f, 3f, 3f, 2f, .5f, 0f, 0f, 0f, .5f, 1f, 1.5f),
            p("Bang & Olufsen 3D", "After Audi: punchy bass and bright sparkle", .35f, 4.5f, 5f, 2.5f, -1f, -1.5f, 0f, 1.5f, 2.5f, 3.5f, 4f),
            p("Meridian Warmth", "After Range Rover: rich, warm and smooth", .3f, 4f, 4.5f, 3f, 1.5f, .5f, 0f, 0f, 0f, .5f, 1f),
            p("Naim Power", "After Bentley: big, dynamic and powerful", .35f, 6f, 6f, 3.5f, .5f, 0f, 0f, 1f, 1.5f, 2f, 2.5f),
            p("McIntosh Grand", "After Jeep Grand Wagoneer: huge warm bass, smooth top", .4f, 6f, 6.5f, 4f, 1.5f, 0f, -.5f, 0f, .5f, 1f, 1.5f),
            p("Revel Ultima", "After Lincoln: natural, wide and balanced", .2f, 3.5f, 3.5f, 2f, .5f, 0f, 0f, .5f, 1f, 1.5f, 2f),
            p("Burmester 4D", "After the top Mercedes S-Class: bigger bass and even more air", .35f, 6.5f, 6.5f, 3.5f, 0f, -.5f, 0f, .5f, 1.5f, 3f, 5f),
            p("Harman Kardon Logic", "After BMW and Mercedes: punchy and smooth", .35f, 4.5f, 5f, 3f, 0f, -1f, 0f, 1f, 1.5f, 2.5f, 3f),
            p("Lexicon Cinema", "After Genesis: wide, refined and spacious", .25f, 3.5f, 4f, 2.5f, .5f, 0f, 0f, .5f, 1f, 2f, 3f),
            p("AKG Studio", "After Cadillac Escalade: studio-clear and precise", .15f, 2.5f, 3f, 1.5f, 0f, -.5f, 0f, .5f, 1f, 1.5f, 2f),
            p("Bose Panaray", "After Cadillac: bold bass and smooth highs", .4f, 5.5f, 6f, 3.5f, 1f, 0f, -.5f, .5f, 1f, 1.5f, 1.5f),
            p("JBL Synthesis", "After Toyota Land Cruiser: deep and energetic", .4f, 6f, 6f, 3f, 0f, -1f, 0f, 1.5f, 2.5f, 3f, 3f),
            p("Focal Utopia", "After Peugeot: fast, crisp and open", .2f, 3f, 3.5f, 2f, 0f, -.5f, .5f, 1.5f, 2f, 3f, 3.5f),
            p("Dynaudio Confidence", "After Volkswagen: natural with a warm body", .2f, 3f, 3f, 2f, 1f, 0f, 0f, .5f, .5f, 1f, 1.5f),
            p("Sonus faber Musical", "After Maserati: warm voices and sweet strings", .25f, 4f, 4f, 2.5f, 1f, .5f, .5f, .5f, .5f, 1f, 1.5f),
        )),
        Group("BE 6 inspired", listOf(
            p("BE 6 Signature", "Big cinema sound with clear voices", .45f, 5f, 5f, 3f, 0f, -.5f, 0f, 1f, 2f, 3f, 4f),
            p("BE 6 Calm", "Soft and even, nothing sharp", .5f, 2f, 2f, 1.5f, .5f, 0f, 0f, -.5f, -1f, -.5f, 0f),
            p("BE 6 Cozy", "Full and warm, gentle treble", .4f, 3.5f, 4f, 3f, 1.5f, .5f, 0f, 0f, -.5f, -1f, -1f),
            p("BE 6 Club", "Hard-hitting bass and bright sparkle", .6f, 8f, 7.5f, 4.5f, 0f, -1.5f, -.5f, 1f, 2.5f, 3.5f, 3.5f),
        )),
        Group("Reference", listOf(
            p("Harman Research", "Strong bass, smooth treble, after Harman's listening tests", 0f, 5f, 5f, 4f, 1.5f, 0f, 0f, 0f, 0f, -.5f, -1.5f),
            p("Studio House Curve", "Slopes gently down, as studios tune their rooms", 0f, 3f, 3f, 2f, 1f, .5f, 0f, -.5f, -1f, -2f, -3f),
            p("Concert Hall", "Natural body with a little air", .15f, 3f, 3f, 2f, 1f, 0f, 0f, .5f, 1f, 1.5f, 2f),
            p("Stadium Live", "Punchy and forward, like a live show", .35f, 5.5f, 6f, 3f, 0f, -1f, .5f, 2f, 3f, 2.5f, 2f),
        )),
        Group("Music", listOf(
            p("Film Melody", "Indian film songs: voice, strings and tabla", .3f, 3f, 4f, 2.5f, 0f, -.5f, 1f, 2.5f, 2.5f, 2.5f, 3f),
            p("Arabic / Indian", "Clear voice and bright percussion", .25f, 3.5f, 3.5f, 2f, 0f, -.5f, 1f, 2.5f, 2f, 2.5f, 2f),
            p("Electronic", "Deep sub-bass, scooped middle", .45f, 8f, 7f, 3f, -1f, -2f, -1f, .5f, 2f, 3.5f, 4f),
            p("Acoustic", "Guitar, piano and oud, true and detailed", .15f, 1f, 1.5f, 1.5f, .5f, 0f, .5f, 1f, 1.5f, 2f, 2f),
            p("Voice and Recitation", "Every word clear, rumble removed", .5f, -6f, -4f, -1f, .5f, .5f, 1.5f, 3f, 2.5f, 1f, 0f),
        )),
        Group("Driving", listOf(
            p("Highway", "Stays full over road noise", .7f, 5f, 6f, 4.5f, 1.5f, 0f, .5f, 2f, 2.5f, 3f, 3f),
            p("Night Drive", "Quiet bass and steady volume while others sleep", .8f, -2f, -1f, 0f, .5f, .5f, .5f, 1f, .5f, 0f, 0f),
            p("Flat", "No change at all", 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
        )),
    )
    val ALL = GROUPS.flatMap { it.presets }
}
