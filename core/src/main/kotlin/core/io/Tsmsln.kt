package core.io

import core.exception.IllegalFileException
import core.external.ValueTree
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
 * VoiSona Mobile project file (.tsmsln), ported from LibreSVIP's `tsmsln` plugin.
 * The file is a JUCE ValueTree binary whose root is "MobileSongEditor".
 */
object Tsmsln {
    private const val ROOT_TYPE = "MobileSongEditor"
    private const val SINGER_TYPE = "MobileSinger"
    private const val SINGER_DATA_TYPE = "ModileSingerData"
    private const val STATE_INFORMATION_TYPE = "StateInformation"

    suspend fun parse(
        file: File,
        params: ImportParams,
    ): Project {
        val tree = parseValueTree(Uint8Array(file.readAsArrayBuffer()))
        if (tree.type != ROOT_TYPE) {
            throw IllegalFileException.IllegalTsmslnFile()
        }
        val tracks = mutableListOf<Track>()
        val tempos = mutableListOf<Tempo>()
        val timeSignatures = mutableListOf<TimeSignature>()
        tree.children.filter { it.type == SINGER_TYPE }.forEach { singer ->
            val data = singer.children.firstOrNull { it.type == SINGER_DATA_TYPE } ?: return@forEach
            val stateInformation = data.children.firstOrNull { it.type == STATE_INFORMATION_TYPE } ?: return@forEach
            val songTrees = stateInformation.children.filter { it.type == "Song" }
            songTrees
                .flatMap { childrenOf(it, "Tempo") }
                .flatMap { childrenOf(it, "Sound") }
                .forEach {
                    tempos.add(
                        Tempo(
                            (((it.attributes.Clock.value as? Int) ?: 0) / TICK_RATE).toLong(),
                            (it.attributes.Tempo.value as? Double) ?: 120.0,
                        ),
                    )
                }
            timeSignatures.addAll(parseVoiSonaTimeSignatures(songTrees))
            val notes =
                songTrees
                    .flatMap { childrenOf(it, "Score") }
                    .flatMap { childrenOf(it, "Note") }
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
            tracks.add(Track(id = tracks.size, name = "Track ${tracks.size + 1}", notes = notes))
        }
        return Project(
            format = Format.Tsmsln,
            inputFiles = listOf(file),
            name = file.nameWithoutExtension,
            tracks = tracks,
            timeSignatures = timeSignatures.distinctBy { it.measurePosition }.ifEmpty { listOf(TimeSignature.default) },
            tempos = tempos.distinctBy { it.tickPosition }.ifEmpty { listOf(Tempo.default) },
            measurePrefix = 1,
            importWarnings = listOf(),
        )
    }

    suspend fun generate(project: Project): ExportResult {
        val root = createValueTree()
        root.type = ROOT_TYPE
        root.attributes = attributesOf("VersionOfAppFileSaved" to "1.12.1.0".toVariantType())
        root.children = project.tracks.map { generateSinger(project, it) }.toTypedArray()
        val result = dumpValueTree(root)
        return ExportResult(Blob(arrayOf(result)), Format.Tsmsln.getFileName(project.name), listOf())
    }

    private fun generateSinger(
        project: Project,
        track: Track,
    ): ValueTree {
        val tempo = valueTreeNode("Tempo", children = generateVoiSonaTempos(project.tempos))
        val beat = valueTreeNode("Beat", children = generateVoiSonaTimeSignatures(project.timeSignatures))
        val score = valueTreeNode("Score", children = generateVoiSonaNotes(track))
        val song = valueTreeNode("Song", children = listOf(tempo, beat, score))
        val stateInformation = valueTreeNode(STATE_INFORMATION_TYPE, children = listOf(song))
        val singerData = valueTreeNode(SINGER_DATA_TYPE, children = listOf(stateInformation))
        return valueTreeNode(SINGER_TYPE, children = listOf(singerData))
    }
}
