package core.io

import core.model.ExportResult
import core.model.Project
import core.process.pitch.toTickTimeTransformer
import org.w3c.files.Blob
import org.w3c.files.BlobPropertyBag

object Lrc {
    suspend fun generate(
        project: Project,
        splitBy: LyricSplitOption = LyricSplitOption.Both,
        ignoreSlurNotes: Boolean = true,
        trackIndex: Int? = null,
        title: String = "",
        artist: String = "",
        album: String = "",
        by: String = "",
    ): ExportResult {
        val notes = project.notesForLyricLineExport(trackIndex)
        val transformer = project.tempos.toTickTimeTransformer()
        val content =
            buildString {
                if (title.isNotEmpty()) appendLine("[ti:$title]")
                if (artist.isNotEmpty()) appendLine("[ar:$artist]")
                if (album.isNotEmpty()) appendLine("[al:$album]")
                if (by.isNotEmpty()) appendLine("[by:$by]")
                notes.splitIntoLyricLines(splitBy).forEach { line ->
                    val start = transformer.tickToMilliSec(line.first().tickOn).toInt()
                    appendLine("[${formatLrcTime(start)}]${line.joinLyrics(ignoreSlurNotes)}")
                }
            }
        val blob = Blob(arrayOf(content), BlobPropertyBag("text/plain"))
        return ExportResult(blob, project.name + ".lrc", listOf())
    }

    private fun formatLrcTime(milliSec: Int): String {
        val ms = milliSec.coerceAtLeast(0)
        val minute = ms / 60000 % 60
        val second = ms / 1000 % 60
        val millisecond = ms % 1000
        return "${minute.toString().padStart(2, '0')}:" +
            "${second.toString().padStart(2, '0')}." +
            millisecond.toString().padStart(3, '0')
    }
}
