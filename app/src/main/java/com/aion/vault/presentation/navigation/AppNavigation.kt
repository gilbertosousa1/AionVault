package com.aion.vault.presentation.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.aion.vault.di.AppContainer
import com.aion.vault.presentation.screens.CreateMasterScreen
import com.aion.vault.presentation.screens.CredentialConfirmationScreen
import com.aion.vault.presentation.screens.CredentialDetailsScreen
import com.aion.vault.presentation.screens.CredentialFormScreen
import com.aion.vault.presentation.screens.LoginScreen
import com.aion.vault.presentation.screens.UnlockScreen
import com.aion.vault.presentation.screens.VaultListScreen
import com.aion.vault.presentation.viewmodel.AuthViewModel
import com.aion.vault.presentation.viewmodel.VaultViewModel

/** Fábrica de ViewModels com o container de dependências do aplicativo. */
class AionViewModelFactory(private val container: AppContainer) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = when {
        modelClass.isAssignableFrom(AuthViewModel::class.java) ->
            AuthViewModel(container.repository, container) as T
        modelClass.isAssignableFrom(VaultViewModel::class.java) ->
            VaultViewModel(container.repository) as T
        else -> throw IllegalArgumentException("ViewModel desconhecido: ${modelClass.name}")
    }
}

/** Grafo de navegação do AION Vault. */
@Composable
fun AionVaultApp(container: AppContainer) {
    val navController = rememberNavController()
    val factory = remember { AionViewModelFactory(container) }
    val authViewModel: AuthViewModel = viewModel(factory = factory)
    val vaultViewModel: VaultViewModel = viewModel(factory = factory)
    val authState by authViewModel.uiState.collectAsStateWithLifecycle()
    val vaultState by vaultViewModel.uiState.collectAsStateWithLifecycle()
    val activity = LocalContext.current as FragmentActivity

    // Eventos de navegação emitidos pelos ViewModels são consumidos uma única vez.
    LaunchedEffect(authState.navigateTo) {
        authState.navigateTo?.let { route ->
            navController.navigate(route)
            authViewModel.consumeNavigation()
        }
    }

    LaunchedEffect(vaultState.navigateTo) {
        vaultState.navigateTo?.let { route ->
            when (route) {
                "edit_draft" -> navController.navigate("credential_edit_draft")
                "login" -> navController.navigate("login") { popUpTo(0) }
                else -> navController.navigate(route)
            }
            vaultViewModel.consumeNavigation()
        }
    }

    NavHost(navController = navController, startDestination = "login") {
        composable("login") { LoginScreen(authViewModel) }

        composable("create_master") { CreateMasterScreen(activity, authViewModel) }

        composable("unlock") {
            UnlockScreen(
                activity = activity,
                viewModel = authViewModel,
                onCreateVault = { navController.navigate("create_master") }
            )
        }

        composable("vault_list") {
            VaultListScreen(
                activity = activity,
                viewModel = vaultViewModel,
                onView = { id -> navController.navigate("credential/$id") },
                onNew = { navController.navigate("credential_new") }
            )
        }

        composable("credential/{id}") { entry ->
            val id = entry.arguments?.getString("id").orEmpty()
            CredentialDetailsScreen(
                activity = activity,
                viewModel = vaultViewModel,
                id = id,
                onEdit = { navController.navigate("credential_edit/$it") },
                onBack = { navController.popBackStack() }
            )
        }

        composable("credential_new") {
            LaunchedEffect(Unit) { vaultViewModel.startNew() }
            CredentialFormScreen(
                activity = activity,
                viewModel = vaultViewModel,
                title = "Nova credencial",
                onCancel = { vaultViewModel.cancelEdit() }
            )
        }

        composable(
            route = "credential_edit/{id}",
            arguments = listOf(navArgument("id") { type = NavType.StringType })
        ) { entry ->
            val id = entry.arguments?.getString("id").orEmpty()
            LaunchedEffect(id) { vaultViewModel.startEdit(id) }
            CredentialFormScreen(
                activity = activity,
                viewModel = vaultViewModel,
                title = "Editar credencial",
                onCancel = { vaultViewModel.cancelEdit() }
            )
        }

        // Rota usada quando o usuário volta da confirmação: preserva o rascunho alterado.
        composable("credential_edit_draft") {
            CredentialFormScreen(
                activity = activity,
                viewModel = vaultViewModel,
                title = "Editar credencial",
                onCancel = { vaultViewModel.cancelEdit() }
            )
        }

        composable("confirm") {
            CredentialConfirmationScreen(
                activity = activity,
                viewModel = vaultViewModel,
                onBack = vaultViewModel::backToEdit
            )
        }
    }
}
