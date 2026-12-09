package com.aion.vault.security.memory

/**
 * Guarda a DEK apenas enquanto o cofre está desbloqueado.
 *
 * A DEK é substituída por zeros ao bloquear ou ao trocar de cofre. Nenhum código de interface
 * recebe estes bytes.
 */
class SessionKeyHolder {

    /** Cópia da DEK em memória, ou null quando o cofre está bloqueado. */
    private var dek: ByteArray? = null

    /** Armazena uma cópia da DEK. A chave recebida não é modificada. */
    fun set(key: ByteArray) {
        wipe()
        dek = key.copyOf()
    }

    /**
     * Devolve a DEK para uso imediato.
     *
     * @throws IllegalStateException se o cofre estiver bloqueado.
     */
    fun get(): ByteArray = dek?.copyOf()
        ?: throw IllegalStateException("Cofre bloqueado: DEK indisponível.")

    /** Sobrescreve a DEK com zeros e libera a referência. */
    fun wipe() {
        dek?.fill(0)
        dek = null
    }

    /** true quando há uma DEK carregada. */
    fun isUnlocked(): Boolean = dek != null
}
