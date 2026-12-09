package com.aion.vault.security.keymanagement

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/**
 * Chave local não exportável usada no desbloqueio biométrico.
 *
 * A chave só pode ser utilizada depois de autenticação biométrica e é invalidada quando o
 * cadastro biométrico muda. Ela nunca sai do Android Keystore e nunca é enviada ao Drive.
 */
class LocalKeyManager {

    companion object {
        /** Alias da chave no Android Keystore. */
        private const val KEY_ALIAS = "aion.vault.local.unlock"

        /** Provedor do Android Keystore. */
        private const val PROVIDER = "AndroidKeyStore"
    }

    /** Keystore do dispositivo. */
    private val keyStore: KeyStore = KeyStore.getInstance(PROVIDER).also { it.load(null) }

    /**
     * Garante que a chave exista e devolve a chave secreta.
     * Se a chave antiga foi invalidada por troca de biometria, ela é recriada — o pacote local
     * antigo deixa de funcionar e o usuário precisa usar senha mestra ou chave de recuperação.
     */
    fun getOrCreateKey(): SecretKey {
        if (keyStore.containsAlias(KEY_ALIAS)) {
            val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
            if (existing != null) return existing
            keyStore.deleteEntry(KEY_ALIAS)
        }

        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true)
            .build()

        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER).run {
            init(spec)
            generateKey()
        }
    }

    /** Cria um [Cipher] em modo cifragem, pronto para ser usado dentro de CryptoObject. */
    fun encryptCipher(): Cipher = Cipher.getInstance(
        "${KeyProperties.KEY_ALGORITHM_AES}/${KeyProperties.BLOCK_MODE_GCM}/${KeyProperties.ENCRYPTION_PADDING_NONE}"
    ).also { it.init(Cipher.ENCRYPT_MODE, getOrCreateKey()) }

    /**
     * Cria um [Cipher] em modo decifragem com o IV gravado no pacote local.
     * O cipher precisa do IV antes de entrar no CryptoObject, porque a autenticação
     * biométrica apenas autoriza o uso da chave — ela não reconstrói parâmetros.
     */
    fun decryptCipher(iv: ByteArray): Cipher = Cipher.getInstance(
        "${KeyProperties.KEY_ALGORITHM_AES}/${KeyProperties.BLOCK_MODE_GCM}/${KeyProperties.ENCRYPTION_PADDING_NONE}"
    ).also {
        it.init(
            Cipher.DECRYPT_MODE,
            getOrCreateKey(),
            javax.crypto.spec.GCMParameterSpec(128, iv)
        )
    }

    /** true quando existe uma chave local utilizável. */
    fun hasKey(): Boolean = keyStore.containsAlias(KEY_ALIAS)
}
