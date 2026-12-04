package com.washerbug.haptics

import com.washerbug.haptics.data.TraceParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TraceParserTest {

    @Test
    fun parseRawLogSamples_excludesCalibrationBumpsAndSpikes() {
        val logLines = listOf(
            "19:21:51.467 -> Calibrating washing into slot 4 for 30 s. Keep the machines in that state.",
            "19:21:52.467 -> DATA, 6.00, 9.00, 5.00, 12.00, 105, RUNNING, RUNNING",
            "19:22:21.438 -> Saved washing profile in slot 4 (mg): x 6.38, y 9.58, z 5.17",
            "19:26:19.127 -> DATA, 277.74, 294.50, 216.06, 458.86, 105, RUNNING, RUNNING",
            "19:26:19.127 -> CLASS, bump, skipped",
            "19:26:28.132 -> DATA, 14.85, 10.32, 5.83, 19.00, 104, RUNNING, RUNNING",
            "19:26:29.118 -> DATA, 13.57, 11.56, 7.97, 19.53, 105, RUNNING, RUNNING",
            "19:26:30.117 -> DATA, 14.32, 10.88, 7.30, 19.41, 105, RUNNING, RUNNING",
            "19:26:30.140 -> CLASS, drying, drying, 5.0",
            "19:26:31.140 -> DATA, 180.00, 120.00, 90.00, 234.31, 105, RUNNING, RUNNING",
        )

        val samples = TraceParser.parseRawLogSamples(logLines, bumpThresholdMg = 150.0)
        assertEquals(3, samples.size)
        assertTrue(samples.all { it.total <= 150.0 })
        assertTrue(samples.all { it.label == "drying" })
        assertEquals("19:26:28", samples.first().timestamp)
        assertEquals(19.00, samples.first().total, 1e-3)
    }

    @Test
    fun parseRawLogSamples_normalizesGa5LikelyLabels() {
        val logLines = listOf(
            "11:27:43.335 -> DATA, 5.27, 11.76, 9.95, 16.28, 104, RUNNING",
            "11:27:44.321 -> DATA, 4.64, 12.80, 10.86, 17.41, 105, RUNNING",
            "11:27:44.321 -> Likely in wash cycle (dist 7.6 mg)",
        )

        val samples = TraceParser.parseRawLogSamples(logLines)
        assertEquals(2, samples.size)
        assertEquals("washing", samples[0].label)
        assertEquals("washing", samples[1].label)
    }

    @Test
    fun parseJson_roundTripsBundledFormat() {
        val sampleJson = """
            {
              "id": "dryer",
              "title": "Dryer",
              "phase": "Drying",
              "sourceFile": "GA6/data/raw/test1.txt",
              "sourceLabel": "GA6 test 1",
              "startTimestamp": "19:26:28",
              "endTimestamp": "19:26:29",
              "durationSeconds": 1.0,
              "sampleCount": 2,
              "sampleRateHz": 1.0,
              "bumpThresholdMg": 150.0,
              "minTotalMg": 18.0,
              "maxTotalMg": 20.0,
              "samples": [
                {"t": 0.0, "timestamp": "19:26:28", "x": 14.0, "y": 10.0, "z": 6.0, "total": 18.0, "label": "drying"},
                {"t": 1.0, "timestamp": "19:26:29", "x": 15.0, "y": 11.0, "z": 7.0, "total": 20.0, "label": "drying"}
              ]
            }
        """.trimIndent()

        val trace = TraceParser.parseJson(sampleJson)
        assertEquals("dryer", trace.id)
        assertEquals(2, trace.samples.size)
        assertEquals("19:26:28", trace.samples[0].timestamp)
        assertEquals(20.0, trace.samples[1].total, 1e-6)
    }
}
