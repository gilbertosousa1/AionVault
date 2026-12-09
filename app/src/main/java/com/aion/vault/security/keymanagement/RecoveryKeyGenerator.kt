package com.aion.vault.security.keymanagement

import com.aion.vault.core.error.VaultError
import com.aion.vault.core.util.Base64Codec
import java.security.SecureRandom

/**
 * Geração e normalização da chave de recuperação.
 *
 * A chave é exibida uma única vez na criação do cofre. Ela não é enviada por e-mail, não é
 * derivada do e-mail do usuário e não depende de chave fixa no APK.
 */
object RecoveryKeyGenerator {

    /** Quantidade de bytes aleatórios. Gera 32 caracteres hexadecimais. */
    private const val KEY_BYTES = 16

    /** Gerador criptográfico. */
    private val secureRandom = SecureRandom()

    /** Gera uma nova chave e devolve a representação em hexadecimal. */
    fun generate(): String = Base64Codec.toHex(
        ByteArray(KEY_BYTES).also { secureRandom.nextBytes(it) }
    )

    /**
     * Converte a chave digitada pelo usuário em bytes.
     *
     * Espaços e hífens são ignorados para facilitar digitação manual.
     *
     * @throws VaultError.InvalidInput se o texto não for hexadecimal de 32 caracteres.
     */
    fun normalize(input: String): ByteArray {
        val cleaned = input.trim().lowercase().replace(Regex("[\\s-]"), "")
        if (cleaned.length != KEY_BYTES * 2 || cleaned.any { it !in '0'..'9' && it !in 'a'..'f' }) {
            throw VaultError.InvalidInput("Chave de recuperação inválida. Use os 32 caracteres mostrados na criação.")
        }
        return Base64Codec.fromHex(cleaned)
    }
}
