package core.model

import core.io.VsqLike
import core.model.Feature.ConvertPhonemes
import core.model.Feature.ConvertPitch
import core.model.Feature.SplitProject
import core.model.JapaneseLyricsType.KanaCv
import core.model.JapaneseLyricsType.KanaVcv
import core.model.JapaneseLyricsType.RomajiCv
import core.model.JapaneseLyricsType.RomajiVcv
import core.util.extensionName
import org.w3c.files.File

enum class Format(
    val extension: String,
    val otherExtensions: List<String> = listOf(),
    val multipleFile: Boolean = false,
    val parser: suspend (List<File>, ImportParams) -> Project,
    val generator: suspend (Project, List<FeatureConfig>) -> ExportResult,
    val possibleLyricsTypes: List<JapaneseLyricsType>,
    val suggestedLyricType: JapaneseLyricsType? = null,
    val availableFeaturesForGeneration: List<Feature> = listOf(),
    private val customMatcher: (suspend (File) -> Boolean)? = null,
    private val alias: String? = null,
) {
    Vsqx(
        "vsqx",
        parser = { files, params ->
            core.io.Vsqx.parse(files.first(), params)
        },
        generator = { project, features ->
            core.io.Vsqx.generate(project, features)
        },
        possibleLyricsTypes = listOf(RomajiCv, KanaCv),
        availableFeaturesForGeneration = listOf(ConvertPitch, ConvertPhonemes),
    ),
    Vpr(
        "vpr",
        parser = { files, params ->
            core.io.Vpr.parse(files.first(), params)
        },
        generator = { project, features ->
            core.io.Vpr.generate(project, features)
        },
        possibleLyricsTypes = listOf(RomajiCv, KanaCv),
        availableFeaturesForGeneration = listOf(ConvertPitch, ConvertPhonemes),
    ),
    Vprx(
        "vprx",
        parser = { files, params ->
            core.io.Vprx.parse(files.first(), params)
        },
        generator = { project, features ->
            core.io.Vprx.generate(project, features)
        },
        possibleLyricsTypes = listOf(RomajiCv, KanaCv),
        availableFeaturesForGeneration = listOf(ConvertPitch, ConvertPhonemes),
    ),
    Ust(
        "ust",
        multipleFile = true,
        parser = { files, params ->
            core.io.Ust.parse(files, params)
        },
        generator = { project, features ->
            core.io.Ust.generate(project, features)
        },
        possibleLyricsTypes = listOf(RomajiCv, RomajiVcv, KanaCv, KanaVcv),
        availableFeaturesForGeneration = listOf(ConvertPitch),
    ),
    Ustx(
        "ustx",
        multipleFile = false,
        parser = { files, params ->
            core.io.Ustx.parse(files.first(), params)
        },
        generator = { project, features ->
            core.io.Ustx.generate(project, features)
        },
        possibleLyricsTypes = listOf(RomajiCv, RomajiVcv, KanaCv, KanaVcv),
        availableFeaturesForGeneration = listOf(ConvertPitch, ConvertPhonemes),
    ),
    Ccs(
        "ccs",
        parser = { files, params ->
            core.io.Ccs.parse(files.first(), params)
        },
        generator = { project, features ->
            core.io.Ccs.generate(project, features)
        },
        possibleLyricsTypes = listOf(KanaCv),
        availableFeaturesForGeneration = listOf(ConvertPitch, ConvertPhonemes),
    ),
    Svp(
        "svp",
        parser = { files, params ->
            core.io.Svp.parse(files.first(), params)
        },
        generator = { project, features ->
            core.io.Svp.generate(project, features)
        },
        possibleLyricsTypes = listOf(RomajiCv, KanaCv),
        availableFeaturesForGeneration = listOf(ConvertPitch, SplitProject, ConvertPhonemes),
    ),
    S5p(
        "s5p",
        parser = { files, params ->
            core.io.S5p.parse(files.first(), params)
        },
        generator = { project, features ->
            core.io.S5p.generate(project, features)
        },
        possibleLyricsTypes = listOf(RomajiCv, KanaCv),
        availableFeaturesForGeneration = listOf(ConvertPitch),
    ),
    MusicXml(
        "musicxml",
        otherExtensions = listOf("xml"),
        parser = { files, params ->
            core.io.MusicXml.parse(files.first(), params)
        },
        generator = { project, _ ->
            core.io.MusicXml.generate(project)
        },
        possibleLyricsTypes = listOf(RomajiCv, KanaCv),
        suggestedLyricType = KanaCv,
    ),
    Dv(
        "dv",
        parser = { files, params ->
            core.io.Dv.parse(files.first(), params)
        },
        generator = { project, features ->
            core.io.Dv.generate(project, features)
        },
        possibleLyricsTypes = listOf(RomajiCv, KanaCv),
        suggestedLyricType = RomajiCv,
        availableFeaturesForGeneration = listOf(ConvertPitch),
    ),
    Vsq(
        "vsq",
        parser = { files, params ->
            core.io.Vsq.parse(files.first(), params)
        },
        generator = { project, features ->
            core.io.Vsq.generate(project, features)
        },
        possibleLyricsTypes = listOf(RomajiCv, KanaCv),
        availableFeaturesForGeneration = listOf(ConvertPitch, ConvertPhonemes),
    ),
    VocaloidMid(
        "mid",
        parser = { files, params ->
            core.io.VocaloidMid.parse(files.first(), params)
        },
        generator = { project, features ->
            core.io.VocaloidMid.generate(project, features)
        },
        possibleLyricsTypes = listOf(RomajiCv, KanaCv),
        availableFeaturesForGeneration = listOf(ConvertPitch),
        customMatcher = { file -> file.extensionName == "mid" && VsqLike.match(file) },
        alias = "Mid (VOCALOID)",
    ),
    StandardMid(
        "mid",
        parser = { files, params ->
            core.io.StandardMid.parse(files.first(), params)
        },
        generator = { project, _ ->
            core.io.StandardMid.generate(project)
        },
        possibleLyricsTypes = listOf(RomajiCv, KanaCv),
        availableFeaturesForGeneration = listOf(),
        customMatcher = { file -> file.extensionName == "mid" && !VsqLike.match(file) },
        alias = "Mid (Standard)",
    ),
    Ppsf(
        "ppsf",
        parser = { files, params ->
            core.io.Ppsf.parse(files.first(), params)
        },
        generator = { _, _ ->
            throw NotImplementedError()
        },
        possibleLyricsTypes = listOf(RomajiCv, KanaCv),
    ),
    Tssln(
        "tssln",
        parser = { files, params ->
            core.io.Tssln.parse(files.first(), params)
        },
        generator = { project, _ ->
            core.io.Tssln.generate(project)
        },
        possibleLyricsTypes = listOf(KanaCv, RomajiCv),
        availableFeaturesForGeneration = listOf(ConvertPhonemes),
    ),
    UfData(
        "ufdata",
        parser = { files, params ->
            core.io.UfData.parse(files.first(), params)
        },
        generator = { project, features ->
            core.io.UfData.generate(project, features)
        },
        possibleLyricsTypes = listOf(RomajiCv, RomajiVcv, KanaCv, KanaVcv),
        availableFeaturesForGeneration = listOf(ConvertPitch, ConvertPhonemes),
    ),
    Tlp(
        "tlp",
        parser = { files, params ->
            core.io.Tlp.parse(files.first(), params)
        },
        generator = { project, features ->
            core.io.Tlp.generate(project, features)
        },
        possibleLyricsTypes = listOf(RomajiCv, RomajiVcv, KanaCv, KanaVcv),
        availableFeaturesForGeneration = listOf(ConvertPhonemes),
        alias = "TuneLab",
    ),
    Ass(
        "ass",
        parser = { _, _ ->
            throw NotImplementedError()
        },
        generator = { project, _ ->
            core.io.Ass.generate(project)
        },
        possibleLyricsTypes = listOf(RomajiCv, KanaCv),
        suggestedLyricType = KanaCv,
    ),
    Lrc(
        "lrc",
        parser = { _, _ ->
            throw NotImplementedError()
        },
        generator = { project, _ ->
            core.io.Lrc.generate(project)
        },
        possibleLyricsTypes = listOf(RomajiCv, KanaCv),
        suggestedLyricType = KanaCv,
    ),
    Srt(
        "srt",
        parser = { _, _ ->
            throw NotImplementedError()
        },
        generator = { project, _ ->
            core.io.Srt.generate(project)
        },
        possibleLyricsTypes = listOf(RomajiCv, KanaCv),
        suggestedLyricType = KanaCv,
    ),
    Vog(
        "vog",
        parser = { files, params ->
            core.io.Vog.parse(files.first(), params)
        },
        generator = { project, _ ->
            core.io.Vog.generate(project)
        },
        possibleLyricsTypes = listOf(RomajiCv, KanaCv),
    ),
    Y77(
        "y77",
        parser = { files, params ->
            core.io.Y77.parse(files.first(), params)
        },
        generator = { project, _ ->
            core.io.Y77.generate(project)
        },
        possibleLyricsTypes = listOf(RomajiCv, KanaCv),
        suggestedLyricType = KanaCv,
    ),
    Vvproj(
        "vvproj",
        parser = { files, params ->
            core.io.Vvproj.parse(files.first(), params)
        },
        generator = { project, _ ->
            core.io.Vvproj.generate(project)
        },
        possibleLyricsTypes = listOf(RomajiCv, KanaCv),
        suggestedLyricType = KanaCv,
    ),
    Svg(
        "svg",
        parser = { _, _ ->
            throw NotImplementedError()
        },
        generator = { project, _ ->
            core.io.Svg.generate(project)
        },
        possibleLyricsTypes = listOf(RomajiCv, KanaCv),
    ),
    Nn(
        "nn",
        parser = { files, params ->
            core.io.Nn.parse(files.first(), params)
        },
        generator = { project, _ ->
            core.io.Nn.generate(project)
        },
        possibleLyricsTypes = listOf(RomajiCv, KanaCv),
        suggestedLyricType = KanaCv,
    ),
    Aisp(
        "aisp",
        parser = { files, params ->
            core.io.Aisp.parse(files.first(), params)
        },
        generator = { project, _ ->
            core.io.Aisp.generate(project)
        },
        possibleLyricsTypes = listOf(RomajiCv, KanaCv),
    ),
    Mtp(
        "mtp",
        parser = { files, params ->
            core.io.Mtp.parse(files.first(), params)
        },
        generator = { project, _ ->
            core.io.Mtp.generate(project)
        },
        possibleLyricsTypes = listOf(RomajiCv, KanaCv),
    ),
    Ace(
        "ace",
        parser = { files, params ->
            core.io.Ace.parse(files.first(), params)
        },
        generator = { project, features ->
            core.io.Ace.generate(project, features)
        },
        possibleLyricsTypes = listOf(RomajiCv, KanaCv),
        availableFeaturesForGeneration = listOf(ConvertPitch),
    ),
    Tssprj(
        "tssprj",
        parser = { files, params ->
            core.io.Tssprj.parse(files.first(), params)
        },
        generator = { project, _ ->
            core.io.Tssprj.generate(project)
        },
        possibleLyricsTypes = listOf(KanaCv, RomajiCv),
    ),
    Tsmsln(
        "tsmsln",
        parser = { files, params ->
            core.io.Tsmsln.parse(files.first(), params)
        },
        generator = { project, _ ->
            core.io.Tsmsln.generate(project)
        },
        possibleLyricsTypes = listOf(KanaCv, RomajiCv),
    ),
    Vshp(
        "vshp",
        parser = { files, params ->
            core.io.Vshp.parse(files.first(), params)
        },
        generator = { _, _ ->
            throw NotImplementedError()
        },
        possibleLyricsTypes = listOf(RomajiCv, KanaCv),
    ),
    Ccst(
        "ccst",
        parser = { files, params ->
            core.io.Ccst.parse(files.first(), params)
        },
        generator = { project, _ ->
            core.io.Ccst.generate(project)
        },
        possibleLyricsTypes = listOf(KanaCv, RomajiCv),
    ),
    Vxf(
        "vxf",
        parser = { files, params ->
            core.io.Vxf.parse(files.first(), params)
        },
        generator = { project, features ->
            core.io.Vxf.generate(project, features)
        },
        possibleLyricsTypes = listOf(RomajiCv, KanaCv),
        availableFeaturesForGeneration = listOf(ConvertPitch),
    ),
    Vfp(
        "vfp",
        parser = { files, params ->
            core.io.Vfp.parse(files.first(), params)
        },
        generator = { project, _ ->
            core.io.Vfp.generate(project)
        },
        possibleLyricsTypes = listOf(RomajiCv, KanaCv),
    ),
    Ds(
        "ds",
        parser = { files, params ->
            core.io.Ds.parse(files.first(), params)
        },
        generator = { project, _ ->
            core.io.Ds.generate(project)
        },
        possibleLyricsTypes = listOf(RomajiCv, KanaCv),
    ),
    Vspx(
        "vspx",
        parser = { files, params ->
            core.io.Vspx.parse(files.first(), params)
        },
        generator = { project, _ ->
            core.io.Vspx.generate(project)
        },
        possibleLyricsTypes = listOf(RomajiCv, KanaCv),
    ),
    Json(
        "json",
        parser = { files, params ->
            core.io.Json.parse(files.first(), params)
        },
        generator = { project, features ->
            core.io.Json.generate(project, features)
        },
        possibleLyricsTypes = listOf(RomajiCv, KanaCv),
        availableFeaturesForGeneration = listOf(ConvertPitch),
    ),
    Tlpx(
        "tlpx",
        parser = { files, params ->
            core.io.TuneLab.parse(files.first(), params)
        },
        generator = { project, features ->
            core.io.TuneLab.generate(project, features)
        },
        possibleLyricsTypes = listOf(RomajiCv, KanaCv),
        availableFeaturesForGeneration = listOf(ConvertPitch),
    ),
    Dspx(
        "dspx",
        parser = { files, params ->
            core.io.Dspx.parse(files.first(), params)
        },
        generator = { project, features ->
            core.io.Dspx.generate(project, features)
        },
        possibleLyricsTypes = listOf(RomajiCv, KanaCv),
        availableFeaturesForGeneration = listOf(ConvertPitch),
    ),
    Xvsq(
        "xvsq",
        parser = { files, params ->
            core.io.Xvsq.parse(files.first(), params)
        },
        generator = { project, features ->
            core.io.Xvsq.generate(project, features)
        },
        possibleLyricsTypes = listOf(RomajiCv, KanaCv),
        availableFeaturesForGeneration = listOf(ConvertPitch),
    ),
    Svip3(
        "svip3",
        parser = { files, params ->
            core.io.Svip3.parse(files.first(), params)
        },
        generator = { project, features ->
            core.io.Svip3.generate(project, features)
        },
        possibleLyricsTypes = listOf(RomajiCv, KanaCv),
        availableFeaturesForGeneration = listOf(ConvertPitch),
    ),
    Acep(
        "acep",
        otherExtensions = listOf("acet"),
        parser = { files, params ->
            core.io.Acep.parse(files.first(), params)
        },
        generator = { project, features ->
            core.io.Acep.generate(project, features)
        },
        possibleLyricsTypes = listOf(RomajiCv, KanaCv),
        availableFeaturesForGeneration = listOf(ConvertPitch),
    ),
    PsProject(
        "ps_project",
        parser = { files, params ->
            core.io.PsProject.parse(files.first(), params)
        },
        generator = { project, features ->
            core.io.PsProject.generate(project, features)
        },
        possibleLyricsTypes = listOf(RomajiCv, KanaCv),
        availableFeaturesForGeneration = listOf(ConvertPitch),
    ),
    Svip(
        "svip",
        parser = { files, params ->
            core.io.Svip.parse(files.first(), params)
        },
        generator = { project, features ->
            core.io.Svip.generate(project, features)
        },
        possibleLyricsTypes = listOf(RomajiCv, KanaCv),
        availableFeaturesForGeneration = listOf(ConvertPitch),
    ),
    ;

    private val allExtensions get() = listOf(extension) + otherExtensions

    suspend fun match(files: List<File>): Boolean {
        val customMatcher = customMatcher
        if (customMatcher != null) {
            return files.all { customMatcher(it) }
        }
        val extensions = files.map { it.extensionName }.distinct()
        return extensions.size == 1 && extensions.first() in allExtensions
    }

    fun getFileName(name: String): String = "$name.$extension"

    val displayName get() = alias ?: name

    companion object {
        val importable: List<Format>
            get() =
                listOf(
                    Vsqx,
                    Vpr,
                    Vprx,
                    Vsq,
                    VocaloidMid,
                    Ust,
                    Ustx,
                    Ccs,
                    MusicXml,
                    Svp,
                    S5p,
                    Dv,
                    Ppsf,
                    StandardMid,
                    Tssln,
                    UfData,
                    Tlp,
                    Vog,
                    Y77,
                    Vvproj,
                    Nn,
                    Aisp,
                    Mtp,
                    Ace,
                    Tssprj,
                    Tsmsln,
                    Vshp,
                    Ccst,
                    Vxf,
                    Vfp,
                    Ds,
                    Vspx,
                    Json,
                    Tlpx,
                    Dspx,
                    Xvsq,
                    Svip3,
                    Acep,
                    PsProject,
                    Svip,
                )

        val exportable: List<Format>
            get() =
                listOf(
                    Vsqx,
                    Vpr,
                    Vprx,
                    Vsq,
                    VocaloidMid,
                    Ust,
                    Ustx,
                    Ccs,
                    MusicXml,
                    Svp,
                    S5p,
                    Dv,
                    StandardMid,
                    Tssln,
                    UfData,
                    Tlp,
                    Ass,
                    Lrc,
                    Srt,
                    Vog,
                    Y77,
                    Vvproj,
                    Svg,
                    Nn,
                    Aisp,
                    Mtp,
                    Ace,
                    Tssprj,
                    Tsmsln,
                    Ccst,
                    Vxf,
                    Vfp,
                    Ds,
                    Vspx,
                    Json,
                    Tlpx,
                    Dspx,
                    Xvsq,
                    Svip3,
                    Acep,
                    PsProject,
                    Svip,
                )

        val vocaloidFormats: List<Format>
            get() = listOf(Vsq, Vsqx, VocaloidMid, Vpr, Vprx)
    }
}
