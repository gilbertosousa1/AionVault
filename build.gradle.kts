/**
 * Build raiz do AION Vault.
 *
 * Todas as versões de plugins ficam centralizadas no catálogo `gradle/libs.versions.toml`.
 * Isso evita versões divergentes entre módulos e torna o build reproduzível.
 */
plugins {
    id("com.android.application") version "8.13.2" apply false
    id("org.jetbrains.kotlin.android") version "2.2.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.21" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "2.2.21" apply false
}
