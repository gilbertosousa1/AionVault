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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aion.vault.presentation.components.ErrorText
import com.aion.vault.presentation.components.InfoText
import com.aion.vault.presentation.components.PrimaryButton
import com.aion.vault.presentation.components.ScreenTitle
import com.aion.vault.presentation.components.SecureScreen
import com.aion.vault.presentation.components.SecondaryButton
import com.aion.vault.presentation.components.VaultTextField
import com.aion.vault.presentation.viewmodel.AuthViewModel

/** Tela inicial: escolha de conta Google ou modo local de teste. */
@Composable
fun LoginScreen(viewModel: AuthViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Column(Modifier.padding(24.dp)) {
        ScreenTitle("AION Vault")
        InfoText("Cofre pessoal de credenciais. O arquivo é cifrado antes de sair do aparelho.")
        Spacer(Modifier.height(16.dp))
        PrimaryButton("Entrar com Google", viewModel::signInGoogle, enabled = !state.loading)
        if (viewModel.isDemoAvailable) {
            SecondaryButton("Usar modo local (testes no emulador)", viewModel::signInDemo, enabled = !state.loading)
            InfoText("Modo local não acessa o Drive e serve apenas para validar o aplicativo.")
        }
        ErrorText(state.error)
    }
}

/** Tela de criação do cofre: senha mestra e chave de recuperação. */
@Composable
fun CreateMasterScreen(activity: FragmentActivity, viewModel: AuthViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var password by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }

    SecureScreen(activity) {
        Column(Modifier.padding(24.dp)) {
            ScreenTitle("Criar cofre")
            InfoText("A senha mestra é a raiz de segurança. Ela não é enviada ao Google e não pode ser recuperada.")
            VaultTextField("Senha mestra", password, { password = it }, isPassword = true, passwordVisible = visible)
            VaultTextField("Confirme a senha mestra", confirmation, { confirmation = it }, isPassword = true, passwordVisible = visible)
            SecondaryButton(if (visible) "Ocultar senhas" else "Mostrar senhas", onClick = { visible = !visible })

            val recovery = state.recoveryKey
            if (recovery == null) {
                PrimaryButton(
                    "Criar cofre protegido",
                    { viewModel.createVault(password, confirmation) },
                    enabled = !state.loading
                )
            } else {
                Card(Modifier.padding(vertical = 12.dp)) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Chave de recuperação", style = MaterialTheme.typography.titleMedium)
                        InfoText("Guarde esta chave fora do aplicativo. Ela será mostrada apenas agora.")
                        Text(recovery, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyLarge)
                        Spacer(Modifier.height(8.dp))
                        SecondaryButton("Habilitar biometria neste aparelho", onClick = { viewModel.enableBiometric(activity) })
                        PrimaryButton("Já guardei a chave", viewModel::recoveryKeySaved)
                    }
                }
            }
            ErrorText(state.error)
        }
    }
}

/** Tela de desbloqueio: biometria, senha mestra ou chave de recuperação. */
@Composable
fun UnlockScreen(
    activity: FragmentActivity,
    viewModel: AuthViewModel,
    onCreateVault: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var password by remember { mutableStateOf("") }
    var recovery by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }

    SecureScreen(activity) {
        Column(Modifier.padding(24.dp)) {
            ScreenTitle("Desbloquear cofre")
            if (state.vaultExists == false) {
                InfoText("Nenhum cofre encontrado. Crie um cofre para começar.")
                PrimaryButton("Criar cofre", onCreateVault)
            }

            if (viewModel.canUseLocalUnlock()) {
                PrimaryButton("Desbloquear com biometria", { viewModel.unlockWithBiometric(activity) })
                InfoText("Ou use a senha mestra / chave de recuperação abaixo.")
            }

            VaultTextField("Senha mestra", password, { password = it }, isPassword = true, passwordVisible = passwordVisible)
            SecondaryButton(if (passwordVisible) "Ocultar senha" else "Mostrar senha", onClick = { passwordVisible = !passwordVisible })
            PrimaryButton("Desbloquear", { viewModel.unlockWithMaster(password) }, enabled = !state.loading)

            Spacer(Modifier.height(16.dp))
            VaultTextField("Chave de recuperação", recovery, { recovery = it }, isPassword = true)
            SecondaryButton("Desbloquear com chave de recuperação", onClick = { viewModel.unlockWithRecovery(recovery) })

            ErrorText(state.error)
        }
    }
}
