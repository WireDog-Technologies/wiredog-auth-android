package com.wiredog.authenticator.core

import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonNull

/** Reads other apps' export files and plain `otpauth` text. Files are treated as hostile. */
object Importer {
    enum class Reason { BAD_KEY, UNSUPPORTED, NOT_A_CODE }

    sealed interface Item {
        data class Code(val entry: Entry) : Item
        data class Failed(val name: String, val reason: Reason) : Item
    }

    enum class Problem {
        /** The other app protected the file with a password. It has to be exported without one. */
        ENCRYPTED,
        NOTHING_FOUND,
        TOO_BIG,
    }

    class Failure(val problem: Problem) : Exception(problem.name)

    const val MAX_BYTES = 5_000_000
    const val MAX_ITEMS = 2000

    fun read(data: ByteArray, now: Long = System.currentTimeMillis()): List<Item> {
        if (data.size > MAX_BYTES) throw Failure(Problem.TOO_BIG)
        var items = emptyList<Item>()
        val json = parseJson(data) as? JsonObject
        if (json != null) {
            items = read(json, now)
        } else {
            val text = utf8(data)
            if (text != null) {
                items = if (text.startsWith("folder,") || text.startsWith("name,") || "login_totp" in text) {
                    csv(text, now)
                } else {
                    lines(text, now)
                }
            }
        }
        if (items.isEmpty()) throw Failure(Problem.NOTHING_FOUND)
        if (items.size > MAX_ITEMS) throw Failure(Problem.TOO_BIG)
        return items
    }

    private fun utf8(data: ByteArray): String? = try {
        Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(data)).toString().removePrefix("\uFEFF")
    } catch (_: java.nio.charset.CharacterCodingException) {
        null
    }

    /** One `otpauth` link per line, or Google's transfer link. Other lines are ignored. */
    fun lines(text: String, now: Long = System.currentTimeMillis()): List<Item> {
        val items = mutableListOf<Item>()
        for (raw in text.split('\n', '\r')) {
            val line = raw.trim()
            if (line.startsWith("otpauth-migration://")) {
                items += GoogleMigration.parse(line, now)?.items ?: listOf(Item.Failed("", Reason.NOT_A_CODE))
            } else if (line.startsWith("otpauth://") || line.startsWith("steam://")) {
                items += link(line, "", now)
            }
            if (items.size > MAX_ITEMS) break
        }
        return items
    }

    private fun link(text: String, name: String, now: Long): Item = try {
        Item.Code(OtpAuthUri.parse(text, now))
    } catch (failure: OtpAuthUri.Failure) {
        val label = name.ifEmpty { Link.parse(text)?.path?.removePrefix("/") ?: "" }
        val reason = when (failure.problem) {
            OtpAuthUri.Problem.BAD_KEY -> Reason.BAD_KEY
            OtpAuthUri.Problem.UNSUPPORTED -> Reason.UNSUPPORTED
            else -> if (text.startsWith("steam://")) Reason.UNSUPPORTED else Reason.NOT_A_CODE
        }
        Item.Failed(label, reason)
    }

    private fun made(
        issuer: String, account: String, key: String, kind: String, algorithm: String, digits: Int?, period: Int?,
        counter: Long?, note: String, now: Long,
    ): Item {
        val name = issuer.ifEmpty { account }
        val secret = (Base32.decode(key) as? Base32.Result.Ok)?.data ?: return Item.Failed(name, Reason.BAD_KEY)
        val madeKind = OtpKind.from(kind.ifEmpty { "totp" }.lowercase())
        val madeAlgorithm = OtpAlgorithm.from(algorithm.ifEmpty { "SHA1" }.uppercase())
        if (madeKind == null || madeAlgorithm == null || (digits ?: 6) !in Otp.DIGITS || (period ?: 30) !in Otp.PERIODS) {
            return Item.Failed(name, Reason.UNSUPPORTED)
        }
        return Item.Code(
            Entry(
                issuer = OtpAuthUri.clip(issuer), account = OtpAuthUri.clip(account), note = note.take(1000),
                secret = Secret(secret), kind = madeKind.value, algorithm = madeAlgorithm.value, digits = digits ?: 6,
                period = period ?: 30, counter = maxOf(0L, counter ?: 0L).toULong(), modified = now,
            ),
        )
    }

    private fun read(json: JsonObject, now: Long): List<Item> {
        fun JsonElement?.text() = str ?: ""
        val empty = JsonObject(emptyMap())
        // 2FAS
        val services = json["services"].arr
        if (json["servicesEncrypted"] != null && json["servicesEncrypted"] !is JsonNull && services.isNullOrEmpty()) {
            throw Failure(Problem.ENCRYPTED)
        }
        if (services != null && services.all { it is JsonObject }) {
            return services.take(MAX_ITEMS + 1).map { element ->
                val service = element.obj!!
                val otp = service["otp"].obj ?: empty
                val name = service["name"].text()
                made(
                    otp["issuer"].str ?: name, otp["account"].str ?: otp["label"].text(), service["secret"].text(),
                    otp["tokenType"].text(), otp["algorithm"].text(), otp["digits"].int, otp["period"].int,
                    otp["counter"].long, "", now,
                )
            }
        }
        // Aegis: the database is an object when unprotected and a string when encrypted.
        if (json["header"] != null && json["db"].str != null) throw Failure(Problem.ENCRYPTED)
        val entries = json["db"].obj?.get("entries").arr
        if (entries != null && entries.all { it is JsonObject }) {
            return entries.take(MAX_ITEMS + 1).map { element ->
                val entry = element.obj!!
                val info = entry["info"].obj ?: empty
                made(
                    entry["issuer"].text(), entry["name"].text(), info["secret"].text(), entry["type"].text(),
                    info["algo"].text(), info["digits"].int, info["period"].int, info["counter"].long,
                    entry["note"].text(), now,
                )
            }
        }
        // Bitwarden
        if (json["encrypted"].bool == true) throw Failure(Problem.ENCRYPTED)
        val list = json["items"].arr
        if (list != null && list.all { it is JsonObject }) {
            return list.take(MAX_ITEMS + 1).mapNotNull { element ->
                val item = element.obj!!
                val login = item["login"].obj ?: empty
                val totp = login["totp"].text()
                if (totp.isEmpty()) null
                else bitwarden(totp, item["name"].text(), login["username"].text(), item["notes"].text(), now)
            }
        }
        // Proton, and anything else that keeps otpauth links inside its JSON.
        val found = mutableListOf<Item>()
        fun walk(value: JsonElement, depth: Int) {
            if (depth >= 12 || found.size > MAX_ITEMS) return
            val text = value.str
            if (text != null) {
                if (text.startsWith("otpauth://") || text.startsWith("steam://")) found += link(text, "", now)
            } else if (value.arr != null) {
                value.arr!!.forEach { walk(it, depth + 1) }
            } else if (value.obj != null) {
                value.obj!!.keys.sorted().forEach { walk(value.obj!!.getValue(it), depth + 1) }
            }
        }
        walk(json, 0)
        return found
    }

    private fun bitwarden(totp: String, name: String, account: String, note: String, now: Long): Item {
        if (totp.startsWith("otpauth://") || totp.startsWith("steam://")) {
            val item = link(totp, name, now)
            if (item !is Item.Code) return item
            val entry = item.entry
            return Item.Code(entry.copy(issuer = entry.issuer.ifEmpty { name }, account = entry.account.ifEmpty { account }))
        }
        return made(name, account, totp, "totp", "", null, null, null, note, now)
    }

    private fun csv(text: String, now: Long): List<Item> {
        val rows = mutableListOf(mutableListOf<String>())
        val field = StringBuilder()
        var quoted = false
        var i = 0
        fun endField() {
            rows.last().add(field.toString())
            field.clear()
        }
        while (i < text.length && rows.size <= MAX_ITEMS + 2) {
            val c = text[i]
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') {
                        field.append('"')
                        i++
                    } else quoted = false
                } else field.append(c)
            } else if (c == '"') quoted = true
            else if (c == ',') endField()
            else if (c == '\n' || c == '\r') {
                endField()
                rows.add(mutableListOf())
                if (c == '\r' && i + 1 < text.length && text[i + 1] == '\n') i++
            } else field.append(c)
            i++
        }
        endField()
        val header = rows.first()
        val totpColumn = header.indexOf("login_totp")
        if (totpColumn < 0) return emptyList()
        val nameColumn = header.indexOf("name")
        val userColumn = header.indexOf("login_username")
        return rows.drop(1).take(MAX_ITEMS + 1).mapNotNull { row ->
            fun cell(i: Int) = row.getOrNull(i) ?: ""
            val totp = cell(totpColumn)
            if (totp.isEmpty()) null else bitwarden(totp, cell(nameColumn), cell(userColumn), "", now)
        }
    }

    /** The plain export: one link per line, which other apps can read. */
    fun plainExport(records: List<Entry>): ByteArray =
        records.filter { it.isLive }.sortedWith(Merge.order).joinToString("") { OtpAuthUri.string(it) + "\n" }
            .toByteArray(Charsets.UTF_8)
}
