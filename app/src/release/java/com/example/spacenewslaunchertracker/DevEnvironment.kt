package com.example.spacenewslaunchertracker

import android.content.Context
import android.content.Intent

/**
 * Release builds have no developer environment: no fixtures, no frozen clock. The debug
 * counterpart lives in `src/debug`.
 */
object DevEnvironment {
    @Suppress("UNUSED_PARAMETER")
    fun configure(context: Context, intent: Intent?) = Unit
}
