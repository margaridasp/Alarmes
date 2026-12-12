# Alarmes

Aplicação Android para criar e gerir alarmes no dispositivo.

## Funcionalidades

- Criar alarmes para uma data específica ou com repetição nos dias da semana selecionados.
- Adicionar um nome e uma descrição a cada alarme.
- Ativar e desativar alarmes.
- Guardar os alarmes localmente e voltar a agendá-los após o reinício do dispositivo ou uma atualização da aplicação.
- Receber notificações locais quando um alarme é acionado.

## Tecnologias

- **Linguagem:** Kotlin
- **Interface:** Android Views, AndroidX, AppCompat e Material Components
- **Agendamento:** `AlarmManager` e `PendingIntent`
- **Persistência:** `SharedPreferences`, com os dados dos alarmes serializados em JSON
- **SDK mínimo:** Android 7.0 (API 24)
- **SDK alvo:** Android 16 (API 37)

O agendamento utiliza `setExactAndAllowWhileIdle` quando o acesso a alarmes exatos está disponível e recorre a `setAndAllowWhileIdle` caso contrário.

## Requisitos

- Android Studio
- JDK 11
- Android SDK 37

## Executar o projeto

1. Clone ou descarregue este repositório.
2. Abra a pasta do projeto no Android Studio.
3. Aguarde pela sincronização do Gradle.
4. Execute a configuração `app` num dispositivo ou emulador Android.

Também pode gerar um APK de depuração pela linha de comandos:

```bash
./gradlew assembleDebug
```

O APK é criado em `app/build/outputs/apk/debug/app-debug.apk`.

## Permissões

A aplicação declara as seguintes permissões Android:

- `POST_NOTIFICATIONS` — apresentação de notificações (Android 13 ou superior).
- `SCHEDULE_EXACT_ALARM` — acesso ao agendamento de alarmes exatos, quando necessário.
- `RECEIVE_BOOT_COMPLETED` — reposição dos alarmes após o arranque do dispositivo.
