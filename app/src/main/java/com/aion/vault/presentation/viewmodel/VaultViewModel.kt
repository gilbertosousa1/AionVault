package com.aion.vault.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aion.vault.core.error.VaultError
import com.aion.vault.domain.model.Credential
import com.aion.vault.domain.model.SyncState
import com.aion.vault.domain.repository.ConflictStrategy
import com.aion.vault.domain.repository.VaultRepository
import com.aion.vault.domain.validation.CredentialValidator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

/** Rascunho de cadastro ou edição, mantido em memória até a confirmação DE/PARA. */
data class CredentialDraft(
    /** Valor original, quando estamos editando. */
    val before: Credential?,
    /** Id estável da credencial. */
    val id: String,
    /** Endereço digitado. */
    val url: String = "",
    /** Login digitado. */
    val login: String = "",
    /** Senha digitada. */
    val password: String = "",
    /** Descrição digitada. */
    val description: String = ""
)

/** Estado da tela de confirmação. */
data class ConfirmationState(
    /** Valores anteriores. */
    val before: Credential?,
    /** Valores novos. */
    val after: Credential
)

/** Estado geral das telas do cofre. */
data class VaultUiState(
    /** Erro seguro para exibição. */
    val error: String? = null,
    /** Rascunho atual. */
    val draft: CredentialDraft? = null,
    /** Comparação DE/PARA pronta para confirmação. */
    val confirmation: ConfirmationState? = null,
    /** Rota de navegação pendente. */
    val navigateTo: String? = null
)

/**
 * ViewModel das telas de listagem, consulta, cadastro, edição e confirmação.
 *
 * Regras aplicadas:
 * - `Salvar` apenas abre a comparação DE/PARA e não persiste nada;
 * - `Cancelar` descarta o rascunho sem tocar no objeto original;
 * - `Confirmar` é a única operação que grava e sincroniza.
 */
class VaultViewModel(private val repository: VaultRepository) : ViewModel() {

    /** Credenciais em memória. */
    val credentials: StateFlow<List<Credential>> = repository.credentialsFlow()

    /** Estado de sincronização. */
    val syncState: StateFlow<SyncState> = repository.syncStateFlow()

    /** Estado transitório da interface. */
    private val _uiState = MutableStateFlow(VaultUiState())
    val uiState: StateFlow<VaultUiState> = _uiState.asStateFlow()

    /** Inicia um rascunho de novo registro. */
    fun startNew() {
        _uiState.value = _uiState.value.copy(
            draft = CredentialDraft(before = null, id = UUID.randomUUID().toString()),
            confirmation = null
        )
    }

    /** Inicia um rascunho a partir de uma credencial existente. */
    fun startEdit(id: String) {
        val original = credentials.value.firstOrNull { it.id == id } ?: return
        _uiState.value = _uiState.value.copy(
            draft = CredentialDraft(
                before = original,
                id = original.id,
                url = original.url,
                login = original.login,
                password = original.password,
                description = original.description
            ),
            confirmation = null
        )
    }

    /** Atualiza um campo do rascunho. */
    fun updateDraft(field: DraftField, value: String) {
        val draft = _uiState.value.draft ?: return
        _uiState.value = _uiState.value.copy(
            draft = when (field) {
                DraftField.URL -> draft.copy(url = value)
                DraftField.LOGIN -> draft.copy(login = value)
                DraftField.PASSWORD -> draft.copy(password = value)
                DraftField.DESCRIPTION -> draft.copy(description = value)
            }
        )
    }

    /** Valida o rascunho e abre a tela de comparação, sem gravar. */
    fun saveAndConfirm() = viewModelScope.launch {
        val draft = _uiState.value.draft ?: return@launch
        val candidate = draft.toCredential()
        runStep {
            CredentialValidator.validate(candidate)
            _uiState.value = _uiState.value.copy(
                confirmation = ConfirmationState(before = draft.before, after = candidate),
                navigateTo = "confirm"
            )
        }
    }

    /** Confirma a alteração: única operação que persiste e sincroniza. */
    fun confirmChanges() = viewModelScope.launch {
        val confirmation = _uiState.value.confirmation ?: return@launch
        runStep {
            if (confirmation.before == null) {
                repository.addCredential(confirmation.after).getOrThrow()
            } else {
                repository.updateCredential(confirmation.after).getOrThrow()
            }
            resetDraft()
            _uiState.value = _uiState.value.copy(navigateTo = "vault_list")
        }
    }

    /** Volta da confirmação para edição sem descartar o rascunho. */
    fun backToEdit() {
        _uiState.value = _uiState.value.copy(confirmation = null, navigateTo = "edit_draft")
    }

    /** Descarta o rascunho e volta para a listagem. */
    fun cancelEdit() {
        resetDraft()
        _uiState.value = _uiState.value.copy(navigateTo = "vault_list")
    }

    /** Exclui uma credencial. A confirmação em si é feita pelo diálogo da tela. */
    fun delete(id: String) = viewModelScope.launch {
        runStep { repository.deleteCredential(id).getOrThrow() }
    }

    /** Bloqueia o cofre e limpa os dados sensíveis da memória. */
    fun lock() {
        repository.lock()
        resetDraft()
        _uiState.value = _uiState.value.copy(navigateTo = "login")
    }

    /** Dispara sincronização manual. */
    fun syncNow() = viewModelScope.launch {
        runStep { repository.syncNow().getOrThrow() }
    }

    /** Resolve conflito remoto. */
    fun resolveConflict(strategy: ConflictStrategy) = viewModelScope.launch {
        runStep { repository.resolveConflict(strategy).getOrThrow() }
    }

    /** Exporta o envelope criptografado. */
    suspend fun exportBackup(): Result<String> = repository.exportEncryptedBackup()

    /** Importa um envelope criptografado. */
    fun importBackup(content: String) = viewModelScope.launch {
        runStep { repository.importEncryptedBackup(content).getOrThrow() }
    }

    /** Consome a rota de navegação. */
    fun consumeNavigation() {
        _uiState.value = _uiState.value.copy(navigateTo = null)
    }

    /** Limpa erro exibido. */
    fun clearError() {
        _uiState.value = _uiState.value.copy(error = null)
    }

    /** Zera rascunho e confirmação. */
    private fun resetDraft() {
        _uiState.value = _uiState.value.copy(draft = null, confirmation = null)
    }

    /** Executa bloco com tratamento padronizado de erro. */
    private inline fun runStep(block: () -> Unit) {
        try {
            block()
        } catch (error: Throwable) {
            _uiState.value = _uiState.value.copy(
                error = when (error) {
                    is VaultError -> error.message ?: "Não foi possível concluir a operação."
                    else -> "Não foi possível concluir a operação."
                }
            )
        }
    }
}

/** Campos editáveis de uma credencial. */
enum class DraftField { URL, LOGIN, PASSWORD, DESCRIPTION }

/** Constrói uma [Credential] a partir do rascunho, sem gerar novo id. */
private fun CredentialDraft.toCredential(): Credential = Credential(
    id = id,
    url = url,
    login = login,
    password = password,
    description = description,
    createdAt = before?.createdAt ?: 0L,
    updatedAt = before?.updatedAt ?: 0L
)
