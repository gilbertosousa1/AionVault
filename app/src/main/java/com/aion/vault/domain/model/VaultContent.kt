package com.aion.vault.domain.model

import kotlinx.serialization.Serializable

/** Conteúdo descriptografado do cofre. Só existe em memória enquanto o cofre está aberto. */
@Serializable
data class VaultContent(
    /** Lista de credenciais. A ordem de exibição é a ordem desta lista. */
    val credentials: List<Credential> = emptyList()
)
