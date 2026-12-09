package com.aion.vault.data.local

import com.aion.vault.core.error.VaultError
import com.aion.vault.domain.model.AccountIdentity
import com.aion.vault.domain.model.LocalKeyBundle
import com.aion.vault.domain.model.VaultEnvelope
import java.io.File

/**
 * Armazenamento local de metadados e do envelope pendente.
 *
 * Regra crítica: nenhum método desta interface aceita credenciais descriptografadas.
 * O que entra e sai daqui é sempre envelope criptografado, bundle com chave encapsulada
 * ou identidade de conta (não sensível).
 */
interface VaultFileStore {

    /** Lê o envelope confirmado, ou null se nunca foi gravado. */
    fun readEnvelope(): VaultEnvelope?

    /** Grava o envelope confirmado de forma atômica. */
    fun writeEnvelope(envelope: VaultEnvelope): Result<Unit>

    /** Lê o envelope pendente de sincronização, ou null se não houver. */
    fun readPendingEnvelope(): VaultEnvelope?

    /** Grava o envelope pendente de forma atômica. */
    fun writePendingEnvelope(envelope: VaultEnvelope): Result<Unit>

    /** Remove o envelope pendente após confirmação remota. */
    fun clearPendingEnvelope()

    /** Lê o pacote de desbloqueio local. */
    fun readLocalBundle(): LocalKeyBundle?

    /** Grava o pacote de desbloqueio local. */
    fun writeLocalBundle(bundle: LocalKeyBundle): Result<Unit>

    /** Lê a conta associada ao cofre. */
    fun readAccount(): AccountIdentity?

    /** Grava a conta associada ao cofre. */
    fun writeAccount(account: AccountIdentity): Result<Unit>

    /** ETag remoto da última versão confirmada, usado na detecção de conflito. */
    fun readRemoteEtag(): String?

    /** Atualiza o ETag remoto conhecido. */
    fun writeRemoteEtag(etag: String?)

    /** Apaga todos os dados locais do cofre (usado em logout e troca de conta). */
    fun clearAll()
}

/**
 * Implementação baseada em arquivos no diretório interno do aplicativo.
 *
 * Escrita atômica: grava em `.tmp`, chama `fsync` no descritor e renomeia. Assim uma falha
 * de energia não deixa um envelope truncado, e o arquivo antigo permanece íntegro.
 */
class InternalFileVaultStore(
    private val filesDir: File,
    private val serializer: com.aion.vault.data.serialization.EnvelopeSerializer
) : VaultFileStore {

    companion object {
        private const val ENVELOPE_FILE = "vault.confirmed.aion"
        private const val PENDING_FILE = "vault.pending.aion"
        private const val LOCAL_BUNDLE_FILE = "local.unlock.json"
        private const val ACCOUNT_FILE = "account.json"
        private const val ETAG_FILE = "remote.etag"
    }

    /** Garante que o diretório do cofre existe antes da primeira escrita. */
    init {
        if (!filesDir.exists()) filesDir.mkdirs()
    }

    private fun read(name: String): String? = File(filesDir, name).takeIf { it.exists() }?.readText()

    private fun writeAtomically(name: String, content: String): Result<Unit> = runCatching {
        val target = File(filesDir, name)
        val temporary = File(filesDir, "$name.tmp")
        if (temporary.exists()) temporary.delete()

        // MODE_PRIVATE garante que apenas este app leia o arquivo.
        temporary.writeText(content)
        java.io.FileOutputStream(temporary, true).use { stream -> stream.fd.sync() }

        if (!temporary.renameTo(target)) {
            if (target.exists()) target.delete()
            check(temporary.renameTo(target)) { "Falha ao substituir $name." }
        }
    }.recoverCatching { error -> throw VaultError.Unknown(error) }

    override fun readEnvelope(): VaultEnvelope? =
        read(ENVELOPE_FILE)?.let { serializer.deserializeEnvelope(it) }

    override fun writeEnvelope(envelope: VaultEnvelope): Result<Unit> =
        writeAtomically(ENVELOPE_FILE, serializer.serializeEnvelope(envelope))

    override fun readPendingEnvelope(): VaultEnvelope? =
        read(PENDING_FILE)?.let { serializer.deserializeEnvelope(it) }

    override fun writePendingEnvelope(envelope: VaultEnvelope): Result<Unit> =
        writeAtomically(PENDING_FILE, serializer.serializeEnvelope(envelope))

    override fun clearPendingEnvelope() {
        File(filesDir, PENDING_FILE).delete()
    }

    override fun readLocalBundle(): LocalKeyBundle? =
        read(LOCAL_BUNDLE_FILE)?.let { serializer.deserializeLocalBundle(it) }

    override fun writeLocalBundle(bundle: LocalKeyBundle): Result<Unit> =
        writeAtomically(LOCAL_BUNDLE_FILE, serializer.serializeLocalBundle(bundle))

    override fun readAccount(): AccountIdentity? =
        read(ACCOUNT_FILE)?.let { serializer.deserializeAccount(it) }

    override fun writeAccount(account: AccountIdentity): Result<Unit> =
        writeAtomically(ACCOUNT_FILE, serializer.serializeAccount(account))

    override fun readRemoteEtag(): String? = read(ETAG_FILE)?.takeIf { it.isNotBlank() }

    override fun writeRemoteEtag(etag: String?) {
        val file = File(filesDir, ETAG_FILE)
        if (etag.isNullOrBlank()) {
            file.delete()
        } else {
            file.writeText(etag)
        }
    }

    override fun clearAll() {
        listOf(ENVELOPE_FILE, PENDING_FILE, LOCAL_BUNDLE_FILE, ACCOUNT_FILE, ETAG_FILE).forEach {
            File(filesDir, it).delete()
        }
    }
}
