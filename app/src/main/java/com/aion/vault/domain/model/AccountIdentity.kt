package com.aion.vault.domain.model

import kotlinx.serialization.Serializable

/**
 * Conta usada na sessão atual.
 *
 * [sub] é o identificador estável da conta Google. [isDemo] identifica o modo local de
 * demonstração, que não acessa o Drive e serve apenas para testes no emulador.
 */
@Serializable
data class AccountIdentity(
    /** Identificador estável da conta; nunca é o e-mail. */
    val sub: String,
    /** E-mail para exibição. Pode ser nulo. */
    val email: String?,
    /** Nome para exibição. Pode ser nulo. */
    val displayName: String?,
    /** true quando a sessão é local de demonstração. */
    val isDemo: Boolean
)
