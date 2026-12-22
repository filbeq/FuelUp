package io.github.filbeq.fuelup.ui

import androidx.navigation3.runtime.NavKey

/*
 * Opening and leaving the tutorial replayed from Settings. Each step checks the
 * screen it starts from: a screen fading out still takes taps, so a double tap
 * would otherwise open the tutorial twice, or close Settings too.
 */

/** Opens the tutorial over Settings. */
fun MutableList<NavKey>.openTutorial() {
    if (lastOrNull() == SettingsRoute) add(TutorialRoute)
}

/** Closes the tutorial, back to the screen under it (Settings). */
fun MutableList<NavKey>.closeTutorial() {
    if (lastOrNull() == TutorialRoute) removeAt(lastIndex)
}

/** Leaves the tutorial, and Settings under it, for the map. False if the tutorial wasn't open. */
fun MutableList<NavKey>.leaveTutorialForMap(): Boolean {
    if (lastOrNull() != TutorialRoute) return false
    while (size > 1) removeAt(lastIndex)
    return true
}
