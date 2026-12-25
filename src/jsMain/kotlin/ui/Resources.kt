package ui

object Resources {
    private fun icon(module: dynamic): String = (module.default ?: module) as String

    val vocaloidMidIcon: String
        get() = icon(core.external.require("./images/vocaloid1.png"))

    val vsqIcon: String
        get() = icon(core.external.require("./images/vocaloid2.png"))

    val vsqxIcon: String
        get() = icon(core.external.require("./images/vocaloid4.png"))

    val vprIcon: String
        get() = icon(core.external.require("./images/vocaloid5.png"))

    val ustIcon: String
        get() = icon(core.external.require("./images/utau.png"))

    val ustxIcon: String
        get() = icon(core.external.require("./images/openutau.png"))

    val ccsIcon: String
        get() = icon(core.external.require("./images/cevio.png"))

    val svpIcon: String
        get() = icon(core.external.require("./images/svr2.png"))

    val s5pIcon: String
        get() = icon(core.external.require("./images/svr1.png"))

    val dvIcon: String
        get() = icon(core.external.require("./images/dv.png"))

    val standardMidiIcon: String
        get() = icon(core.external.require("./images/midi.png"))

    val ufdataIcon: String
        get() = icon(core.external.require("./images/ufdata.png"))

    val tsslnIcon: String
        get() = icon(core.external.require("./images/voisona.png"))

    val tlpIcon: String
        get() = icon(core.external.require("./images/tunelab.png"))

    val aegisubIcon: String
        get() = icon(core.external.require("./images/aegisub.png"))

    val lrcIcon: String
        get() = icon(core.external.require("./images/lrc.png"))

    val srtIcon: String
        get() = icon(core.external.require("./images/srt.png"))

    val svgIcon: String
        get() = icon(core.external.require("./images/svg.png"))

    val vogenIcon: String
        get() = icon(core.external.require("./images/vogen.png"))

    val yuan77Icon: String
        get() = icon(core.external.require("./images/yuan77.png"))

    val voicevoxIcon: String
        get() = icon(core.external.require("./images/voicevox.png"))

    val niaoniaoIcon: String
        get() = icon(core.external.require("./images/niaoniao.png"))

    val aisingersIcon: String
        get() = icon(core.external.require("./images/aisingers.png"))

    val mutaIcon: String
        get() = icon(core.external.require("./images/muta.png"))

    val aceIcon: String
        get() = icon(core.external.require("./images/ace.png"))

    val vocalshifterIcon: String
        get() = icon(core.external.require("./images/vocalshifter.png"))

    val vxbetaIcon: String
        get() = icon(core.external.require("./images/vxbeta.png"))

    val voxfactoryIcon: String
        get() = icon(core.external.require("./images/voxfactory.png"))

    val diffsingerIcon: String
        get() = icon(core.external.require("./images/diffsinger.png"))

    val vocalsharpIcon: String
        get() = icon(core.external.require("./images/vocalsharp.png"))

    val jsonIcon: String
        get() = icon(core.external.require("./images/json.png"))

    val diffscopeIcon: String
        get() = icon(core.external.require("./images/diffscope.png"))

    val cadenciiIcon: String
        get() = icon(core.external.require("./images/cadencii.png"))

    val xstudioIcon: String
        get() = icon(core.external.require("./images/xstudio.png"))

    val pocketsingerIcon: String
        get() = icon(core.external.require("./images/pocketsinger.png"))
}
