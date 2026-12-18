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

    // Material Design icons (Apache-2.0): keyboard, volume, power, link, copy

    /** Keyboard (opens the phone keyboard to type on the PC). */
    const val keyboard =
        "M20,5H4c-1.1,0 -1.99,0.9 -1.99,2L2,17c0,1.1 0.9,2 2,2h16c1.1,0 2,-0.9 2,-2V7c0,-1.1 -0.9,-2 -2,-2z" +
            "M11,8h2v2h-2z M11,11h2v2h-2z M8,8h2v2H8z M8,11h2v2H8z M5,11h2v2H5z M5,8h2v2H5z" +
            "M8,15h8v2H8z M14,11h2v2h-2z M14,8h2v2h-2z M17,11h2v2h-2z M17,8h2v2h-2z"

    /** Speaker with waves (volume up). */
    const val volumeUp =
        "M3,9v6h4l5,5V4L7,9H3z M16.5,12c0,-1.77 -1.02,-3.29 -2.5,-4.03v8.05c1.48,-0.73 2.5,-2.25 2.5,-4.02z" +
            "M14,3.23v2.06c2.89,0.86 5,3.54 5,6.71s-2.11,5.85 -5,6.71v2.06c4.01,-0.91 7,-4.49 7,-8.77s-2.99,-7.86 -7,-8.77z"

    /** Speaker with one wave (volume down). */
    const val volumeDown =
        "M18.5,12c0,-1.77 -1.02,-3.29 -2.5,-4.03v8.05c1.48,-0.73 2.5,-2.25 2.5,-4.02z M5,9v6h4l5,5V4L9,9H5z"

    /** Crossed-out speaker (mute). */
    const val volumeMute =
        "M16.5,12c0,-1.77 -1.02,-3.29 -2.5,-4.03v2.21l2.45,2.45c0.03,-0.2 0.05,-0.41 0.05,-0.63z" +
            "M19,12c0,0.94 -0.2,1.82 -0.54,2.64l1.51,1.51C20.63,14.91 21,13.5 21,12c0,-4.28 -2.99,-7.86 -7,-8.77v2.06c2.89,0.86 5,3.54 5,6.71z" +
            "M4.27,3L3,4.27 7.73,9H3v6h4l5,5v-6.73l4.25,4.25c-0.67,0.52 -1.42,0.93 -2.25,1.18v2.06c1.38,-0.31 2.63,-0.95 3.69,-1.81L19.73,21 21,19.73l-9,-9L4.27,3z" +
            "M12,4L9.91,6.09 12,8.18V4z"

    /** Power button (shut down / sleep). */
    const val power =
        "M13,3h-2v10h2V3z M17.83,5.17l-1.42,1.42C17.99,7.86 19,9.81 19,12c0,3.87 -3.13,7 -7,7s-7,-3.13 -7,-7" +
            "c0,-2.19 1.01,-4.14 2.58,-5.42L6.17,5.17C4.23,6.82 3,9.26 3,12c0,4.97 4.03,9 9,9s9,-4.03 9,-9c0,-2.74 -1.23,-5.18 -3.17,-6.83z"

    /** Chain link (web shortcuts opened on the PC). */
    const val link =
        "M3.9,12c0,-1.71 1.39,-3.1 3.1,-3.1h4V7H7c-2.76,0 -5,2.24 -5,5s2.24,5 5,5h4v-1.9H7c-1.71,0 -3.1,-1.39 -3.1,-3.1z" +
            "M8,13h8v-2H8v2z M17,7h-4v1.9h4c1.71,0 3.1,1.39 3.1,3.1s-1.39,3.1 -3.1,3.1h-4V17h4c2.76,0 5,-2.24 5,-5s-2.24,-5 -5,-5z"

    /** Two stacked sheets (copy the PC's selected text to the phone). */
    const val copy =
        "M16,1H4c-1.1,0 -2,0.9 -2,2v14h2V3h12V1z" +
            "M19,5H8c-1.1,0 -2,0.9 -2,2v14c0,1.1 0.9,2 2,2h11c1.1,0 2,-0.9 2,-2V7c0,-1.1 -0.9,-2 -2,-2z M19,21H8V7h11v14z"
}
