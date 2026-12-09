package com.aion.vault.security.encryption

import com.aion.vault.core.error.VaultError
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Resultado de uma cifragem AES-GCM: nonce e ciphertext (com tag anexada). */
data class EncryptedData(
    /** Nonce de 12 bytes usado nesta operação. */
    val nonce: ByteArray,
    /** Cifrotexto com a tag de autenticação de 128 bits no final. */
    val ciphertext: ByteArray
)

/**
 * Cifra simétrica autenticada do cofre.
 *
 * Regras:
 * - AES-256-GCM, tag de 128 bits e nonce de 12 bytes.
 * - Um nonce novo é gerado para cada operação; reutilizar nonce com a mesma chave é falha grave.
 * - AAD (Additional Authenticated Data) vincula o resultado à versão do formato e ao vaultId.
 */
object AesGcmCipher {

    /** Tamanho do nonce em bytes. */
    const val NONCE_LENGTH_BYTES = 12

    /** Tamanho da chave em bytes (AES-256). */
    const val KEY_LENGTH_BYTES = 32

    /** Tamanho da tag de autenticação em bits. */
    private const val TAG_LENGTH_BITS = 128

    /** Gerador criptográfico de nonce. */
    private val secureRandom = SecureRandom()

    /** Cifra [plaintext] com [key] e [aad]. */
    fun encrypt(plaintext: ByteArray, key: ByteArray, aad: ByteArray): EncryptedData {
        require(key.size == KEY_LENGTH_BYTES) { "A chave precisa ter 32 bytes." }
        val nonce = ByteArray(NONCE_LENGTH_BYTES).also { secureRandom.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(key, "AES"),
            GCMParameterSpec(TAG_LENGTH_BITS, nonce)
        )
        cipher.updateAAD(aad)
        return EncryptedData(nonce, cipher.doFinal(plaintext))
    }

    /**
     * Decifra [data] com [key] e [aad].
     *
     * @throws VaultError.IntegrityFailure se a tag não confere (conteúdo alterado, senha errada
     * ou nonce diferente).
     */
    fun decrypt(data: EncryptedData, key: ByteArray, aad: ByteArray): ByteArray = try {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(key, "AES"),
            GCMParameterSpec(TAG_LENGTH_BITS, data.nonce)
        )
        cipher.updateAAD(aad)
        cipher.doFinal(data.ciphertext)
    } catch (error: Exception) {
        throw VaultError.IntegrityFailure(error)
    }
}
