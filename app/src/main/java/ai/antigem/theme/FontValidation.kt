package ai.antigem.theme

import java.io.File

internal const val MAX_FONT_BYTES = 50L * 1024 * 1024

internal fun hasValidFontSize(length: Long): Boolean = length in 12L..MAX_FONT_BYTES

/** Checks standard TrueType / OpenType / TTC SFNT magic headers before invoking a platform decoder. */
internal fun hasValidFontHeader(bytes: ByteArray): Boolean {
    if (bytes.size < 4) return false
    val b0 = bytes[0].toInt() and 0xFF
    val b1 = bytes[1].toInt() and 0xFF
    val b2 = bytes[2].toInt() and 0xFF
    val b3 = bytes[3].toInt() and 0xFF
    return (b0 == 0x00 && b1 == 0x01 && b2 == 0x00 && b3 == 0x00) || // TrueType
        (b0 == 'O'.code && b1 == 'T'.code && b2 == 'T'.code && b3 == 'O'.code) || // OpenType CFF
        (b0 == 't'.code && b1 == 'r'.code && b2 == 'u'.code && b3 == 'e'.code) || // Apple TrueType
        (b0 == 't'.code && b1 == 't'.code && b2 == 'c'.code && b3 == 'f'.code) || // TrueType Collection
        (b0 == 't'.code && b1 == 'y'.code && b2 == 'p'.code && b3 == '1'.code)    // SFNT Type1
}

internal fun hasValidFontHeader(file: File): Boolean {
    val head = ByteArray(4)
    val n = runCatching { file.inputStream().use { it.read(head) } }.getOrDefault(0)
    return n >= 4 && hasValidFontHeader(head)
}
