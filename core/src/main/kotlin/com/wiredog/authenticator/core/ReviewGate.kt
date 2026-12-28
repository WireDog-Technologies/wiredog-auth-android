package com.wiredog.authenticator.core

import java.time.Instant
import java.time.ZoneId
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Where [ReviewGate] keeps its few dates. */
interface TextSlot {
    fun load(): String?
    fun save(text: String?)
}

/**
 * Decides when the app may ask for a store rating. It keeps only a few dates, on this device. Nothing is sent
 * anywhere, and nothing says which codes were used. The system also limits how often its own prompt shows.
 */
class ReviewGate(private val slot: TextSlot) {
    internal data class State(
        val firstUse: Long? = null,
        /** The latest days the app was used, such as "2026-12-26". */
        val days: List<String> = emptyList(),
        /** The last time a save failed. */
        val lastProblem: Long? = null,
        val askedVersion: String? = null,
        val lastAsked: Long? = null,
    )

    internal var state: State = load()
        private set

    private fun load(): State {
        val json = slot.load()?.let { parseJson(it.toByteArray()).obj } ?: return State()
        return State(
            json["firstUse"].long, json["days"].arr?.mapNotNull { it.str } ?: emptyList(), json["lastProblem"].long,
            json["askedVersion"].str, json["lastAsked"].long,
        )
    }

    private fun update(new: State) {
        if (new == state) return
        state = new
        val map = linkedMapOf<String, kotlinx.serialization.json.JsonElement>(
            "days" to JsonArray(new.days.map { JsonPrimitive(it) }),
        )
        new.firstUse?.let { map["firstUse"] = JsonPrimitive(it) }
        new.lastProblem?.let { map["lastProblem"] = JsonPrimitive(it) }
        new.askedVersion?.let { map["askedVersion"] = JsonPrimitive(it) }
        new.lastAsked?.let { map["lastAsked"] = JsonPrimitive(it) }
        slot.save(canonicalJson(JsonObject(map)).toString(Charsets.UTF_8))
    }

    /** The person opened their codes. Copying isn't counted: many people read a code and type it elsewhere. */
    fun noteUse(now: Long = System.currentTimeMillis()) {
        val day = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate().toString()
        update(
            state.copy(
                firstUse = state.firstUse ?: now,
                days = if (day in state.days) state.days else (state.days + day).takeLast(MIN_DAYS),
            ),
        )
    }

    fun noteProblem(now: Long = System.currentTimeMillis()) = update(state.copy(lastProblem = now))

    fun noteAsked(version: String, now: Long = System.currentTimeMillis()) =
        update(state.copy(askedVersion = version, lastAsked = now))

    /**
     * True after a month and ten separate days of use, if nothing went wrong in the last day, and not twice for one
     * version or within four months.
     */
    fun shouldAsk(version: String, now: Long = System.currentTimeMillis()): Boolean {
        fun passed(time: Long, since: Long?) = since == null || now - since >= time
        return state.firstUse != null && passed(MIN_AGE, state.firstUse) && state.days.size >= MIN_DAYS &&
            state.askedVersion != version && passed(CALM_AFTER_PROBLEM, state.lastProblem) &&
            passed(MIN_BETWEEN_ASKS, state.lastAsked)
    }

    fun reset() {
        state = State()
        slot.save(null)
    }

    internal companion object {
        const val DAY = 86_400_000L
        const val MIN_AGE = 30 * DAY
        /** Also how many are kept. */
        const val MIN_DAYS = 10
        const val CALM_AFTER_PROBLEM = DAY
        const val MIN_BETWEEN_ASKS = 120 * DAY
    }
}
