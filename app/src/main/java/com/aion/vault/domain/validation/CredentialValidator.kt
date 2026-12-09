package com.aion.vault.domain.validation

import com.aion.vault.core.error.VaultError
import com.aion.vault.domain.model.Credential

/**
 * Validações de negócio aplicadas antes de qualquer gravação.
 *
 * São deliberadamente simples: o cofre é pessoal e o objetivo é evitar registro vazio ou
 * inválido, não impor política de senha alheia ao usuário.
 */
object CredentialValidator {

    /** Tamanho máximo aceito para qualquer campo de texto. */
    private const val MAX_FIELD_LENGTH = 2_048

    /**
     * Valida uma credencial completa.
     *
     * @throws VaultError.InvalidInput quando algum campo obrigatório está vazio ou longo demais.
     */
    fun validate(credential: Credential) {
        requireText("Descrição", credential.description)
        requireText("Endereço", credential.url)
        requireText("Login", credential.login)
        requireText("Senha", credential.password)
    }

    /** Valida a senha mestra na criação do cofre. */
    fun validateMasterPassword(password: String, confirmation: String) {
        if (password.length < 8) {
            throw VaultError.InvalidInput("A senha mestra precisa ter pelo menos 8 caracteres.")
        }
        if (password != confirmation) {
            throw VaultError.InvalidInput("As senhas mestras informadas são diferentes.")
        }
    }

    /** Exige texto não vazio e dentro do limite. */
    private fun requireText(label: String, value: String) {
        if (value.isBlank()) throw VaultError.InvalidInput("$label não pode ficar vazio.")
        if (value.length > MAX_FIELD_LENGTH) {
            throw VaultError.InvalidInput("$label é longo demais ($MAX_FIELD_LENGTH caracteres no máximo).")
        }
    }
}
