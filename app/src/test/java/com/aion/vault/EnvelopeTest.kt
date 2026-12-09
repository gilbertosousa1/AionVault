package com.aion.vault

import com.aion.vault.core.error.VaultError
import com.aion.vault.data.serialization.EnvelopeSerializer
import com.aion.vault.domain.model.Credential
import com.aion.vault.domain.model.KdfParameters
import com.aion.vault.domain.model.VaultContent
import com.aion.vault.domain.model.VaultEnvelope
import com.aion.vault.domain.model.WrappedKey
import com.aion.vault.domain.validation.CredentialValidator
import com.aion.vault.security.keymanagement.RecoveryKeyGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/** Testes de serialização do envelope e de regras de negócio. */
class EnvelopeTest {

    /** O envelope precisa sobreviver a serialize/deserialize sem perder campos. */
    @Test
    fun envelope_roundtrip() {
        val envelope = sampleEnvelope()
        val json = EnvelopeSerializer.serializeEnvelope(envelope)
        val restored = EnvelopeSerializer.deserializeEnvelope(json)
        assertEquals(envelope, restored)
    }

    /** Campos futuros devem ser ignorados para não quebrar cofres evoluídos. */
    @Test
    fun envelope_ignora_campos_desconhecidos() {
        val json = EnvelopeSerializer.serializeEnvelope(sampleEnvelope())
            .replace("}", ",\"campoFuturo\":123}")
        assertNotNull(EnvelopeSerializer.deserializeEnvelope(json))
    }

    /** JSON corrompido precisa virar erro de formato. */
    @Test(expected = VaultError.UnsupportedVaultFormat::class)
    fun envelope_invalido_falha() {
        EnvelopeSerializer.deserializeEnvelope("{ json quebrado")
    }

    /** O conteúdo descriptografado também precisa roundtrip. */
    @Test
    fun conteudo_roundtrip() {
        val content = VaultContent(
            listOf(
                Credential("id-1", "https://exemplo.com", "usuario", "senha", "conta", 1L, 2L)
            )
        )
        val json = EnvelopeSerializer.serializeContent(content)
        assertEquals(content, EnvelopeSerializer.deserializeContent(json))
    }

    /** A chave de recuperação gerada deve ser normalizável. */
    @Test
    fun chave_recuperacao_normaliza() {
        val key = RecoveryKeyGenerator.generate()
        assertEquals(32, key.length)
        assertEquals(key, com.aion.vault.core.util.Base64Codec.toHex(RecoveryKeyGenerator.normalize(key)))
    }

    /** Campos obrigatórios vazios precisam ser rejeitados. */
    @Test(expected = VaultError.InvalidInput::class)
    fun credencial_vazia_e_rejeitada() {
        CredentialValidator.validate(
            Credential("id", "", "login", "senha", "desc", 0L, 0L)
        )
    }

    /** Senha mestra curta precisa ser rejeitada. */
    @Test(expected = VaultError.InvalidInput::class)
    fun senha_mestra_curta_e_rejeitada() {
        CredentialValidator.validateMasterPassword("abc", "abc")
    }

    /** Envelope de exemplo para os testes de serialização. */
    private fun sampleEnvelope(): VaultEnvelope = VaultEnvelope(
        formatVersion = 1,
        algorithm = "AES-256-GCM",
        kdf = "Argon2id",
        kdfParameters = KdfParameters(65_536, 3, 2, 32, "c2FsdA=="),
        vaultId = "vault-1",
        logicalVersion = 7,
        createdAt = 100L,
        updatedAt = 200L,
        masterWrap = WrappedKey("bm9uY2U=", "Y2lwaGVy"),
        recoveryWrap = WrappedKey("bm9uY2Uy", "Y2lwaGVyMg=="),
        nonceBase64 = "bm9uY2Vjb250ZXVkbw==",
        ciphertextBase64 = "Y2lwaGVydGV4dG8="
    )
}
