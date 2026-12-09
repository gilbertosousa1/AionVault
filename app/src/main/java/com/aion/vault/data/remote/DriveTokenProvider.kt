package com.aion.vault.data.remote

/**
 * Fonte do token de acesso ao Google Drive.
 *
 * O token é de curta duração e vive apenas em memória. Nunca é gravado em disco, logs ou
 * analytics. A cada chamada o provedor pode devolver um token renovado.
 */
interface DriveTokenProvider {
    /** Devolve o token vigente ou erro quando a autorização expirou. */
    suspend fun accessToken(): Result<String>

    /** Descarta o token em memória. */
    fun clear()
}
