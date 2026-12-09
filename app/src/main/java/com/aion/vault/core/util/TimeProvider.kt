package com.aion.vault.core.util

/** Relógio injetável, usado para tornar testes de sincronização determinísticos. */
interface TimeProvider {
    /** Timestamp atual em milissegundos desde o epoch. */
    fun nowMillis(): Long
}

/** Implementação de produção baseada no relógio do sistema. */
object SystemTimeProvider : TimeProvider {
    override fun nowMillis(): Long = System.currentTimeMillis()
}
