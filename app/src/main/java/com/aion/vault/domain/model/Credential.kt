package com.aion.vault.domain.model

import kotlinx.serialization.Serializable

/**
 * Uma credencial guardada no cofre.
 *
 * Regras:
 * - [id] é estável durante edições; nunca é gerado de novo ao salvar.
 * - [password] pode ser usada apenas enquanto o cofre está desbloqueado.
 * - [createdAt]/[updatedAt] são timestamps em milissegundos, gravados no JSON descriptografado.
 */
@Serializable
data class Credential(
    /** Identificador UUID estável da credencial. */
    val id: String,
    /** Endereço do site, exatamente como o usuário digitou. */
    val url: String,
    /** Login de acesso. */
    val login: String,
    /** Senha em texto puro somente em memória; nunca é gravada fora do envelope criptografado. */
    val password: String,
    /** Descrição livre exibida na listagem. */
    val description: String,
    /** Momento da criação, em milissegundos desde o epoch. */
    val createdAt: Long,
    /** Momento da última alteração, em milissegundos desde o epoch. */
    val updatedAt: Long
)
