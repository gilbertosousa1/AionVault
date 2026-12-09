# Regras de ProGuard/R8 para o AION Vault.
# A ofuscação não é parte da segurança do cofre; a chave vive no Android Keystore.
# Estas regras apenas evitam quebra de serialização e da biblioteca criptográfica.

-keepattributes *Annotation*, InnerClasses
-keep class kotlinx.serialization.** { *; }
-keep class com.aion.vault.domain.model.** { *; }
-keep class org.bouncycastle.** { *; }
-dontwarn org.bouncycastle.**
