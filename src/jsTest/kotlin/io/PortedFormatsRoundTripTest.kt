package io

import core.io.Ace
import core.io.Acep
import core.io.Aisp
import core.io.Ds
import core.io.Dspx
import core.io.Json
import core.io.Mtp
import core.io.Nn
import core.io.PsProject
import core.io.Svip
import core.io.Svip3
import core.io.Tsmsln
import core.io.Tssprj
import core.io.TuneLab
import core.io.Vfp
import core.io.Vog
import core.io.Vspx
import core.io.Vxf
import core.io.Xvsq
import core.io.Y77
import core.model.FeatureConfig
import core.model.Format
import core.model.ImportParams
import core.model.Note
import core.model.Project
import core.model.Tempo
import core.model.TimeSignature
import core.model.Track
import helpers.toFile
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.promise
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(DelicateCoroutinesApi::class)
class PortedFormatsRoundTripTest {
    private fun sampleProject() =
        Project(
            format = Format.UfData,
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
                                Note(2, 64, "う", 960, 1440),
                            ),
                    ),
                ),
            timeSignatures = listOf(TimeSignature(0, 4, 4)),
            tempos = listOf(Tempo(0, 120.0)),
            measurePrefix = 0,
            importWarnings = listOf(),
        )

    private fun assertNotes(project: Project) {
        val notes =
            project.tracks
                .firstOrNull()
                ?.notes
                .orEmpty()
        assertEquals(listOf(60, 62, 64), notes.map { it.key })
        assertEquals(listOf(0L, 480L, 960L), notes.map { it.tickOn })
        assertEquals(listOf(480L, 960L, 1440L), notes.map { it.tickOff })
    }

    @Test
    fun testVogRoundTrip() =
        GlobalScope.promise {
            val exported = Vog.generate(sampleProject())
            assertNotes(Vog.parse(exported.blob.toFile("sample.vog"), ImportParams()))
        }

    @Test
    fun testY77RoundTrip() =
        GlobalScope.promise {
            val exported = Y77.generate(sampleProject())
            assertNotes(Y77.parse(exported.blob.toFile("sample.y77"), ImportParams()))
        }

    @Test
    fun testNnRoundTrip() =
        GlobalScope.promise {
            val exported = Nn.generate(sampleProject())
            assertNotes(Nn.parse(exported.blob.toFile("sample.nn"), ImportParams()))
        }

    @Test
    fun testAispRoundTrip() =
        GlobalScope.promise {
            val exported = Aisp.generate(sampleProject())
            assertNotes(Aisp.parse(exported.blob.toFile("sample.aisp"), ImportParams()))
        }

    @Test
    fun testMtpRoundTrip() =
        GlobalScope.promise {
            val exported = Mtp.generate(sampleProject())
            assertNotes(Mtp.parse(exported.blob.toFile("sample.mtp"), ImportParams()))
        }

    @Test
    fun testAceRoundTrip() =
        GlobalScope.promise {
            val exported = Ace.generate(sampleProject(), listOf<FeatureConfig>())
            assertNotes(Ace.parse(exported.blob.toFile("sample.ace"), ImportParams()))
        }

    @Test
    fun testTssprjRoundTrip() =
        GlobalScope.promise {
            val exported = Tssprj.generate(sampleProject())
            assertNotes(Tssprj.parse(exported.blob.toFile("sample.tssprj"), ImportParams()))
        }

    @Test
    fun testTsmslnRoundTrip() =
        GlobalScope.promise {
            val exported = Tsmsln.generate(sampleProject())
            assertNotes(Tsmsln.parse(exported.blob.toFile("sample.tsmsln"), ImportParams()))
        }

    @Test
    fun testVxfRoundTrip() =
        GlobalScope.promise {
            val exported = Vxf.generate(sampleProject(), listOf<FeatureConfig>())
            assertNotes(Vxf.parse(exported.blob.toFile("sample.vxf"), ImportParams()))
        }

    @Test
    fun testVfpRoundTrip() =
        GlobalScope.promise {
            val exported = Vfp.generate(sampleProject())
            assertNotes(Vfp.parse(exported.blob.toFile("sample.vfp"), ImportParams()))
        }

    @Test
    fun testDsRoundTrip() =
        GlobalScope.promise {
            val exported = Ds.generate(sampleProject())
            assertNotes(Ds.parse(exported.blob.toFile("sample.ds"), ImportParams()))
        }

    @Test
    fun testVspxRoundTrip() =
        GlobalScope.promise {
            val exported = Vspx.generate(sampleProject())
            assertNotes(Vspx.parse(exported.blob.toFile("sample.vspx"), ImportParams()))
        }

    @Test
    fun testJsonRoundTrip() =
        GlobalScope.promise {
            val exported = Json.generate(sampleProject())
            assertNotes(Json.parse(exported.blob.toFile("sample.json"), ImportParams()))
        }

    @Test
    fun testTlpxRoundTrip() =
        GlobalScope.promise {
            val exported = TuneLab.generate(sampleProject())
            assertNotes(TuneLab.parse(exported.blob.toFile("sample.tlpx"), ImportParams()))
        }

    @Test
    fun testDspxRoundTrip() =
        GlobalScope.promise {
            val exported = Dspx.generate(sampleProject())
            assertNotes(Dspx.parse(exported.blob.toFile("sample.dspx"), ImportParams()))
        }

    @Test
    fun testXvsqRoundTrip() =
        GlobalScope.promise {
            val exported = Xvsq.generate(sampleProject())
            assertNotes(Xvsq.parse(exported.blob.toFile("sample.xvsq"), ImportParams()))
        }

    @Test
    fun testSvip3RoundTrip() =
        GlobalScope.promise {
            val exported = Svip3.generate(sampleProject())
            assertNotes(Svip3.parse(exported.blob.toFile("sample.svip3"), ImportParams()))
        }

    @Test
    fun testAcepRoundTrip() =
        GlobalScope.promise {
            val exported = Acep.generate(sampleProject())
            assertNotes(Acep.parse(exported.blob.toFile("sample.acep"), ImportParams()))
        }

    @Test
    fun testPsProjectRoundTrip() =
        GlobalScope.promise {
            val exported = PsProject.generate(sampleProject())
            assertNotes(PsProject.parse(exported.blob.toFile("sample.ps_project"), ImportParams()))
        }

    @Test
    fun testSvipRoundTrip() =
        GlobalScope.promise {
            val exported = Svip.generate(sampleProject())
            assertNotes(Svip.parse(exported.blob.toFile("sample.svip"), ImportParams()))
        }
}
