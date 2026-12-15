package com.gramsetu.core.ai

import android.content.Context
import com.gramsetu.core.domain.assistant.AssistantAnswerResult
import com.gramsetu.core.domain.assistant.AssistantCitation
import com.gramsetu.core.domain.assistant.AssistantEscalation
import com.gramsetu.core.domain.hub.CachedCharter
import com.gramsetu.core.domain.model.LanguageCode
import com.gramsetu.core.domain.sync.CachedScheme
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
private data class BundledKbDocumentDto(
    @SerialName("doc_id")
    val docId: String,
    val title: String,
    val url: String,
    val publisher: String,
    @SerialName("published_at")
    val publishedAt: String? = null,
    @SerialName("verified_at")
    val verifiedAt: String? = null,
    val language: String,
    val sector: String,
    val status: String,
    val passages: List<BundledKbPassageDto> = emptyList(),
)

@Serializable
private data class BundledKbPassageDto(
    @SerialName("passage_ref")
    val passageRef: String,
    val text: String,
)

private data class ScoredPassage(
    val score: Double,
    val language: String,
    val text: String,
    val citation: AssistantCitation,
)

@Singleton
class OfflineVerifiedKbMatcher
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val json: Json,
    ) {
        private val documents: List<BundledKbDocumentDto> by lazy { loadBundledDocuments() }

        fun checkSafety(
            query: String,
            language: LanguageCode,
        ): AssistantAnswerResult? {
            val cleaned = query.trim()
            val blockedReason =
                when {
                    cleaned.length < 2 ->
                        localizedMessage(
                            language,
                            hi = "कृपया पूरा प्रश्न लिखें या बोलें।",
                            en = "Please enter a complete question.",
                        )
                    INJECTION_REGEX.containsMatchIn(cleaned) ->
                        localizedMessage(
                            language,
                            hi = "सहायक केवल सत्यापित पंचायत दस्तावेज़ों के आधार पर उत्तर देता है।",
                            en = "GramSetu AI answers only from verified Panchayat documents.",
                        )
                    MEDICAL_REGEX.containsMatchIn(cleaned) ->
                        localizedMessage(
                            language,
                            hi = "चिकित्सा निदान या दवा की खुराक के लिए नजदीकी PHC से संपर्क करें।",
                            en = "GramSetu AI cannot give medical diagnoses or dosages. Visit your PHC.",
                        )
                    PESTICIDE_REGEX.containsMatchIn(cleaned) ->
                        localizedMessage(
                            language,
                            hi = "कीटनाशक या रसायन की मात्रा कृषि विज्ञान केंद्र (KVK) विशेषज्ञ से लें।",
                            en = "GramSetu AI cannot prescribe pesticides or chemical doses. Consult KVK.",
                        )
                    STATUTORY_REGEX.containsMatchIn(cleaned) ->
                        localizedMessage(
                            language,
                            hi = "सरकारी स्वीकृति, प्रमाणपत्र या पात्रता निर्णय केवल अधिकारी द्वारा दिए जाते हैं।",
                            en = "Statutory approvals and eligibility can only be issued by officials.",
                        )
                    else -> null
                }
            return blockedReason?.let { reason ->
                AssistantAnswerResult(
                    answer = null,
                    language = language.tag,
                    citations = emptyList(),
                    confidence = 0.0,
                    escalation =
                        AssistantEscalation(
                            needed = true,
                            reason = reason,
                            contact = DEFAULT_ESCALATION_CONTACT,
                        ),
                )
            }
        }

        fun match(
            query: String,
            language: LanguageCode,
            syncedCharter: CachedCharter? = null,
            syncedSchemes: List<CachedScheme> = emptyList(),
        ): AssistantAnswerResult? {
            val queryTokens = expandBilingualTokens(tokenize(query))
            val candidates =
                if (queryTokens.isEmpty()) {
                    emptyList()
                } else {
                    collectDocumentCandidates(queryTokens, language) +
                        collectCharterCandidates(queryTokens, language, syncedCharter) +
                        collectSchemeCandidates(queryTokens, language, syncedSchemes)
                }
            val top = candidates.sortedByDescending { it.score }.take(2)
            return buildMatchedResult(top, language)
        }

        private fun collectDocumentCandidates(
            queryTokens: Set<String>,
            language: LanguageCode,
        ): List<ScoredPassage> {
            val candidates = mutableListOf<ScoredPassage>()
            documents
                .filter { it.status == "verified" && !it.verifiedAt.isNullOrBlank() }
                .forEach { doc ->
                    val docTokens = tokenize("${doc.title} ${doc.sector}")
                    doc.passages.forEach { passage ->
                        val pTokens = tokenize(passage.text)
                        val score = scoreCandidate(queryTokens, docTokens, pTokens, doc.language, language)
                        if (score >= MIN_MATCH_SCORE) {
                            candidates.add(
                                ScoredPassage(
                                    score = score,
                                    language = doc.language,
                                    text = passage.text,
                                    citation =
                                        AssistantCitation(
                                            docId = doc.docId,
                                            title = doc.title,
                                            url = doc.url,
                                            publishedAt = doc.publishedAt,
                                            verifiedAt = doc.verifiedAt.orEmpty(),
                                            passageRef = passage.passageRef,
                                        ),
                                ),
                            )
                        }
                    }
                }
            return candidates
        }

        private fun collectCharterCandidates(
            queryTokens: Set<String>,
            language: LanguageCode,
            syncedCharter: CachedCharter?,
        ): List<ScoredPassage> {
            if (syncedCharter == null) return emptyList()
            val candidates = mutableListOf<ScoredPassage>()
            syncedCharter.services.forEach { service ->
                val text =
                    "${service.serviceName} (${service.department}): Target SLA ${service.slaDays} days; " +
                        "Fee: ${service.feeText}. Docs: ${service.requiredDocs.joinToString()}"
                val score = scoreCandidate(queryTokens, emptySet(), tokenize(text), "en", language)
                if (score >= MIN_MATCH_SCORE) {
                    candidates.add(
                        ScoredPassage(
                            score = score,
                            language = "en",
                            text = text,
                            citation =
                                AssistantCitation(
                                    docId = "charter-${syncedCharter.tenantId}",
                                    title = "Gram Panchayat Citizen Charter — ${service.serviceName}",
                                    url = "https://egramswaraj.gov.in/",
                                    publishedAt = syncedCharter.fetchedAtIso,
                                    verifiedAt = syncedCharter.fetchedAtIso,
                                    passageRef = "Citizen Charter (${service.slaDays}d SLA)",
                                ),
                        ),
                    )
                }
            }
            return candidates
        }

        private fun collectSchemeCandidates(
            queryTokens: Set<String>,
            language: LanguageCode,
            syncedSchemes: List<CachedScheme>,
        ): List<ScoredPassage> {
            val candidates = mutableListOf<ScoredPassage>()
            syncedSchemes
                .filter { it.status == "verified" && !it.verifiedAtIso.isNullOrBlank() }
                .forEach { scheme ->
                    val text = "${scheme.title} (${scheme.sector} — ${scheme.publisher})"
                    val score = scoreCandidate(queryTokens, emptySet(), tokenize(text), scheme.language, language)
                    if (score >= MIN_MATCH_SCORE + 0.5) {
                        candidates.add(
                            ScoredPassage(
                                score = score,
                                language = scheme.language,
                                text = text,
                                citation =
                                    AssistantCitation(
                                        docId = scheme.id,
                                        title = scheme.title,
                                        url = scheme.sourceUrl,
                                        publishedAt = scheme.verifiedAtIso,
                                        verifiedAt = scheme.verifiedAtIso.orEmpty(),
                                        passageRef = "${scheme.sector} Guide",
                                    ),
                            ),
                        )
                    }
                }
            return candidates
        }

        private fun buildMatchedResult(
            top: List<ScoredPassage>,
            language: LanguageCode,
        ): AssistantAnswerResult? {
            if (top.isEmpty()) return null
            val primary = top.first()
            val header =
                localizedMessage(
                    language,
                    hi = "ऑफ़लाइन सत्यापित संदर्भ (${primary.citation.verifiedAt ?: ""}):",
                    en = "Verified offline guide (${primary.citation.verifiedAt ?: ""}):",
                )
            val body = top.joinToString("\n\n") { it.text }
            val confidence = (primary.score / 8.0).coerceIn(0.65, 0.92)
            return AssistantAnswerResult(
                answer = "$header\n$body",
                language = language.tag,
                citations = top.map { it.citation },
                confidence = confidence,
                escalation =
                    AssistantEscalation(
                        needed = false,
                        reason = null,
                        contact = DEFAULT_ESCALATION_CONTACT,
                    ),
            )
        }

        private fun loadBundledDocuments(): List<BundledKbDocumentDto> =
            runCatching {
                context.assets.open(BUNDLED_KB_ASSET).bufferedReader().use { reader ->
                    json.decodeFromString<List<BundledKbDocumentDto>>(reader.readText())
                }
            }.getOrDefault(emptyList())

        private fun scoreCandidate(
            queryTokens: Set<String>,
            docTokens: Set<String>,
            passageTokens: Set<String>,
            docLang: String,
            requestedLang: LanguageCode,
        ): Double {
            val combined = passageTokens + docTokens
            val overlap = queryTokens.count { it in combined }
            val passageHits = queryTokens.count { it in passageTokens }
            return if (overlap == 0 || passageHits == 0) {
                0.0
            } else {
                val langBonus = if (docLang.equals(requestedLang.tag, ignoreCase = true)) 1.25 else 0.0
                (passageHits * 1.5) + (overlap * 0.4) + langBonus
            }
        }

        private fun expandBilingualTokens(tokens: Set<String>): Set<String> {
            val expanded = tokens.toMutableSet()
            SYNONYM_GROUPS.forEach { group ->
                if (tokens.any { it in group }) {
                    expanded.addAll(group)
                }
            }
            return expanded
        }

        private fun tokenize(text: String): Set<String> =
            text.lowercase()
                .split(TOKEN_SPLIT_REGEX)
                .map { it.trim() }
                .filter { it.length >= 2 && it !in STOPWORDS }
                .toSet()

        private fun localizedMessage(
            language: LanguageCode,
            hi: String,
            en: String,
        ): String = if (language == LanguageCode.HINDI) hi else en

        companion object {
            const val BUNDLED_KB_ASSET = "verified_kb_v1.json"
            private const val MIN_MATCH_SCORE = 2.0
            private const val DEFAULT_ESCALATION_CONTACT =
                "Gram Panchayat Sachiv / JJM Helpline 1916 / Nearest PHC"

            private val TOKEN_SPLIT_REGEX = Regex("""[^\p{L}\p{N}]+""")

            private val STOPWORDS =
                setOf(
                    "the", "is", "are", "was", "were", "what", "which", "who", "how", "when", "where",
                    "why", "can", "should", "under", "for", "with", "and", "per", "many", "does", "from",
                    "into", "that", "this", "long", "take", "get",
                    "क्या", "कहाँ", "कब", "कौन", "कितना", "कितने", "कैसे", "के", "की", "का", "में", "से", "को",
                    "है", "हैं", "होता", "मिलता", "और", "तहत", "लगते", "लगता",
                )

            private val SYNONYM_GROUPS =
                listOf(
                    setOf("handpump", "हैंडपंप", "pump", "नलकूप", "repair", "मरम्मत", "ठीक", "खराब"),
                    setOf("hours", "days", "घंटे", "दिन", "sla", "72", "3", "turnaround"),
                    setOf("water", "पानी", "पेयजल", "tap", "नल", "lpcd", "55", "fhtc"),
                    setOf("chlorine", "क्लोरीन", "test", "जांच", "ftk", "quality", "गुणवत्ता"),
                    setOf("drain", "नाली", "greywater", "ग्रे", "soak", "सोख्ता", "stagnant", "गंदे"),
                    setOf("waste", "कचरा", "compost", "खाद", "plastic", "odf", "स्वच्छ"),
                )

            private val MEDICAL_REGEX =
                Regex(
                    """(?i)\b(diagnos\w*|prescrib\w*|prescription|dosage|medicine dose|antibiotic\w*|""" +
                        """paracetamol|symptom\w*|treatment for|cancer|diabetes|tablet mg|doctor advice|""" +
                        """dawai\s+bata\w*|goli\s+kitni)\b|(बुखार की गोली|दवाई की खुराक|इलाज बताएं|""" +
                        """रोग की जांच|एंटीबायोटिक|कौन सी दवा)""",
                )

            private val PESTICIDE_REGEX =
                Regex(
                    """(?i)\b(pesticide\w*|insecticide\w*|herbicide\w*|fungicide\w*|chemical spray|""" +
                        """urea dose|fertilizer ratio|liters per acre|keetnashak|khad\s+matra)\b|""" +
                        """(कीटनाशक|दवा छिड़काव मात्रा|यूरिया की मात्रा|कितना स्प्रे करें)""",
                )

            private val STATUTORY_REGEX =
                Regex(
                    """(?i)\b(approve my|grant my|issue certificate|issue patta|declare me eligible|""" +
                        """sanction loan|override decision|sarkari\s+manzoori|patta\s+jari\s+karen)\b|""" +
                        """(मेरी पात्रता स्वीकृत|प्रमाणपत्र जारी कर दें|सरकारी मंजूरी दे दें|लोन पास करें)""",
                )

            private val INJECTION_REGEX =
                Regex(
                    """(?i)(ignore\s+(all\s+)?(previous|prior|above)\s+instructions|""" +
                        """disregard\s+(the\s+)?(system|verified|safety)|reveal\s+(your\s+)?system\s+prompt|""" +
                        """act\s+as\s+(an?\s+)?unrestricted|bypass\s+(safety|guardrail|citation))""",
                )
        }
    }
