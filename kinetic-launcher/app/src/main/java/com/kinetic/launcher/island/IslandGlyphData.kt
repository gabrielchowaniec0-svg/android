package com.kinetic.launcher.island

/**
 * Outlines of the island's own filled glyphs, on a 24 x 24 grid unless it says otherwise.
 * Each part is "F:<path>" (filled) or "S<width>:<path>" (a line that wide with round ends);
 * paths only use M, L, C and Z with absolute coordinates, so they are easy to read back and
 * check. Nothing here touches Android, which keeps it testable.
 */
internal object IslandGlyphData {
    /** Degrees to turn [HANDSET] to stand it upright (answer, ongoing call). */
    const val HANDSET_UP = -135f

    /** The point to turn it about so it sits centred both lying down and upright. */
    const val HANDSET_PIVOT_X = 11.75f
    const val HANDSET_PIVOT_Y = 12.61f

    /** A phone handset lying down, as on the end-call button. Turned by HANDSET_UP it is the upright one. */
    val HANDSET = arrayOf(
        "F:M0.93 13.73C0.49 11.94 1.16 9.86 2.77 8.96C5.59 7.39 8.77 6.56 12 6.56C15.23 6.56 18.41 7.39 21.23 8.96C22.84 9.86 23.51 11.94 23.07 13.73L22.5 16C22.25 17.02 21.22 17.63 20.2 17.38L18.04 16.84C17.14 16.62 16.59 15.71 16.82 14.81L17.04 13.94C17.33 12.75 16.65 11.38 15.45 11.09C13.18 10.55 10.82 10.55 8.55 11.09C7.35 11.38 6.67 12.75 6.96 13.94L7.18 14.81C7.41 15.71 6.86 16.62 5.96 16.84L3.8 17.38C2.78 17.63 1.75 17.02 1.5 16L0.93 13.73Z",
    )

    /** Sound coming off a ringing handset: the near arc. */
    val RING_ARC_1 = arrayOf(
        "S1.7:M12.67 6.8C13.69 7.21 14.62 7.82 15.4 8.6C16.18 9.38 16.79 10.31 17.2 11.33",
    )

    /** The far arc. */
    val RING_ARC_2 = arrayOf(
        "S1.7:M13.28 3.08C15.06 3.66 16.69 4.66 18.01 5.99C19.34 7.31 20.34 8.94 20.92 10.72",
    )

    /** The padlock's body. Its shackle moves, so it is drawn live (see LockMotion). */
    val LOCK_BODY = arrayOf(
        "F:M4.6 13.8C4.6 12.03 6.03 10.6 7.8 10.6L16.2 10.6C17.97 10.6 19.4 12.03 19.4 13.8L19.4 18.4C19.4 20.17 17.97 21.6 16.2 21.6L7.8 21.6C6.03 21.6 4.6 20.17 4.6 18.4L4.6 13.8Z",
    )

    /** A bell and its clapper. */
    val BELL = arrayOf(
        "F:M12 3.2C15.5 3.2 17.6 6 17.6 9.7C17.6 12.7 18.5 14.2 19.7 15.4C20.5 16.2 20 17.5 18.9 17.5L5.1 17.5C4 17.5 3.5 16.2 4.3 15.4C5.5 14.2 6.4 12.7 6.4 9.7C6.4 6 8.5 3.2 12 3.2Z",
        "F:M9.3 19.3L14.7 19.3C14.7 20.8 13.5 21.9 12 21.9C10.5 21.9 9.3 20.8 9.3 19.3Z",
    )

    /** The line through a silenced bell or speaker. */
    val SLASH = arrayOf(
        "S1.9:M4.4 3.8L19.6 21.2",
    )

    /** What the slash cuts out of the glyph under it, so the line stays clear of it. */
    val SLASH_GAP = arrayOf(
        "F:M-1.09 0.63L22 27.07L25.09 24.37L2 -2.07Z",
    )

    /** A loudspeaker; the waves, and the cross for muted, sit to its right. */
    val SPEAKER = arrayOf(
        "F:M2.7 10.1C2.7 9.49 3.19 9 3.8 9L6 9C6.45 9 6.89 8.83 7.22 8.53L10.63 5.47C11.01 5.13 11.6 5.4 11.6 5.9L11.6 18.1C11.6 18.6 11.01 18.87 10.63 18.53L7.22 15.47C6.89 15.17 6.45 15 6 15L3.8 15C3.19 15 2.7 14.51 2.7 13.9L2.7 10.1Z",
    )

    val SPEAKER_WAVE_1 = arrayOf(
        "S1.9:M14.69 8.4C15.54 9.41 16 10.68 16 12C16 13.32 15.54 14.59 14.69 15.6",
    )

    val SPEAKER_WAVE_2 = arrayOf(
        "S1.9:M17.16 5.47C18.85 7.22 19.8 9.56 19.8 12C19.8 14.44 18.85 16.78 17.16 18.53",
    )

    val SPEAKER_CROSS = arrayOf(
        "S1.9:M15.5 9.2L21.1 14.8",
        "S1.9:M21.1 9.2L15.5 14.8",
    )

    /** Over-ear headphones. */
    val HEADPHONES = arrayOf(
        "S2.1:M3.85 16L3.85 12.9C3.85 10.74 4.71 8.67 6.24 7.14C7.77 5.61 9.84 4.75 12 4.75C14.16 4.75 16.23 5.61 17.76 7.14C19.29 8.67 20.15 10.74 20.15 12.9L20.15 16",
        "F:M2.5 14.8C2.5 13.58 3.48 12.6 4.7 12.6L5.2 12.6C6.42 12.6 7.4 13.58 7.4 14.8L7.4 18.8C7.4 20.02 6.42 21 5.2 21L4.7 21C3.48 21 2.5 20.02 2.5 18.8L2.5 14.8Z",
        "F:M16.6 14.8C16.6 13.58 17.58 12.6 18.8 12.6L19.3 12.6C20.52 12.6 21.5 13.58 21.5 14.8L21.5 18.8C21.5 20.02 20.52 21 19.3 21L18.8 21C17.58 21 16.6 20.02 16.6 18.8L16.6 14.8Z",
    )

    /** Play, with soft corners. */
    val PLAY = arrayOf(
        "F:M4.4 3.3C4.4 2.15 5.65 1.44 6.63 2.03L20.82 10.47C21.98 11.16 21.98 12.84 20.82 13.53L6.63 21.97C5.65 22.56 4.4 21.85 4.4 20.7L4.4 3.3Z",
    )

    /** Skip forward, on a 26 x 18 grid (turned round for back). */
    val SKIP = arrayOf(
        "F:M0.9 2.7C0.9 1.93 1.76 1.48 2.39 1.91L11.24 7.88C12.04 8.42 12.04 9.58 11.24 10.12L2.39 16.09C1.76 16.52 0.9 16.07 0.9 15.3L0.9 2.7Z",
        "F:M13.1 2.7C13.1 1.93 13.96 1.48 14.59 1.91L23.44 7.88C24.24 8.42 24.24 9.58 23.44 10.12L14.59 16.09C13.96 16.52 13.1 16.07 13.1 15.3L13.1 2.7Z",
    )
}
