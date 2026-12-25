package core.io

import core.exception.IllegalFileException
import core.external.dumpValueTree
import core.external.parseValueTree
import core.model.ExportResult
import core.model.Format
import core.model.ImportParams
import core.model.Note
import core.model.Project
import core.model.Tempo
import core.model.TimeSignature
import core.model.Track
import core.model.createValueTree
import core.model.toVariantType
import core.util.nameWithoutExtension
import core.util.readAsArrayBuffer
import org.khronos.webgl.Uint8Array
import org.w3c.files.Blob
import org.w3c.files.File

/**
 * VoiSona project file (.tssprj), ported from LibreSVIP's `tssprj` plugin.
 * The file is a JUCE ValueTree binary, the same container as TSSLN.
 */
object Tssprj {
    private const val TICK_RATE = 2.0
    private const val OCTAVE_OFFSET = -1

    suspend fun parse(
        file: File,
        params: ImportParams,
    ): Project {
        val tree = parseValueTree(Uint8Array(file.readAsArrayBuffer()))
        if (tree.type != "StateInformation") {
            throw IllegalFileException.IllegalTssprjFile()
        }
        val songTrees = tree.children.filter { it.type == "Song" }
        val tempos =
            songTrees
                .flatMap { song -> childrenOf(song, "Tempo") }
                .flatMap { tempo -> childrenOf(tempo, "Sound") }
                .map {
                    Tempo(
                        (((it.attributes.Clock.value as? Int) ?: 0) / TICK_RATE).toLong(),
                        (it.attributes.Tempo.value as? Double) ?: 120.0,
                    )
                }.ifEmpty { listOf(Tempo.default) }
        val timeSignatures = parseVoiSonaTimeSignatures(songTrees)
        val notes =
            songTrees
                .flatMap { song -> childrenOf(song, "Score") }
                .flatMap { score -> childrenOf(score, "Note") }
                .mapIndexedNotNull { index, noteTree ->
                    val pitchStep = noteTree.attributes.PitchStep.value as? Int ?: return@mapIndexedNotNull null
                    val pitchOctave = noteTree.attributes.PitchOctave.value as? Int ?: return@mapIndexedNotNull null
                    val clock = noteTree.attributes.Clock.value as? Int ?: 0
                    val duration = noteTree.attributes.Duration.value as? Int ?: 0
                    val rawLyric = noteTree.attributes.Lyric.value as? String ?: ""
                    val lyric = rawLyric.takeUnless { it == "\u30FC" } ?: "-"
                    val phoneme = (noteTree.attributes.Phoneme.value as? String)?.replace(",", " ")
                    Note(
                        id = index,
                        key = pitchOctave * 12 + pitchStep + 12,
                        lyric = lyric.ifEmpty { params.defaultLyric },
                        phoneme = phoneme?.takeIf { it.isNotEmpty() },
                        tickOn = (clock / TICK_RATE).toLong(),
                        tickOff = ((clock + duration) / TICK_RATE).toLong(),
                    )
                }
        return Project(
            format = Format.Tssprj,
            inputFiles = listOf(file),
            name = file.nameWithoutExtension,
            tracks = listOf(Track(id = 0, name = "Track 1", notes = notes)),
            timeSignatures = timeSignatures.ifEmpty { listOf(TimeSignature.default) },
            tempos = tempos,
            measurePrefix = 1,
            importWarnings = listOf(),
        )
    }

    suspend fun generate(project: Project): ExportResult {
        val root = createValueTree()
        root.type = "StateInformation"
        root.attributes =
            attributesOf(
                "TempoSync" to false.toVariantType(),
                "VersionOfAppFileSaved" to "1.10.0".toVariantType(),
            )
        val track = project.tracks.firstOrNull { it.notes.isNotEmpty() } ?: project.tracks.firstOrNull()
        val children =
            listOf(
                valueTreeNode(
                    "SongEditor",
                    attributesOf(
                        "EditorWidth" to 360.toVariantType(),
                        "EditorHeight" to 720.toVariantType(),
                    ),
                ),
                valueTreeNode(
                    "ControlPanelStatus",
                    attributesOf(
                        "Quantization" to 8.toVariantType(),
                        "EditTool" to 2.toVariantType(),
                        "EnglishLyricAutoSplit" to true.toVariantType(),
                    ),
                ),
                valueTreeNode(
                    "AdjustToolBarStatus",
                    attributesOf(
                        "MainPanel" to (-1).toVariantType(),
                        "SubPanel" to 65.toVariantType(),
                    ),
                ),
                valueTreeNode(
                    "SignerConfig",
                    attributesOf(
                        "RomajiMode" to false.toVariantType(),
                        "DefaultNoteLanguage" to 1.toVariantType(),
                    ),
                ),
                valueTreeNode(
                    "Song",
                    children =
                        listOf(
                            valueTreeNode("Tempo", children = generateVoiSonaTempos(project.tempos)),
                            valueTreeNode("Beat", children = generateVoiSonaTimeSignatures(project.timeSignatures)),
                            valueTreeNode(
                                "Score",
                                children =
                                    listOf(
                                        valueTreeNode(
                                            "Key",
                                            attributesOf(
                                                "Clock" to 0.toVariantType(),
                                                "Fifths" to 0.toVariantType(),
                                                "Mode" to 0.toVariantType(),
                                            ),
                                        ),
                                        valueTreeNode(
                                            "Dynamics",
                                            attributesOf(
                                                "Clock" to 0.toVariantType(),
                                                "Value" to 5.toVariantType(),
                                            ),
                                        ),
                                    ) + generateVoiSonaNotes(track),
                            ),
                        ),
                ),
            )
        root.children = children.toTypedArray()
        val result = dumpValueTree(root)
        return ExportResult(Blob(arrayOf(result)), Format.Tssprj.getFileName(project.name), listOf())
    }
}
