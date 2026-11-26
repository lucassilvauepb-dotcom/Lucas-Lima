package com.cinelume.iptv.data

import androidx.compose.ui.graphics.Color
import com.cinelume.iptv.R
import com.cinelume.iptv.domain.model.ArtPalette
import com.cinelume.iptv.domain.model.Episode
import com.cinelume.iptv.domain.model.MediaItem
import com.cinelume.iptv.domain.model.MediaType
import com.cinelume.iptv.domain.model.MediaVariant
import com.cinelume.iptv.domain.model.Season
import com.cinelume.iptv.domain.model.VideoQuality

/**
 * Authorized Creative Commons / open-license demonstration streams
 * hosted on official Google Media3/ExoPlayer, Apple HLS, Mux & Unified Streaming CDNs.
 */
object AuthorizedDemoStreams {
    const val TEARS_OF_STEEL =
        "https://demo.unified-streaming.com/k8s/features/stable/video/tears-of-steel/tears-of-steel.ism/.m3u8"
    const val BIG_BUCK_BUNNY =
        "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8"
    const val SINTEL =
        "https://devstreaming-cdn.apple.com/videos/streaming/examples/bipbop_16x9/bipbop_16x9_variant.m3u8"
    const val ELEPHANTS_DREAM =
        "https://storage.googleapis.com/exoplayer-test-media-1/mp4/android-screens-25s.mp4"
    const val FOR_BIGGER_ESCAPES =
        "https://storage.googleapis.com/exoplayer-test-media-0/BigBuckBunny_320x180.mp4"
    const val FOR_BIGGER_BLAZES =
        "https://storage.googleapis.com/exoplayer-test-media-1/mp4/android-screens-10s.mp4"
    const val LIVE_HLS_BIPBOP =
        "https://devstreaming-cdn.apple.com/videos/streaming/examples/img_bipbop_adv_example_ts/master.m3u8"
    const val HLS_BIPBOP_16X9 =
        "https://devstreaming-cdn.apple.com/videos/streaming/examples/bipbop_16x9/bipbop_16x9_variant.m3u8"

    val FALLBACK_STREAMS: List<String> = listOf(
        BIG_BUCK_BUNNY,
        HLS_BIPBOP_16X9,
        ELEPHANTS_DREAM,
        FOR_BIGGER_ESCAPES,
        LIVE_HLS_BIPBOP
    )

    val ALL_DEMO_URLS: Set<String> = setOf(
        TEARS_OF_STEEL,
        BIG_BUCK_BUNNY,
        SINTEL,
        ELEPHANTS_DREAM,
        FOR_BIGGER_ESCAPES,
        FOR_BIGGER_BLAZES,
        LIVE_HLS_BIPBOP,
        HLS_BIPBOP_16X9
    )
}

object DemoCatalogData {

    const val CATALOG_SYNC_TAG = "Catálogo demonstrativo v3 pronto"

    fun initialItems(): List<MediaItem> = listOf(
        // --- FILMES (Grouped variants: 4K, Full HD, HD, Dublado, Legendado) ---
        MediaItem(
            id = "movie_horizontes_de_luz",
            title = "Horizontes de Luz",
            tagline = "Quando o farol do observatório desperta, a órbita inteira escuta.",
            synopsis = "Em um observatório costeiro isolado, uma astrofísica intercepta um pulso luminoso vindo além do horizonte atlântico e descobre um mapa esquecido que pode redefinir a navegação espacial.",
            year = 2026,
            durationMinutes = 12,
            maturityRating = "12+",
            genres = listOf("Ficção Científica", "Aventura"),
            mediaType = MediaType.MOVIE,
            posterRes = R.drawable.img_hero_horizontes,
            backdropRes = R.drawable.img_hero_horizontes,
            previewUrl = AuthorizedDemoStreams.TEARS_OF_STEEL,
            artPalette = ArtPalette(
                primary = Color(0xFF0E223D),
                secondary = Color(0xFF09111F),
                accent = Color(0xFFF5A623),
                motifSeed = 1
            ),
            variants = listOf(
                MediaVariant(
                    id = "hl_4k_dub",
                    quality = VideoQuality.UHD_4K,
                    audioLabel = "Dublado PT-BR",
                    isDubbed = true,
                    streamUrl = AuthorizedDemoStreams.TEARS_OF_STEEL
                ),
                MediaVariant(
                    id = "hl_fhd_dub",
                    quality = VideoQuality.FULL_HD,
                    audioLabel = "Dublado PT-BR",
                    isDubbed = true,
                    streamUrl = AuthorizedDemoStreams.TEARS_OF_STEEL
                ),
                MediaVariant(
                    id = "hl_fhd_leg",
                    quality = VideoQuality.FULL_HD,
                    audioLabel = "Legendado EN",
                    isDubbed = false,
                    streamUrl = AuthorizedDemoStreams.SINTEL
                ),
                MediaVariant(
                    id = "hl_hd_dub",
                    quality = VideoQuality.HD,
                    audioLabel = "Dublado PT-BR",
                    isDubbed = true,
                    streamUrl = AuthorizedDemoStreams.BIG_BUCK_BUNNY
                )
            ),
            isInMyList = true,
            isRecentlyAdded = true,
            playbackPositionMs = 95_000L,
            totalDurationMs = 734_000L,
            lastWatchedTimestampMs = 1_760_000_300L
        ),
        MediaItem(
            id = "movie_noite_de_ouro",
            title = "Noite de Ouro",
            tagline = "Toda marquise acesa esconde um segredo na chuva.",
            synopsis = "Um restaurador de cinema antigo investiga um rolo desaparecido de 1968 e atravessa uma metrópole chuvosa onde cada pista leva de volta ao último grande estúdio da cidade.",
            year = 2025,
            durationMinutes = 14,
            maturityRating = "14+",
            genres = listOf("Suspense", "Neo-Noir"),
            mediaType = MediaType.MOVIE,
            posterRes = R.drawable.img_poster_noite_ouro,
            backdropRes = R.drawable.img_poster_noite_ouro,
            previewUrl = AuthorizedDemoStreams.SINTEL,
            artPalette = ArtPalette(
                primary = Color(0xFF1D1A2B),
                secondary = Color(0xFF0A0D16),
                accent = Color(0xFFFFB74D),
                motifSeed = 2
            ),
            variants = listOf(
                MediaVariant(
                    id = "no_4k_dub",
                    quality = VideoQuality.UHD_4K,
                    audioLabel = "Dublado PT-BR",
                    isDubbed = true,
                    streamUrl = AuthorizedDemoStreams.SINTEL
                ),
                MediaVariant(
                    id = "no_fhd_leg",
                    quality = VideoQuality.FULL_HD,
                    audioLabel = "Legendado EN",
                    isDubbed = false,
                    streamUrl = AuthorizedDemoStreams.SINTEL
                ),
                MediaVariant(
                    id = "no_hd_dub",
                    quality = VideoQuality.HD,
                    audioLabel = "Dublado PT-BR",
                    isDubbed = true,
                    streamUrl = AuthorizedDemoStreams.ELEPHANTS_DREAM
                )
            ),
            isInMyList = true,
            isRecentlyAdded = true
        ),
        MediaItem(
            id = "movie_ecos_do_mar",
            title = "Ecos do Mar Profundo",
            tagline = "Abaixo da luz solar, a vida escreve em azul e ouro.",
            synopsis = "Uma expedição cinematográfica submersível acompanha correntes bioluminescentes e rotas migratórias raríssimas nas fossas oceânicas do Atlântico Sul.",
            year = 2026,
            durationMinutes = 10,
            maturityRating = "L",
            genres = listOf("Documentário", "Natureza"),
            mediaType = MediaType.MOVIE,
            posterRes = R.drawable.img_poster_ecos_mar,
            backdropRes = R.drawable.img_poster_ecos_mar,
            previewUrl = AuthorizedDemoStreams.BIG_BUCK_BUNNY,
            artPalette = ArtPalette(
                primary = Color(0xFF07293B),
                secondary = Color(0xFF04101A),
                accent = Color(0xFF2DD4BF),
                motifSeed = 3
            ),
            variants = listOf(
                MediaVariant(
                    id = "em_4k_dub",
                    quality = VideoQuality.UHD_4K,
                    audioLabel = "Dublado PT-BR",
                    isDubbed = true,
                    streamUrl = AuthorizedDemoStreams.BIG_BUCK_BUNNY
                ),
                MediaVariant(
                    id = "em_fhd_leg",
                    quality = VideoQuality.FULL_HD,
                    audioLabel = "Legendado EN",
                    isDubbed = false,
                    streamUrl = AuthorizedDemoStreams.BIG_BUCK_BUNNY
                )
            ),
            isRecentlyAdded = true
        ),
        MediaItem(
            id = "movie_sinal_de_inverno",
            title = "Sinal de Inverno",
            tagline = "Três dias de tempestade, uma frequência aberta.",
            synopsis = "Dois engenheiros de rádio em uma estação de montanha mantêm a única ligação de emergência durante uma frente polar histórica.",
            year = 2024,
            durationMinutes = 11,
            maturityRating = "12+",
            genres = listOf("Drama", "Suspense"),
            mediaType = MediaType.MOVIE,
            artPalette = ArtPalette(
                primary = Color(0xFF1A2A44),
                secondary = Color(0xFF09111E),
                accent = Color(0xFF38BDF8),
                motifSeed = 4
            ),
            variants = listOf(
                MediaVariant(
                    id = "si_fhd_dub",
                    quality = VideoQuality.FULL_HD,
                    audioLabel = "Dublado PT-BR",
                    isDubbed = true,
                    streamUrl = AuthorizedDemoStreams.ELEPHANTS_DREAM
                ),
                MediaVariant(
                    id = "si_hd_leg",
                    quality = VideoQuality.HD,
                    audioLabel = "Legendado EN",
                    isDubbed = false,
                    streamUrl = AuthorizedDemoStreams.FOR_BIGGER_ESCAPES
                )
            )
        ),
        MediaItem(
            id = "movie_circulo_solar",
            title = "Círculo Solar",
            tagline = "Uma corrida contra o eclipse de mil anos.",
            synopsis = "Na véspera de um alinhamento raro, uma equipe de cartógrafos aéreos cruza desertos de sal para registrar o fenômeno antes que os sensores percam o sinal.",
            year = 2025,
            durationMinutes = 12,
            maturityRating = "10+",
            genres = listOf("Aventura", "Ação"),
            mediaType = MediaType.MOVIE,
            previewUrl = AuthorizedDemoStreams.FOR_BIGGER_BLAZES,
            artPalette = ArtPalette(
                primary = Color(0xFF3D220D),
                secondary = Color(0xFF140B06),
                accent = Color(0xFFF5A623),
                motifSeed = 5
            ),
            variants = listOf(
                MediaVariant(
                    id = "cs_4k_dub",
                    quality = VideoQuality.UHD_4K,
                    audioLabel = "Dublado PT-BR",
                    isDubbed = true,
                    streamUrl = AuthorizedDemoStreams.TEARS_OF_STEEL
                ),
                MediaVariant(
                    id = "cs_hd_dub",
                    quality = VideoQuality.HD,
                    audioLabel = "Dublado PT-BR",
                    isDubbed = true,
                    streamUrl = AuthorizedDemoStreams.FOR_BIGGER_BLAZES
                )
            ),
            isRecentlyAdded = true
        ),
        MediaItem(
            id = "movie_ultima_orbita",
            title = "A Última Órbita",
            tagline = "Silêncio no vácuo, precisão em cada manobra.",
            synopsis = "Com a comunicação terrestre reduzida a janelas de noventa segundos, a tripulação da sonda Lume-9 precisa recalibrar o escudo térmico manualmente.",
            year = 2025,
            durationMinutes = 13,
            maturityRating = "12+",
            genres = listOf("Ficção Científica", "Drama"),
            mediaType = MediaType.MOVIE,
            artPalette = ArtPalette(
                primary = Color(0xFF1F1638),
                secondary = Color(0xFF0A0917),
                accent = Color(0xFFA78BFA),
                motifSeed = 6
            ),
            variants = listOf(
                MediaVariant(
                    id = "uo_fhd_dub",
                    quality = VideoQuality.FULL_HD,
                    audioLabel = "Dublado PT-BR",
                    isDubbed = true,
                    streamUrl = AuthorizedDemoStreams.SINTEL
                ),
                MediaVariant(
                    id = "uo_fhd_leg",
                    quality = VideoQuality.FULL_HD,
                    audioLabel = "Legendado EN",
                    isDubbed = false,
                    streamUrl = AuthorizedDemoStreams.TEARS_OF_STEEL
                )
            )
        ),

        // --- SÉRIES (Organized by Seasons & Episodes with Progress + Next Episode) ---
        MediaItem(
            id = "series_cronicas_do_sul",
            title = "Crônicas do Sul",
            tagline = "Entre geleiras e vales esquecidos, a travessia começa.",
            synopsis = "Uma série dramática filmada nas cordilheiras austrais acompanha guias de montanha e cientistas climáticos desvendando registros antigos sob o gelo.",
            year = 2026,
            durationMinutes = 48,
            maturityRating = "14+",
            genres = listOf("Drama", "Aventura"),
            mediaType = MediaType.SERIES,
            posterRes = R.drawable.img_poster_cronicas_sul,
            backdropRes = R.drawable.img_poster_cronicas_sul,
            previewUrl = AuthorizedDemoStreams.FOR_BIGGER_ESCAPES,
            artPalette = ArtPalette(
                primary = Color(0xFF0E2F34),
                secondary = Color(0xFF071317),
                accent = Color(0xFFF5A623),
                motifSeed = 7
            ),
            seasons = listOf(
                Season(
                    number = 1,
                    title = "Temporada 1",
                    episodes = listOf(
                        Episode(
                            id = "cs_s1e1",
                            seasonNumber = 1,
                            episodeNumber = 1,
                            title = "A Lanterna do Vale",
                            synopsis = "A equipe chega ao acampamento-base antes da primeira nevasca e encontra uma cápsula de expedição de 1974.",
                            durationMinutes = 10,
                            streamUrl = AuthorizedDemoStreams.BIG_BUCK_BUNNY,
                            progressMs = 596_000L,
                            totalDurationMs = 596_000L
                        ),
                        Episode(
                            id = "cs_s1e2",
                            seasonNumber = 1,
                            episodeNumber = 2,
                            title = "Passagem de Névoa",
                            synopsis = "Enquanto o rádio oscila, Clara decifra as coordenadas gravadas no diário metálico.",
                            durationMinutes = 12,
                            streamUrl = AuthorizedDemoStreams.TEARS_OF_STEEL,
                            progressMs = 240_000L,
                            totalDurationMs = 734_000L
                        ),
                        Episode(
                            id = "cs_s1e3",
                            seasonNumber = 1,
                            episodeNumber = 3,
                            title = "Fenda Azul",
                            synopsis = "A descida pela geleira revela uma passagem preservada e força uma decisão difícil no grupo.",
                            durationMinutes = 14,
                            streamUrl = AuthorizedDemoStreams.SINTEL,
                            progressMs = 0L,
                            totalDurationMs = 888_000L
                        )
                    )
                ),
                Season(
                    number = 2,
                    title = "Temporada 2",
                    episodes = listOf(
                        Episode(
                            id = "cs_s2e1",
                            seasonNumber = 2,
                            episodeNumber = 1,
                            title = "Retorno ao Paralelo 52",
                            synopsis = "Um ano após o resgate, uma nova estação de pesquisa reabre a rota sul.",
                            durationMinutes = 11,
                            streamUrl = AuthorizedDemoStreams.ELEPHANTS_DREAM,
                            progressMs = 0L,
                            totalDurationMs = 653_000L
                        ),
                        Episode(
                            id = "cs_s2e2",
                            seasonNumber = 2,
                            episodeNumber = 2,
                            title = "Horizonte Branco",
                            synopsis = "Os sensores detectam um padrão térmico inesperado abaixo do lago congelado.",
                            durationMinutes = 10,
                            streamUrl = AuthorizedDemoStreams.BIG_BUCK_BUNNY,
                            progressMs = 0L,
                            totalDurationMs = 596_000L
                        )
                    )
                )
            ),
            isInMyList = true,
            isRecentlyAdded = true,
            lastWatchedEpisodeId = "cs_s1e2",
            lastWatchedTimestampMs = 1_760_000_500L
        ),
        MediaItem(
            id = "series_codigo_meridian",
            title = "Código Meridian",
            tagline = "Cada transmissão carrega uma assinatura invisível.",
            synopsis = "Um thriller tecnológico sobre engenheiros de rede que descobrem um protocolo fantasma operando nas rotas submarinas de fibra óptica.",
            year = 2025,
            durationMinutes = 42,
            maturityRating = "14+",
            genres = listOf("Suspense", "Tecnologia"),
            mediaType = MediaType.SERIES,
            previewUrl = AuthorizedDemoStreams.ELEPHANTS_DREAM,
            artPalette = ArtPalette(
                primary = Color(0xFF0C2A3E),
                secondary = Color(0xFF070E18),
                accent = Color(0xFF2DD4BF),
                motifSeed = 8
            ),
            seasons = listOf(
                Season(
                    number = 1,
                    title = "Temporada 1",
                    episodes = listOf(
                        Episode(
                            id = "cm_s1e1",
                            seasonNumber = 1,
                            episodeNumber = 1,
                            title = "Latência Zero",
                            synopsis = "Um pico inexplicável de tráfego acende o alerta no centro de operações atlântico.",
                            durationMinutes = 12,
                            streamUrl = AuthorizedDemoStreams.TEARS_OF_STEEL
                        ),
                        Episode(
                            id = "cm_s1e2",
                            seasonNumber = 1,
                            episodeNumber = 2,
                            title = "Chave Espelho",
                            synopsis = "A auditoria de pacotes expõe uma rede paralela ativa há cinco anos.",
                            durationMinutes = 14,
                            streamUrl = AuthorizedDemoStreams.SINTEL
                        )
                    )
                )
            ),
            isRecentlyAdded = true
        ),
        MediaItem(
            id = "series_estacao_vesper",
            title = "Estação Vesper",
            tagline = "A última parada antes do silêncio estelar.",
            synopsis = "Crônicas da vida cotidiana em uma estação orbital de abastecimento onde viajantes de rotas distantes cruzam destinos.",
            year = 2024,
            durationMinutes = 38,
            maturityRating = "12+",
            genres = listOf("Ficção Científica", "Drama"),
            mediaType = MediaType.SERIES,
            artPalette = ArtPalette(
                primary = Color(0xFF2B1C3D),
                secondary = Color(0xFF0C0A16),
                accent = Color(0xFFF5A623),
                motifSeed = 9
            ),
            seasons = listOf(
                Season(
                    number = 1,
                    title = "Temporada 1",
                    episodes = listOf(
                        Episode(
                            id = "ev_s1e1",
                            seasonNumber = 1,
                            episodeNumber = 1,
                            title = "Doca Quatro",
                            synopsis = "Um cargueiro sem manifesto atraca na estação durante a troca de turno.",
                            durationMinutes = 11,
                            streamUrl = AuthorizedDemoStreams.ELEPHANTS_DREAM
                        ),
                        Episode(
                            id = "ev_s1e2",
                            seasonNumber = 1,
                            episodeNumber = 2,
                            title = "Sombra Lunar",
                            synopsis = "A engenheira chefe descobre por que o cargueiro evitou o radar principal.",
                            durationMinutes = 10,
                            streamUrl = AuthorizedDemoStreams.BIG_BUCK_BUNNY
                        )
                    )
                )
            )
        ),

        // --- TV AO VIVO (Live Channels with Channel Switching & HLS/MP4 Streams) ---
        MediaItem(
            id = "live_cinelume_4k",
            title = "CineLume 4K Showcase",
            tagline = "Cinema contínuo em ultra definição.",
            synopsis = "Canal demonstrativo 24h com curadoria de curtas e obras abertas em alta taxa de bits e áudio nítido.",
            year = 2026,
            durationMinutes = 60,
            maturityRating = "L",
            genres = listOf("Cinema", "4K UHD"),
            mediaType = MediaType.LIVE_CHANNEL,
            backdropRes = R.drawable.img_hero_horizontes,
            artPalette = ArtPalette(
                primary = Color(0xFF2B1B0E),
                secondary = Color(0xFF0C0A10),
                accent = Color(0xFFF5A623),
                motifSeed = 10
            ),
            variants = listOf(
                MediaVariant(
                    id = "live1_hls",
                    quality = VideoQuality.UHD_4K,
                    audioLabel = "Ao Vivo • HLS",
                    isDubbed = true,
                    streamUrl = AuthorizedDemoStreams.LIVE_HLS_BIPBOP,
                    formatTag = "HLS"
                )
            ),
            channelNumber = 1,
            epgChannelId = "cinelume_4k",
            currentProgram = "Mostra Anamórfica: Horizontes (Ao Vivo)",
            nextProgram = "21:30 • Sessão Noite de Ouro"
        ),
        MediaItem(
            id = "live_documenta_nature",
            title = "Documenta Nature",
            tagline = "Oceanos, montanhas e ciência em tempo real.",
            synopsis = "Transmissão contínua dedicada a documentários de natureza, vida marinha e expedições científicas.",
            year = 2026,
            durationMinutes = 60,
            maturityRating = "L",
            genres = listOf("Documentário", "Full HD"),
            mediaType = MediaType.LIVE_CHANNEL,
            backdropRes = R.drawable.img_poster_ecos_mar,
            artPalette = ArtPalette(
                primary = Color(0xFF082E3A),
                secondary = Color(0xFF061119),
                accent = Color(0xFF2DD4BF),
                motifSeed = 11
            ),
            variants = listOf(
                MediaVariant(
                    id = "live2_stream",
                    quality = VideoQuality.FULL_HD,
                    audioLabel = "Ao Vivo • Full HD",
                    isDubbed = true,
                    streamUrl = AuthorizedDemoStreams.BIG_BUCK_BUNNY,
                    formatTag = "HLS"
                )
            ),
            channelNumber = 2,
            epgChannelId = "documenta_nature",
            currentProgram = "Planeta Azul: Rotas Profundas",
            nextProgram = "22:00 • Cordilheiras do Sul"
        ),
        MediaItem(
            id = "live_cineclassicos_hd",
            title = "CineClássicos HD",
            tagline = "Restaurações e thrillers inesquecíveis.",
            synopsis = "Curadoria dedicada ao suspense neo-noir, clássicos restaurados e bastidores da sétima arte.",
            year = 2026,
            durationMinutes = 60,
            maturityRating = "12+",
            genres = listOf("Clássicos", "HD"),
            mediaType = MediaType.LIVE_CHANNEL,
            backdropRes = R.drawable.img_poster_noite_ouro,
            artPalette = ArtPalette(
                primary = Color(0xFF241B35),
                secondary = Color(0xFF0A0A14),
                accent = Color(0xFFFFB74D),
                motifSeed = 12
            ),
            variants = listOf(
                MediaVariant(
                    id = "live3_stream",
                    quality = VideoQuality.FULL_HD,
                    audioLabel = "Ao Vivo • Full HD",
                    isDubbed = true,
                    streamUrl = AuthorizedDemoStreams.SINTEL,
                    formatTag = "MP4"
                )
            ),
            channelNumber = 3,
            epgChannelId = "cineclassicos_hd",
            currentProgram = "Especial Neo-Noir: Luz e Sombra",
            nextProgram = "22:15 • Acervo 35mm"
        ),
        MediaItem(
            id = "live_horizon_sci",
            title = "Horizon Sci-Fi",
            tagline = "Mundos futuristas e séries de ficção.",
            synopsis = "Maratonas de ficção científica, especiais espaciais e estreias independentes sem interrupções.",
            year = 2026,
            durationMinutes = 60,
            maturityRating = "12+",
            genres = listOf("Sci-Fi", "4K UHD"),
            mediaType = MediaType.LIVE_CHANNEL,
            backdropRes = R.drawable.img_poster_cronicas_sul,
            artPalette = ArtPalette(
                primary = Color(0xFF10243C),
                secondary = Color(0xFF070D18),
                accent = Color(0xFF38BDF8),
                motifSeed = 13
            ),
            variants = listOf(
                MediaVariant(
                    id = "live4_stream",
                    quality = VideoQuality.UHD_4K,
                    audioLabel = "Ao Vivo • 4K",
                    isDubbed = true,
                    streamUrl = AuthorizedDemoStreams.TEARS_OF_STEEL,
                    formatTag = "HLS"
                )
            ),
            channelNumber = 4,
            epgChannelId = "horizon_scifi",
            currentProgram = "Maratona Órbita: Episódio Especial",
            nextProgram = "21:45 • Fronteira Estelar"
        )
    )
}
