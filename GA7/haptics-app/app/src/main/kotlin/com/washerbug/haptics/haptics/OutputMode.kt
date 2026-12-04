package com.washerbug.haptics.haptics

enum class OutputMode(val label: String, val description: String) {
    HAPTIC(
        label = "Haptic",
        description = "Amplitude-controlled waveform",
    ),
    BUZZER(
        label = "Buzzer",
        description = "On/off duty-cycle pulses",
    ),
}

enum class SpeedOption(val multiplier: Int, val label: String) {
    X1(1, "1x"),
    X2(2, "2x"),
    X5(5, "5x"),
    X10(10, "10x"),
}
