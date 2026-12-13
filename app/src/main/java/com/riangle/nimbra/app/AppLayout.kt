package com.riangle.nimbra.app

/**
 * Which of the signed-in layouts a window gets, by its width in dp (iOS: AppLayout).
 *
 * - [Compact] (under 600): the phone's tabs ([MainTabs]), unchanged; also a foldable's
 *   cover screen and a narrow window in split screen.
 * - [Duo] (600 to 900): the list and the thread side by side ([com.riangle.nimbra.app.duo.DuoSplitView]),
 *   a foldable's open screen and a mid-width tablet window.
 * - [Regular] (900 and wider): the sidebar, the list and the thread
 *   ([com.riangle.nimbra.app.regular.RegularSplitView]), a tablet's full screen.
 *
 * By width alone, as Compose's window size classes are: an open foldable may be shorter
 * than it is wide and still have room for two columns.
 */
enum class AppLayout {
    Compact, Duo, Regular;

    companion object {
        /** Where the two-column layout starts. */
        const val DUO_WIDTH = 600f

        /** Where the sidebar, list and thread layout starts. */
        const val REGULAR_WIDTH = 900f

        fun of(widthDp: Float): AppLayout = when {
            widthDp < DUO_WIDTH -> Compact
            widthDp < REGULAR_WIDTH -> Duo
            else -> Regular
        }
    }
}
