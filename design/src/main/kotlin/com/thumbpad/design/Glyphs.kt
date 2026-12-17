package com.thumbpad.design

/**
 * App-specific icons as SVG path data on a 24×24 viewport, filled with the current content color.
 * Both apps turn them into `ImageVector`s (`ui/theme/Glyphs.kt`). Stock icons come from the
 * Material "core" icon set in each app.
 */
object Glyphs {
    /** Monitor on a stand. */
    const val computer =
        "M4,4h16a2,2 0 0 1 2,2v10a2,2 0 0 1 -2,2h-6v2h3v2H7v-2h3v-2H4a2,2 0 0 1 -2,-2V6a2,2 0 0 1 2,-2z" +
            "M4,6v10h16V6z"

    /** QR code: three finder squares and a few modules. */
    const val qrCode =
        "M3,3h8v8H3z M5,5v4h4V5z M13,3h8v8h-8z M15,5v4h4V5z M3,13h8v8H3z M5,15v4h4v-4z" +
            "M6,6h2v2H6z M16,6h2v2h-2z M6,16h2v2H6z" +
            "M13,13h3v3h-3z M16,16h2v2h-2z M18,13h3v3h-3z M13,18h3v3h-3z M18,18h3v3h-3z"

    /** Phone outline. */
    const val phone =
        "M8,2h8a2,2 0 0 1 2,2v16a2,2 0 0 1 -2,2H8a2,2 0 0 1 -2,-2V4a2,2 0 0 1 2,-2z" +
            "M8,4v16h8V4z M11,17h2v2h-2z"

    /** Touchpad: rounded rectangle with a split button row. */
    const val touchpad =
        "M5,3h14a3,3 0 0 1 3,3v12a3,3 0 0 1 -3,3H5a3,3 0 0 1 -3,-3V6a3,3 0 0 1 3,-3z" +
            "M4,6v8h16V6a1,1 0 0 0 -1,-1H5a1,1 0 0 0 -1,1z M4,16v2a1,1 0 0 0 1,1h6v-3z M13,16v3h6a1,1 0 0 0 1,-1v-2z"

    /** Padlock (secure connection). */
    const val lock =
        "M12,2a5,5 0 0 1 5,5v3h1a2,2 0 0 1 2,2v8a2,2 0 0 1 -2,2H6a2,2 0 0 1 -2,-2v-8a2,2 0 0 1 2,-2h1V7a5,5 0 0 1 5,-5z" +
            "M12,4a3,3 0 0 0 -3,3v3h6V7a3,3 0 0 0 -3,-3z"

    /** Download arrow into a tray (updates). */
    const val download = "M11,3h2v9.17l3.59,-3.58L18,10l-6,6 -6,-6 1.41,-1.41L11,12.17z M5,18h14v2H5z"
}
