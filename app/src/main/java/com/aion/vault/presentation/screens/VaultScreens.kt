package com.aion.vault.presentation.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import com.aion.vault.domain.model.SyncState
import com.aion.vault.domain.repository.ConflictStrategy
import com.aion.vault.presentation.components.ErrorText
import com.aion.vault.presentation.components.InfoText
import com.aion.vault.presentation.components.PrimaryButton
import com.aion.vault.presentation.components.ScreenTitle
import com.aion.vault.presentation.components.SecureScreen
import com.aion.vault.presentation.components.SecondaryButton
import com.aion.vault.presentation.viewmodel.VaultViewModel

/** Texto amigável para cada estado de sincronização. */
private fun syncLabel(state: SyncState): String = when (state) {
    SyncState.SYNCED -> "Sincronizado"
    SyncState.PENDING -> "Pendente de sincronização"
    SyncState.SYNCING -> "Sincronizando…"
    SyncState.ERROR -> "Falha na sincronização"
    SyncState.CONFLICT -> "Conflito detectado"
}

/** Lista de credenciais e ações globais do cofre. */
@Composable
fun VaultListScreen(
    activity: FragmentActivity,
    viewModel: VaultViewModel,
    onView: (String) -> Unit,
    onNew: () -> Unit
) {
    val credentials by viewModel.credentials.collectAsStateWithLifecycle()
    val sync by viewModel.syncState.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    SecureScreen(activity) {
        Column(Modifier.padding(16.dp).fillMaxSize()) {
            ScreenTitle("Minhas credenciais")
            InfoText("Estado: ${syncLabel(sync)}")

            if (sync == SyncState.CONFLICT) {
                Card(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    Column(Modifier.padding(12.dp)) {
                        Text("O cofre foi alterado em outro dispositivo.", style = MaterialTheme.typography.titleMedium)
                        InfoText("Escolha qual versão deve prevalecer. Nenhuma mesclagem automática será feita.")
                        Row {
                            Button(onClick = { viewModel.resolveConflict(ConflictStrategy.KEEP_LOCAL) }) { Text("Manter local") }
                            Spacer(Modifier.padding(4.dp))
                            Button(onClick = { viewModel.resolveConflict(ConflictStrategy.USE_REMOTE) }) { Text("Usar remota") }
                        }
                    }
                }
            }

            PrimaryButton("Nova credencial", onNew)
            SecondaryButton("Sincronizar agora", onClick = { viewModel.syncNow() })
            SecondaryButton("Bloquear cofre", viewModel::lock)

            Spacer(Modifier.height(8.dp))
            LazyColumn(Modifier.fillMaxSize()) {
                items(credentials, key = { it.id }) { item ->
                    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Column(Modifier.padding(12.dp)) {
                            Text(item.description, style = MaterialTheme.typography.titleMedium)
                            Text(item.url, style = MaterialTheme.typography.bodyMedium)
                            Text(item.login, style = MaterialTheme.typography.bodySmall)
                            Button(onClick = { onView(item.id) }) { Text("Ver dados") }
                        }
                    }
                }
            }
            ErrorText(uiState.error)
        }
    }
}

/** Tela de consulta protegida: campos bloqueados e senha mascarada. */
@Composable
fun CredentialDetailsScreen(
    activity: FragmentActivity,
    viewModel: VaultViewModel,
    id: String,
    onEdit: (String) -> Unit,
    onBack: () -> Unit
) {
    val credentials by viewModel.credentials.collectAsStateWithLifecycle()
    val item = credentials.firstOrNull { it.id == id }
    var passwordVisible by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }

    SecureScreen(activity) {
        Column(Modifier.padding(24.dp)) {
            ScreenTitle("Detalhes da credencial")
            if (item == null) {
                InfoText("Credencial não encontrada no cofre aberto.")
            } else {
                InfoText("Descrição: ${item.description}")
                InfoText("Endereço: ${item.url}")
                InfoText("Login: ${item.login}")
                InfoText("Senha: ${if (passwordVisible) item.password else "••••••••"}")
                SecondaryButton(if (passwordVisible) "Ocultar senha" else "Mostrar senha", onClick = { passwordVisible = !passwordVisible })
                PrimaryButton("Editar", onClick = { onEdit(item.id) })
                SecondaryButton("Excluir", onClick = { showDelete = true })
            }
            SecondaryButton("Voltar", onBack)

            if (showDelete && item != null) {
                AlertDialog(
                    onDismissRequest = { showDelete = false },
                    title = { Text("Excluir credencial?") },
                    text = { Text("A exclusão será gravada no cofre e sincronizada.") },
                    confirmButton = {
                        Button(onClick = {
                            viewModel.delete(item.id)
                            showDelete = false
                            onBack()
                        }) { Text("Excluir") }
                    },
                    dismissButton = { Button(onClick = { showDelete = false }) { Text("Cancelar") } }
                )
            }
        }
    }
}
