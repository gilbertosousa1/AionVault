package com.aion.vault.presentation.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aion.vault.domain.model.Credential
import com.aion.vault.presentation.components.ErrorText
import com.aion.vault.presentation.components.InfoText
import com.aion.vault.presentation.components.PrimaryButton
import com.aion.vault.presentation.components.ScreenTitle
import com.aion.vault.presentation.components.SecureScreen
import com.aion.vault.presentation.components.SecondaryButton
import com.aion.vault.presentation.components.VaultTextField
import com.aion.vault.presentation.viewmodel.CredentialDraft
import com.aion.vault.presentation.viewmodel.DraftField
import com.aion.vault.presentation.viewmodel.VaultViewModel

/** Formulário de cadastro e edição. */
@Composable
fun CredentialFormScreen(
    activity: FragmentActivity,
    viewModel: VaultViewModel,
    title: String,
    onCancel: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val draft: CredentialDraft = uiState.draft ?: return

    SecureScreen(activity) {
        Column(Modifier.padding(24.dp)) {
            ScreenTitle(title)
            VaultTextField("Descrição", draft.description, { viewModel.updateDraft(DraftField.DESCRIPTION, it) })
            VaultTextField("Endereço do site", draft.url, { viewModel.updateDraft(DraftField.URL, it) })
            VaultTextField("Login", draft.login, { viewModel.updateDraft(DraftField.LOGIN, it) })
            VaultTextField("Senha", draft.password, { viewModel.updateDraft(DraftField.PASSWORD, it) }, isPassword = true)

            InfoText("Salvar abre a comparação DE/PARA. Nada é gravado antes da confirmação.")
            PrimaryButton("Salvar", viewModel::saveAndConfirm)
            SecondaryButton("Cancelar", onCancel)
            ErrorText(uiState.error)
        }
    }
}

/** Comparação DE/PARA com senha mascarada por padrão. */
@Composable
fun CredentialConfirmationScreen(
    activity: FragmentActivity,
    viewModel: VaultViewModel,
    onBack: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val confirmation = uiState.confirmation ?: return
    var reveal by remember { mutableStateOf(false) }

    SecureScreen(activity) {
        Column(Modifier.padding(24.dp)) {
            ScreenTitle("Confirmar alteração")
            InfoText("Nada foi gravado ainda. Confira os valores antes de confirmar.")

            ComparisonCard("DE", confirmation.before, reveal)
            Spacer(Modifier.height(8.dp))
            ComparisonCard("PARA", confirmation.after, reveal)

            SecondaryButton(if (reveal) "Ocultar senhas" else "Mostrar senhas", onClick = { reveal = !reveal })
            PrimaryButton("Confirmar alteração", viewModel::confirmChanges)
            SecondaryButton("Voltar para edição", onBack)
            ErrorText(uiState.error)
        }
    }
}

/** Cartão com os quatro campos de uma versão da credencial. */
@Composable
private fun ComparisonCard(label: String, credential: Credential?, reveal: Boolean) {
    Card(Modifier.padding(vertical = 4.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text(label, style = MaterialTheme.typography.titleMedium)
            if (credential == null) {
                InfoText("Nenhum valor anterior (novo registro).")
            } else {
                InfoText("Endereço: ${credential.url}")
                InfoText("Login: ${credential.login}")
                InfoText("Senha: ${if (reveal) credential.password else "••••••••"}")
                InfoText("Descrição: ${credential.description}")
            }
        }
    }
}
