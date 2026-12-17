// FB Auditor (FBAu) - Free Basic Auditor
// Copyright (C) 2026 Filippo Barco
// SPDX-License-Identifier: GPL-3.0-or-later
package it.fb.auditor.device

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import it.fb.auditor.data.GeoPoint

fun Location.toGeo() = GeoPoint(latitude, longitude, accuracy, time)

/** System LocationManager only (no Google Play Services): works offline, F-Droid friendly. */
class LocationHelper(private val ctx: Context) : LocationListener {
    private val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val handler = Handler(Looper.getMainLooper())
    private var running = false

    var latest: Location? = null
        private set

    fun hasPermission(): Boolean =
        ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ctx.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun start() {
        if (running || !hasPermission()) return
        for (p in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
            try {
                if (lm.isProviderEnabled(p)) lm.requestLocationUpdates(p, 5000L, 0f, this, Looper.getMainLooper())
            } catch (e: Exception) {
                // provider not available on this device: ignore
            }
        }
        running = true
    }

    fun stop() {
        try {
            lm.removeUpdates(this)
        } catch (e: Exception) {
        }
        running = false
    }

    /** Latest fix if not older than maxAgeMs. */
    fun fresh(maxAgeMs: Long): Location? =
        latest?.takeIf { System.currentTimeMillis() - it.time <= maxAgeMs }

    @SuppressLint("MissingPermission")
    fun lastKnown(): Location? {
        if (!hasPermission()) return null
        return listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
            .mapNotNull { p -> try { lm.getLastKnownLocation(p) } catch (e: Exception) { null } }
            .maxByOrNull { it.time }
    }

    /**
     * Waits up to timeoutMs for a fresh fix. Result: (location, fresh).
     * On timeout: last known location (fresh = false) or null if none.
     */
    fun acquire(timeoutMs: Long, onResult: (Location?, Boolean) -> Unit) {
        start()
        val t0 = SystemClock.elapsedRealtime()
        val poll = object : Runnable {
            override fun run() {
                val f = fresh(30_000)
                if (f != null) {
                    onResult(f, true)
                    return
                }
                if (SystemClock.elapsedRealtime() - t0 >= timeoutMs) {
                    onResult(lastKnown(), false)
                    return
                }
                handler.postDelayed(this, 500)
            }
        }
        handler.post(poll)
    }

    override fun onLocationChanged(location: Location) {
        val cur = latest
        // keep the newer fix; within 10 s prefer the more accurate one
        if (cur == null || location.time - cur.time > 10_000 || location.accuracy <= cur.accuracy) latest = location
    }

    // Required on Android 8-10, where these methods have no default implementation.
    @Deprecated("Deprecated in Android API")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) {}
}
