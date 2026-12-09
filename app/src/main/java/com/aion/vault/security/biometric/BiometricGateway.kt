package com.aion.vault.security.biometric

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.aion.vault.core.error.VaultError
import javax.crypto.Cipher

/**
 * Ponte entre a interface e o BiometricPrompt do Android.
 *
 * A biometria não é usada como "confirmação visual": ela autoriza uma operação criptográfica
 * real. O [Cipher] recebido é executado dentro de `BiometricPrompt.CryptoObject`.
 */
class BiometricGateway {

    /** true quando o dispositivo tem biometria forte cadastrada. */
    fun isAvailable(context: Context): Boolean =
        BiometricManager.from(context).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) ==
            BiometricManager.BIOMETRIC_SUCCESS

    /**
     * Solicita autenticação biométrica para usar [cipher].
     *
     * @param activity Activity usada para exibir o diálogo do sistema.
     * @param title Título exibido no diálogo.
     * @param onSuccess Recebe o cipher autenticado, pronto para wrap/unwrap da DEK.
     * @param onError Recebe o erro mapeado para o domínio.
     */
    fun authenticate(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        cipher: Cipher,
        onSuccess: (Cipher) -> Unit,
        onError: (VaultError) -> Unit
    ) {
        val executor = ContextCompat.getMainExecutor(activity)
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                val authenticatedCipher = result.cryptoObject?.cipher
                if (authenticatedCipher == null) {
                    onError(VaultError.BiometricUnavailable())
                } else {
                    onSuccess(authenticatedCipher)
                }
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                if (errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                    errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON
                ) {
                    onError(VaultError.BiometricCancelled())
                } else {
                    onError(VaultError.BiometricUnavailable())
                }
            }

            override fun onAuthenticationFailed() {
                // Tentativa incorreta não encerra o fluxo; o sistema oferece nova tentativa.
            }
        }

        val prompt = BiometricPrompt(activity, executor, callback)
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .setNegativeButtonText("Usar senha mestra")
            .build()

        prompt.authenticate(info, BiometricPrompt.CryptoObject(cipher))
    }
}
