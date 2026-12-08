import Foundation
// Виртуальные часы стенда (Linux и macOS): при сборке в коде приложения и стенда «Date()» заменяется на vnow().
// Раньше часы подменялись на уровне libc (vclock.c) — это работало только на Linux.
var vclockNow: Double = 1797000000.0   // секунды Unix
func vclockSet(_ t: Double) { vclockNow = t }
func vnow() -> Date { Date(timeIntervalSince1970: vclockNow) }
