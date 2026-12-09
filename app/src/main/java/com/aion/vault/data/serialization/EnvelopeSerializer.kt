package com.aion.vault.data.serialization

import com.aion.vault.core.error.VaultError
import com.aion.vault.domain.model.VaultContent
import com.aion.vault.domain.model.VaultEnvelope
import kotlinx.serialization.json.Json

/**
 * Serialização de todo o conteúdo persistido.
 *
 * O JSON das credenciais é cifrado antes de virar ciphertext no envelope; este objeto nunca
 * grava senha em texto puro em disco. `ignoreUnknownKeys` permite evoluir o formato.
 */
object EnvelopeSerializer {

    /** Configuração determinística usada em todo o app. */
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    /** Serializa credenciais para o JSON que será cifrado. */
    fun serializeContent(content: VaultContent): String = json.encodeToString(content)

    /** Decodifica o JSON de credenciais. */
    fun deserializeContent(value: String): VaultContent = json.decodeFromString(value)

    /** Serializa o envelope para gravação no arquivo `.aion`. */
    fun serializeEnvelope(envelope: VaultEnvelope): String = json.encodeToString(envelope)

    /**
     * Decodifica um envelope.
     *
     * @throws VaultError.UnsupportedVaultFormat se o JSON for inválido.
     */
    fun deserializeEnvelope(value: String): VaultEnvelope = try {
        json.decodeFromString(value)
    } catch (error: Exception) {
        throw VaultError.UnsupportedVaultFormat(error)
    }

    /** Serializa a identidade da conta (dado não sensível). */
    fun serializeAccount(value: com.aion.vault.domain.model.AccountIdentity): String =
        json.encodeToString(value)

    /** Decodifica a identidade da conta. */
    fun deserializeAccount(value: String): com.aion.vault.domain.model.AccountIdentity =
        json.decodeFromString(value)

    /** Serializa o pacote de chave local. */
    fun serializeLocalBundle(value: com.aion.vault.domain.model.LocalKeyBundle): String =
        json.encodeToString(value)

    /** Decodifica o pacote de chave local. */
    fun deserializeLocalBundle(value: String): com.aion.vault.domain.model.LocalKeyBundle =
        json.decodeFromString(value)
}
