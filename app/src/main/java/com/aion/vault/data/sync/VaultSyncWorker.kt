package com.aion.vault.data.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.aion.vault.AionVaultApplication

/**
 * Worker de retentativa de sincronização.
 *
 * O WorkManager sobrevive a reinício do processo e a queda de rede. O worker nunca recebe
 * credenciais: ele apenas pede ao repositório para reenviar o envelope pendente já cifrado.
 */
class VaultSyncWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val repository = (applicationContext as AionVaultApplication).container.repository
        return if (repository.retryPendingSync().isSuccess) Result.success() else Result.retry()
    }
}
