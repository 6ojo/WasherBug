package com.washerbug.haptics.data

import android.content.Context

interface TraceRepository {
    fun getTrace(type: MachineType): VibrationTrace
}

class AssetTraceRepository(private val context: Context) : TraceRepository {
    private val cache = mutableMapOf<MachineType, VibrationTrace>()

    override fun getTrace(type: MachineType): VibrationTrace {
        return cache.getOrPut(type) {
            val raw = context.assets.open(type.traceAssetPath).bufferedReader().use { it.readText() }
            TraceParser.parseJson(raw)
        }
    }
}
