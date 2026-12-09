package com.aion.vault.data.repository

import android.content.Context
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.aion.vault.core.error.VaultError
import com.aion.vault.core.util.Base64Codec
import com.aion.vault.core.util.SystemTimeProvider
import com.aion.vault.core.util.TimeProvider
import com.aion.vault.data.local.VaultFileStore
import com.aion.vault.data.remote.DriveRestClient
import com.aion.vault.data.remote.GoogleAuthManager
import com.aion.vault.data.remote.InMemoryDriveTokenProvider
import com.aion.vault.data.serialization.EnvelopeSerializer
import com.aion.vault.data.sync.VaultSyncWorker
import com.aion.vault.domain.model.AccountIdentity
import com.aion.vault.domain.model.Credential
import com.aion.vault.domain.model.KdfParameters
import com.aion.vault.domain.model.LocalKeyBundle
import com.aion.vault.domain.model.SyncState
import com.aion.vault.domain.model.VaultContent
import com.aion.vault.domain.model.VaultEnvelope
import com.aion.vault.domain.model.WrappedKey
import com.aion.vault.domain.repository.ConflictStrategy
import com.aion.vault.domain.repository.VaultRepository
import com.aion.vault.domain.validation.CredentialValidator
import com.aion.vault.security.encryption.AadBuilder
import com.aion.vault.security.encryption.AesGcmCipher
import com.aion.vault.security.encryption.Argon2KeyDeriver
import com.aion.vault.security.keymanagement.LocalKeyManager
import com.aion.vault.security.memory.SessionKeyHolder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.IOException
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.Cipher

/**
 * Implementação do repositório do cofre.
 *
 * É o único lugar que conhece todas as camadas: serialização, criptografia, Keystore,
 * arquivos locais e Drive. Tela nenhuma acessa estas classes diretamente.
 *
 * Regras de segurança aplicadas aqui:
 * - a DEK só existe em [SessionKeyHolder] e em cópias de curta duração;
 * - o envelope local e o pendente sempre contêm ciphertext, nunca credencial em texto puro;
 * - nenhuma senha é gravada em log.
 */
class VaultRepositoryImpl(
    private val context: Context,
    private val fileStore: VaultFileStore,
    private val serializer: EnvelopeSerializer,
    private val sessionKeys: SessionKeyHolder,
    private val localKeys: LocalKeyManager,
    private val time: TimeProvider = SystemTimeProvider,
    private val googleAuth: GoogleAuthManager? = null,
    private val drive: DriveRestClient? = null,
    private val tokenProvider: InMemoryDriveTokenProvider? = null,
    private val workManager: WorkManager = WorkManager.getInstance(context.applicationContext)
) : VaultRepository {

    companion object {
        /** Versão do formato gravada no envelope. */
        private const val FORMAT_VERSION = 1

        /** Nome da pasta criada no Drive. */
        private const val FOLDER_NAME = "AION Vault"

        /** Nome do arquivo criado no Drive. */
        private const val FILE_NAME = "vault.aion"

        /** Algoritmo declarado no envelope. */
        private const val ALGORITHM = "AES-256-GCM"

        /** KDF declarado no envelope. */
        private const val KDF = "Argon2id"
    }

    /** Gerador de chave aleatória da DEK. */
    private val secureRandom = SecureRandom()

    /** Conta da sessão. */
    private val accountState = MutableStateFlow<AccountIdentity?>(null)

    /** Credenciais em memória. */
    private val credentialsState = MutableStateFlow<List<Credential>>(emptyList())

    /** Estado de sincronização. */
    private val syncState = MutableStateFlow(SyncState.SYNCED)

    /** Envelope atualmente carregado. */
    private var currentEnvelope: VaultEnvelope? = null

    /** Id da pasta no Drive, em cache de sessão. */
    private var folderIdCache: String? = null

    /** Id do arquivo no Drive, em cache de sessão. */
    private var fileIdCache: String? = null

    override fun currentAccount(): AccountIdentity? = accountState.value

    override suspend fun signInDemo(): Result<AccountIdentity> = runCatching {
        val demo = AccountIdentity(
            sub = "local-demo-account",
            email = null,
            displayName = "Modo local (demonstração)",
            isDemo = true
        )
        val stored = fileStore.readAccount()
        if (stored != null && stored.sub != demo.sub && !stored.isDemo) {
            throw VaultError.AccountMismatch()
        }
        fileStore.writeAccount(demo).getOrThrow()
        accountState.value = demo
        demo
    }

    override suspend fun signInGoogle(): Result<AccountIdentity> = runCatching {
        val manager = googleAuth ?: throw VaultError.GoogleSignInFailure()
        val identity = manager.signIn().getOrThrow()
        val stored = fileStore.readAccount()
        if (stored != null && !stored.isDemo && stored.sub != identity.sub) {
            throw VaultError.AccountMismatch()
        }
        fileStore.writeAccount(identity).getOrThrow()
        accountState.value = identity
        identity
    }

    override suspend fun signOut() {
        lock()
        googleAuth?.signOut()
        tokenProvider?.clear()
        fileStore.clearAll()
        accountState.value = null
        folderIdCache = null
        fileIdCache = null
    }

    override suspend fun vaultExists(): Boolean {
        val account = accountState.value ?: return false
        return if (account.isDemo) {
            fileStore.readEnvelope() != null
        } else {
            val driveClient = drive ?: return false
            val folder = driveClient.findFolder(FOLDER_NAME).getOrNull()
            val folderId = folder ?: return false
            driveClient.findFile(folderId, FILE_NAME).getOrNull() != null
        }
    }

    override suspend fun createVault(
        masterPasswordBytes: ByteArray,
        recoveryKeyBytes: ByteArray
    ): Result<Unit> = withContext(Dispatchers.Default) { runCatching {
        requireUnlockedAccount()

        val parameters = Argon2KeyDeriver.newParameters()
        val vaultId = UUID.randomUUID().toString()
        val version = 1L
        val now = time.nowMillis()
        val aad = AadBuilder.build(FORMAT_VERSION, vaultId, version, ALGORITHM, KDF)
        // Os encapsulamentos da DEK são gravados uma única vez; não podem depender da versão lógica.
        val wrapAad = AadBuilder.buildKeyWrapAad(FORMAT_VERSION, vaultId, ALGORITHM, KDF)

        val dek = ByteArray(AesGcmCipher.KEY_LENGTH_BYTES).also { secureRandom.nextBytes(it) }
        try {
            val masterWrap = wrapDek(dek, Argon2KeyDeriver.derive(masterPasswordBytes, parameters), wrapAad)
            val recoveryWrap = wrapDek(dek, Argon2KeyDeriver.derive(recoveryKeyBytes, parameters), wrapAad)
            val encrypted = AesGcmCipher.encrypt(
                serializer.serializeContent(VaultContent()).toByteArray(Charsets.UTF_8), dek, aad
            )
            val envelope = VaultEnvelope(
                formatVersion = FORMAT_VERSION,
                algorithm = ALGORITHM,
                kdf = KDF,
                kdfParameters = parameters,
                vaultId = vaultId,
                logicalVersion = version,
                createdAt = now,
                updatedAt = now,
                masterWrap = masterWrap,
                recoveryWrap = recoveryWrap,
                nonceBase64 = Base64Codec.encode(encrypted.nonce),
                ciphertextBase64 = Base64Codec.encode(encrypted.ciphertext)
            )

            fileStore.writeEnvelope(envelope).getOrThrow()
            sessionKeys.set(dek)
            currentEnvelope = envelope
            credentialsState.value = emptyList()
            publishEnvelope(envelope)
        } finally {
            dek.fill(0)
        }
    } }

    override suspend fun unlockWithMaster(masterPasswordBytes: ByteArray): Result<Unit> =
        withContext(Dispatchers.Default) { openVault { envelope ->
            val key = Argon2KeyDeriver.derive(masterPasswordBytes, envelope.kdfParameters)
            try {
                unwrapDek(envelope.masterWrap, key, AadBuilder.buildKeyWrapAad(envelope))
            } finally {
                key.fill(0)
            }
        } }

    override suspend fun unlockWithRecovery(recoveryKeyBytes: ByteArray): Result<Unit> =
        withContext(Dispatchers.Default) { openVault { envelope ->
            val wrap = envelope.recoveryWrap
                ?: throw VaultError.InvalidMasterPassword()
            val key = Argon2KeyDeriver.derive(recoveryKeyBytes, envelope.kdfParameters)
            try {
                unwrapDek(wrap, key, AadBuilder.buildKeyWrapAad(envelope))
            } finally {
                key.fill(0)
            }
        } }

    override suspend fun unlockWithLocalCipher(cipher: Cipher): Result<Unit> =
        withContext(Dispatchers.Default) { runCatching {
        val account = accountState.value ?: throw VaultError.VaultLocked()
        val bundle = fileStore.readLocalBundle() ?: throw VaultError.BiometricUnavailable()
        if (bundle.accountSub != account.sub) throw VaultError.AccountMismatch()

        val envelope = loadEnvelope()
        val wrapped = Base64Codec.decode(bundle.wrappedDek.ciphertextBase64)
        val dek = cipher.doFinal(wrapped)
        try {
            finishUnlock(envelope, dek)
        } finally {
            dek.fill(0)
        }
    } }

    override fun canUseLocalUnlock(): Boolean {
        val account = accountState.value ?: return false
        val bundle = fileStore.readLocalBundle() ?: return false
        return localKeys.hasKey() && bundle.accountSub == account.sub
    }

    override suspend fun provisionLocalUnlock(cipher: Cipher): Result<Unit> = runCatching {
        val account = accountState.value ?: throw VaultError.VaultLocked()
        if (!sessionKeys.isUnlocked()) throw VaultError.VaultLocked()
        val dek = sessionKeys.get()
        try {
            val iv = cipher.iv ?: throw VaultError.KeystoreFailure()
            val bundle = LocalKeyBundle(
                accountSub = account.sub,
                wrappedDek = WrappedKey(
                    ivBase64 = Base64Codec.encode(iv),
                    ciphertextBase64 = Base64Codec.encode(cipher.doFinal(dek))
                ),
                createdAt = time.nowMillis()
            )
            fileStore.writeLocalBundle(bundle).getOrThrow()
        } finally {
            dek.fill(0)
        }
    }

    override fun lock() {
        sessionKeys.wipe()
        credentialsState.value = emptyList()
    }

    override fun isUnlocked(): Boolean = sessionKeys.isUnlocked()

    override fun credentialsFlow(): StateFlow<List<Credential>> = credentialsState.asStateFlow()

    override fun syncStateFlow(): StateFlow<SyncState> = syncState.asStateFlow()

    override suspend fun addCredential(credential: Credential): Result<Unit> = runCatching {
        CredentialValidator.validate(credential)
        requireUnlocked()
        val now = time.nowMillis()
        val stored = credential.copy(createdAt = now, updatedAt = now)
        persistCredentials(credentialsState.value + stored)
    }

    override suspend fun updateCredential(credential: Credential): Result<Unit> = runCatching {
        CredentialValidator.validate(credential)
        requireUnlocked()
        val current = credentialsState.value
        check(current.any { it.id == credential.id }) { "Credencial inexistente." }
        val stored = credential.copy(updatedAt = time.nowMillis())
        persistCredentials(current.map { if (it.id == stored.id) stored else it })
    }

    override suspend fun deleteCredential(id: String): Result<Unit> = runCatching {
        requireUnlocked()
        val current = credentialsState.value
        check(current.any { it.id == id }) { "Credencial inexistente." }
        persistCredentials(current.filterNot { it.id == id })
    }

    override suspend fun syncNow(): Result<Unit> = runCatching {
        val pending = fileStore.readPendingEnvelope() ?: run {
            syncState.value = SyncState.SYNCED
            return@runCatching
        }
        val account = accountState.value ?: throw VaultError.VaultLocked()

        if (account.isDemo) {
            fileStore.clearPendingEnvelope()
            syncState.value = SyncState.SYNCED
            return@runCatching
        }

        val driveClient = drive ?: throw VaultError.DriveAuthorizationFailure()
        syncState.value = SyncState.SYNCING

        folderIdCache = folderIdCache ?: driveClient.findFolder(FOLDER_NAME).getOrNull()
        val folder = folderIdCache ?: driveClient.createFolder(FOLDER_NAME).getOrThrow()
        folderIdCache = folder

        fileIdCache = fileIdCache ?: driveClient.findFile(folder, FILE_NAME).getOrNull()
        val fileId = fileIdCache
        val serialized = serializer.serializeEnvelope(pending)
        val expectedEtag = fileStore.readRemoteEtag()

        if (fileId == null) {
            val created = driveClient.createFile(folder, FILE_NAME, serialized).getOrThrow()
            fileIdCache = created.id
            fileStore.writeRemoteEtag(created.etag)
        } else {
            val remote = driveClient.metadata(fileId).getOrThrow()
            if (!expectedEtag.isNullOrBlank() && !remote.etag.isNullOrBlank() && remote.etag != expectedEtag) {
                syncState.value = SyncState.CONFLICT
                throw VaultError.SyncConflict()
            }
            val updated = driveClient.updateFile(fileId, FILE_NAME, serialized, expectedEtag).getOrThrow()
            fileStore.writeRemoteEtag(updated.etag)
        }

        fileStore.clearPendingEnvelope()
        syncState.value = SyncState.SYNCED
    }.onFailure { error ->
        when (error) {
            is VaultError.SyncConflict -> syncState.value = SyncState.CONFLICT
            is IOException, is VaultError.NetworkUnavailable -> {
                syncState.value = SyncState.PENDING
                enqueueRetry()
            }
            else -> {
                syncState.value = SyncState.ERROR
                enqueueRetry()
            }
        }
    }

    override suspend fun retryPendingSync(): Result<Unit> = syncNow()

    override suspend fun resolveConflict(strategy: ConflictStrategy): Result<Unit> = runCatching {
        val account = accountState.value ?: throw VaultError.VaultLocked()
        val driveClient = drive ?: throw VaultError.DriveAuthorizationFailure()
        val fileId = fileIdCache ?: throw VaultError.VaultNotFound()
        val pending = fileStore.readPendingEnvelope()

        when (strategy) {
            ConflictStrategy.KEEP_LOCAL -> {
                val envelope = pending ?: currentEnvelope ?: throw VaultError.VaultNotFound()
                val serialized = serializer.serializeEnvelope(envelope)
                val remote = driveClient.metadata(fileId).getOrThrow()
                val updated = driveClient.updateFile(fileId, FILE_NAME, serialized, remote.etag).getOrThrow()
                fileStore.writeRemoteEtag(updated.etag)
                fileStore.clearPendingEnvelope()
                fileStore.writeEnvelope(envelope).getOrThrow()
                currentEnvelope = envelope
                syncState.value = SyncState.SYNCED
            }
            ConflictStrategy.USE_REMOTE -> {
                val content = driveClient.download(fileId).getOrThrow()
                val remote = serializer.deserializeEnvelope(content)
                val dek = sessionKeys.get()
                try {
                    val credentials = decryptCredentials(remote, dek)
                    credentialsState.value = credentials.credentials
                } finally {
                    dek.fill(0)
                }
                fileStore.writeEnvelope(remote).getOrThrow()
                fileStore.clearPendingEnvelope()
                val meta = driveClient.metadata(fileId).getOrNull()
                fileStore.writeRemoteEtag(meta?.etag)
                currentEnvelope = remote
                accountState.value = account
                syncState.value = SyncState.SYNCED
            }
        }
    }

    override suspend fun exportEncryptedBackup(): Result<String> = runCatching {
        val envelope = currentEnvelope ?: fileStore.readEnvelope() ?: throw VaultError.VaultNotFound()
        serializer.serializeEnvelope(envelope)
    }

    override suspend fun importEncryptedBackup(content: String): Result<Unit> = runCatching {
        requireUnlockedAccount()
        val envelope = serializer.deserializeEnvelope(content)
        if (envelope.formatVersion > FORMAT_VERSION) throw VaultError.UnsupportedVaultFormat()
        fileStore.writeEnvelope(envelope).getOrThrow()
        fileStore.writeRemoteEtag(null)
        currentEnvelope = envelope
        syncState.value = SyncState.PENDING
        publishEnvelope(envelope)
    }

    /** Abre o cofre usando uma função que recebe o envelope e devolve a DEK. */
    private suspend fun openVault(unwrap: (VaultEnvelope) -> ByteArray): Result<Unit> = runCatching {
        requireUnlockedAccount()
        val envelope = loadEnvelope()
        val dek = unwrap(envelope)
        try {
            finishUnlock(envelope, dek)
        } finally {
            dek.fill(0)
        }
    }

    /** Valida a conta, guarda a DEK na sessão e carrega as credenciais descriptografadas. */
    private fun finishUnlock(envelope: VaultEnvelope, dek: ByteArray) {
        val account = accountState.value ?: throw VaultError.VaultLocked()
        val stored = fileStore.readAccount()
        if (stored != null && stored.sub != account.sub) throw VaultError.AccountMismatch()

        val content = decryptCredentials(envelope, dek)
        sessionKeys.set(dek)
        currentEnvelope = envelope
        credentialsState.value = content.credentials
    }

    /** Carrega o envelope local ou, na conta Google, baixa do Drive. */
    private suspend fun loadEnvelope(): VaultEnvelope {
        fileStore.readEnvelope()?.let { return it }
        val account = accountState.value ?: throw VaultError.VaultLocked()
        if (account.isDemo) throw VaultError.VaultNotFound()

        val driveClient = drive ?: throw VaultError.DriveAuthorizationFailure()
        folderIdCache = folderIdCache ?: driveClient.findFolder(FOLDER_NAME).getOrNull()
        val folder = folderIdCache ?: throw VaultError.VaultNotFound()
        fileIdCache = fileIdCache ?: driveClient.findFile(folder, FILE_NAME).getOrNull()
        val fileId = fileIdCache ?: throw VaultError.VaultNotFound()

        val content = driveClient.download(fileId).getOrThrow()
        val envelope = serializer.deserializeEnvelope(content)
        fileStore.writeEnvelope(envelope).getOrThrow()
        val meta = driveClient.metadata(fileId).getOrNull()
        fileStore.writeRemoteEtag(meta?.etag)
        return envelope
    }

    /** Descriptografa o conteúdo com a DEK e o AAD do envelope. */
    private fun decryptCredentials(envelope: VaultEnvelope, dek: ByteArray): VaultContent {
        val encrypted = com.aion.vault.security.encryption.EncryptedData(
            nonce = Base64Codec.decode(envelope.nonceBase64),
            ciphertext = Base64Codec.decode(envelope.ciphertextBase64)
        )
        val json = AesGcmCipher.decrypt(encrypted, dek, AadBuilder.build(envelope))
        return serializer.deserializeContent(String(json, Charsets.UTF_8))
    }

    /** Encapsula a DEK com uma KEK usando AES-256-GCM. */
    private fun wrapDek(dek: ByteArray, kek: ByteArray, aad: ByteArray): WrappedKey {
        val wrapped = AesGcmCipher.encrypt(dek, kek, aad)
        return WrappedKey(
            ivBase64 = Base64Codec.encode(wrapped.nonce),
            ciphertextBase64 = Base64Codec.encode(wrapped.ciphertext)
        )
    }

    /** Desencapsula a DEK. Falha de tag vira erro de senha inválida. */
    private fun unwrapDek(wrap: WrappedKey, kek: ByteArray, aad: ByteArray): ByteArray = try {
        AesGcmCipher.decrypt(
            com.aion.vault.security.encryption.EncryptedData(
                nonce = Base64Codec.decode(wrap.ivBase64),
                ciphertext = Base64Codec.decode(wrap.ciphertextBase64)
            ),
            kek,
            aad
        )
    } catch (error: VaultError.IntegrityFailure) {
        throw VaultError.InvalidMasterPassword()
    }

    /** Cria uma nova versão do envelope com a lista atual de credenciais. */
    private fun persistCredentials(updated: List<Credential>) {
        val envelope = currentEnvelope ?: throw VaultError.VaultLocked()
        val dek = sessionKeys.get()
        try {
            val version = envelope.logicalVersion + 1
            val aad = AadBuilder.build(
                FORMAT_VERSION, envelope.vaultId, version, envelope.algorithm, envelope.kdf
            )
            val encrypted = AesGcmCipher.encrypt(
                serializer.serializeContent(VaultContent(updated)).toByteArray(Charsets.UTF_8), dek, aad
            )
            val next = envelope.copy(
                logicalVersion = version,
                updatedAt = time.nowMillis(),
                nonceBase64 = Base64Codec.encode(encrypted.nonce),
                ciphertextBase64 = Base64Codec.encode(encrypted.ciphertext)
            )
            fileStore.writeEnvelope(next).getOrThrow()
            fileStore.writePendingEnvelope(next).getOrThrow()
            currentEnvelope = next
            credentialsState.value = updated
            publishEnvelope(next)
        } finally {
            dek.fill(0)
        }
    }

    /** Dispara a sincronização sem transformar falha de rede em erro da operação local. */
    private fun publishEnvelope(envelope: VaultEnvelope) {
        syncState.value = if (accountState.value?.isDemo == true) SyncState.SYNCED else SyncState.PENDING
        enqueueRetry()
    }

    /** Agenda tentativa persistente de sincronização via WorkManager. */
    private fun enqueueRetry() {
        val request = OneTimeWorkRequestBuilder<VaultSyncWorker>().build()
        workManager.enqueue(request)
    }

    /** Garante que existe conta autenticada. */
    private fun requireUnlockedAccount() {
        if (accountState.value == null) throw VaultError.VaultLocked()
    }

    /** Garante que a DEK está em memória. */
    private fun requireUnlocked() {
        requireUnlockedAccount()
        if (!sessionKeys.isUnlocked()) throw VaultError.VaultLocked()
    }
}
