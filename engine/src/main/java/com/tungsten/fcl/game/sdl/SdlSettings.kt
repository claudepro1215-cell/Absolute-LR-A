package com.tungsten.fcl.game.sdl

import kotlinx.coroutines.flow.MutableStateFlow

/** Whether the keyboard opens by itself when the game asks for text. */
object SdlSettings {
    val sdlAutoShowIme = MutableStateFlow(true)
}
