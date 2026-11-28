package com.outbox.factcheck.data

import android.content.Context
import com.outbox.factcheck.analysis.Sensitivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class Prefs(
    val folders: List<String> = emptyList(),
    val sensitivity: Sensitivity = Sensitivity.PARANOID,
    val deepVideo: Boolean = true,
    val autoMove: Boolean = true,
    val notifyEach: Boolean = true,
    val chargingOnly: Boolean = false,
    val nightly: Boolean = false,
    val onboarded: Boolean = false
)

class Settings(context: Context) {
    private val sp = context.getSharedPreferences("factcheck", Context.MODE_PRIVATE)
    private val _prefs = MutableStateFlow(read())
    val prefs: StateFlow<Prefs> = _prefs.asStateFlow()

    private fun read() = Prefs(
        folders = sp.getStringSet("folders", emptySet())!!.toList().sorted(),
        sensitivity = runCatching { Sensitivity.valueOf(sp.getString("sensitivity", null)!!) }.getOrDefault(Sensitivity.PARANOID),
        deepVideo = sp.getBoolean("deepVideo", true),
        autoMove = sp.getBoolean("autoMove", true),
        notifyEach = sp.getBoolean("notifyEach", true),
        chargingOnly = sp.getBoolean("chargingOnly", false),
        nightly = sp.getBoolean("nightly", false),
        onboarded = sp.getBoolean("onboarded", false)
    )

    fun edit(change: (Prefs) -> Prefs) {
        val n = change(_prefs.value)
        sp.edit()
            .putStringSet("folders", n.folders.toSet())
            .putString("sensitivity", n.sensitivity.name)
            .putBoolean("deepVideo", n.deepVideo)
            .putBoolean("autoMove", n.autoMove)
            .putBoolean("notifyEach", n.notifyEach)
            .putBoolean("chargingOnly", n.chargingOnly)
            .putBoolean("nightly", n.nightly)
            .putBoolean("onboarded", n.onboarded)
            .apply()
        _prefs.value = n
    }
}
