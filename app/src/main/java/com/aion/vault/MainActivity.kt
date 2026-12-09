package com.aion.vault

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.fragment.app.FragmentActivity
import com.aion.vault.presentation.navigation.AionVaultApp
import com.aion.vault.presentation.theme.AionVaultTheme

/**
 * Activity única do aplicativo.
 *
 * Herda de [FragmentActivity] porque o BiometricPrompt exige esse tipo de Activity.
 * A navegação é feita inteiramente em Compose.
 */
class MainActivity : FragmentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = (application as AionVaultApplication).container
        container.attachActivity(this)

        setContent {
            AionVaultTheme {
                AionVaultApp(container)
            }
        }
    }
}
