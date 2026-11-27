# Smart Catalog Unified — checkpoint de recuperação

Integração local das branches `feature/smart-catalog-hotfix` (fea29f2) e `feature/stage7-versions-subtitles` (2372a6a), preservando ambas no histórico. Base selecionada: Hotfix. Package e configuração de assinatura mantidos; versionCode 10, versionName 1.0.2-smart-catalog-unified.

Nove arquivos tiveram conflitos diretos. A resolução preservou o cache e organização por categoria do Hotfix, metadados desconhecidos sem valores inventados, credenciais/headers de reprodução, telemetria e integrou as melhorias de ciclo de vida, comandos de voz, TMDB, ajustes de legendas e proporções, e layout adaptativo da Etapa 7. Não foi feita avaliação visual. Filtros de idiomas não tratam idioma desconhecido como legendado; informações técnicas da variante selecionada não devem herdar rótulos de outra variante.

## Verificação de bancada

14 verificações Kotlin/JVM executadas com as fontes reais de CatalogModels, CatalogLabels, CatalogOrganization, TmdbModels e CatalogGrouper, usando stubs apenas para Color, annotations e identificadores R: agrupamento de quatro versões em uma capa; URLs preservadas; Full-HD prioritário sobre categoria 4K; marcador de legenda prioritário sobre categoria dublada; qualidade desconhecida; áudio desconhecido; [D] e (L) prioritários; remakes separados; variantes de 2025 agrupadas; rota de stream explícita; 75 categorias; busca sem acentos; categorias separadas por tipo. Todas passaram. Recursos XML analisados com parser. Esses checks não substituem JUnit/Robolectric, lint, build Android ou teste físico.

Sem Gradle instalado, SDK Android ou acesso ao repositório remoto nesta sessão. Não houve push, merge remoto, APK nem homologação física. Não há recuperação de alterações não incluídas nos bundles. Validar com JDK 21, Gradle 9.3.1, SDK 36.1 e debug.keystore original, executar `gradle :app:testDebugUnitTest :app:lintDebug :app:assembleDebug --max-workers=1`, verificar assinatura e instalar somente após aprovação. Não recriar chaves para atualização.
