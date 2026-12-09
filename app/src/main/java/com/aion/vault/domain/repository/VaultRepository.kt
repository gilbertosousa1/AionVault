package com.aion.vault.domain.repository

import com.aion.vault.domain.model.AccountIdentity
import com.aion.vault.domain.model.Credential
import com.aion.vault.domain.model.SyncState
import kotlinx.coroutines.flow.StateFlow
import javax.crypto.Cipher

/**
 * Contrato de persistência e segurança do cofre.
 *
 * A camada de apresentação conhece apenas este contrato. Nenhuma tela manipula JSON,
 * Keystore, Argon2id ou chamadas HTTP ao Drive.
 */
interface VaultRepository {

    /** Conta autenticada na sessão atual, ou null quando ainda não houve login. */
    fun currentAccount(): AccountIdentity?

    /** Entra em modo local de demonstração (sem Google e sem rede). */
    suspend fun signInDemo(): Result<AccountIdentity>

    /** Entra com a conta Google e autoriza o escopo `drive.file`. */
    suspend fun signInGoogle(): Result<AccountIdentity>

    /** Encerra a sessão e bloqueia o cofre. */
    suspend fun signOut()

    /** true quando já existe um envelope acessível nesta conta. */
    suspend fun vaultExists(): Boolean

    /**
     * Cria um cofre novo com a senha mestra e a chave de recuperação informadas.
     *
     * @param masterPasswordBytes senha mestra em bytes; deve ser apagada pelo chamador.
     * @param recoveryKeyBytes chave de recuperação em bytes; mostrada uma única vez.
     */
    suspend fun createVault(
        masterPasswordBytes: ByteArray,
        recoveryKeyBytes: ByteArray
    ): Result<Unit>

    /** Abre o cofre usando a senha mestra. */
    suspend fun unlockWithMaster(masterPasswordBytes: ByteArray): Result<Unit>

    /** Abre o cofre usando a chave de recuperação. */
    suspend fun unlockWithRecovery(recoveryKeyBytes: ByteArray): Result<Unit>

    /** Abre o cofre com um [Cipher] já autenticado pelo BiometricPrompt. */
    suspend fun unlockWithLocalCipher(cipher: Cipher): Result<Unit>

    /** true quando existe um pacote local e a chave do Keystore ainda é válida. */
    fun canUseLocalUnlock(): Boolean

    /**
     * Cria ou recria o pacote de desbloqueio local com um [Cipher] autenticado.
     * Usado na criação do cofre e após recuperação por senha mestra.
     */
    suspend fun provisionLocalUnlock(cipher: Cipher): Result<Unit>

    /** Bloqueia o cofre e apaga a DEK da memória. */
    fun lock()

    /** true quando a DEK está em memória. */
    fun isUnlocked(): Boolean

    /** Lista de credenciais em memória. */
    fun credentialsFlow(): StateFlow<List<Credential>>

    /** Estado atual de sincronização. */
    fun syncStateFlow(): StateFlow<SyncState>

    /** Adiciona uma credencial e agenda a sincronização. */
    suspend fun addCredential(credential: Credential): Result<Unit>

    /** Substitui uma credencial pelo id. O id precisa ser o mesmo. */
    suspend fun updateCredential(credential: Credential): Result<Unit>

    /** Remove uma credencial pelo id. */
    suspend fun deleteCredential(id: String): Result<Unit>

    /** Criptografa o estado atual, grava o pendente e tenta sincronizar agora. */
    suspend fun syncNow(): Result<Unit>

    /** Força tentativa de envio da versão pendente (usada pelo WorkManager). */
    suspend fun retryPendingSync(): Result<Unit>

    /** Resolve conflito remoto usando a estratégia escolhida pelo usuário. */
    suspend fun resolveConflict(strategy: ConflictStrategy): Result<Unit>

    /** Serializa o envelope atual para exportação manual de backup. */
    suspend fun exportEncryptedBackup(): Result<String>

    /** Importa um envelope criptografado apontado pelo usuário (fallback quando o id se perde). */
    suspend fun importEncryptedBackup(content: String): Result<Unit>
}

/** Estratégias possíveis quando duas versões do cofre divergem. */
enum class ConflictStrategy {
    /** Mantém a versão local e substitui a remota. */
    KEEP_LOCAL,
    /** Descarta a versão local e carrega a remota. */
    USE_REMOTE
}
