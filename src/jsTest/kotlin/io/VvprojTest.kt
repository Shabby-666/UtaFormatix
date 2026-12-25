package io

import core.io.Vvproj
import core.model.Format
import core.model.ImportParams
import core.model.Note
import core.model.Project
import core.model.Tempo
import core.model.TimeSignature
import core.model.Track
import helpers.readText
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.promise
import org.w3c.files.File
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(DelicateCoroutinesApi::class)
class VvprojTest {
    @Test
    fun testRoundTrip() =
        GlobalScope.promise {
            val project =
                Project(
                    format = Format.Vvproj,
                    inputFiles = listOf(),
                    name = "sample",
                    tracks =
                        listOf(
                            Track(
                                id = 0,
                                name = "Vocal",
                                notes =
                                    listOf(
                                        Note(0, 60, "あ", 0, 480),
                                        Note(1, 62, "い", 480, 960),
                                    ),
                            ),
                        ),
                    timeSignatures = listOf(TimeSignature(0, 4, 4)),
                    tempos = listOf(Tempo(0, 120.0)),
                    measurePrefix = 0,
                    importWarnings = listOf(),
                )
            val exported = Vvproj.generate(project)
            val text = exported.blob.readText()
            println("===== VVPROJ EXPORT BEGIN =====")
            println(text)
            println("===== VVPROJ EXPORT END =====")
            val reimported = Vvproj.parse(File(arrayOf(text), "sample.vvproj"), ImportParams())
            assertEquals(
                listOf(60, 62),
                reimported.tracks
                    .firstOrNull()
                    ?.notes
                    ?.map { it.key },
            )
            assertEquals(
                listOf("あ", "い"),
                reimported.tracks
                    .firstOrNull()
                    ?.notes
                    ?.map { it.lyric },
            )
        }
}
