# CineLume — TMDB integrado

A integração Kotlin/OkHttp existente consulta a API oficial e guarda metadados no Room. O catálogo IPTV e seus URLs não são substituídos. O TMDB requer uma credencial válida própria; não há chave real incluída neste repositório.

- Configuração recomendada: abra TMDB integrado dentro do app, salve sua API Key v3 ou API Read Access Token e teste a conexão. O armazenamento pessoal utiliza o CredentialVault existente.
- Para um APK pessoal pré-configurado, defina `TMDB_API_KEY` no arquivo local `.env` da raiz, já ignorado pelo Git. Não compartilhe o APK com chave embutida: valores BuildConfig são extraíveis. Não publique o arquivo `.env`. Remover a chave pessoal volta à chave integrada quando houver uma. Desabilitar o TMDB impede novas consultas.
- A API exige atribuição e condições de uso; confira https://developer.themoviedb.org/docs/faq antes de distribuir. O aviso textual existente permanece; a marca oficial deve ser conferida/adicionada antes de distribuição pública.
- Sem credencial ou rede, a lista permanece disponível. As consultas de metadados são limitadas por semáforo, cache e resposta HTTP 429. A carga inicial usa o snapshot local, sem depender da primeira renderização da UI.
- Validação pendente: build Android, teste de conexão real, cache offline, TV D-pad e testes completos em Linux compatível com Robolectric.
