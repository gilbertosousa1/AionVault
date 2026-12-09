package com.aion.vault

import android.app.Application
import com.aion.vault.di.AppContainer

/**
 * Aplicação do AION Vault.
 *
 * Cria o container de dependências uma única vez por processo. O container não guarda
 * senha mestra, chave de recuperação, DEK em texto puro nem credenciais descriptografadas.
 */
class AionVaultApplication : Application() {

    /** Container compartilhado por telas e pelo Worker de sincronização. */
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
