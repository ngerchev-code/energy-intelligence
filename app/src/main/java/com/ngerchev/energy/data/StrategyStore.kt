package com.ngerchev.energy.data

import android.content.Context
import com.ngerchev.energy.logic.Profile
import org.json.JSONArray
import org.json.JSONObject

/**
 * The owner's own data for the strategic modules: profile text and ticked plan tasks.
 * Stored only on the phone (the repository is public, so nothing personal goes into the code).
 */
class StrategyStore(context: Context) {
    private val prefs = context.getSharedPreferences("strategy", Context.MODE_PRIVATE)

    fun loadProfile(): Map<String, String> {
        val raw = prefs.getString("profile", null) ?: return Profile.defaults
        return runCatching {
            val o = JSONObject(raw)
            o.keys().asSequence().associateWith { o.optString(it) }
        }.getOrDefault(Profile.defaults)
    }

    fun saveProfile(values: Map<String, String>) {
        val o = JSONObject()
        values.forEach { (k, v) -> o.put(k, v) }
        prefs.edit().putString("profile", o.toString()).apply()
    }

    fun loadDone(): Set<String> {
        val raw = prefs.getString("plan_done", null) ?: return emptySet()
        return runCatching { JSONArray(raw).let { a -> (0 until a.length()).map { a.getString(it) }.toSet() } }
            .getOrDefault(emptySet())
    }

    fun saveDone(done: Set<String>) {
        prefs.edit().putString("plan_done", JSONArray(done.sorted()).toString()).apply()
    }
}
