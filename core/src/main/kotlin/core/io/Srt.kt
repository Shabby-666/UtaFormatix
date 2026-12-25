package core.io

import core.model.ExportResult
import core.model.Note
import core.model.Project
import core.process.pitch.toTickTimeTransformer
import org.w3c.files.Blob
import org.w3c.files.BlobPropertyBag

object Srt {
    suspend fun generate(
        project: Project,
        splitBy: LyricSplitOption = LyricSplitOption.Both,
        ignoreSlurNotes: Boolean = true,
        trackIndex: Int? = null,
    ): ExportResult {
        val notes = project.notesForLyricLineExport(trackIndex)
        val transformer = project.tempos.toTickTimeTransformer()
        val content =
            buildString {
                notes.splitIntoLyricLines(splitBy).forEachIndexed { index, line ->
                    val start = transformer.tickToMilliSec(line.first().tickOn).toInt()
                    val end = transformer.tickToMilliSec(line.last().tickOff).toInt()
                    appendLine(index + 1)
                    appendLine("${formatSrtTime(start)} --> ${formatSrtTime(end)}")
                    appendLine(line.joinLyrics(ignoreSlurNotes).trim())
                    appendLine()
                }
            }
        val blob = Blob(arrayOf(content), BlobPropertyBag("text/plain"))
        return ExportResult(blob, project.name + ".srt", listOf())
    }

    private fun formatSrtTime(milliSec: Int): String {
        val ms = milliSec.coerceAtLeast(0)
        val hour = ms / 3600000
        val minute = ms / 60000 % 60
        val second = ms / 1000 % 60
        val millisecond = ms % 1000
        return "${hour.toString().padStart(2, '0')}:" +
            "${minute.toString().padStart(2, '0')}:" +
            "${second.toString().padStart(2, '0')}," +
            millisecond.toString().padStart(3, '0')
    }
}

internal fun Project.notesForLyricLineExport(trackIndex: Int?): List<Note> {
    val track =
        trackIndex?.let { tracks.getOrNull(it) }
            ?: tracks.firstOrNull { it.notes.isNotEmpty() }
            ?: tracks.firstOrNull()
    return track?.notes.orEmpty()
}
