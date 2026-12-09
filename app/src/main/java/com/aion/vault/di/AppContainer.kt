package com.aion.vault.di

import android.content.Context
import androidx.fragment.app.FragmentActivity
import com.aion.vault.BuildConfig
import com.aion.vault.data.local.InternalFileVaultStore
import com.aion.vault.data.remote.DriveRestClient
import com.aion.vault.data.remote.GoogleAuthManager
import com.aion.vault.data.remote.InMemoryDriveTokenProvider
import com.aion.vault.data.repository.VaultRepositoryImpl
import com.aion.vault.core.util.Base64Codec
import com.aion.vault.data.serialization.EnvelopeSerializer
import com.aion.vault.security.biometric.BiometricGateway
import com.aion.vault.security.keymanagement.LocalKeyManager
import com.aion.vault.security.memory.SessionKeyHolder
import java.io.File
import javax.crypto.Cipher

/**
 * Injeção de dependências manual.
 *
 * Mantido simples de propósito: um cofre pessoal não precisa de um framework de DI, e menos
 * dependências significa menos superfície de ataque e menos coisas para um dev jr. entender.
 */
class AppContainer(context: Context) {

    /** Contexto de aplicação, sem referência a Activity. */
    private val appContext: Context = context.applicationContext

    /** Serializador compartilhado. */
    private val serializer = EnvelopeSerializer

    /** Armazenamento interno de envelopes e metadados. */
    private val fileStore = InternalFileVaultStore(File(appContext.filesDir, "vault"), serializer)

    /** DEK viva apenas durante a sessão desbloqueada. */
    private val sessionKeys = SessionKeyHolder()

    /** Chave local não exportável do Android Keystore. */
    private val localKeys = LocalKeyManager()

    /** Token de acesso ao Drive em memória. */
    private val tokenProvider = InMemoryDriveTokenProvider()

    /** Activity atual, preenchida pela MainActivity. */
    private var currentActivity: FragmentActivity? = null

    /** Evita registrar o launcher do GIS mais de uma vez. */
    private var authRegistered = false

    /** Gerenciador de autenticação Google. */
    private val googleAuth = GoogleAuthManager(
        activityProvider = { currentActivity ?: error("Activity não disponível para autenticação.") },
        webClientId = BuildConfig.GOOGLE_WEB_CLIENT_ID,
        tokenProvider = tokenProvider
    )

    /** Cliente REST do Drive. */
    private val drive = DriveRestClient(tokenProvider)

    /** Repositório usado por todas as telas. */
    val repository: VaultRepositoryImpl = VaultRepositoryImpl(
        context = appContext,
        fileStore = fileStore,
        serializer = serializer,
        sessionKeys = sessionKeys,
        localKeys = localKeys,
        googleAuth = googleAuth,
        drive = drive,
        tokenProvider = tokenProvider
    )

    /** Gerenciador de BiometricPrompt. */
    val biometricGateway = BiometricGateway()

    /** Chave local, exposta apenas para a camada de apresentação montar o CryptoObject. */
    val localKeyManager: LocalKeyManager get() = localKeys

    /**
     * Cria o cipher de desbloqueio local já inicializado com o IV gravado no pacote.
     * Devolve null quando o usuário ainda não habilitou biometria.
     */
    fun localUnlockCipher(): Cipher? {
        val bundle = fileStore.readLocalBundle() ?: return null
        return localKeys.decryptCipher(Base64Codec.decode(bundle.wrappedDek.ivBase64))
    }

    /** Vincula a Activity e registra o fluxo de consentimento do Google. */
    fun attachActivity(activity: FragmentActivity) {
        currentActivity = activity
        if (!authRegistered) {
            googleAuth.register()
            authRegistered = true
        }
    }
}
