# CineLume IPTV

Aplicativo Android nativo para **Google TV**, **Android TV** (prioridade TCL P7K) e **celulares Android 7.0+ (API 24+)**, construído em **Kotlin**, **Jetpack Compose**, **Compose for TV**, **Media3 / ExoPlayer**, **Room** e **DataStore**.

- **Identificador de pacote:** `com.cinelume.iptv` (instalação lado a lado com outros apps de IPTV)
- **Nome exibido no launcher (TV e celular):** `CineLume IPTV`
- **Status atual:** Etapa 2 concluída (aguardando aprovação para iniciar Etapa 3)

## O que está incluído (Etapas 1 e 2)

1. **Identidade própria CineLume IPTV**: paleta *Nocturnal Cinema Projector* (Obsidian + Âmbar Cinematográfico + Teal), fontes locais *Space Grotesk*, *Plus Jakarta Sans* e *JetBrains Mono*, ícone adaptativo e banner `320×180` para Google TV / Android TV.
2. **Home Cinematográfica (TV e Celular)**:
   - **TV (`Compose for TV`)**: destaque amplo com crossfade de backdrop, ações *Assistir*, *Detalhes* e *Minha Lista*, primeira fileira visível, escala de foco (`1.055x`) sem corte de capa nem deslocamento de fileira, opção *Somente capas*, diálogo *Organizar Home* e barra superior com atalhos D-Pad para *Buscar*, *Guia EPG*, *Histórico*, *Fontes* e *Perfis*.
   - **Celular (`Material 3`)**: layout adaptado ao toque com campo de busca fixo acima do teclado (`imePadding`), filtros rápidos e atalhos para *Guia EPG*, *Histórico*, *Fontes* e *Perfis*.
3. **Fontes M3U e Xtream + Cache Persistente Room (Etapa 2)**:
   - **Primeiro acesso guiado**: escolha entre *Adicionar fonte* (M3U por URL/texto ou servidor Xtream) e *Conhecer a demonstração*.
   - **Abertura instantânea e atualização em segundo plano**: exibe imediatamente o último catálogo válido salvo no banco Room enquanto sincroniza em background, com cancelamento automático ao trocar de fonte.
   - **Preservação de cache**: se a fonte falhar ou responder vazia/incompleta, o último catálogo válido permanece íntegro.
   - **Agrupamento automático**: versões equivalentes de filmes (`4K`, `Full HD`, `HD`, `Dublado`, `Legendado`) são reunidas em um único pôster; episódios (`S01E01`, `T1E2`, etc.) são agrupados em temporadas e episódios.
4. **EPG XMLTV, Busca, Perfis e Histórico (Etapa 2)**:
   - **Guia EPG XMLTV**: exibição de programa atual com barra de progresso e próximos programas, mais busca integrada por título, gênero, canal ou programa do EPG.
   - **Perfis independentes**: suporte a múltiplos perfis (incluindo modo *Infantil*) com isolamento completo de *Minha Lista*, *Continuar assistindo* e *Histórico de Reprodução*.
   - **Privacidade de credenciais**: URLs, usuários, senhas e tokens nunca são gravados em logs ou relatórios de erro.
5. **Player Media3 / ExoPlayer com restauração de foco**: reprodução real (MP4/HLS), retomada de progresso por perfil, seleção de áudio/legendas, proporção (*Ajustar*, *Preencher*, *Zoom*), *Próximo episódio*, troca rápida de canais ao vivo e restauração exata de foco e rolagem ao voltar à Home.

## Como compilar a partir de um checkout limpo

Requisitos: **JDK 17+** e **Android SDK (API 36)** configurados via `ANDROID_SDK_ROOT` ou `ANDROID_HOME`.

```bash
# 1. Executar testes unitários, Room e UI (Robolectric - Toque e TV/D-Pad)
./gradlew :app:testDebugUnitTest

# 2. Compilar o APK de debug (instalável em celulares e Android TV / Google TV)
./gradlew :app:assembleDebug

# Saída do APK gerado:
# app/build/outputs/apk/debug/app-debug.apk
```

> No ambiente deste container sem `gradlew`, execute os mesmos alvos diretamente com `gradle :app:testDebugUnitTest` e `gradle :app:assembleDebug`.

## Validação pendente em hardware físico

- [ ] Teste físico na **TCL P7K com Google TV** (controle remoto infravermelho/Bluetooth D-Pad, fluidez 4K em tela real, lista M3U/Xtream real do usuário em rede doméstica e HDMI/áudio).
