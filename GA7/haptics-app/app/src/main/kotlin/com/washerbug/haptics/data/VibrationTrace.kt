package com.washerbug.haptics.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

enum class MachineType(val traceAssetPath: String) {
    WASHER("traces/washer_trace.json"),
    DRYER("traces/dryer_trace.json"),
}

@Serializable
data class VibrationSample(
    val t: Double,
    val timestamp: String,
    val x: Double,
    val y: Double,
    val z: Double,
    val total: Double,
    val label: String,
)

@Serializable
data class VibrationTrace(
    val id: String,
    val title: String,
    val phase: String,
    val sourceFile: String,
    val sourceLabel: String,
    val startTimestamp: String,
    val endTimestamp: String,
    val durationSeconds: Double,
    val sampleCount: Int,
    val sampleRateHz: Double,
    val bumpThresholdMg: Double = 150.0,
    val minTotalMg: Double,
    val maxTotalMg: Double,
    val samples: List<VibrationSample>,
)

object TraceParser {
    private val json = Json { ignoreUnknownKeys = true }

    private val lineRegex = Regex("""^(\d{2}:\d{2}:\d{2})\.(\d+)\s*->\s*(.*)$""")

    fun parseJson(rawJson: String): VibrationTrace = json.decodeFromString(rawJson)

    /**
     * Parses a raw Arduino serial log capture into cleaned DATA samples,
     * dropping calibration blocks, bump-skipped windows, and samples > bumpThresholdMg.
     */
    fun parseRawLogSamples(
        lines: List<String>,
        bumpThresholdMg: Double = 150.0,
    ): List<VibrationSample> {
        var inCalibration = false
        val results = mutableListOf<VibrationSample>()
        val pendingIndices = mutableListOf<Int>()
        var lastLabel = "idle"
        var firstSec: Double? = null

        for (line in lines) {
            val match = lineRegex.matchEntire(line.trim()) ?: continue
            val hms = match.groupValues[1]
            val frac = match.groupValues[2]
            val body = match.groupValues[3].trim()
            val sec = hmsToSeconds(hms, frac)

            if (body.startsWith("Calibrating ")) {
                inCalibration = true
                pendingIndices.clear()
                continue
            }
            if (body.startsWith("Saved ")) {
                inCalibration = false
                continue
            }
            if (body.startsWith("CLASS,")) {
                val parts = body.split(",").map { it.trim() }
                if (parts.size >= 2 && parts[1].equals("bump", ignoreCase = true)) {
                    // Drop the samples belonging to this bumped 3-second window
                    val removeSet = pendingIndices.toSet()
                    if (removeSet.isNotEmpty()) {
                        for (idx in pendingIndices.asReversed()) {
                            if (idx in results.indices) {
                                results.removeAt(idx)
                            }
                        }
                    }
                    pendingIndices.clear()
                    continue
                }
                if (parts.size >= 3) {
                    val normalized = normalizeClassifierLabel(parts[2])
                    lastLabel = normalized
                    for (idx in pendingIndices) {
                        if (idx in results.indices) {
                            results[idx] = results[idx].copy(label = normalized)
                        }
                    }
                    pendingIndices.clear()
                }
                continue
            }
            if (body.startsWith("Likely ")) {
                val rawLabel = body.substringBefore("(").removePrefix("Likely ").trim()
                val normalized = normalizeClassifierLabel(rawLabel)
                lastLabel = normalized
                for (idx in pendingIndices) {
                    if (idx in results.indices) {
                        results[idx] = results[idx].copy(label = normalized)
                    }
                }
                pendingIndices.clear()
                continue
            }
            if (inCalibration) continue
            if (body.startsWith("DATA,")) {
                val parts = body.split(",").map { it.trim() }
                if (parts.size < 6) continue
                val x = parts[1].toDoubleOrNull() ?: continue
                val y = parts[2].toDoubleOrNull() ?: continue
                val z = parts[3].toDoubleOrNull() ?: continue
                val total = parts[4].toDoubleOrNull() ?: continue
                if (total > bumpThresholdMg) continue
                val t0 = firstSec ?: sec.also { firstSec = it }
                val sample = VibrationSample(
                    t = ((sec - t0) * 100.0).toLong() / 100.0,
                    timestamp = hms,
                    x = x,
                    y = y,
                    z = z,
                    total = total,
                    label = lastLabel,
                )
                pendingIndices.add(results.size)
                results.add(sample)
            }
        }
        return results
    }

    fun normalizeClassifierLabel(raw: String): String {
        val lower = raw.trim().lowercase()
        return when {
            "wash" in lower -> "washing"
            "dry" in lower -> "drying"
            "idle" in lower -> "idle"
            "rinse" in lower -> "rinsing"
            "spin" in lower -> "spinning"
            else -> lower
        }
    }

    private fun hmsToSeconds(hms: String, frac: String): Double {
        val parts = hms.split(":")
        val h = parts[0].toInt()
        val m = parts[1].toInt()
        val s = parts[2].toInt()
        val sub = if (frac.isNotEmpty()) frac.toDouble() / Math.pow(10.0, frac.length.toDouble()) else 0.0
        return h * 3600.0 + m * 60.0 + s + sub
    }
}
