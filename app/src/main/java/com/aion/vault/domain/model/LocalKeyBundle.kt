package com.aion.vault.domain.model

import kotlinx.serialization.Serializable

/**
 * Pacote local que permite desbloqueio biométrico sem digitar a senha mestra.
 *
 * Fica apenas no armazenamento interno do aplicativo. [wrappedDek] é a DEK cifrada pela
 * chave não exportável do Android Keystore; mesmo lendo este arquivo, ninguém consegue
 * obter a DEK sem executar a chave no Keystore com autenticação biométrica.
 */
@Serializable
data class LocalKeyBundle(
    /** Identificador da conta Google dona do cofre, para evitar uso em conta errada. */
    val accountSub: String,
    /** DEK encapsulada pela chave local. */
    val wrappedDek: WrappedKey,
    /** Momento do provisionamento em milissegundos. */
    val createdAt: Long
)
