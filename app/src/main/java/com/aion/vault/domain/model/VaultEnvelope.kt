package com.aion.vault.domain.model

import kotlinx.serialization.Serializable

/**
 * Parâmetros da função de derivação de chave Argon2id.
 *
 * Ficam dentro do envelope para que um cofre criado com parâmetros antigos continue
 * legível depois que os parâmetros padrão mudarem. Toda alteração aqui exige uma
 * nova versão de [formatVersion].
 */
@Serializable
data class KdfParameters(
    /** Memória em KiB usada pelo Argon2id. */
    val memoryKiB: Int,
    /** Número de iterações (passes). */
    val iterations: Int,
    /** Grau de paralelismo (lanes). */
    val parallelism: Int,
    /** Tamanho da chave derivada em bytes. */
    val hashLengthBytes: Int,
    /** Salt aleatório em Base64, usado na derivação. */
    val saltBase64: String
)

/**
 * Chave simétrica encapsulada (wrapped) por outra chave.
 *
 * [ciphertextBase64] contém a chave cifrada com AES-256-GCM, incluindo a tag de 128 bits.
 * [ivBase64] é o nonce de 12 bytes usado nessa operação.
 */
@Serializable
data class WrappedKey(
    /** Nonce de 12 bytes em Base64. */
    val ivBase64: String,
    /** Chave encapsulada cifrada, em Base64. */
    val ciphertextBase64: String
)

/**
 * Envelope gravado no arquivo `vault.aion`.
 *
 * O conteúdo do cofre nunca aparece aqui em texto puro: [ciphertextBase64] é o JSON das
 * credenciais cifrado com a DEK. A DEK é encapsulada de duas formas independentes:
 * [masterWrap] (senha mestra) e [recoveryWrap] (chave de recuperação).
 *
 * O pacote encapsulado pela chave local do dispositivo não entra no envelope, para que um
 * aparelho novo não herde o segredo local de outro aparelho.
 */
@Serializable
data class VaultEnvelope(
    /** Versão do formato. Atual: 1. */
    val formatVersion: Int,
    /** Algoritmo de cifra. Atual: AES-256-GCM. */
    val algorithm: String,
    /** Função de derivação. Atual: Argon2id. */
    val kdf: String,
    /** Parâmetros versionados da derivação. */
    val kdfParameters: KdfParameters,
    /** Identificador estável do cofre (UUID). */
    val vaultId: String,
    /** Versão lógica monotonicamente crescente, usada na detecção de conflito. */
    val logicalVersion: Long,
    /** Criação do cofre em milissegundos. */
    val createdAt: Long,
    /** Última alteração confirmada em milissegundos. */
    val updatedAt: Long,
    /** DEK encapsulada pela chave derivada da senha mestra. */
    val masterWrap: WrappedKey,
    /** DEK encapsulada pela chave derivada da chave de recuperação. Pode faltar em cofres antigos. */
    val recoveryWrap: WrappedKey? = null,
    /** Nonce de 12 bytes do conteúdo, em Base64. */
    val nonceBase64: String,
    /** JSON das credenciais cifrado com a DEK, em Base64. */
    val ciphertextBase64: String
)
