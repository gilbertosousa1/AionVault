package com.aion.vault.presentation.viewmodel

import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aion.vault.BuildConfig
import com.aion.vault.core.error.VaultError
import com.aion.vault.di.AppContainer
import com.aion.vault.domain.repository.VaultRepository
import com.aion.vault.domain.validation.CredentialValidator
import com.aion.vault.security.keymanagement.RecoveryKeyGenerator
import com.aion.vault.core.util.secretBytes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Estado da tela de autenticação e desbloqueio. */
data class AuthUiState(
    /** Operação em andamento. */
    val loading: Boolean = false,
    /** Mensagem de erro já segura para exibição. */
    val error: String? = null,
    /** true quando já existe cofre nesta conta. */
    val vaultExists: Boolean? = null,
    /** Chave de recuperação gerada na criação; mostrada uma única vez. */
    val recoveryKey: String? = null,
    /** Rota de destino quando a operação termina. */
    val navigateTo: String? = null
)

/**
 * ViewModel das telas de login, criação do cofre e desbloqueio.
 *
 * Nunca guarda senha em propriedade do ViewModel: converte para bytes, usa e apaga.
 * A única exceção é o campo de texto do Compose enquanto o usuário digita.
 */
class AuthViewModel(
    private val repository: VaultRepository,
    private val container: AppContainer
) : ViewModel() {

    /** Estado observado pela interface. */
    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    /** Habilita o botão de modo local apenas em builds de debug. */
    val isDemoAvailable: Boolean = BuildConfig.ENABLE_LOCAL_DEMO

    /** Entra no modo local de demonstração. */
    fun signInDemo() = viewModelScope.launch {
        runStep {
            repository.signInDemo().getOrThrow()
            _uiState.value = _uiState.value.copy(vaultExists = repository.vaultExists(), navigateTo = "unlock")
        }
    }

    /** Entra com Google e verifica se já existe cofre. */
    fun signInGoogle() = viewModelScope.launch {
        runStep {
            repository.signInGoogle().getOrThrow()
            _uiState.value = _uiState.value.copy(vaultExists = repository.vaultExists(), navigateTo = "unlock")
        }
    }

    /** Cria um cofre novo e devolve a chave de recuperação ao estado. */
    fun createVault(masterPassword: String, confirmation: String) = viewModelScope.launch {
        runStep {
            CredentialValidator.validateMasterPassword(masterPassword, confirmation)
            val recovery = RecoveryKeyGenerator.generate()
            val masterBytes = secretBytes(masterPassword.toByteArray(Charsets.UTF_8))
            val recoveryBytes = secretBytes(RecoveryKeyGenerator.normalize(recovery))
            try {
                repository.createVault(masterBytes.value(), recoveryBytes.value()).getOrThrow()
            } finally {
                masterBytes.close()
                recoveryBytes.close()
            }
            _uiState.value = _uiState.value.copy(recoveryKey = recovery, vaultExists = true)
        }
    }

    /** Abre o cofre com a senha mestra. */
    fun unlockWithMaster(password: String) = viewModelScope.launch {
        runStep {
            val bytes = secretBytes(password.toByteArray(Charsets.UTF_8))
            try {
                repository.unlockWithMaster(bytes.value()).getOrThrow()
            } finally {
                bytes.close()
            }
            _uiState.value = _uiState.value.copy(navigateTo = "vault_list")
        }
    }

    /** Abre o cofre com a chave de recuperação. */
    fun unlockWithRecovery(key: String) = viewModelScope.launch {
        runStep {
            val bytes = secretBytes(RecoveryKeyGenerator.normalize(key))
            try {
                repository.unlockWithRecovery(bytes.value()).getOrThrow()
            } finally {
                bytes.close()
            }
            _uiState.value = _uiState.value.copy(navigateTo = "vault_list")
        }
    }

    /** Solicita biometria e desbloqueia usando a chave local do Keystore. */
    fun unlockWithBiometric(activity: FragmentActivity) {
        val cipher = container.localUnlockCipher()
        if (cipher == null) {
            _uiState.value = _uiState.value.copy(error = "Biometria ainda não foi habilitada neste aparelho.")
            return
        }
        _uiState.value = _uiState.value.copy(loading = true, error = null)
        container.biometricGateway.authenticate(
            activity = activity,
            title = "Desbloquear AION Vault",
            subtitle = "Autentique para usar a chave deste dispositivo.",
            cipher = cipher,
            onSuccess = { authenticated ->
                viewModelScope.launch {
                    runStep {
                        repository.unlockWithLocalCipher(authenticated).getOrThrow()
                        _uiState.value = _uiState.value.copy(navigateTo = "vault_list")
                    }
                }
            },
            onError = { error ->
                _uiState.value = _uiState.value.copy(loading = false, error = safeMessage(error))
            }
        )
    }

    /** Habilita desbloqueio biométrico usando a DEK já carregada. */
    fun enableBiometric(activity: FragmentActivity) {
        val cipher = container.localKeyManager.encryptCipher()
        container.biometricGateway.authenticate(
            activity = activity,
            title = "Habilitar biometria",
            subtitle = "A chave do cofre será protegida pelo Keystore.",
            cipher = cipher,
            onSuccess = { authenticated ->
                viewModelScope.launch {
                    runCatching { repository.provisionLocalUnlock(authenticated).getOrThrow() }
                        .onFailure { _uiState.value = _uiState.value.copy(error = safeMessage(it)) }
                }
            },
            onError = { error ->
                _uiState.value = _uiState.value.copy(error = safeMessage(error))
            }
        )
    }

    /** Depois da criação, confirma que a chave de recuperação foi guardada. */
    fun recoveryKeySaved() {
        _uiState.value = _uiState.value.copy(recoveryKey = null, navigateTo = "vault_list")
    }

    /** true quando há desbloqueio biométrico provisionado neste aparelho. */
    fun canUseLocalUnlock(): Boolean = repository.canUseLocalUnlock()

    /** Limpa a rota de navegação depois que o Compose a consumiu. */
    fun consumeNavigation() {
        _uiState.value = _uiState.value.copy(navigateTo = null)
    }

    /** Limpa a mensagem de erro. */
    fun clearError() {
        _uiState.value = _uiState.value.copy(error = null)
    }

    /** Executa um bloco com loading e mensagem de erro padronizada. */
    private inline fun runStep(block: () -> Unit) {
        _uiState.value = _uiState.value.copy(loading = true, error = null)
        try {
            block()
        } catch (error: Throwable) {
            _uiState.value = _uiState.value.copy(error = safeMessage(error))
        } finally {
            _uiState.value = _uiState.value.copy(loading = false)
        }
    }

    /** Converte erro de domínio em texto curto, sem detalhes de implementação. */
    private fun safeMessage(error: Throwable): String = when (error) {
        is VaultError -> error.message ?: "Não foi possível concluir a operação."
        else -> "Não foi possível concluir a operação."
    }
}
