# Claude nos Ray-Ban Meta

Um app Android que coloca o Claude dentro dos seus óculos. Você diz
**"Hey Meta, start Claude"**, faz a pergunta, e a resposta sai pelos alto-falantes das hastes.

```
"Hey Meta, start Claude"          Meta AI abre este app
         ↓
  ASR roda nos óculos             Speech capability → texto
         ↓
  (se a pergunta for visual)      foto da câmera dos óculos
         ↓
  Messages API                    claude-opus-5-5, streaming
         ↓
  TTS do Android → A2DP           você ouve nas hastes
         ↓
  janela de 25s para follow-up    "e quanto custa?" funciona
```

## O que isso é e o que não é

**Não substitui o Meta AI.** Não existe API para trocar o assistente dos óculos. O que o
Device Access Toolkit permite é um app *ao lado* dele, que a Meta AI abre por voz e que tem
acesso direto ao microfone, à câmera e aos alto-falantes.

Na prática a diferença é pequena: você diz uma frase a mais no começo e, a partir daí, está
falando com o Claude.

**Limitações que não dá para contornar:**

| Limite | Consequência |
|---|---|
| Speech, Voice Invocations e foto são **experimentais** no SDK da Meta (ainda na 1.2.0, de dez/2026) | Não dá para publicar em canal de produção nem na Play Store. Roda no seu telefone e no de quem você adicionar como test user no release channel. |
| A invocação não carrega o que você falou | "Hey Meta, start Claude" só abre o app. A pergunta vem depois, pelo ASR. Dois passos, não um. |
| Um Web App em primeiro plano tem prioridade | Se houver um Web App aberto nos óculos, a Meta AI responde nele e não abre este app. |
| Microfone fica aberto por tempo limitado | Depois de 25s sem fala, o app dorme. Proposital: microfone sempre aberto mandaria toda conversa ambiente para a API e torraria a bateria. |

---

## Parte 1 — Wearables Developer Center

Você nunca mexeu nisso, então vamos do zero. Tudo em
<https://wearables.developer.meta.com/>.

1. **Crie a conta** e faça login com a mesma conta Meta que está nos seus óculos.
2. **Registre uma organização.** Pode ser você mesmo como pessoa física; é só o guarda-chuva
   dos projetos.
3. **Crie um projeto.** Esse projeto é o "app" do ponto de vista da Meta.
4. **Adicione a configuração de app mobile** e informe o package name:

   ```
   com.arturschmidt.claudeglasses
   ```

   Tem que bater exatamente com o `applicationId` em `app/build.gradle.kts`.

5. **Configure o nome do app.** Este é o detalhe mais importante e o mais fácil de errar:
   **o nome que você digitar aqui vira a palavra-chave da invocação de voz.** Se puser
   "Claude", a frase é "Hey Meta, start Claude".

   Escolha algo foneticamente claro para o idioma dos seus óculos. Se o ASR estiver em
   português, "Claude" às vezes sai como "cloud" ou "claud" — se a invocação não pegar,
   volte aqui e teste um nome mais distinto antes de culpar o código.

6. **Habilite as permissões** de que o app precisa: **Camera** e **Microphone**.
   Voice Invocation não tem toggle próprio — ela entra sozinha quando você criar a versão.
7. **Crie uma nova versão** do integration. Sem isso as permissões não valem.
8. **Configure um release channel de desenvolvimento** e adicione você mesmo como test user.

Se a invocação de voz continuar não funcionando depois disso, o suporte da Meta consegue
verificar se a permissão Voice Invocation realmente está na sua versão — tenha em mãos o
Wearables Application ID.

Docs oficiais: [permissões e registro](https://wearables.developer.meta.com/docs/develop/dat/permissions-requests/),
[gerenciar projetos](https://wearables.developer.meta.com/docs/develop/dat/manage-projects/),
[release channels](https://wearables.developer.meta.com/docs/develop/dat/set-up-release-channels/).

## Parte 2 — Developer Mode no app Meta AI

No telefone, no app **Meta AI**, ative o **Developer Mode**.

Com ele ligado, a atestação do app é ignorada — por isso `mwdat_application_id` e
`mwdat_client_token` podem ficar em `0`. Sem ele, o registro falha.

## Parte 3 — Chave da API

```bash
cp local.properties.example local.properties
```

Preencha:

```properties
sdk.dir=C:/Users/artur/AppData/Local/Android/Sdk
anthropic_api_key=sk-ant-...
mwdat_application_id=0
mwdat_client_token=0
```

A chave sai de <https://console.anthropic.com/settings/keys>.

> **Sobre a chave no APK.** Ela é compilada dentro do app. Para um build pessoal no seu
> próprio telefone isso é aceitável; qualquer um com o APK extrai a chave. Se você for
> passar o app para outra pessoa, troque `ClaudeClient` por chamadas a um proxy seu que
> guarde a chave no servidor.

## Parte 4 — Build

```bash
./gradlew :app:installDebug
```

O projeto usa **AGP 8.11.1 com Gradle 8.14.6** — esse par importa: Gradle 9.6+ removeu uma API
interna da qual o AGP 8.x depende, e o build falha na hora.

**JDK.** O Gradle 8.14 não roda no JDK 25, que é o que o Android Studio traz hoje. O arquivo
`gradle/gradle-daemon-jvm.properties` pede um JDK 21 para o daemon, então o `gradlew` funciona
com qualquer `JAVA_HOME`, desde que exista um JDK 21 instalado (o Android Studio baixa um em
*Settings → Build Tools → Gradle → Gradle JDK*, ou use um Temurin 21).

**Sobre o tamanho.** O APK debug tem ~136 MB, quase tudo dex do SDK Java da Anthropic, que
não é minificado em debug. Instala e roda normalmente. O build release passa pelo R8 e cai
para ~22 MB:

```bash
./gradlew :app:assembleRelease
```

Sem configuração, esse APK sai sem assinatura e não instala. Para assinar, crie uma keystore uma
vez e aponte para ela no `local.properties` (o `local.properties.example` tem o comando
`keytool` e as quatro chaves `release_*`). A keystore e as senhas ficam fora do git; guarde
uma cópia, porque sem ela você não consegue atualizar o app instalado.

## Parte 5 — Primeiro uso

1. Abra o app no telefone e permita **dispositivos próximos** (Bluetooth) e notificações. Sem a
   primeira, o app não conversa com os óculos.
2. Toque em **Conectar** — isso abre o fluxo de registro no app Meta AI. Volte quando terminar;
   o estado deve virar `REGISTERED`.
3. Toque em **Acordar**. Se faltar permissão de microfone ou câmera, aparece um cartão com
   o botão para conceder (o fluxo acontece dentro do app Meta AI).
4. Teste pelo telefone primeiro: com o estado em **Ouvindo**, fale e veja o texto parcial
   aparecer na tela. Isso prova que o ASR dos óculos está chegando.
5. Agora sem tocar em nada: **"Hey Meta, start Claude"**, espere o app acordar, e pergunte.

### Frases que acionam a câmera

Perguntas visuais tiram uma foto antes de perguntar ao Claude. Os gatilhos estão em
`VISION_CUES` no `UtteranceClassifier`:

> "o que estou vendo", "o que é isso", "olha isso", "descreve", "leia isso",
> "o que está escrito", "na minha frente", ...

### Como encerrar

Diga "obrigado", "valeu", "tchau", "chega" ou "pode parar" — sozinhos ou com "ok", "muito",
"Claude" em volta ("muito obrigado, Claude") — e o app dorme na hora. Uma pergunta que só
termina numa dessas palavras ("a que horas o voo chega?") é respondida normalmente. Ou espere
25 segundos em silêncio.

Se os óculos forem dobrados, desligados ou saírem do alcance no meio da conversa, o app volta
a dormir e avisa no telefone; a próxima "Hey Meta, start Claude" começa do zero.

---

## Arquitetura

```
ClaudeGlassesApp          composition root: Wearables.initialize, cria o engine e o Responder
  └── AssistantEngine     máquina de estados: IDLE → CONNECTING → LISTENING → THINKING → SPEAKING
        ├── WearablesController     ciclo de vida da DeviceSession (e queda pelo lado dos óculos)
        ├── SpeechController        ASR + endpointing (junta finais, dispara após silêncio)
        ├── EyesController          foto sob demanda (Camera + Photo reaproveitados)
        ├── UtteranceClassifier     "é pergunta visual?" / "é despedida?", sem acento
        ├── Speaker                 TTS via A2DP + barge-in
        ├── SentenceChunker         quebra o stream em frases faláveis
        └── Responder               porta; no app é o ClaudeClient (SDK Java 3.x, endpoint beta)
              └── Conversation      histórico, 12 turnos
AssistantService          foreground service: mantém a sessão viva com o telefone no bolso
```

**Decisões que valem saber:**

- **Streaming + frase a frase.** A primeira frase já está tocando enquanto o Claude ainda
  escreve a terceira. É o que faz parecer rápido.
- **Mute durante a fala.** O microfone dos óculos escuta os alto-falantes dos óculos. Sem
  silenciar o ASR enquanto o Claude fala, o app transcreve e responde a si mesmo.
- **Nunca mexe em `AudioManager.setMode`.** Forçar `MODE_IN_COMMUNICATION` ativa HFP, e
  HFP e A2DP são mutuamente exclusivos — a resposta cairia para mono 16 kHz.
- **Endpointing por silêncio, não por `isFinal`.** O SDK marca final a cada pausa; uma
  pergunta falada costuma vir em vários pedaços. O dispatch espera 1,1s de silêncio real.
- **Camera e Photo ficam vivos entre capturas.** `Photo` é terminal depois de `stop()`, e
  recriar exigiria remover e re-adicionar a Camera — segundos a cada pergunta visual.
- **Histórico cortado só entre turnos.** O Opus 5.5 amarra cada bloco de raciocínio ao histórico
  que veio antes dele; cortar mensagens no meio de um turno com ferramentas faria a API recusar
  a chamada seguinte. Por isso o corte acontece quando entra uma pergunta nova, e o raciocínio
  de turnos encerrados é descartado.

## O que ajustar

| Quero | Onde |
|---|---|
| Respostas mais longas / mais profundas | `ClaudeClient`: `MAX_TOKENS`, `BetaOutputConfig.Effort` (hoje `LOW`, por latência) |
| Mudar a personalidade / o idioma | `SystemPrompt.VOICE` |
| Frases que tiram foto / que encerram | `UtteranceClassifier` (`VISION_CUES`, `DISMISSALS`, `FILLERS`) |
| Janela de follow-up maior | `AssistantEngine.FOLLOW_UP_WINDOW_MS` |
| Esperar mais antes de responder | `SpeechController.SILENCE_MS` |
| Mais memória de conversa | `Conversation(maxTurns = ...)` |
| Foto em resolução maior | `EyesController`: `PhotoResolution.LARGE` ou `FULL` |
| Voz em outro idioma | `Speaker.VOICE_LOCALE` |

### Ligar as ferramentas

`ToolRegistry` já está completo, só desligado. Em `ClaudeGlassesApp.createResponder()`:

```kotlin
ClaudeClient(BuildConfig.ANTHROPIC_API_KEY, ToolRegistry(enabled = true))
```

Implemente `LocalTool` e acrescente em `ToolRegistry.defaults()`. Já tem `hora_atual` como
exemplo.

**O custo:** ligar ferramentas tira todas as requisições do caminho de streaming e põe no
loop de tool use, que precisa da resposta inteira antes de saber se o Claude quer chamar
algo. Você perde a reprodução frase a frase. Só vale quando uma ferramenta justifica a
espera.

## Testes

```bash
./gradlew :app:testDebugUnitTest           # JVM: frases, chunker, histórico, recusa
./gradlew :app:connectedDebugAndroidTest   # emulador ou telefone, óculos simulados
```

Os testes instrumentados usam o **MockDeviceKit** da Meta: pareiam um Ray-Ban Meta simulado,
colocam no rosto, injetam a fala nos "óculos" e conferem a resposta na transcrição. O Claude é
trocado por um responder fixo (`TestClaudeGlassesApp`), então não precisam de rede nem de chave.
Eles cobrem a pergunta respondida, a despedida e a volta depois que os óculos derrubam a sessão.

O GitHub Actions roda tudo a cada push: testes unitários, APK debug (baixável como artefato),
APK release com R8 e os testes instrumentados num emulador API 34.

## Custos

`claude-opus-5-5` a US$ 4 / MTok de entrada e US$ 20 / MTok de saída. Uma pergunta falada
típica com resposta curta fica na casa de poucos centavos de dólar; perguntas com foto
custam mais, porque a imagem entra como tokens de entrada. O system prompt usa cache, então
não é recobrado a cada turno da mesma conversa.

Se quiser baratear, `claude-sonnet-5-5` (US$ 2 / US$ 10) é a troca óbvia — mude o `model(...)` em
`ClaudeClient.buildParams`.

Se o filtro de segurança do modelo recusar uma pergunta, a API refaz o pedido em outro modelo
na mesma chamada (fallback do lado do servidor, beta). Se todos recusarem, você ouve "Essa eu
prefiro não responder." em vez de silêncio.

## Quando não funcionar

| Sintoma | Causa provável |
|---|---|
| O app diz para permitir dispositivos próximos | A permissão de Bluetooth foi negada. Ajustes do Android → Apps → Claude → Permissões |
| "Hey Meta, start Claude" não abre nada | Nome do app no Dev Center diferente do que você fala; versão não criada; ou Web App em primeiro plano nos óculos |
| Estado trava em `CONNECTING` | Óculos desconectados, dobrados, ou fora do Bluetooth |
| Registro não completa (estado fica em `REGISTERING`) | Developer Mode desligado no app Meta AI, pacote não cadastrado no projeto do Developer Center, ou o pedido não foi aprovado no Meta AI. Corrija, feche o app, abra e toque em **Conectar** de novo |
| Ouço a resposta no telefone, não nos óculos | Óculos não são a saída de mídia ativa. `Speaker.isRoutedToBluetooth()` existe para checar |
| O app responde a si mesmo | O mute durante a fala falhou — veja `SpeechController.setMuted` |
| `SESSION_IDLE` ao adicionar capability | Capability adicionada antes de `DeviceSessionState.STARTED` |

Para diagnóstico ao vivo, a skill `mwdat-android:live-debugging-mcp` do repositório do SDK
([facebook/meta-wearables-dat-android](https://github.com/facebook/meta-wearables-dat-android))
conecta no dispositivo e inspeciona sessões, streams e permissões.
