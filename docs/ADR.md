# ADR — Decisões técnicas do AION Vault

## ADR-001 — Kotlin nativo em vez de React Native

Biometria precisa autorizar uma operação criptográfica real via `BiometricPrompt.CryptoObject`, Argon2id precisa de parâmetros controlados, e a limpeza de segredos exige `ByteArray`. Em React Native essas partes virariam módulos nativos escritos em Kotlin de qualquer forma, com o custo da ponte no meio. Decisão: Kotlin + Compose.

## ADR-002 — Senha mestra não é recuperável por e-mail

Foi descartada a proposta de derivar a senha mestra de senha + e-mail com chave fixa no APK e enviá-la por e-mail. Chave fixa em APK é pública; e-mail coloca o segredo na mesma conta Google que protege o Drive, anulando a defesa. Substituído por chave de recuperação aleatória mostrada uma vez.

## ADR-003 — DEK com dois encapsulamentos independentes

`masterWrap` garante portabilidade entre aparelhos; `localWrap` garante conveniência biométrica sem guardar a DEK. O pacote local nunca sobe ao Drive. Assim, perder o celular não perde o cofre, e comprometer o Drive não entrega a chave local.

## ADR-004 — Pasta visível com fallback

O app cria `AION Vault` visível no Drive e usa escopo `drive.file`. Como esse escopo não localiza arquivos órfãos quando os ids locais se perdem, existe import manual do `.aion` pelo SAF.

## ADR-005 — Sync otimista com ETag, sem mesclagem

Versão lógica crescente no envelope + ETag remoto. Divergência gera estado `CONFLICT` e exige escolha explícita. Mesclagem automática ficou de fora para não corromper cofre silentemente.

## ADR-006 — Escrita atômica do pendente

Envelope pendente é gravado em `.tmp`, sofre `fsync` e só então é renomeado. Uma falha de energia não deixa envelope truncado, e a versão confirmada permanece íntegra.

## ADR-007 — Firebase apenas para distribuição

Firebase App Distribution entrega builds de teste. Nenhum dado de credencial, token ou envelope é enviado ao Firebase.
