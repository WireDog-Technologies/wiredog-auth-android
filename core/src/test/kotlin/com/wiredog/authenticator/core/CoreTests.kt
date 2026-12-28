package com.wiredog.authenticator.core

import java.io.File
import java.util.Base64
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

private const val PASSWORD = "maple river lantern orbit copper meadow"

private fun fixture(name: String): ByteArray = CoreTests::class.java.getResourceAsStream("/$name")!!.use { it.readBytes() }

private fun entry(name: String, position: Double = 0.0, origin: String = newId(), now: Long = 1_800_000_000_000) =
    Entry(issuer = name, account = "sample@example.com", secret = Secret("made-up-$name".toByteArray()),
        position = position, modified = now, origin = origin)

private fun fastKey() = BackupFile.Key(PASSWORD, BackupFile.Kdf.fresh(1, 8 * 1024 * 1024))

private class Folder(val dir: File) : BackupDirectory {
    override fun names() = dir.list()?.toList() ?: emptyList()
    override fun read(name: String) = File(dir, name).readBytes()
    override fun write(name: String, data: ByteArray) = File(dir, name).writeBytes(data)
    override fun delete(name: String) {
        File(dir, name).delete()
    }

    override fun lastModified(name: String) = File(dir, name).lastModified()
}

/** Files made by a script that shares no code with the apps. Every platform must read them. */
class CoreTests {
    @get:Rule val temp = TemporaryFolder()

    @Test fun backupFile() {
        val records = BackupFile.read(fixture("backup-v1.wdauth"), PASSWORD)
        assertEquals(listOf("GitHub", "Credit union", "Café"), records.map { it.issuer })
        assertEquals(listOf(listOf("github.com", "example.com"), emptyList(), emptyList()), records.map { it.websites })
        assertEquals(8, records[1].digits)
        assertNotNull("unknown fields are kept", records[2].extra["aFieldFromTheFuture"])
    }

    @Test fun singleWebsiteBackup() {
        val records = BackupFile.read(fixture("backup-v1-single-website.wdauth"), PASSWORD)
        assertEquals(listOf(listOf("github.com"), emptyList(), emptyList()), records.map { it.websites })
        val written = canonicalJson(records[0].toJson()).toString(Charsets.UTF_8)
        assertTrue(written.contains(""""websites":["github.com"]"""))
        assertFalse(written.contains(""""website":"""))
    }

    @Test fun transferFixture() {
        val lines = fixture("transfer-v1.txt").toString(Charsets.UTF_8).split("\n").filter { it.isNotBlank() }
        val receiver = Transfer.Receiver(Transfer.Offer.parse(lines[0])!!)
        lines.drop(1).reversed().forEach { assertTrue(receiver.accept(it)) }
        assertTrue(receiver.isComplete)
        assertEquals(listOf(listOf("github.com", "example.com"), emptyList(), emptyList()), receiver.records().map { it.websites })
    }

    @Test fun ownTransferRoundTrip() {
        val records = (0 until 200).map { Entry(issuer = "Site $it", account = "sample@example.com", secret = Secret(Crypto.randomBytes(20))) }
        val offer = Transfer.Offer()
        val receiver = Transfer.Receiver(offer)
        Transfer.parts(records, offer).forEach { receiver.accept(it) }
        assertEquals(records, receiver.records())
        val wrong = Transfer.Receiver(Transfer.Offer())
        Transfer.parts(records, offer).forEach { wrong.accept(it) }
        assertThrows(CryptoFailure::class.java) { wrong.records() }
    }

    @Test fun googleTransfer() {
        val batch = GoogleMigration.parse(fixture("google-migration.txt").toString(Charsets.UTF_8))!!
        assertEquals(2, batch.size)
        val code = (batch.items.first() as Importer.Item.Code).entry
        assertEquals("GitHub", code.issuer)
        assertEquals("sample@example.com", code.account)
        assertArrayEquals("made-up-google-secret".toByteArray(), code.secret.bytes)
    }

    @Test fun otherApps() {
        val files = listOf(
            """{"services":[{"name":"GitHub","secret":"JBSWY3DPEHPK3PXP","otp":{"account":"a","digits":6,"period":30,"algorithm":"SHA1","tokenType":"TOTP"}}]}""",
            """{"version":1,"header":{},"db":{"entries":[{"type":"totp","name":"a","issuer":"GitHub","info":{"secret":"JBSWY3DPEHPK3PXP","algo":"SHA1","digits":6,"period":30}}]}}""",
            """{"encrypted":false,"items":[{"name":"GitHub","login":{"totp":"JBSWY3DPEHPK3PXP","username":"a"}}]}""",
            """{"version":1,"entries":[{"content":{"uri":"otpauth://totp/a?secret=JBSWY3DPEHPK3PXP&issuer=GitHub"}}]}""",
            "name,login_totp,login_username\n\"GitHub\",JBSWY3DPEHPK3PXP,a\n",
            "otpauth://totp/GitHub:a?secret=JBSWY3DPEHPK3PXP\n",
        )
        for (file in files) {
            val items = Importer.read(file.toByteArray())
            assertEquals(file, 1, items.size)
            assertEquals(file, "GitHub", (items[0] as Importer.Item.Code).entry.issuer)
        }
        val failure = assertThrows(Importer.Failure::class.java) {
            Importer.read("""{"servicesEncrypted":"x","services":[]}""".toByteArray())
        }
        assertEquals(Importer.Problem.ENCRYPTED, failure.problem)
    }

    @Test fun extremeNumbers() {
        val key = BackupFile.Key(PASSWORD, BackupFile.Kdf.fresh(1, 8192))
        val old = entry("Old").copy(revision = Long.MAX_VALUE, trashed = 0)
        val odd = entry("Odd").copy(kind = "hotp", counter = ULong.MAX_VALUE, digits = -1)
        val restored = Merge.add(BackupFile.read(BackupFile.write(listOf(old, odd), key), key), emptyList(), newId()).records
        assertEquals(2, restored.size)
        val expired = Merge.expireTrash(restored, newId())
        assertTrue(expired.first { it.id == old.id }.purged)
        assertEquals(Long.MAX_VALUE, expired.first { it.id == old.id }.revision)
        val counted = restored.first { it.id == odd.id }
        assertFalse(counted.isUsable)
        assertNull(counted.code(0))
        assertEquals(ULong.MAX_VALUE, counted.advanced().counter)
    }

    @Test fun largestCounterIsRefused() {
        val link = "otpauth://hotp/x?secret=JBSWY3DPEHPK3PXP&counter="
        assertThrows(OtpAuthUri.Failure::class.java) { OtpAuthUri.parse(link + "18446744073709551615") }
        assertEquals(ULong.MAX_VALUE, OtpAuthUri.parse(link + "18446744073709551614").advanced().counter)
        val account = byteArrayOf(0x0A, 2, 1, 2, 0x30, 1, 0x38) + ByteArray(9) { 0xFF.toByte() } + byteArrayOf(1)
        val message = byteArrayOf(0x0A, account.size.toByte()) + account
        val batch = GoogleMigration.parse("otpauth-migration://offline?data=" + Base64.getEncoder().encodeToString(message))!!
        assertEquals(Importer.Reason.UNSUPPORTED, (batch.items.first() as Importer.Item.Failed).reason)
    }

    /** Hostile input may be refused, but must never crash. */
    @Test fun garbage() {
        for (size in 0 until 300) {
            val data = Crypto.randomBytes(size)
            runCatching { Importer.read(data) }.onFailure { assertTrue(it is Importer.Failure) }
            runCatching { BackupFile.inspect(data) }.onFailure { assertTrue(it is BackupError) }
            GoogleMigration.parse("otpauth-migration://offline?data=" + Base64.getEncoder().encodeToString(data))
            runCatching { OtpAuthUri.parse("otpauth://totp/x?secret=" + String(data)) }
                .onFailure { assertTrue(it is OtpAuthUri.Failure) }
        }
        val deep = "{\"a\":".repeat(100_000).toByteArray()
        assertThrows(Importer.Failure::class.java) { Importer.read(deep) }
    }

    @Test fun rfc4226() {
        val secret = "12345678901234567890".toByteArray()
        listOf("755224", "287082", "359152", "969429", "338314", "254676", "287922", "162583", "399871", "520489")
            .forEachIndexed { counter, code -> assertEquals(code, Otp.hotp(secret, counter.toULong(), 6, OtpAlgorithm.SHA1)) }
    }

    @Test fun rfc6238() {
        val base = "1234567890"
        val secrets = mapOf(
            OtpAlgorithm.SHA1 to base.repeat(2), OtpAlgorithm.SHA256 to base.repeat(3) + "12",
            OtpAlgorithm.SHA512 to base.repeat(6) + "1234",
        )
        val vectors = listOf(
            listOf("59", "94287082", "46119246", "90693936"), listOf("1111111109", "07081804", "68084774", "25091201"),
            listOf("1111111111", "14050471", "67062674", "99943326"), listOf("1234567890", "89005924", "91819424", "93441116"),
            listOf("2000000000", "69279037", "90698825", "38618901"), listOf("20000000000", "65353130", "77737706", "47863826"),
        )
        for (vector in vectors) {
            OtpAlgorithm.entries.forEachIndexed { i, algorithm ->
                val e = Entry(issuer = "Test", secret = Secret(secrets.getValue(algorithm).toByteArray()), algorithm = algorithm.value, digits = 8)
                assertEquals(vector[i + 1], e.code(vector[0].toLong() * 1000))
            }
        }
    }

    @Test fun secondsLeftAndSplit() {
        assertEquals(30, Otp.secondsLeft(60_000, 30))
        assertEquals(1, Otp.secondsLeft(89_900, 30))
        assertEquals("482 915", Otp.split("482915"))
        assertEquals("1234 5678", Otp.split("12345678"))
    }

    @Test fun setupKeys() {
        val decoded = Base32.decode("jbsw y3dp-ehpk 3pxp") as Base32.Result.Ok
        assertArrayEquals(byteArrayOf(0x48, 0x65, 0x6C, 0x6C, 0x6F, 0x21, 0xDE.toByte(), 0xAD.toByte(), 0xBE.toByte(), 0xEF.toByte()), decoded.data)
        assertEquals(Base32.Result.BadCharacter('1', 4), Base32.decode("JBSW Y3DP EHPK 3PX1"))
        assertEquals(Base32.Result.Empty, Base32.decode("  "))
        val secret = Crypto.randomBytes(20)
        assertArrayEquals(secret, (Base32.decode(Base32.encode(secret)) as Base32.Result.Ok).data)
    }

    @Test fun linkRoundTrip() {
        val e = Entry(issuer = "Work email", account = "sample@work.example", secret = Secret("made-up".toByteArray()),
            algorithm = "SHA512", digits = 8, period = 60)
        val parsed = OtpAuthUri.parse(OtpAuthUri.string(e))
        assertEquals(e.issuer, parsed.issuer)
        assertEquals(e.account, parsed.account)
        assertEquals(e.codeIdentity, parsed.codeIdentity)
        assertEquals(7uL, OtpAuthUri.parse(OtpAuthUri.string(e.copy(kind = "hotp", counter = 7u))).counter)
    }

    @Test fun twoInstallsConverge() {
        val phone = newId()
        val tablet = newId()
        val start = 1_800_000_000_000
        val shared = listOf("A", "B", "C").mapIndexed { i, n -> entry(n, i + 1.0, phone) }
        val a = shared.toMutableList()
        val b = shared.toMutableList()
        a[0] = a[0].copy(issuer = "A renamed").touched(phone, start + 10_000)
        a[1] = a[1].copy(trashed = start).touched(phone, start + 11_000)
        a.add(entry("D", 4.0, phone))
        b[2] = b[2].copy(position = 0.5).touched(tablet, start + 12_000)
        b[1] = b[1].purged(tablet, start + 13_000).touched(tablet, start + 14_000)
        b.add(entry("E", 5.0, phone))
        val merged = Merge.sync(a, b)
        assertEquals(merged, Merge.sync(b, a))
        assertEquals(merged, Merge.sync(merged, a))
        assertEquals(5, merged.size)
        assertEquals(listOf("C", "A renamed", "D", "E"), merged.filter { it.isLive }.map { it.issuer })
        assertTrue("a deleted code must not come back", merged.first { it.id == shared[1].id }.purged)
    }

    @Test fun addingNeverChangesWhatIsHere() {
        val mine = entry("A", 1.0).copy(note = "mine")
        val theirs = mine.copy(note = "theirs", revision = 9)
        val result = Merge.add(listOf(theirs, entry("B", 2.0)), listOf(mine), newId())
        assertEquals(listOf("B"), result.added.map { it.issuer })
        assertEquals(1, result.alreadyHere.size)
        assertEquals(mine, result.records.first())
    }

    @Test fun addingBringsBackWhatWasDeleted() {
        val original = entry("A", 1.0)
        val trashed = original.copy(trashed = original.modified)
        val purged = original.purged(newId(), original.modified)
        for (gone in listOf(trashed, purged)) {
            val result = Merge.add(listOf(original), listOf(gone), newId())
            assertEquals(1, result.records.count { it.isLive })
            assertEquals(1, result.records.size)
            assertTrue(result.records[0].revision > gone.revision)
        }
    }

    @Test fun trashExpires() {
        val start = 1_800_000_000_000
        val old = entry("A", 1.0).copy(trashed = start)
        assertFalse(Merge.expireTrash(listOf(old), newId(), start + 29 * 86_400_000L)[0].purged)
        val after = Merge.expireTrash(listOf(old), newId(), start + 30 * 86_400_000L)[0]
        assertTrue(after.purged)
        assertTrue(after.secret.isEmpty())
    }

    @Test fun moveKeepsPinnedOnTop() {
        fun e(name: String, position: Double, pinned: Boolean = false) = entry(name, position).copy(pinned = pinned)
        val list = listOf(e("A", 5.0, true), e("B", 9.0, true), e("C", 1.0), e("D", 2.0), e("E", 3.0))
        fun drag(from: Int, to: Int): List<String> {
            var copy = list
            Merge.move(list, from, to)?.let { move -> copy = list.map { if (it.id == move.id) it.copy(position = move.position) else it } }
            return (copy.filter { it.pinned }.sortedWith(Merge.order) + copy.filter { !it.pinned }.sortedWith(Merge.order)).map { it.issuer }
        }
        assertEquals(listOf("A", "B", "E", "C", "D"), drag(4, 2))
        assertEquals(listOf("A", "B", "D", "E", "C"), drag(2, 5))
        assertEquals(listOf("A", "B", "D", "C", "E"), drag(2, 4))
        assertEquals(listOf("B", "A", "C", "D", "E"), drag(1, 0))
        assertEquals(listOf("A", "B", "E", "C", "D"), drag(4, 0))
        assertEquals(listOf("B", "A", "C", "D", "E"), drag(0, 5))
        assertNull(Merge.move(list, 2, 2))
        assertNull(Merge.move(list, 2, 3))
        assertNull(Merge.move(list, 4, 5))
        assertNull(Merge.move(list, 9, 0))
    }

    @Test fun vaultRoundTrip() {
        val keys = MemoryKeyStore()
        val store = VaultStore(temp.root, keys)
        store.load()
        store.save(listOf(entry("GitHub"), entry("Reddit")))
        val again = VaultStore(temp.root, keys)
        again.load()
        assertEquals(store.records, again.records)
    }

    @Test fun unreadableListIsNeverEmptyOrOverwritten() {
        val store = VaultStore(temp.root, MemoryKeyStore())
        store.load()
        store.save(listOf(entry("GitHub")))
        val before = store.file.readBytes()
        val lost = VaultStore(temp.root, MemoryKeyStore())
        assertEquals(VaultProblem.CANNOT_OPEN, assertThrows(VaultError::class.java) { lost.load() }.problem)
        assertThrows(VaultError::class.java) { lost.save(emptyList()) }
        assertArrayEquals(before, store.file.readBytes())
        lost.setAsideAndReset()
        assertEquals(1, temp.root.list()!!.size)
    }

    @Test fun eraseRemovesTheListButNotBackups() {
        val vault = temp.newFolder("vault")
        val backups = temp.newFolder("backups")
        val keys = MemoryKeyStore()
        val before = installId(keys)
        keys.write(KeyName.BACKUP, "made-up".toByteArray())
        val store = VaultStore(vault, keys)
        store.load()
        store.save(listOf(entry("GitHub")))
        store.setAsideAndReset()
        store.save(listOf(entry("Reddit")))
        val wrapping = keys.read(KeyName.VAULT_WRAPPING)!!
        val written = BackupFolder(Folder(backups), before).write(store.records, fastKey()) as BackupFolder.Outcome.Written
        val saved = File(backups, written.name).readBytes()
        store.erase()
        assertEquals(0, vault.list()!!.size)
        assertTrue(keys.items.isEmpty())
        assertArrayEquals(saved, File(backups, written.name).readBytes())
        assertEquals(listOf("Reddit"), BackupFile.read(saved, PASSWORD).map { it.issuer })
        assertNotEquals(before, installId(keys))
        store.save(listOf(entry("GitLab")))
        assertFalse(wrapping.contentEquals(keys.read(KeyName.VAULT_WRAPPING)))
    }

    @Test fun eraseCanBeRunAgain() {
        class StuckKeys : MemoryKeyStore() {
            var stuck = true
            override fun delete(name: String) {
                if (stuck) throw KeyStoreUnavailable()
                super.delete(name)
            }
        }
        val first = VaultStore(temp.root, MemoryKeyStore())
        first.load()
        first.save(listOf(entry("GitHub")))
        val keys = StuckKeys()
        installId(keys)
        val store = VaultStore(temp.root, keys)
        assertThrows(VaultError::class.java) { store.load() }
        assertThrows(KeyStoreUnavailable::class.java) { store.erase() }
        assertThrows(VaultError::class.java) { store.save(listOf(entry("GitLab"))) }
        keys.stuck = false
        store.erase()
        assertFalse(store.fileExists)
        assertTrue(keys.items.isEmpty())
        store.save(listOf(entry("GitLab")))
    }

    /** Nothing written by storage or backup holds a secret or a name in the clear. */
    @Test fun noPlaintextOnDisk() {
        val marker = "ZZ-CANARY-7731"
        val canary = Entry(issuer = marker, account = marker, note = marker, secret = Secret(marker.toByteArray()))
        val store = VaultStore(temp.root, MemoryKeyStore())
        store.load()
        store.save(listOf(canary))
        BackupFolder(Folder(temp.root), newId()).write(listOf(canary), fastKey())
        temp.root.walk().filter { it.isFile }.forEach {
            val text = it.readText()
            assertFalse(it.name, text.contains(marker))
            assertFalse(it.name, text.contains(Base64.getEncoder().encodeToString(marker.toByteArray())))
        }
    }

    @Test fun backupPassword() {
        val data = BackupFile.write(listOf(entry("GitHub")), fastKey())
        assertEquals(1, BackupFile.read(data, "  $PASSWORD ").size)
        assertEquals(BackupProblem.WRONG_PASSWORD, assertThrows(BackupError::class.java) { BackupFile.read(data, "maple river") }.problem)
        assertEquals(BackupProblem.DAMAGED, assertThrows(BackupError::class.java) { BackupFile.read("nonsense".toByteArray(), PASSWORD) }.problem)
        val key = fastKey()
        val restored = BackupFile.Key.deserialize(key.serialize())!!
        assertEquals(1, BackupFile.read(BackupFile.write(listOf(entry("GitHub")), key), restored).size)
    }

    @Test fun folderKeepsFiveAndRefusesEmpty() {
        val install = newId()
        val folder = BackupFolder(Folder(temp.root), install)
        val other = BackupFolder(Folder(temp.root), newId())
        val key = fastKey()
        val start = 1_800_000_000_000
        other.write(listOf(entry("Other device")), key, start)
        for (day in 0 until 7) folder.write(listOf(entry("GitHub")), key, start + day * 86_400_000L)
        assertEquals(5, folder.ownFiles().size)
        assertEquals(1, other.ownFiles().size)
        assertTrue(folder.write(emptyList(), key, start + 30 * 86_400_000L) is BackupFolder.Outcome.SkippedEmpty)
        assertEquals(5, folder.ownFiles().size)
    }

    @Test fun sitesAndWebsites() {
        assertEquals("github.com", SiteDirectory.shared.find("GitHub")!!.websites.first())
        assertNull(SiteDirectory.shared.find("Applebee's Grill That Does Not Exist"))
        assertEquals("example.com", Website.normalize("https://www.Example.com/login?x=1"))
        assertNull(Website.normalize("someone@example.com"))
        assertNull(Website.normalize("exаmple.com"))
        assertTrue(Website.covers("login.github.com", listOf("github.com")))
        assertFalse(Website.covers("github.com.example", listOf("github.com")))
        assertFalse(Website.covers("someone.wordpress.com", listOf("wordpress.com")))
    }

    @Test fun reviewGate() {
        var stored: String? = null
        val slot = object : TextSlot {
            override fun load() = stored
            override fun save(text: String?) {
                stored = text
            }
        }
        val day = 86_400_000L
        val start = 1_800_000_000_000
        val gate = ReviewGate(slot)
        repeat(9) { gate.noteUse(start + it * day) }
        assertFalse(gate.shouldAsk("1.0", start + 40 * day))
        gate.noteUse(start + 9 * day)
        assertTrue(ReviewGate(slot).shouldAsk("1.0", start + 40 * day))
        gate.noteAsked("1.0", start + 40 * day)
        assertFalse(gate.shouldAsk("1.0", start + 400 * day))
        assertFalse(gate.shouldAsk("1.1", start + 100 * day))
        assertTrue(gate.shouldAsk("1.1", start + 161 * day))
    }
}
