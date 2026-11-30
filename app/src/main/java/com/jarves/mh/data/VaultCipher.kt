package com.jarves.mh.data

import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Cipher used by ApiKeyVault; key creation/ownership stays in AndroidKeyStore. */
object VaultCipher {
    data class Envelope(val iv: ByteArray,val ciphertext: ByteArray)
    fun encrypt(key: SecretKey,plaintext: String): Envelope {
        val cipher=Cipher.getInstance("AES/GCM/NoPadding"); cipher.init(Cipher.ENCRYPT_MODE,key)
        return Envelope(cipher.iv,cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8)))
    }
    fun decrypt(key: SecretKey,envelope: Envelope): String {
        val cipher=Cipher.getInstance("AES/GCM/NoPadding"); cipher.init(Cipher.DECRYPT_MODE,key,GCMParameterSpec(128,envelope.iv))
        return String(cipher.doFinal(envelope.ciphertext),Charsets.UTF_8)
    }
}
