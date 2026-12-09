package com.aion.vault.core.util

/**
 * Buffer de segredo com apagamento explícito.
 *
 * [bytes] deve ser sobrescrito com zeros em um bloco `finally` depois do uso. Isso reduz
 * (mas não elimina) o tempo em que senha mestra, chave de recuperação e DEK ficam no heap.
 * Kotlin/Java não garantem cópia única: o coletor de lixo pode deixar resíduos. Por isso
 * este tipo é uma camada de redução de exposição, não uma promessa de zero absoluto.
 *
 * Nunca chame [toString] em um objeto deste tipo.
 */
class SecretBuffer(val bytes: ByteArray) : AutoCloseable {

    private var closed = false

    /** Retorna os bytes enquanto o buffer estiver aberto. */
    fun value(): ByteArray {
        check(!closed) { "Buffer de segredo já foi fechado." }
        return bytes
    }

    /** Sobrescreve o conteúdo com zeros. Idempotente. */
    override fun close() {
        if (closed) return
        bytes.fill(0)
        closed = true
    }
}

/** Cria um [SecretBuffer] a partir de uma cópia dos bytes recebidos. */
fun secretBytes(source: ByteArray): SecretBuffer = SecretBuffer(source.copyOf())
