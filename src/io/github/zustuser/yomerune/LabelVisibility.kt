package io.github.zustuser.yomerune

/** When the service's own windows may be on screen (docs/PLAN.md 4.6.3). Android-free. */
object LabelVisibility {
    /** The overlay button, the 말풍선 패널 layer and the selection frame: only over LINE, and never while the word list is open. */
    @JvmStatic
    fun overlayVisible(chatActive: Boolean, wordListOpen: Boolean): Boolean = chatActive && !wordListOpen

    /** The 말풍선 패널 (furigana under each bubble) additionally needs the furigana switch on. */
    @JvmStatic
    fun labelsVisible(chatActive: Boolean, labelsOn: Boolean, wordListOpen: Boolean): Boolean = overlayVisible(chatActive, wordListOpen) && labelsOn

    /** Scanning the screen is only useful when something that needs it is visible. */
    @JvmStatic
    fun needsScan(chatActive: Boolean, labelsOn: Boolean, panelOpen: Boolean, wordListOpen: Boolean): Boolean =
        overlayVisible(chatActive, wordListOpen) && (labelsOn || panelOpen)
}
