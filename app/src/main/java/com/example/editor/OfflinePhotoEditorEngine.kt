enum class PhotoFilterPreset(
    val label: String,
    val previewColorHex: Long
) {
    NONE("Oryginał", 0xFF64748B),
    VIVID("Żywy", 0xFF2563EB),
    WARM("Złoty", 0xFFF59E0B),
    COOL("Chłodny", 0xFF06B6D4),
    CINEMA("Kino", 0xFF0D9488),
    MATTE("Mat", 0xFF8B5CF6),
    BW("Mono", 0xFF52525B),
    NOIR("Noir", 0xFF18181B),
    SEPIA("Sepia", 0xFF92400E),
    VINTAGE("Retro", 0xFFD97706)
}

enum class CropAspectRatio(val label: String) {
    FREE("Dowolne"),
    ORIGINAL("Oryginał"),
    SQUARE_1_1("1:1"),
    RATIO_4_3("4:3"),
    RATIO_3_2("3:2"),
    RATIO_16_9("16:9"),
    RATIO_9_16("9:16");

    fun targetRatio(originalAspect: Float): Float? = when (this) {
        FREE -> null
        ORIGINAL -> originalAspect.coerceIn(0.2f, 5f)
        SQUARE_1_1 -> 1f
        RATIO_4_3 -> 4f / 3f
        RATIO_3_2 -> 3f / 2f
        RATIO_16_9 -> 16f / 9f
        RATIO_9_16 -> 9f / 16f
    }
}

enum class AdjustTool(
    val label: String,
    val minValue: Float,
    val maxValue: Float,
    val defaultValue: Float = 0f,
    val isBipolar: Boolean = true
) {
    EXPOSURE("Ekspozycja", -1f, 1f, 0f, true),
    CONTRAST("Kontrast", -1f, 1f, 0f, true),
    HIGHLIGHTS("Światła", -1f, 1f, 0f, true),
    SHADOWS("Cienie", -1f, 1f, 0f, true),
    BRIGHTNESS("Jasność", -1f, 1f, 0f, true),
    BLACK_POINT("Czerń", 0f, 1f, 0f, false),
    SATURATION("Nasycenie", -1f, 1f, 0f, true),
    VIBRANCE("Jaskrawość", -1f, 1f, 0f, true),
    WARMTH("Temperatura", -1f, 1f, 0f, true),
    TINT("Odcień", -1f, 1f, 0f, true),
    SHARPEN("Ostrość", 0f, 1f, 0f, false),
    VIGNETTE("Winieta", 0f, 1f, 0f, false)
}
