package com.aion.vault.security

import com.aion.vault.core.error.VaultError
import com.aion.vault.core.util.Base64Codec
import com.aion.vault.security.encryption.AadBuilder
import com.aion.vault.security.encryption.AesGcmCipher
import com.aion.vault.security.encryption.Argon2KeyDeriver
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.util.UUID

/** Testes das primitivas criptográficas usadas pelo cofre. */
class CryptoTest {

    /** A derivação precisa ser determinística para a mesma senha e mesmos parâmetros. */
    @Test
    fun argon2id_e_deterministica() {
        val parameters = Argon2KeyDeriver.newParameters().copy(memoryKiB = 1024, iterations = 2)
        val secret = "senha-mestra-teste".toByteArray()
        assertArrayEquals(
            Argon2KeyDeriver.derive(secret, parameters),
            Argon2KeyDeriver.derive(secret, parameters)
        )
    }

    /** Salt diferente precisa gerar chave diferente. */
    @Test
    fun argon2id_salt_diferente_gera_chave_diferente() {
        val secret = "senha-mestra-teste".toByteArray()
        val first = Argon2KeyDeriver.newParameters().copy(memoryKiB = 1024, iterations = 2)
        val second = first.copy(saltBase64 = Base64Codec.encode(ByteArray(16) { (it + 1).toByte() }))
        assertNotEquals(
            Argon2KeyDeriver.derive(secret, first).joinToString(""),
            Argon2KeyDeriver.derive(secret, second).joinToString("")
        )
    }

    /** Roundtrip AES-GCM com AAD válido. */
    @Test
    fun aes_gcm_roundtrip() {
        val key = ByteArray(32) { it.toByte() }
        val aad = aad()
        val encrypted = AesGcmCipher.encrypt("conteudo secreto".toByteArray(), key, aad)
        val decrypted = AesGcmCipher.decrypt(encrypted, key, aad)
        assertArrayEquals("conteudo secreto".toByteArray(), decrypted)
    }

    /** Chave errada tem que falhar com erro de integridade. */
    @Test(expected = VaultError.IntegrityFailure::class)
    fun aes_gcm_chave_errada_falha() {
        val encrypted = AesGcmCipher.encrypt("segredo".toByteArray(), ByteArray(32) { 1 }, aad())
        AesGcmCipher.decrypt(encrypted, ByteArray(32) { 2 }, aad())
    }

    /** Qualquer alteração no ciphertext quebra a tag. */
    @Test(expected = VaultError.IntegrityFailure::class)
    fun aes_gcm_adulteracao_falha() {
        val key = ByteArray(32) { 3 }
        val encrypted = AesGcmCipher.encrypt("segredo".toByteArray(), key, aad())
        val tampered = encrypted.copy(
            ciphertext = encrypted.ciphertext.copyOf().also { it[0] = (it[0].toInt() xor 1).toByte() }
        )
        AesGcmCipher.decrypt(tampered, key, aad())
    }

    /** AAD diferente também quebra a tag: metadados não podem ser trocados. */
    @Test(expected = VaultError.IntegrityFailure::class)
    fun aes_gcm_aad_diferente_falha() {
        val key = ByteArray(32) { 4 }
        val encrypted = AesGcmCipher.encrypt("segredo".toByteArray(), key, aad())
        AesGcmCipher.decrypt(encrypted, key, aad(otherVersion = 2))
    }

    /** O AAD de encapsulamento não pode mudar quando a versão lógica do cofre avança. */
    @Test
    fun aad_de_wrap_nao_depende_da_versao_logica() {
        val base = com.aion.vault.domain.model.VaultEnvelope(
            formatVersion = 1,
            algorithm = "AES-256-GCM",
            kdf = "Argon2id",
            kdfParameters = Argon2KeyDeriver.newParameters(),
            vaultId = "vault-fix",
            logicalVersion = 1,
            createdAt = 0L,
            updatedAt = 0L,
            masterWrap = com.aion.vault.domain.model.WrappedKey("a", "b"),
            nonceBase64 = "c",
            ciphertextBase64 = "d"
        )
        val advanced = base.copy(logicalVersion = 2)

        assertArrayEquals(
            AadBuilder.buildKeyWrapAad(base),
            AadBuilder.buildKeyWrapAad(advanced)
        )
        assertNotEquals(
            AadBuilder.build(base).joinToString(""),
            AadBuilder.build(advanced).joinToString("")
        )
    }

    /** AAD usado nos testes. */
    private fun aad(otherVersion: Int = 1): ByteArray = AadBuilder.build(
        formatVersion = otherVersion,
        vaultId = UUID.randomUUID().toString(),
        logicalVersion = 1,
        algorithm = "AES-256-GCM",
        kdf = "Argon2id"
    )
}
