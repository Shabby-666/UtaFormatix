package ui

import core.model.Format
import core.model.Format.Ace
import core.model.Format.Acep
import core.model.Format.Aisp
import core.model.Format.Ass
import core.model.Format.Ccs
import core.model.Format.Ccst
import core.model.Format.Ds
import core.model.Format.Dspx
import core.model.Format.Dv
import core.model.Format.Json
import core.model.Format.Lrc
import core.model.Format.Mtp
import core.model.Format.MusicXml
import core.model.Format.Nn
import core.model.Format.Ppsf
import core.model.Format.PsProject
import core.model.Format.S5p
import core.model.Format.Srt
import core.model.Format.StandardMid
import core.model.Format.Svg
import core.model.Format.Svip
import core.model.Format.Svip3
import core.model.Format.Svp
import core.model.Format.Tlp
import core.model.Format.Tlpx
import core.model.Format.Tsmsln
import core.model.Format.Tssln
import core.model.Format.Tssprj
import core.model.Format.UfData
import core.model.Format.Ust
import core.model.Format.Ustx
import core.model.Format.Vfp
import core.model.Format.VocaloidMid
import core.model.Format.Vog
import core.model.Format.Vpr
import core.model.Format.Vprx
import core.model.Format.Vshp
import core.model.Format.Vspx
import core.model.Format.Vsq
import core.model.Format.Vsqx
import core.model.Format.Vvproj
import core.model.Format.Vxf
import core.model.Format.Xvsq
import core.model.Format.Y77
import ui.strings.Strings
import ui.strings.string

val Format.description: String?
    get() =
        when (this) {
            VocaloidMid -> Strings.VocaloidMidiFormatDescription
            Vsqx -> Strings.VsqxFormatDescription
            Vpr -> Strings.VprFormatDescription
            Vprx -> Strings.VprxFormatDescription
            Ust -> Strings.UstFormatDescription
            Ustx -> Strings.UstxFormatDescription
            Ccs -> Strings.CcsFormatDescription
            Svp -> Strings.SvpFormatDescription
            S5p -> Strings.S5pFormatDescription
            MusicXml -> Strings.MusicXmlFormatDescription
            Dv -> Strings.DvFormatDescription
            Vsq -> Strings.VsqFormatDescription
            Ppsf -> null
            StandardMid -> Strings.StandardMidDescription
            UfData -> Strings.UfDataFormatDescription
            Tssln -> Strings.VoiSonaFormatDescription
            Tlp -> Strings.TlpFormatDescription
            Ass -> Strings.AssFormatDescription
            Lrc -> Strings.LrcFormatDescription
            Srt -> Strings.SrtFormatDescription
            Svg -> Strings.SvgFormatDescription
            Vog -> Strings.VogFormatDescription
            Y77 -> Strings.Y77FormatDescription
            Vvproj -> Strings.VvprojFormatDescription
            Nn -> Strings.NnFormatDescription
            Aisp -> Strings.AispFormatDescription
            Mtp -> Strings.MtpFormatDescription
            Ace -> Strings.AceFormatDescription
            Tssprj -> Strings.TssprjFormatDescription
            Tsmsln -> Strings.TsmslnFormatDescription
            Vshp -> Strings.VshpFormatDescription
            Ccst -> Strings.CcstFormatDescription
            Vxf -> Strings.VxfFormatDescription
            Vfp -> Strings.VfpFormatDescription
            Ds -> Strings.DsFormatDescription
            Vspx -> Strings.VspxFormatDescription
            Json -> Strings.JsonFormatDescription
            Tlpx -> Strings.TlpxFormatDescription
            Dspx -> Strings.DspxFormatDescription
            Xvsq -> Strings.XvsqFormatDescription
            Svip3 -> Strings.Svip3FormatDescription
            Acep -> Strings.AcepFormatDescription
            PsProject -> Strings.PsProjectFormatDescription
            Svip -> Strings.SvipFormatDescription
        }?.let { string(it) }

val Format.iconPath: String?
    get() =
        when (this) {
            VocaloidMid -> Resources.vocaloidMidIcon
            Vsqx -> Resources.vsqxIcon
            Vpr, Vprx -> Resources.vprIcon
            Ust -> Resources.ustIcon
            Ustx -> Resources.ustxIcon
            Ccs -> Resources.ccsIcon
            Svp -> Resources.svpIcon
            S5p -> Resources.s5pIcon
            MusicXml -> Resources.ccsIcon
            Dv -> Resources.dvIcon
            Vsq -> Resources.vsqIcon
            Ppsf -> null
            StandardMid -> Resources.standardMidiIcon
            UfData -> Resources.ufdataIcon
            Tssln, Tssprj, Tsmsln -> Resources.tsslnIcon
            Tlp, Tlpx -> Resources.tlpIcon
            Ass -> Resources.aegisubIcon
            Lrc -> Resources.lrcIcon
            Srt -> Resources.srtIcon
            Svg -> Resources.svgIcon
            Vog -> Resources.vogenIcon
            Y77 -> Resources.yuan77Icon
            Vvproj -> Resources.voicevoxIcon
            Nn -> Resources.niaoniaoIcon
            Aisp -> Resources.aisingersIcon
            Mtp -> Resources.mutaIcon
            Ace, Acep -> Resources.aceIcon
            Vshp -> Resources.vocalshifterIcon
            Vxf -> Resources.vxbetaIcon
            Vfp -> Resources.voxfactoryIcon
            Ds -> Resources.diffsingerIcon
            Vspx -> Resources.vocalsharpIcon
            Json -> Resources.jsonIcon
            Dspx -> Resources.diffscopeIcon
            Xvsq -> Resources.cadenciiIcon
            Svip3, Svip -> Resources.xstudioIcon
            PsProject -> Resources.pocketsingerIcon
            Ccst -> Resources.ccsIcon
        }

val Format.extensionLabel: String
    get() = (listOf(extension) + otherExtensions).joinToString(" / ") { ".${it.lowercase()}" }
