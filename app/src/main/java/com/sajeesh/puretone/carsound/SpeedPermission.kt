package com.sajeesh.puretone.carsound

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager

object SpeedPermission {
    fun fine(c: Context) = c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    /** "Allow all the time", so Speed Sound can start in the car without opening PureTone. */
    fun always(c: Context) = c.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED
    fun granted(c: Context) = fine(c)
}
