package com.pastecamera.camera

// Turns the tilt sensor's reading into the rotation the camera needs, so a photo taken sideways comes out upright.

import android.view.OrientationEventListener
import android.view.Surface
import kotlin.math.abs

/** How far past an upright position the phone must turn before the rotation changes. More than 45, so it can't flicker. */
private const val SWITCH_DEGREES = 55

/**
 * The [Surface] rotation for a phone turned [degrees] clockwise, given the [current] one. A phone lying flat reads
 * as unknown and keeps the current rotation.
 */
internal fun captureRotation(current: Int, degrees: Int): Int {
    if (degrees == OrientationEventListener.ORIENTATION_UNKNOWN) return current
    val turned = degrees.mod(360)
    // Surface rotations count the other way round: the phone turned 90 clockwise is ROTATION_270.
    val held = when (current) {
        Surface.ROTATION_90 -> 270
        Surface.ROTATION_180 -> 180
        Surface.ROTATION_270 -> 90
        else -> 0
    }
    val away = abs(turned - held).let { minOf(it, 360 - it) }
    if (away < SWITCH_DEGREES) return current
    return when (turned) {
        in 45 until 135 -> Surface.ROTATION_270
        in 135 until 225 -> Surface.ROTATION_180
        in 225 until 315 -> Surface.ROTATION_90
        else -> Surface.ROTATION_0
    }
}
