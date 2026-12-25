package core.io

import core.exception.IllegalFileException
import core.model.DEFAULT_BPM
import core.model.ExportNotification
import core.model.ExportResult
import core.model.Format
import core.model.ImportParams
import core.model.Note
import core.model.Pitch
import core.model.Project
import core.model.Tempo
import core.model.TimeSignature
import core.model.Track
import core.model.contains
import core.process.pitch.getRelativeData
import core.util.nameWithoutExtension
import core.util.readAsArrayBuffer
import org.khronos.webgl.Uint8Array
import org.w3c.files.Blob
import org.w3c.files.BlobPropertyBag
import org.w3c.files.File
import kotlin.math.roundToInt

/**
 * XStudio project file (.svip), ported from LibreSVIP's `svip` plugin.
 * The file is an MS-NRBF serialized SingingTool.Model.AppModel graph.
 */
object Svip {
    private const val LIB_MODEL = 1
    private const val LIB_LIBRARY = 2
    private const val APP_MODEL = "SingingTool.Model.AppModel"
    private const val BEAT_SIZE = "SingingTool.Model.SingingGeneralConcept.BeatSize"
    private const val SONG_BEAT = "SingingTool.Model.SingingGeneralConcept.SongBeat"
    private const val SONG_TEMPO = "SingingTool.Model.SingingGeneralConcept.SongTempo"
    private const val NOTE = "SingingTool.Model.Note"
    private const val NOTE_HEAD_TAG = "SingingTool.Model.NoteHeadTag"
    private const val NOTE_PHONE_INFO = "SingingTool.Model.NotePhoneInfo"
    private const val LINE_PARAM = "SingingTool.Model.Line.LineParam"
    private const val REVERB_PRESET = "SingingTool.Library.Audio.ReverbPreset"
    private const val SINGING_TRACK = "SingingTool.Model.SingingTrack"
    private const val INSTRUMENT_TRACK = "SingingTool.Model.InstrumentTrack"
    private const val VIBRATO_STYLE = "SingingTool.Model.VibratoStyle"
    private const val VIBRATO_PERCENT_INFO = "SingingTool.Model.VibratoPercentInfo"
    private const val SERIAL_LIST = "SingingTool.Library.SerialOverlapableItemList"
    private const val GENERIC_LIST = "System.Collections.Generic.List"

    private fun serialList(item: String) = "$SERIAL_LIST`1[[$item, ${Nrbf.libraryName(1)}]]"

    private fun genericList(item: String) = "$GENERIC_LIST`1[[$item, ${Nrbf.libraryName(1)}]]"

    private fun f(
        name: String,
        type: NrbfType,
        order: Int,
    ) = NrbfFieldDef(name, type, order)

    private val stringType = NrbfType.TString
    private val intType = NrbfType.TInt32
    private val boolType = NrbfType.TBool
    private val singleType = NrbfType.TSingle
    private val doubleType = NrbfType.TDouble
    private val bytesType = NrbfType.TBytes(LIB_LIBRARY)
    private val overlapped = "<Overlaped>k__BackingField"

    private fun definitions(version: String): List<NrbfClassDef> {
        val items = listOf(SONG_TEMPO, SONG_BEAT, NOTE)
        val defs = mutableListOf<NrbfClassDef>()
        defs.add(
            NrbfClassDef(
                APP_MODEL,
                LIB_MODEL,
                listOf(
                    f("<ProjectFilePath>k__BackingField", stringType, 0),
                    f("_tempoList", NrbfType.TClass(SERIAL_LIST, LIB_LIBRARY, SONG_TEMPO), 1),
                    f("_beatList", NrbfType.TClass(SERIAL_LIST, LIB_LIBRARY, SONG_BEAT), 2),
                    f("_trackList", NrbfType.TClass(GENERIC_LIST, LIB_MODEL, "SingingTool.Model.ITrack"), 3),
                    f("_quantize", intType, 4),
                    f("_isTriplet", boolType, 5),
                    f("_isNumerialKeyName", boolType, 6),
                    f("_firstNumerialKeyNameAtIndex", intType, 7),
                    f("<ActualProjectFilePath>k__BackingField", stringType, 8),
                ),
            ),
        )
        for (item in items) {
            defs.add(
                NrbfClassDef(
                    serialList(item),
                    LIB_LIBRARY,
                    listOf(
                        f("_buf", NrbfType.TClass(GENERIC_LIST, LIB_MODEL, item), 0),
                        f("SerialItemList`1+_buf", NrbfType.TClass(GENERIC_LIST, LIB_MODEL, item), 1),
                    ),
                ),
            )
            defs.add(
                NrbfClassDef(
                    genericList(item),
                    LIB_MODEL,
                    listOf(
                        f("_items", NrbfType.TArray(item, LIB_MODEL), 0),
                        f("_size", intType, 1),
                        f("_version", intType, 2),
                    ),
                ),
            )
        }
        defs.add(
            NrbfClassDef(
                genericList("SingingTool.Model.ITrack"),
                LIB_MODEL,
                listOf(
                    f("_items", NrbfType.TArray("SingingTool.Model.ITrack", LIB_MODEL), 0),
                    f("_size", intType, 1),
                    f("_version", intType, 2),
                ),
            ),
        )
        defs.add(NrbfClassDef(BEAT_SIZE, LIB_MODEL, listOf(f("_x", intType, 0), f("_y", intType, 1))))
        defs.add(
            NrbfClassDef(
                SONG_BEAT,
                LIB_MODEL,
                listOf(
                    f("_barIndex", intType, 0),
                    f("_beatSize", NrbfType.TClass(BEAT_SIZE, LIB_MODEL), 1),
                    f(overlapped, boolType, 6),
                ),
            ),
        )
        defs.add(
            NrbfClassDef(
                SONG_TEMPO,
                LIB_MODEL,
                listOf(f("_pos", intType, 0), f("_tempo", intType, 1), f(overlapped, boolType, 6)),
            ),
        )
        defs.add(NrbfClassDef(NOTE_HEAD_TAG, LIB_MODEL, listOf(f("value__", intType, 0))))
        defs.add(
            NrbfClassDef(
                NOTE_PHONE_INFO,
                LIB_MODEL,
                listOf(
                    f("<HeadPhoneTimeInSec>k__BackingField", singleType, 0),
                    f("<MidPartOverTailPartRatio>k__BackingField", singleType, 1),
                ),
            ),
        )
        defs.add(
            NrbfClassDef(
                NOTE,
                LIB_MODEL,
                listOf(
                    f("_startPos", intType, 0),
                    f("_widthPos", intType, 1),
                    f("_keyIndex", intType, 2),
                    f("_lyric", stringType, 3),
                    f("_pronouncing", stringType, 4),
                    f("_headTag", NrbfType.TClass(NOTE_HEAD_TAG, LIB_MODEL), 5),
                    f(overlapped, boolType, 6),
                    f("<NotePhoneInfo>k__BackingField", NrbfType.TClass(NOTE_PHONE_INFO, LIB_MODEL), 7),
                    f("<VibratoPercent>k__BackingField", intType, 8),
                    f("<Vibrato>k__BackingField", NrbfType.TClass(VIBRATO_STYLE, LIB_MODEL), 9),
                    f("<VibratoPercentInfo>k__BackingField", NrbfType.TClass(VIBRATO_PERCENT_INFO, LIB_MODEL), 10),
                ),
            ),
        )
        defs.add(NrbfClassDef(LINE_PARAM, LIB_MODEL, listOf(f("LineParam", bytesType, 0))))
        defs.add(NrbfClassDef(REVERB_PRESET, LIB_LIBRARY, listOf(f("value__", intType, 0))))
        defs.add(
            NrbfClassDef(
                VIBRATO_STYLE,
                LIB_MODEL,
                listOf(
                    f("_ampLine", NrbfType.TClass(LINE_PARAM, LIB_MODEL), 0),
                    f("_freqLine", NrbfType.TClass(LINE_PARAM, LIB_MODEL), 1),
                    f("<IsAntiPhase>k__BackingField", boolType, 2),
                ),
            ),
        )
        defs.add(
            NrbfClassDef(
                VIBRATO_PERCENT_INFO,
                LIB_MODEL,
                listOf(f("_startPercent", singleType, 0), f("_endPercent", singleType, 1)),
            ),
        )
        val singingFields =
            mutableListOf(
                f("_noteList", NrbfType.TClass(serialList(NOTE), LIB_LIBRARY), 0),
                f("_needRefreshBaseMetadataFlag", boolType, 1),
                f("_editedPitchLine", NrbfType.TClass(LINE_PARAM, LIB_MODEL), 2),
                f("_editedVolumeLine", NrbfType.TClass(LINE_PARAM, LIB_MODEL), 3),
                f("_editedBreathLine", NrbfType.TClass(LINE_PARAM, LIB_MODEL), 4),
                f("_editedGenderLine", NrbfType.TClass(LINE_PARAM, LIB_MODEL), 5),
            )
        if (version == "7.0.0") {
            singingFields.add(f("_editedPowerLine", NrbfType.TClass(LINE_PARAM, LIB_MODEL), 6))
        }
        singingFields.addAll(
            listOf(
                f("_reverbPreset", NrbfType.TClass(REVERB_PRESET, LIB_LIBRARY), 7),
                f("_volume", doubleType, 8),
                f("_pan", doubleType, 9),
                f("_name", stringType, 10),
                f("_mute", boolType, 11),
                f("_solo", boolType, 12),
                f("<AISingerId>k__BackingField", stringType, 13),
            ),
        )
        defs.add(NrbfClassDef(SINGING_TRACK, LIB_MODEL, singingFields))
        defs.add(
            NrbfClassDef(
                INSTRUMENT_TRACK,
                LIB_MODEL,
                listOf(
                    f("_volume", doubleType, 8),
                    f("_pan", doubleType, 9),
                    f("_name", stringType, 10),
                    f("_mute", boolType, 11),
                    f("_solo", boolType, 12),
                    f("<SampleRate>k__BackingField", doubleType, 14),
                    f("<SampleCount>k__BackingField", intType, 15),
                    f("<ChannelCount>k__BackingField", intType, 16),
                    f("<OffsetInPos>k__BackingField", intType, 17),
                    f("<InstrumentFilePath>k__BackingField", stringType, 18),
                ),
            ),
        )
        return defs
    }

    suspend fun parse(
        file: File,
        params: ImportParams,
    ): Project {
        val data = Uint8Array(file.readAsArrayBuffer())
        val root = Nrbf.parse(data).second
        if (!(root as? NrbfNode.Obj)?.className?.contains("AppModel")!!) throw IllegalFileException.IllegalSvipFile()
        val tempos =
            root
                .objField("_tempoList")
                ?.objField("_buf")
                ?.arrayField("_items")
                .orEmpty()
                .map {
                    Tempo(it.intField("_pos").toLong(), it.intField("_tempo") / 100.0)
                }.ifEmpty { listOf(Tempo(0, DEFAULT_BPM)) }
        val timeSignatures =
            root
                .objField("_beatList")
                ?.objField("_buf")
                ?.arrayField("_items")
                .orEmpty()
                .map {
                    val size = it.objField("_beatSize")
                    TimeSignature(it.intField("_barIndex"), size?.intField("_x") ?: 4, size?.intField("_y") ?: 4)
                }.ifEmpty { listOf(TimeSignature.default) }
        val tracks =
            root
                .objField("_trackList")
                ?.arrayField("_items")
                .orEmpty()
                .mapIndexedNotNull { index, node ->
                    val track = node as? NrbfNode.Obj ?: return@mapIndexedNotNull null
                    when {
                        track.className.contains("SingingTrack") -> {
                            val notes =
                                track
                                    .objField("_noteList")
                                    ?.objField("_buf")
                                    ?.arrayField("_items")
                                    .orEmpty()
                                    .mapNotNull { note ->
                                        val start = note.intField("_startPos").toLong()
                                        val length = note.intField("_widthPos").toLong()
                                        if (length <= 0) return@mapNotNull null
                                        Note(
                                            id = 0,
                                            key = note.intField("_keyIndex") - 12,
                                            lyric = note.stringField("_lyric"),
                                            tickOn = start,
                                            tickOff = start + length,
                                            phoneme = note.stringField("_pronouncing").ifEmpty { null },
                                        )
                                    }.mapIndexed { i, note -> note.copy(id = i) }
                            val pitchNodes =
                                decodeLineParam(track.objField("_editedPitchLine")?.bytesField("LineParam"))
                            val pitch =
                                pitchNodes
                                    .filter { (_, value) -> value > 1050 }
                                    .map { (pos, value) -> pos.toLong() to (value - 1150) / 100.0 }
                                    .takeIf { it.isNotEmpty() }
                                    ?.let { Pitch(it, isAbsolute = false) }
                            Track(
                                id = index,
                                name = track.stringField("_name"),
                                notes = notes,
                                pitch = pitch,
                            )
                        }
                        else -> null
                    }
                }
        return Project(
            format = Format.Svip,
            inputFiles = listOf(file),
            name = file.nameWithoutExtension,
            tracks = tracks,
            timeSignatures = timeSignatures,
            tempos = tempos,
            measurePrefix = 0,
            importWarnings = listOf(),
        )
    }

    private fun decodeLineParam(bytes: ByteArray?): List<Pair<Int, Int>> {
        if (bytes == null) return listOf()
        if (bytes.size < 4) return listOf()
        val count = readInt32(bytes, 0)
        if (count < 0 || 4 + count * 8 > bytes.size) return listOf()
        return (0 until count).map { index ->
            readInt32(bytes, 4 + index * 8) to readInt32(bytes, 8 + index * 8)
        }
    }

    private fun readInt32(
        bytes: ByteArray,
        index: Int,
    ): Int =
        (bytes[index].toInt() and 0xFF) or
            ((bytes[index + 1].toInt() and 0xFF) shl 8) or
            ((bytes[index + 2].toInt() and 0xFF) shl 16) or
            ((bytes[index + 3].toInt() and 0xFF) shl 24)

    private fun encodeLineParam(nodes: List<Pair<Int, Int>>): ByteArray {
        val output = mutableListOf<Byte>()

        fun addInt(value: Int) {
            for (shift in 0 until 32 step 8) output.add(((value ushr shift) and 0xFF).toByte())
        }
        addInt(nodes.size)
        nodes.forEach { (pos, value) ->
            addInt(pos)
            addInt(value)
        }
        val expected = maxOf(64, 1 shl ceilLog2(maxOf(1, output.size)))
        while (output.size < expected) output.add(0)
        return output.toByteArray()
    }

    private fun ceilLog2(value: Int): Int {
        var exponent = 0
        var current = 1
        while (current < value) {
            current = current shl 1
            exponent++
        }
        return exponent
    }

    suspend fun generate(
        project: Project,
        features: List<core.model.FeatureConfig> = listOf(),
    ): ExportResult {
        val exportPitch = features.contains(core.model.FeatureConfig.ConvertPitch)
        val tempoInstances =
            project.tempos.map { tempo ->
                NrbfInstance(
                    SONG_TEMPO,
                    mapOf(
                        "_pos" to tempo.tickPosition.toInt(),
                        "_tempo" to (tempo.bpm * 100).roundToInt(),
                        overlapped to false,
                    ),
                )
            }
        val beatInstances =
            project.timeSignatures.map { signature ->
                NrbfInstance(
                    SONG_BEAT,
                    mapOf(
                        "_barIndex" to signature.measurePosition,
                        "_beatSize" to
                            NrbfInstance(
                                BEAT_SIZE,
                                mapOf("_x" to signature.numerator, "_y" to signature.denominator),
                            ),
                        overlapped to false,
                    ),
                )
            }
        val trackInstances =
            project.tracks.map { track ->
                val noteInstances =
                    track.notes.map { note ->
                        NrbfInstance(
                            NOTE,
                            mapOf(
                                "_startPos" to note.tickOn.toInt(),
                                "_widthPos" to note.length.toInt(),
                                "_keyIndex" to note.key + 12,
                                "_lyric" to note.lyric,
                                "_pronouncing" to note.phoneme.orEmpty(),
                                "_headTag" to
                                    NrbfInstance(
                                        NOTE_HEAD_TAG,
                                        mapOf(
                                            "value__" to
                                                0,
                                        ),
                                    ),
                                overlapped to false,
                            ),
                        )
                    }
                val relative = if (exportPitch) track.pitch?.getRelativeData(track.notes) else null
                val pitchNodes =
                    relative.orEmpty().map { (pos, value) ->
                        pos.toInt() to
                            if (value > -1.0) {
                                (value * 100 + 1150).roundToInt()
                            } else {
                                -100
                            }
                    }
                val lineParam =
                    NrbfInstance(
                        LINE_PARAM,
                        mapOf("LineParam" to encodeLineParam(pitchNodes)),
                    )
                NrbfInstance(
                    SINGING_TRACK,
                    mapOf(
                        "_noteList" to
                            NrbfInstance(
                                serialList(NOTE),
                                mapOf(
                                    "_buf" to
                                        NrbfInstance(
                                            genericList(NOTE),
                                            mapOf(
                                                "_items" to noteInstances,
                                                "_size" to noteInstances.size,
                                                "_version" to 1054,
                                            ),
                                        ),
                                    "SerialItemList`1+_buf" to null,
                                ),
                            ),
                        "_needRefreshBaseMetadataFlag" to false,
                        "_editedPitchLine" to lineParam,
                        "_editedVolumeLine" to null,
                        "_editedBreathLine" to null,
                        "_editedGenderLine" to null,
                        "_editedPowerLine" to null,
                        "_reverbPreset" to NrbfInstance(REVERB_PRESET, mapOf("value__" to -1)),
                        "_volume" to 0.7,
                        "_pan" to 0.0,
                        "_name" to track.name,
                        "_mute" to false,
                        "_solo" to false,
                        "<AISingerId>k__BackingField" to "",
                    ),
                )
            }
        val root =
            NrbfInstance(
                APP_MODEL,
                mapOf(
                    "<ProjectFilePath>k__BackingField" to "",
                    "_tempoList" to
                        NrbfInstance(
                            serialList(SONG_TEMPO),
                            mapOf(
                                "_buf" to
                                    NrbfInstance(
                                        genericList(SONG_TEMPO),
                                        mapOf(
                                            "_items" to tempoInstances,
                                            "_size" to tempoInstances.size,
                                            "_version" to 2,
                                        ),
                                    ),
                                "SerialItemList`1+_buf" to null,
                            ),
                        ),
                    "_beatList" to
                        NrbfInstance(
                            serialList(SONG_BEAT),
                            mapOf(
                                "_buf" to
                                    NrbfInstance(
                                        genericList(SONG_BEAT),
                                        mapOf(
                                            "_items" to beatInstances,
                                            "_size" to beatInstances.size,
                                            "_version" to 2,
                                        ),
                                    ),
                                "SerialItemList`1+_buf" to null,
                            ),
                        ),
                    "_trackList" to
                        NrbfInstance(
                            genericList("SingingTool.Model.ITrack"),
                            mapOf("_items" to trackInstances, "_size" to trackInstances.size, "_version" to 4),
                        ),
                    "_quantize" to 8,
                    "_isTriplet" to false,
                    "_isNumerialKeyName" to true,
                    "_firstNumerialKeyNameAtIndex" to 0,
                    "<ActualProjectFilePath>k__BackingField" to null,
                ),
            )
        val bytes = Nrbf.write("SVIP", "6.0.0", definitions("6.0.0"), root)
        val blob =
            Blob(arrayOf(Uint8Array(Array(bytes.size) { bytes[it] })), BlobPropertyBag("application/octet-stream"))
        val notifications =
            if (exportPitch) listOf(ExportNotification.PitchDataExported) else listOf()
        return ExportResult(blob, Format.Svip.getFileName(project.name), notifications)
    }
}
