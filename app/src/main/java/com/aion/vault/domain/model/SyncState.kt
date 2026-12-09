package com.aion.vault.domain.model

/** Estado da sincronização com o Google Drive. */
enum class SyncState {
    /** Última versão confirmada está no Drive. */
    SYNCED,
    /** Existe uma versão criptografada pendente, esperando rede ou fila. */
    PENDING,
    /** Upload em andamento. */
    SYNCING,
    /** Falha reiterada; o agendamento do WorkManager continua ativo. */
    ERROR,
    /** A versão remota divergiu da local. Gravação bloqueada até o usuário decidir. */
    CONFLICT
}
