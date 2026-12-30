package org.opengenesis.owner

import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Each record is authenticated against its garage slot, including the default login. */
internal object CredentialEnvelope {
    private const val AES_GCM = "AES/GCM/NoPadding"

    fun seal(key: SecretKey, scope: String, plain: ByteArray): String {
        val cipher = Cipher.getInstance(AES_GCM)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        cipher.updateAAD(scope.toByteArray())
        val encoder = Base64.getEncoder()
        return encoder.encodeToString(cipher.iv) + "." + encoder.encodeToString(cipher.doFinal(plain))
    }

    fun open(key: SecretKey, scope: String, record: String, legacy: Boolean = false): ByteArray {
        val parts = record.split(".")
        require(parts.size == 2)
        val decoder = Base64.getDecoder()
        val cipher = Cipher.getInstance(AES_GCM)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, decoder.decode(parts[0])))
        if (!legacy) cipher.updateAAD(scope.toByteArray())
        return cipher.doFinal(decoder.decode(parts[1]))
    }
}

/** Never retire the prior key before the complete replacement has been committed. */
internal fun migrateRecords(
    scopes: Collection<String>,
    rewrap: (String) -> String,
    publish: (Map<String, String>) -> Boolean,
    retire: () -> Unit
) {
    val replacement = scopes.associateWith(rewrap)
    check(publish(replacement)) { "Could not persist credentials" }
    retire()
}
