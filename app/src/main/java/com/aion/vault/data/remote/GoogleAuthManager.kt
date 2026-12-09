package com.aion.vault.data.remote

import android.content.MutableContextWrapper
import android.util.Base64
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.IntentSenderRequest
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetCredentialResponse
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import androidx.fragment.app.FragmentActivity
import com.aion.vault.core.error.VaultError
import com.aion.vault.domain.model.AccountIdentity
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.tasks.Tasks
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.security.SecureRandom
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Token de acesso ao Drive mantido apenas na memória do processo.
 *
 * Nunca gravar este valor em DataStore, SharedPreferences, arquivo, log ou crash report.
 */
class InMemoryDriveTokenProvider : DriveTokenProvider {

    /** Token vigente, ou null quando ainda não houve autorização. */
    @Volatile
    private var token: String? = null

    override suspend fun accessToken(): Result<String> =
        token?.let { Result.success(it) }
            ?: Result.failure(VaultError.DriveAuthorizationFailure())

    /** Guarda o token recebido do GIS. */
    fun set(value: String) {
        token = value
    }

    override fun clear() {
        token = null
    }
}

/**
 * Autenticação Google com duas APIs distintas.
 *
 * - Credential Manager: identifica a conta e devolve o ID token.
 * - AuthorizationClient: autoriza o escopo `drive.file` e devolve o access token.
 *
 * Nenhum token é gravado. O ID token é usado apenas para ler sub/e-mail/nome para exibição
 * e para associar o cofre à conta; a validade criptográfica do cofre não depende dele.
 */
class GoogleAuthManager(
    private val activityProvider: () -> FragmentActivity,
    private val webClientId: String,
    private val tokenProvider: InMemoryDriveTokenProvider
) {

    companion object {
        /** Escopo mínimo: apenas arquivos criados ou abertos por este app. */
        private const val DRIVE_FILE_SCOPE = "https://www.googleapis.com/auth/drive.file"
    }

    /** Activity atual, fornecida pelo container quando a tela é criada. */
    private val activity: FragmentActivity
        get() = activityProvider()

    /** Gerenciador de credenciais do AndroidX. */
    private val credentialManager by lazy { CredentialManager.create(activity) }

    /** Launcher do fluxo de consentimento do GIS. */
    private var authorizationLauncher: ActivityResultLauncher<IntentSenderRequest>? = null

    /** Continuação suspensa enquanto o usuário aceita o consentimento. */
    private var pendingAuthorization: kotlin.coroutines.Continuation<AuthorizationResult>? = null

    /** Gerador de nonce do ID token. */
    private val secureRandom = SecureRandom()

    /** Deve ser chamado em `onCreate`, antes de qualquer autorização. */
    fun register() {
        authorizationLauncher = activity.registerForActivityResult(
            ActivityResultContracts.StartIntentSenderForResult()
        ) { result ->
            val continuation = pendingAuthorization
            pendingAuthorization = null
            if (continuation == null) return@registerForActivityResult
            try {
                val authorizationResult = Identity.getAuthorizationClient(activity)
                    .getAuthorizationResultFromIntent(result.data)
                continuation.resume(authorizationResult)
            } catch (error: ApiException) {
                continuation.resumeWithException(VaultError.DriveAuthorizationFailure(error))
            }
        }
    }

    /** Executa login social e autorização do Drive. */
    suspend fun signIn(): Result<AccountIdentity> = runCatching {
        val identity = signInWithCredentialManager()
        authorizeDrive()
        identity
    }

    /** Entra com Google e lê os dados públicos do perfil. */
    private suspend fun signInWithCredentialManager(): AccountIdentity = withContext(Dispatchers.Main) {
        val context = MutableContextWrapper(activity)
        val response = tryAuthorizedAccount(context)
            ?: tryAnyAccount(context)
            ?: throw VaultError.GoogleSignInFailure()

        val credential = response.credential
        if (credential !is CustomCredential ||
            credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
        ) {
            throw VaultError.GoogleSignInFailure()
        }

        val googleCredential = GoogleIdTokenCredential.createFrom(credential.data)
        parseIdentityFromIdToken(googleCredential.idToken)
    }

    /** Tenta o bottom sheet com contas já autorizadas. */
    private suspend fun tryAuthorizedAccount(context: MutableContextWrapper): GetCredentialResponse? =
        try {
            val option = GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(true)
                .setServerClientId(webClientId)
                .setAutoSelectEnabled(true)
                .setNonce(newNonce())
                .build()
            credentialManager.getCredential(context, GetCredentialRequest.Builder().addCredentialOption(option).build())
        } catch (_: NoCredentialException) {
            null
        }

    /** Tenta novamente sem filtro, para permitir conta nova. */
    private suspend fun tryAnyAccount(context: MutableContextWrapper): GetCredentialResponse? =
        try {
            val option = GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(false)
                .setServerClientId(webClientId)
                .setNonce(newNonce())
                .build()
            credentialManager.getCredential(context, GetCredentialRequest.Builder().addCredentialOption(option).build())
        } catch (error: GetCredentialException) {
            throw VaultError.GoogleSignInFailure(error)
        }

    /** Autoriza `drive.file`, tratando o caso em que o consentimento precisa de UI. */
    private suspend fun authorizeDrive() = withContext(Dispatchers.IO) {
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(DRIVE_FILE_SCOPE)))
            .build()

        val result = Tasks.await(Identity.getAuthorizationClient(activity).authorize(request))
        val finalResult = if (result.hasResolution()) {
            val pendingIntent = result.pendingIntent
                ?: throw VaultError.DriveAuthorizationFailure()
            val launcher = authorizationLauncher
                ?: throw VaultError.DriveAuthorizationFailure()
            val awaited = suspendCancellableCoroutine<AuthorizationResult> { continuation ->
                pendingAuthorization = continuation
                launcher.launch(IntentSenderRequest.Builder(pendingIntent.intentSender).build())
                continuation.invokeOnCancellation { pendingAuthorization = null }
            }
            awaited
        } else {
            result
        }

        val accessToken = finalResult.accessToken
        if (accessToken.isNullOrBlank()) throw VaultError.DriveAuthorizationFailure()
        tokenProvider.set(accessToken)
    }

    /** Lê sub/e-mail/nome do payload do ID token. */
    private fun parseIdentityFromIdToken(idToken: String): AccountIdentity {
        val parts = idToken.split('.')
        require(parts.size >= 2) { "ID token inválido." }
        val payload = Base64.decode(parts[1], Base64.URL_SAFE or Base64.NO_PADDING)
        val element = Json.parseToJsonElement(String(payload, Charsets.UTF_8)).jsonObject
        val sub = element["sub"]?.jsonPrimitive?.content
            ?: throw VaultError.GoogleSignInFailure()
        return AccountIdentity(
            sub = sub,
            email = element["email"]?.jsonPrimitive?.content,
            displayName = element["name"]?.jsonPrimitive?.content,
            isDemo = false
        )
    }

    /** Gera nonce aleatório em Base64 URL-safe. */
    private fun newNonce(): String = Base64.encodeToString(
        ByteArray(32).also { secureRandom.nextBytes(it) },
        Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP
    )

    /** Limpa a sessão do Credential Manager e o token em memória. */
    suspend fun signOut() {
        runCatching { credentialManager.clearCredentialState(ClearCredentialStateRequest()) }
        tokenProvider.clear()
    }
}
