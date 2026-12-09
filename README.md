# AION Vault

Cofre pessoal de credenciais para Android. Kotlin + Jetpack Compose, sem backend e sem banco remoto. O cofre é um único arquivo `vault.aion` criptografado, guardado na pasta `AION Vault` do Google Drive do usuário.

> Este documento é o entregável único de documentação do projeto. Leia antes de mexer no código.

## 1. O que o app faz

- Login com conta Google (Credential Manager) e autorização `drive.file` (AuthorizationClient).
- Criação de cofre com senha mestra e chave de recuperação.
- Desbloqueio por biometria no aparelho, com senha mestra como raiz e fallback.
- Cadastro, consulta, edição e exclusão de credenciais.
- Edição com comparação DE/PARA: `Salvar` não grava; só `Confirmar alteração` persiste e sincroniza.
- Sincronização automática com fila persistente via WorkManager.
- Detecção de conflito sem mesclagem automática.
- Export/import manual do envelope criptografado.
- Modo local de demonstração em debug, para testar no emulador sem Google Cloud configurado.

## 2. Segurança — modelo de chaves

| Material | Onde vive | Papel |
|---|---|---|
| `DEK` (AES-256) | Memória da sessão (`SessionKeyHolder`), apagada ao bloquear | Cifra o JSON do cofre |
| `KEK_master` | Derivada de Argon2id(senha mestra, salt do envelope) | Encapsula a DEK em `masterWrap` |
| `KEK_recovery` | Derivada de Argon2id(chave de recuperação, salt do envelope) | Encapsula a DEK em `recoveryWrap` |
| `KEK_local` | Android Keystore, não exportável, exige biometria | Encapsula a DEK em `local.unlock.json`, apenas neste aparelho |

Regras que não podem ser relaxadas:

- A senha mestra nunca é enviada ao Google, nunca é gravada e nunca é derivada de e-mail.
- Não existe chave fixa no APK. O APK é descompilável; chave fixa não é segredo.
- A chave de recuperação é mostrada uma única vez na criação e não vai por e-mail.
- Todo AAD inclui versão do formato, `vaultId`, versão lógica, algoritmo e KDF.
- Nonce de 12 bytes novo por operação; tag GCM de 128 bits; salt de 16 bytes.
- Nada de credencial em log, analytics, clipboard sem auto-limpeza, ou arquivo temporário.
- `FLAG_SECURE` nas telas sensíveis e bloqueio automático ao sair do app.

## 3. Estrutura do envelope `vault.aion`

```json
{
  "formatVersion": 1,
  "algorithm": "AES-256-GCM",
  "kdf": "Argon2id",
  "kdfParameters": {
    "memoryKiB": 65536,
    "iterations": 3,
    "parallelism": 2,
    "hashLengthBytes": 32,
    "saltBase64": "..."
  },
  "vaultId": "uuid",
  "logicalVersion": 1,
  "createdAt": 0,
  "updatedAt": 0,
  "masterWrap": { "ivBase64": "...", "ciphertextBase64": "..." },
  "recoveryWrap": { "ivBase64": "...", "ciphertextBase64": "..." },
  "nonceBase64": "...",
  "ciphertextBase64": "..."
}
```

O conteúdo descriptografado é:

```json
{
  "credentials": [
    {
      "id": "uuid",
      "url": "https://exemplo.com",
      "login": "usuario",
      "password": "senha",
      "description": "Minha conta",
      "createdAt": 0,
      "updatedAt": 0
    }
  ]
}
```

## 4. Build e testes

Requisitos: JDK 17+ (foi usado o JBR 21 do Android Studio), Android SDK com API 36 e Gradle 8.14.3 (wrapper incluído).

```powershell
$env:JAVA_HOME='C:\Program Files\Android\Android Studio\jbr'
.\gradlew.bat testDebugUnitTest assembleDebug
```

APK de debug: `app/build/outputs/apk/debug/app-debug.apk`.

### Testar no emulador sem Google

1. Inicie o AVD: `emulator -avd Medium_Phone_API_36`.
2. Instale: `adb install -r app\build\outputs\apk\debug\app-debug.apk`.
3. Abra o app e toque em **Usar modo local (testes no emulador)**.
4. Crie o cofre, anote a chave de recuperação e habilite biometria se o AVD tiver impressão digital cadastrada.
5. Cadastre, consulte, edite com DE/PARA, cancele, confirme e exclua credenciais.

No modo local o arquivo fica em `/data/data/com.aion.vault/files/vault/` e nunca sai do aparelho. O botão de Google continua visível, mas exige a configuração do item 5.

## 5. Configuração Google Cloud (modo Google) — já executada

Projeto: `aion-vault-f31a0` (o mesmo projeto Firebase).

1. **Google Drive API ativada.**
2. **Tela de consentimento:** app `AION Vault`, usuário externo em modo de teste, e-mail `gilbertosousa1@gmail.com` como usuário de teste e contato.
3. **Escopo autorizado:** `https://www.googleapis.com/auth/drive.file`.
4. **OAuth clients criados:**
   - Web: `691182671600-mf2e2er05lsa16ts6jqhm5g92c48htbk.apps.googleusercontent.com` (usado em `BuildConfig.GOOGLE_WEB_CLIENT_ID`).
   - Android debug (SHA-1 `1E:94:...:33:04`): `691182671600-qar88ibt6kcdja2rfg1u74j7834spa3n.apps.googleusercontent.com`.
   - Android release (SHA-1 `38:9E:...:EC:97`): `691182671600-g0opdopl9alh0ml8uk61e7qmfqtf5b79.apps.googleusercontent.com`.

O Web Client ID é público e está no código. O segredo do cliente não é usado pelo app. Mudanças no console podem levar alguns minutos para propagar.

Para testar o login no emulador é preciso haver uma conta Google cadastrada no AVD (Settings → Accounts → Add account → Google). Sem conta, o Credential Manager devolve `NoCredentialException`.

## Firebase App Distribution

O app `com.aion.vault` (apelido **AION Vault**) está registrado no projeto `aion-vault-f31a0`. A versão **1.0.0 (1)** — APK release assinado — foi publicada e distribuída para `gilbertosousa1@gmail.com`.

Link de convite público:

```text
https://appdistribution.firebase.dev/i/fa9dfaa62d56ce52
```

Para adicionar outros testadores, use a aba **Testadores e grupos** no console. Cada novo e-mail também precisa ser adicionado em **Google Cloud → Tela de permissão OAuth → Usuários de teste**, senão o login Google falha com `access_denied`.

O app não contém `google-services.json` nem SDK do Firebase: o Firebase é usado somente para distribuir o APK. Nenhum dado do cofre trafega pelo Firebase. Nenhum dado do cofre trafega pelo Firebase.

## 6. Limitações conhecidas

- Sem recuperação mágica: perder senha mestra **e** chave de recuperação significa perder o cofre. É o tradeoff de um cofre zero-knowledge.
- Sem mesclagem automática de conflito: o usuário escolhe local ou remoto.
- O campo de senha do Compose é `String` em memória enquanto o usuário digita; o resto do caminho usa `ByteArray` com apagamento.
- `commit` de credenciais reescreve o cofre inteiro; não há diff incremental.
- Biometria é conveniência; a raiz de segurança continua sendo a senha mestra.
