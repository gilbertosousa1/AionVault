package com.aion.vault.core.error

/**
 * Base dos erros de domínio do AION Vault.
 *
 * Um [VaultError] é sempre um erro de regra de negócio ou de segurança. Erros de sistema
 * (por exemplo, [java.io.IOException]) devem ser embrulhados em [Unknown] antes de chegar
 * à interface, para que a tela nunca precise conhecer detalhes de implementação.
 *
 * Nenhuma mensagem deste tipo pode conter senha, chave ou conteúdo de credencial.
 */
sealed class VaultError(message: String, cause: Throwable? = null) : Exception(message, cause) {

    /** A senha mestra ou chave de recuperação informada não derivou a chave correta. */
    class InvalidMasterPassword : VaultError("Senha mestra ou chave de recuperação inválida.")

    /** A autenticação GCM falhou: o envelope foi alterado ou está corrompido. */
    class IntegrityFailure(cause: Throwable? = null) :
        VaultError("Falha de integridade do cofre. O arquivo pode ter sido alterado.", cause)

    /** Não foi possível gerar ou usar material criptográfico local. */
    class KeystoreFailure(cause: Throwable? = null) :
        VaultError("Falha no cofre de chaves do dispositivo.", cause)

    /** A biometria foi invalidada (cadastro alterado) ou não está disponível. */
    class BiometricUnavailable(cause: Throwable? = null) :
        VaultError("Biometria indisponível ou invalidada.", cause)

    /** O usuário cancelou o desafio biométrico. Não é erro de segurança. */
    class BiometricCancelled : VaultError("Desbloqueio biométrico cancelado.")

    /** A conta Google autenticada não é a conta associada a este cofre. */
    class AccountMismatch : VaultError("Conta Google diferente da conta dona do cofre.")

    /** Não foi possível autenticar com o Google. */
    class GoogleSignInFailure(cause: Throwable? = null) :
        VaultError("Falha ao entrar com a conta Google.", cause)

    /** Não foi possível autorizar o acesso ao Google Drive. */
    class DriveAuthorizationFailure(cause: Throwable? = null) :
        VaultError("Falha ao autorizar o acesso ao Google Drive.", cause)

    /** O arquivo do cofre não existe no Drive desta conta. */
    class VaultNotFound : VaultError("Cofre não encontrado nesta conta Google.")

    /** O JSON do envelope é inválido ou é de uma versão que este app não entende. */
    class UnsupportedVaultFormat(cause: Throwable? = null) : VaultError("Formato de cofre não suportado.", cause)

    /** Divergência detectada: versão remota diferente da versão carregada. */
    class SyncConflict : VaultError("O cofre foi alterado em outro dispositivo.")

    /** Falha de rede durante sincronização. A operação fica pendente. */
    class NetworkUnavailable(cause: Throwable? = null) :
        VaultError("Sem conexão. A alteração ficou pendente de sincronização.", cause)

    /** O servidor devolveu erro inesperado. */
    class RemoteFailure(val code: Int, cause: Throwable? = null) :
        VaultError("Falha remota (HTTP $code).", cause)

    /** Tentativa de operação sem cofre desbloqueado. */
    class VaultLocked : VaultError("Desbloqueie o cofre antes de continuar.")

    /** Dados de formulário inválidos. */
    class InvalidInput(override val message: String) : VaultError(message)

    /** Erro não classificado. [cause] é registrado sem dados sensíveis. */
    class Unknown(cause: Throwable) : VaultError("Erro inesperado.", cause)
}
