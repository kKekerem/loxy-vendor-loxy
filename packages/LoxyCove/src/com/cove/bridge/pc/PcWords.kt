package com.cove.bridge.pc

/**
 * What the phone and the computer say to each other inside the sealed link (item 289.4). The other half is CoveLink.cs of
 * Cove for Windows; numbers and texts are written as in [com.cove.bridge.near.NearWords].
 */
internal object PcWords {
    const val WHO = 1
    /** One message of the running link, JSON: {"type":…,"payload":…}. */
    const val TALK = 2
    /** Mouse and keyboard, see [HandWords]. */
    const val HAND = 3
    const val DATA = 4
    const val END = 5
    /** Ends the link, with the reason. */
    const val STOP = 6
    /** Computer: come in, or why not. */
    const val WELCOME = 7
    /** The user on this side said yes; also "the file is here, whole". */
    const val AGREE = 8
    const val PUT = 9
    const val GET = 10
    /** The screen, see PcScreen. */
    const val VIDEO = 11

    /** What a link is for. */
    const val FOR_TALK = 1
    const val FOR_PAIR = 2
    const val FOR_FILE = 3
    const val FOR_SCREEN = 4
}

/** Mouse and keyboard, one short frame per event: the first byte says what follows. Whole numbers, big end first. */
internal object HandWords {
    /** Side where the pointer comes in (1), how far down it, of 65535 (2), language tag, layout type (texts). */
    const val ENTER = 1
    const val LEAVE = 2
    /** x, y in pixels of the screen it moves on (2, 2). */
    const val MOVE = 3
    /** Button (1), down (1). */
    const val BUTTON = 4
    /** x, y; 120 is one notch of a wheel (2, 2). */
    const val WHEEL = 5
    /** Key (2), down (1): Android's code towards the phone, Windows' towards the computer. */
    const val KEY = 6
    /** Letters as they are (text). */
    const val TEXT = 7
    /** Phone: its screen, width, height, dots per inch (2, 2, 2) and whether it takes the mouse at all (1). */
    const val SCREEN = 8
    /** Phone: the mouse is here now (1), or it cannot be (0). */
    const val HERE = 9
    /** On the link of the screen. Down 0, move 1, up 2 (1); finger (1); x, y of 65535 of the display (2, 2). */
    const val TOUCH = 10
    /** x, y as above; how far, 120 is one notch (2, 2). */
    const val SCROLL = 11
    /** Back, home and so on (1), see PcTouch. */
    const val GO = 12
    /** The computer lost the thread and needs a whole picture. */
    const val FRESH = 13
    /** The window takes the keyboard (1); if so: language tag, layout type (texts). */
    const val TYPE = 14

    const val LEFT = 0
    const val RIGHT = 1
}
