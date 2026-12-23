package dev.absolutelr.launcher.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState

/**
 * Something that is loaded for [id], and that belongs to it: when the same place on screen goes on to show another id, it
 * starts again from what [cached] has for the new one.
 *
 * produceState alone does not do that. Its keys restart the loading, but the value that was there stays, so a row that changed
 * app kept the icon of the one before. That is how the icons of the favourites ended up under other names after reordering.
 */
@Composable
internal fun <T : Any> loadedFor(id: Any, cached: () -> T?, load: suspend () -> T?): State<T?> =
    key(id) { produceState(cached()) { if (value == null) value = load() } }
