package com.aion.vault.security.encryption

import com.aion.vault.domain.model.VaultEnvelope

/**
 * Constrói o Additional Authenticated Data usado em todas as operações GCM do cofre.
 *
 * O AAD não é secreto, mas é autenticado: alterar versão do formato, id do cofre ou versão
 * lógica invalida a tag. Isso impede que um atacante troque metadados sem quebrar a cifra.
 */
object AadBuilder {

    /** Monta o AAD de um envelope. */
    fun build(
        formatVersion: Int,
        vaultId: String,
        logicalVersion: Long,
        algorithm: String,
        kdf: String
    ): ByteArray = listOf(
        "AIONVAULT",
        formatVersion.toString(),
        vaultId,
        logicalVersion.toString(),
        algorithm,
        kdf
    ).joinToString("|").toByteArray(Charsets.UTF_8)

    /**
     * AAD para encapsulamento da DEK.
     *
     * Não inclui a versão lógica, porque `masterWrap` e `recoveryWrap` são gravados uma vez
     * na criação e reaproveitados em todas as versões seguintes do cofre.
     */
    fun buildKeyWrapAad(
        formatVersion: Int,
        vaultId: String,
        algorithm: String,
        kdf: String
    ): ByteArray = listOf(
        "AIONVAULT",
        formatVersion.toString(),
        vaultId,
        algorithm,
        kdf
    ).joinToString("|").toByteArray(Charsets.UTF_8)

    /** AAD de encapsulamento de um envelope. */
    fun buildKeyWrapAad(envelope: VaultEnvelope): ByteArray = buildKeyWrapAad(
        formatVersion = envelope.formatVersion,
        vaultId = envelope.vaultId,
        algorithm = envelope.algorithm,
        kdf = envelope.kdf
    )

    /** Monta o AAD a partir de um [VaultEnvelope]. */
    fun build(envelope: VaultEnvelope): ByteArray = build(
        formatVersion = envelope.formatVersion,
        vaultId = envelope.vaultId,
        logicalVersion = envelope.logicalVersion,
        algorithm = envelope.algorithm,
        kdf = envelope.kdf
    )
}
