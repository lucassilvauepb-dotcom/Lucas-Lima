package com.cinelume.iptv.data.remote

import android.util.Xml
import com.cinelume.iptv.domain.model.EpgProgram
import org.xmlpull.v1.XmlPullParser
import java.io.Reader
import java.io.StringReader
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * Safe XMLTV EPG parser using XmlPullParser with DTD/external entities disabled.
 */
object XmltvParser {

    private const val MAX_PROGRAMS = 25_000
    private const val MAX_PROGRAMS_PER_CHANNEL = 60

    private val dateFormats = ThreadLocal.withInitial {
        listOf(
            "yyyyMMddHHmmss Z",
            "yyyyMMddHHmmssZ",
            "yyyyMMddHHmmss",
            "yyyyMMddHHmm Z",
            "yyyyMMddHHmmZ",
            "yyyyMMddHHmm"
        ).map { pattern ->
            SimpleDateFormat(pattern, Locale.ROOT).apply {
                timeZone = TimeZone.getTimeZone("UTC")
                isLenient = false
            }
        }
    }

    fun parse(xmlContent: String): List<EpgProgram> {
        if (xmlContent.isBlank()) return emptyList()
        return parse(StringReader(xmlContent))
    }

    fun parse(reader: Reader): List<EpgProgram> {
        val programs = mutableListOf<EpgProgram>()
        val perChannelCount = hashMapOf<String, Int>()

        runCatching {
            val parser = Xml.newPullParser().apply {
                // Disable DTD/external entity processing to prevent XXE/entity expansion attacks
                runCatching { setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false) }
                runCatching { setFeature(XmlPullParser.FEATURE_VALIDATION, false) }
                runCatching { setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false) }
                setInput(reader)
            }

            var currentChannelId: String? = null
            var currentStartMs = 0L
            var currentEndMs = 0L
            val currentTitle = StringBuilder()
            val currentDesc = StringBuilder()
            val currentCategory = StringBuilder()
            var activeTag: String? = null

            var eventType = parser.eventType
            while (eventType != XmlPullParser.END_DOCUMENT && programs.size < MAX_PROGRAMS) {
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        val name = parser.name.lowercase(Locale.ROOT)
                        if (name == "programme") {
                            currentChannelId = parser.getAttributeValue(null, "channel")?.trim()
                            currentStartMs = parseXmltvTimestamp(parser.getAttributeValue(null, "start"))
                            currentEndMs = parseXmltvTimestamp(parser.getAttributeValue(null, "stop"))
                            currentTitle.clear()
                            currentDesc.clear()
                            currentCategory.clear()
                            activeTag = null
                        } else if (currentChannelId != null && (name == "title" || name == "desc" || name == "category")) {
                            activeTag = name
                        }
                    }

                    XmlPullParser.TEXT, XmlPullParser.CDSECT -> {
                        val text = parser.text.orEmpty()
                        if (currentChannelId != null && text.isNotEmpty()) {
                            when (activeTag) {
                                "title" -> currentTitle.append(text)
                                "desc" -> currentDesc.append(text)
                                "category" -> currentCategory.append(text)
                            }
                        }
                    }

                    XmlPullParser.END_TAG -> {
                        val name = parser.name.lowercase(Locale.ROOT)
                        if (name == "programme") {
                            val chId = currentChannelId
                            val titleText = currentTitle.toString().trim()
                            if (!chId.isNullOrBlank() && titleText.isNotBlank() && currentEndMs > currentStartMs) {
                                val count = perChannelCount[chId] ?: 0
                                if (count < MAX_PROGRAMS_PER_CHANNEL) {
                                    perChannelCount[chId] = count + 1
                                    programs += EpgProgram(
                                        id = "${chId}_${currentStartMs}_${programs.size}",
                                        channelId = chId,
                                        title = titleText,
                                        description = currentDesc.toString().trim(),
                                        startTimeMs = currentStartMs,
                                        endTimeMs = currentEndMs,
                                        category = currentCategory.toString().trim()
                                    )
                                }
                            }
                            currentChannelId = null
                            activeTag = null
                        } else if (name == activeTag) {
                            activeTag = null
                        }
                    }
                }
                eventType = parser.next()
            }
        }

        return programs.sortedBy { it.startTimeMs }
    }

    internal fun parseXmltvTimestamp(raw: String?): Long {
        if (raw.isNullOrBlank()) return 0L
        var cleaned = raw.trim()
        if (cleaned.endsWith("Z", ignoreCase = true) && cleaned.length >= 13) {
            cleaned = cleaned.dropLast(1).trimEnd() + "+0000"
        } else {
            val isoOffset = Regex("""([+-]\d{2}):(\d{2})$""")
            cleaned = isoOffset.replace(cleaned, "$1$2")
        }
        val formatters = dateFormats.get().orEmpty()
        for (formatter in formatters) {
            val parsed = runCatching { formatter.parse(cleaned)?.time }.getOrNull()
            if (parsed != null) return parsed
        }
        return 0L
    }

    /**
     * Generates a live, time-aligned demo EPG schedule around [nowMs] for the Demo source
     * so users can experience the EPG Guide immediately on launch.
     */
    fun generateDemoEpg(nowMs: Long = System.currentTimeMillis()): List<EpgProgram> {
        val hourMs = 3_600_000L
        val halfHourMs = 1_800_000L
        val baseSlot = (nowMs / halfHourMs) * halfHourMs

        return listOf(
            // CH 01 CineLume 4K Showcase
            EpgProgram(
                id = "epg_ch1_1",
                channelId = "cinelume_4k",
                title = "Mostra Anamórfica: Horizontes (4K)",
                description = "Exibição especial em ultra definição com fotografia costeira e trilha espacial.",
                startTimeMs = baseSlot - halfHourMs / 2,
                endTimeMs = baseSlot + hourMs,
                category = "Cinema"
            ),
            EpgProgram(
                id = "epg_ch1_2",
                channelId = "cinelume_4k",
                title = "Sessão Noite de Ouro",
                description = "Suspense neo-noir restaurado com áudio nítido e contraste aprimorado.",
                startTimeMs = baseSlot + hourMs,
                endTimeMs = baseSlot + hourMs * 2 + halfHourMs,
                category = "Suspense"
            ),
            // CH 02 Documenta Nature
            EpgProgram(
                id = "epg_ch2_1",
                channelId = "documenta_nature",
                title = "Planeta Azul: Rotas Profundas",
                description = "Expedição submersível acompanhando correntes bioluminescentes no Atlântico Sul.",
                startTimeMs = baseSlot - halfHourMs,
                endTimeMs = baseSlot + halfHourMs,
                category = "Documentário"
            ),
            EpgProgram(
                id = "epg_ch2_2",
                channelId = "documenta_nature",
                title = "Cordilheiras do Sul",
                description = "A vida nas geleiras austrais sob o olhar de cientistas climáticos.",
                startTimeMs = baseSlot + halfHourMs,
                endTimeMs = baseSlot + hourMs * 2,
                category = "Natureza"
            ),
            // CH 03 CineClássicos HD
            EpgProgram(
                id = "epg_ch3_1",
                channelId = "cineclassicos_hd",
                title = "Especial Neo-Noir: Luz e Sombra",
                description = "Curadoria comentada sobre iluminação cinematográfica e clássicos urbanos.",
                startTimeMs = baseSlot - halfHourMs / 2,
                endTimeMs = baseSlot + hourMs,
                category = "Clássicos"
            ),
            EpgProgram(
                id = "epg_ch3_2",
                channelId = "cineclassicos_hd",
                title = "Acervo 35mm",
                description = "Bastidores de restauração digital de grandes obras do cinema.",
                startTimeMs = baseSlot + hourMs,
                endTimeMs = baseSlot + hourMs * 2,
                category = "Cultura"
            ),
            // CH 04 Horizon Sci-Fi
            EpgProgram(
                id = "epg_ch4_1",
                channelId = "horizon_scifi",
                title = "Maratona Órbita: Episódio Especial",
                description = "A tripulação da sonda Lume-9 enfrenta o silêncio de rádio na órbita alta.",
                startTimeMs = baseSlot - halfHourMs,
                endTimeMs = baseSlot + hourMs,
                category = "Sci-Fi"
            ),
            EpgProgram(
                id = "epg_ch4_2",
                channelId = "horizon_scifi",
                title = "Fronteira Estelar",
                description = "Séries de ficção científica sem intervalos.",
                startTimeMs = baseSlot + hourMs,
                endTimeMs = baseSlot + hourMs * 2 + halfHourMs,
                category = "Sci-Fi"
            )
        )
    }
}
