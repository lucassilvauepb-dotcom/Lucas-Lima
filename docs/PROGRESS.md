# CineLume IPTV — Progresso do Upgrade Profissional

- **Branch**: `feature/cinelume-professional-upgrade`
- **Checkpoint Base**: `051ab8c060763d45e6aaa8c8c5232f9b77476300` (`feature/smart-catalog-unified`)
- **Ambiente de Build**: Sem JDK / Android SDK instalado nesta máquina Windows; validação de compilação/testes Gradle preparada via script Termux e registrada como pendente de execução em ambiente com SDK Android.

## Módulos Concluídos

### Módulo 1 — Segurança, Persistência, Parsing e Otimizações Base
- **Segurança & Credenciais**:
  - `CredentialVault.kt`: sincronização thread-safe em `getOrCreateKey()`.
  - `CredentialRedactor.kt`: correção de `pipeHeadersRegex` para suportar espaços em headers, `xtreamStreamPathRegex` para servidores em subdiretório, ampliação de `querySecretRegex` (`pwd`, `apikey`, `access_token`, `session`, `auth_token`), redação de secrets URL-encoded, correção de `parseKeyValueHeaders` quando headers usam `;` com `=`, e sanitização de `normalizeServerBaseUrl` no fallback sem `toHttpUrlOrNull()`.
  - `CatalogModels.kt`: `toString()` seguro em `IptvSource` e `PlaybackRequest` (sem expor senhas/URLs com tokens/headers), suporte a `ExternalSubtitleTrack`, `lastWatchedVariantId` e cache `lazy` de `flattenedEpisodes`.
- **Parsing & Resiliência**:
  - `M3uParser.kt`: parsing de `#EXTINF` respeitando vírgulas dentro de aspas (`findExtInfTitleComma`), suporte a atributos com aspas simples/sem aspas, suporte a múltiplas URLs em `url-tvg` e limite seguro de memória (`MAX_M3U_ENTRIES`).
  - `XmltvParser.kt`: novo `parse(Reader)`, `StringBuilder` com suporte a `CDSECT` e tags aninhadas, `ThreadLocal` para `SimpleDateFormat` com suporte a `yyyyMMddHHmm` e offsets ISO (`+00:00`, `Z`), e distribuição justa por canal (`MAX_PROGRAMS = 25_000`, `MAX_PROGRAMS_PER_CHANNEL = 60`).
  - `XtreamClient.kt`: fallback de `extractUserInfo` em `fetchXtreamSeriesSeasons`, redação completa de `serverUrl` e credenciais extraídas, tratamento explícito de JSON truncado/inválido em `fetchStreamIndexArray`, agrupamento sem duplicar `Season(1)` e prefetch de séries ordenado por `addedTimestampMs`.
  - `ImagePrefetcher.kt`: ignora seções vazias ao contabilizar `maxRails`.

## Próximo Passo
- **Módulo 2**: Organização inteligente do catálogo (`CatalogLabels`, `CatalogOrganization`, `CatalogGrouper`, `TitleNormalizer`) e integração TMDB (`TmdbApiClient`, `TmdbRepository`, `CineLumeViewModel`).
