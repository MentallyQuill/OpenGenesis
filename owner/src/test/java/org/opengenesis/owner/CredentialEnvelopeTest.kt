package org.opengenesis.owner

import java.util.Base64
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import org.junit.Assert.*
import org.junit.Test

class CredentialEnvelopeTest {
    private fun key() = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val data = "synthetic credential".toByteArray()

    @Test fun credentialsAreBoundToTheirVehicleAndKey() {
        val key = key()
        val saved = CredentialEnvelope.seal(key, "car1", data)
        assertNotEquals(saved, CredentialEnvelope.seal(key, "car1", data))
        assertArrayEquals(data, CredentialEnvelope.open(key, "car1", saved))
        assertThrows(AEADBadTagException::class.java) { CredentialEnvelope.open(key, "car2", saved) }
        assertThrows(AEADBadTagException::class.java) { CredentialEnvelope.open(key(), "car1", saved) }
        assertThrows(IllegalArgumentException::class.java) { CredentialEnvelope.open(key, "car1", "broken") }
    }

    @Test fun legacyMigrationAndKeyRotationPreserveAllScopes() {
        val legacy = key()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, legacy) }
        val b64 = Base64.getEncoder()
        val old = b64.encodeToString(cipher.iv) + "." + b64.encodeToString(cipher.doFinal(data))
        var current = mapOf("" to old, "car1" to old, "car2" to old)
        var prior = legacy
        for (next in listOf(key(), key(), key())) {
            var retired = false
            migrateRecords(current.keys, { id ->
                CredentialEnvelope.seal(next, id, CredentialEnvelope.open(prior, id, current.getValue(id), prior === legacy))
            }, { current = it; true }, {
                current.forEach { (id, value) -> assertArrayEquals(data, CredentialEnvelope.open(next, id, value)) }
                retired = true
            })
            assertTrue(retired)
            assertEquals(3, current.size)
            prior = next
        }
    }

    @Test fun failedMigrationKeepsTheOriginalKeyAndNeverPublishesPartialRecords() {
        var retired = false
        var writes = 0
        for (failRead in listOf(true, false)) {
            assertThrows(IllegalStateException::class.java) {
                migrateRecords(listOf("", "car"), {
                    if (failRead && it == "car") error("authentication expired")
                    "encrypted"
                }, { writes++; false }, { retired = true })
            }
            assertFalse(retired)
            assertEquals(if (failRead) 0 else 1, writes)
        }
    }
}
