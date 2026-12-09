package com.aion.vault.core.util

import java.util.Base64

/**
 * Conversões usadas pelo envelope criptográfico.
 *
 * Todo material binário (salt, nonce, chave encapsulada, ciphertext) é gravado em Base64
 * dentro do JSON. A codificação é a padrão com preenchimento, sem quebras de linha.
 */
object Base64Codec {

    /** Codifica [bytes] em uma String Base64 sem quebras de linha. */
    fun encode(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

    /**
     * Decodifica uma String Base64.
     *
     * @throws IllegalArgumentException se o texto não for Base64 válido.
     */
    fun decode(value: String): ByteArray = Base64.getDecoder().decode(value)

    /** Converte bytes em hexadecimal minúsculo (usado pela chave de recuperação). */
    fun toHex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }

    /** Converte uma String hexadecimal em bytes. */
    fun fromHex(value: String): ByteArray {
        require(value.length % 2 == 0) { "Hex inválido: tamanho ímpar." }
        return ByteArray(value.length / 2) { index ->
            value.substring(index * 2, index * 2 + 2).toInt(16).toByte()
        }
    }
}
