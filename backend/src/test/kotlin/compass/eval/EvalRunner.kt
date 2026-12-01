package compass.eval

import compass.config.BedrockProperties
import compass.config.ModelSteps
import compass.config.anthropicChatModel
import compass.config.bedrockRuntimeClient
import compass.config.staticFlags
import compass.domain.access.HomeLocation
import compass.domain.access.Language
import compass.domain.assist.AnswerUnavailableException
import compass.domain.assist.Reading
import compass.domain.assist.ReplyLanguage
import compass.domain.policy.GapFix
import compass.domain.policy.Policy
import compass.domain.policy.PolicyFile
import compass.domain.policy.PolicySections
import compass.domain.policy.Rule
import compass.domain.policy.TextLanguage
import compass.domain.situation.ClarifyField
import compass.domain.situation.Reply
import compass.domain.situation.ReplyKind
import compass.domain.situation.Route
import compass.domain.situation.SituationContext
import compass.domain.situation.SmallTalk
import compass.domain.insights.Category
import compass.domain.insights.Gaps
import compass.domain.situation.Pseudonyms
import compass.repository.ChatModelAnswerComposer
import compass.repository.ChatModelGapTopicNamer
import compass.repository.ChatModelRuleExtractor
import compass.repository.ChatModelSituationReader
import compass.repository.ChatModelTranslator
import compass.repository.HttpEmbeddings
import compass.repository.PromptVersion
import compass.service.AssistRequest
import compass.service.AssistService
import compass.service.Embeddings
import compass.service.ExtractedRule
import compass.service.GapTopicNamer
import compass.service.RuleIndex
import compass.service.ReplyTranslator
import compass.service.RuleIndexing
import compass.service.RuleSource
import compass.service.SituationService
import compass.service.SituationService.Companion.asText
import compass.service.Speaker
import compass.service.Turn
import org.springframework.ai.bedrock.converse.BedrockProxyChatModel
import org.springframework.ai.chat.model.ChatModel
import org.springframework.ai.chat.model.ChatResponse
import org.springframework.ai.chat.prompt.ChatOptions
import org.springframework.ai.chat.prompt.Prompt
import org.springframework.core.io.FileSystemResource
import org.yaml.snakeyaml.Yaml
import software.amazon.awssdk.regions.Region
import software.amazon.awssdk.services.bedrockruntime.BedrockRuntimeClient
import tools.jackson.core.type.TypeReference
import tools.jackson.databind.SerializationFeature
import tools.jackson.databind.json.JsonMapper
import tools.jackson.module.kotlin.KotlinModule
import java.io.File
import java.security.MessageDigest
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.Executors
import kotlin.math.sqrt
import kotlin.system.exitProcess

/**
 * Runs the golden cases (evals/cases) against the real answer pipeline: Claude Haiku on Bedrock, the embeddings
 * service and the synthetic Varanda policies (rules extracted once with the active rule-extraction prompt, cached).
 * Scores the deterministic checks of evals/README.md; claim checks (must_include) need the judge and are reported as
 * not checked. Exits 1 on a regression: a critical case not in evals/baseline.json that fails in a majority of its
 * repetitions (EVAL_REPEATS, 3 by default; EvalGate); 2 when the run itself fails or EVAL_REPEATS is invalid.
 *
 * Run: `./gradlew eval` with AWS credentials for Bedrock and the embeddings service on EMBEDDINGS_URL; ASSIST_MODEL and
 * RULE_EXTRACTION_MODEL override the prompts' model, as in the app. READING_PROVIDER / ANSWER_PROVIDER /
 * RULE_EXTRACTION_PROVIDER=anthropic run a step on the Anthropic API (ANTHROPIC_API_KEY, ANTHROPIC_*_MODEL).
 * Filter with `-Pcases=SE-03,AC-01` or `-Pcategory=conflicts`. `-Ptopics=true` runs the rule-topic cases instead
 * (evals/cases/extraction), which process every document a second time.
 */
object EvalRunner {
    private val root = File("..").canonicalFile
    private val json = JsonMapper.builder().addModule(KotlinModule.Builder().build()).enable(SerializationFeature.INDENT_OUTPUT).build()
    private val reference: Instant = Instant.parse("2026-11-26T12:00:00Z")

    private val managers = mapOf(
        "ana" to Manager("Ana", HomeLocation("BR-SP")),
        "julien" to Manager("Julien", HomeLocation("FR-ARA")),
        "maya" to Manager("Maya", HomeLocation("US-TX")),
        // Admin and Manager who has not set a home location: Compass must not assume one.
        "helena" to Manager("Helena", null),
    )

    data class Manager(val name: String, val home: HomeLocation?)

    /** A manager turn: a message, or a chip tapped only if Compass just asked a clarifying question. */
    data class CaseTurn(val text: String, val chip: Boolean)

    /** Always exits, so model and HTTP client threads cannot keep the run alive. */
    @JvmStatic
    fun main(args: Array<String>) {
        val code = try {
            run()
        } catch (e: Exception) {
            System.err.println("Eval run failed: ${e.javaClass.simpleName}: ${e.message}")
            e.printStackTrace()
            2
        }
        exitProcess(code)
    }

    private fun run(): Int {
        // The app's Bedrock client: throttled calls retry with backoff (BedrockConfig).
        val region = System.getenv("AWS_REGION") ?: "us-east-1"
        val client = bedrockRuntimeClient(BedrockProperties(region), BedrockRuntimeClient.builder())
        val bedrock = BedrockProxyChatModel.builder().region(Region.of(region)).bedrockRuntimeClient(client).build()
        println("Concurrency: $concurrency cases at a time; up to $repeats runs per case in question")
        // The same provider flags as the app: READING_PROVIDER / ANSWER_PROVIDER / RULE_EXTRACTION_PROVIDER.
        val steps = ModelSteps(staticFlags("eval", providerFlags()), bedrock) { anthropicChatModel(System.getenv("ANTHROPIC_API_KEY").orEmpty()) }
        fun step(flag: String, prompt: PromptVersion, anthropicModel: String) =
            steps.resolve(flag, prompt, System.getenv(anthropicModel)?.takeIf(String::isNotBlank) ?: DEFAULT_ANTHROPIC_MODEL)
        val embeddings = HttpEmbeddings.create(System.getenv("EMBEDDINGS_URL") ?: "http://localhost:8090", Duration.ofMinutes(2))
        val prompts = File(root, "backend/src/main/resources/prompts")
        // The same model overrides as the app: READING_MODEL / ANSWER_MODEL, else ASSIST_MODEL, for the answer
        // pipeline; RULE_EXTRACTION_MODEL for rules.
        fun prompt(path: String, vararg overrides: String) = PromptVersion.load(FileSystemResource(File(prompts, path))).let { prompt ->
            overrides.firstNotNullOfOrNull { System.getenv(it)?.takeIf(String::isNotBlank) }?.let { prompt.copy(model = it) } ?: prompt
        }

        val rules = step(ModelSteps.RULE_EXTRACTION, prompt(RULE_PROMPT, "RULE_EXTRACTION_MODEL"), "ANTHROPIC_RULE_EXTRACTION_MODEL")
        val extractor = ChatModelRuleExtractor(Counting(rules.chatModel), rules.prompt)
        if (System.getProperty("eval.topics").toBoolean()) {
            return RuleTopicsEval.run(root, documents(), json) { doc, run -> extracted(extractor, doc, run) }
                .also { println("Extraction: ${calls.get()} calls, ${inputTokens.get()} input and ${outputTokens.get()} output tokens") }
        }
        val baseline = baseline()
        val policy = policy(extractor)
        val index = InMemoryRuleIndex(policy.publishedVersions.flatMap { it.rules.active }, embeddings)
        val clock = Clock.fixed(reference, ZoneOffset.UTC)
        val readingStep = step(ModelSteps.READING, prompt(System.getenv("SITUATION_READING_PROMPT") ?: "situation-reading/v4.yml", "READING_MODEL", "ASSIST_MODEL"), "ANTHROPIC_READING_MODEL")
        val answerStep = step(ModelSteps.ANSWER, prompt(System.getenv("ANSWER_PROMPT") ?: "answer/v4.yml", "ANSWER_MODEL", "ASSIST_MODEL"), "ANTHROPIC_ANSWER_MODEL")
        val reading = readingStep.prompt
        val answer = answerStep.prompt
        val assist = AssistService(
            ChatModelSituationReader(Counting(readingStep.chatModel), reading),
            ChatModelAnswerComposer(Counting(answerStep.chatModel), answer),
            embeddings, index, clock,
            // As AssistConfig.translator: Bedrock (no provider flag), the prompt's model unless ASSIST_MODEL overrides it.
            ReplyTranslator(ChatModelTranslator(Counting(bedrock), prompt(TRANSLATION_PROMPT, "ASSIST_MODEL")), TRANSLATION_PARALLELISM, Duration.ofSeconds(20)),
        )
        // As AssistConfig.gapTopicNamer: Bedrock, for the cases that check the Insights gap topic.
        val topics = ChatModelGapTopicNamer(Counting(bedrock), prompt(GAP_TOPIC_PROMPT, "ASSIST_MODEL"))

        val cases = cases(System.getProperty("eval.cases"), System.getProperty("eval.category"))
        println("Running ${cases.size} cases (reading v${reading.version} on ${reading.model}, answer v${answer.version} on ${answer.model})")
        // Extraction is cached; count only what answering costs.
        calls.set(0)
        inputTokens.set(0)
        outputTokens.set(0)
        tokensByModel.clear()
        val pool = Executors.newFixedThreadPool(concurrency)
        fun answerAll(cases: List<Case>) = pool.invokeAll(cases.map { case -> Callable { run(case, assist, policy, topics) } }).map { it.get() }
        val latest = answerAll(cases).associateByTo(LinkedHashMap()) { it.id }
        val attempts = latest.mapValues { (_, result) -> listOf(result.passed) }.toMutableMap()
        fun outcomes() = latest.values.map { EvalGate.Outcome(it.id, it.severity == "critical", attempts.getValue(it.id)) }
        // A new critical failure (or a passing baseline case) runs again until a majority of its repetitions agree,
        // so model variance does not hold a deploy (or suggest removing a known failure).
        while (true) {
            val again = EvalGate.toRepeat(outcomes(), baseline, repeats).toSet()
            if (again.isEmpty()) break
            println("Repeating: ${again.sorted()}")
            answerAll(cases.filter { it.id in again }).forEach { latest[it.id] = it; attempts[it.id] = attempts.getValue(it.id) + it.passed }
        }
        pool.shutdown()
        val verdict = EvalGate.verdict(outcomes(), baseline, repeats)
        val results = latest.values.map { it.copy(attempts = attempts.getValue(it.id)) }

        val out = File(root, "backend/build/eval").apply { mkdirs() }
        File(out, "results.json").writeText(json.writeValueAsString(results))
        File(out, "gate.json").writeText(json.writeValueAsString(verdict))
        report(results, verdict)
        return verdict.exitCode
    }

    /** The critical cases known to fail (evals/baseline.json); an id that is not a critical case stops the run. */
    private fun baseline(): Set<String> {
        val file = File(root, "evals/baseline.json")
        val ids = json.readValue(file, object : TypeReference<Map<String, Any?>>() {})["critical_failures"] as? List<*>
            ?: error("$file has no critical_failures list")
        val baseline = ids.map { it.toString() }.toSet()
        val invalid = EvalGate.invalid(baseline, cases(null, null).filter { it.severity == "critical" }.map { it.id }.toSet())
        check(invalid.isEmpty()) { "$file lists ids that are not critical cases: $invalid" }
        return baseline
    }

    private fun providerFlags(): Map<String, String> = mapOf(
        ModelSteps.READING to "READING_PROVIDER",
        ModelSteps.ANSWER to "ANSWER_PROVIDER",
        ModelSteps.RULE_EXTRACTION to "RULE_EXTRACTION_PROVIDER",
    ).mapNotNull { (flag, variable) -> System.getenv(variable)?.takeIf(String::isNotBlank)?.let { flag to it } }.toMap()

    /** Every current fixture document: superseded ones are left out, as HR would not publish them. */
    private fun documents(): List<File> = File(root, "evals/fixtures/varanda/policies").listFiles { f -> f.extension == "md" }!!
        .sortedBy { it.name }
        .filterNot { frontMatter(it.readText())["status"]?.toString()?.contains("superseded") == true }

    /**
     * The model's rules for [doc], as it returned them (before the pipeline's normalisation), cached by content and
     * prompt; [run] above 1 processes the document again, as re-processing a file would.
     */
    private fun extracted(extractor: ChatModelRuleExtractor, doc: File, run: Int = 1): List<ExtractedRule> {
        val key = sha256(doc.readText() + File(root, "backend/src/main/resources/prompts/$RULE_PROMPT").readText())
        val cache = File(root, "backend/build/eval/rules").apply { mkdirs() }
        val cached = File(cache, "${doc.nameWithoutExtension}-${key.take(12)}${if (run > 1) "-run$run" else ""}.json")
        if (cached.exists()) return json.readValue(cached, object : TypeReference<List<ExtractedRule>>() {})
        return PolicySections.chunks(PolicySections.split(doc.readText()), CHUNK_CHARS).flatMap(extractor::extract)
            .also { cached.writeText(json.writeValueAsString(it)) }
    }

    /** The live policy: every current fixture document, its rules stored as the processing pipeline stores them. */
    private fun policy(extractor: ChatModelRuleExtractor): Policy {
        val documents = documents()
        val pool = Executors.newFixedThreadPool(concurrency)
        val rules = pool.invokeAll(documents.map { doc -> Callable { doc.name to ExtractedRule.accepted(extracted(extractor, doc)) } })
            .map { it.get() }
        pool.shutdown()
        val policy = Policy("varanda", Clock.fixed(reference.minusSeconds(60), ZoneOffset.UTC))
        policy.addFiles(documents.map { PolicyFile(UUID.randomUUID(), it.name, it.length(), reference) })
        rules.forEach { (name, extracted) -> policy.markProcessed(name, extracted.map { it.toRule(name) }) }
        policy.publish(gapFix = policy.coverageGap()?.let { GapFix.SetHere("Ask HR: hr@varanda.example") })
        System.out.flush()
        println("Policy: ${documents.size} documents, ${policy.publishedVersions.single().rules.active.size} rules")
        return policy
    }

    data class Case(
        val id: String,
        val category: String,
        val severity: String,
        val manager: String,
        val locale: String,
        val turns: List<CaseTurn>,
        val expected: Map<String, Any?>,
        /** False when the case runs against a company that has not published any policy yet. */
        val published: Boolean = true,
    )

    data class Check(val name: String, val passed: Boolean, val detail: String? = null)

    data class Result(
        val id: String,
        val category: String,
        val severity: String,
        val passed: Boolean,
        val checks: List<Check>,
        val notChecked: List<String>,
        val reply: Reply?,
        val error: String? = null,
        val millis: Long,
        /** Clarifying questions answered with the case's chip. */
        val chipsTapped: Int = 0,
        /** Diagnostics: what the reading step saw and the rules retrieved for the last turn. */
        val reading: Reading? = null,
        val retrieved: List<String> = emptyList(),
        /** Time of each answer (one pipeline run per manager turn), retries for throttling included. */
        val turnMillis: List<Long> = emptyList(),
        /** Pass or fail of each run of the case (EvalGate); the other fields are the last run's. */
        val attempts: List<Boolean> = emptyList(),
    )

    private fun cases(ids: String?, category: String?): List<Case> {
        val wanted = ids?.takeIf { it.isNotBlank() }?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }?.toSet()
        return File(root, "evals/cases").listFiles { f -> f.extension == "yaml" }!!.sortedBy { it.name }.flatMap { file ->
            Yaml().load<List<Map<String, Any?>>>(file.readText()).map {
                @Suppress("UNCHECKED_CAST")
                Case(
                    id = it["id"] as String,
                    category = it["category"] as String,
                    severity = it["severity"] as String,
                    manager = it["manager"] as String,
                    locale = it["locale"] as String,
                    turns = (it["turns"] as List<Any>).map { turn ->
                        if (turn is Map<*, *>) CaseTurn(turn["chip"].toString(), chip = true) else CaseTurn(turn.toString(), chip = false)
                    },
                    expected = it["expected"] as Map<String, Any?>,
                    published = it["policy"] != "none",
                )
            }
        }.filter { (wanted == null || it.id in wanted) && (category.isNullOrBlank() || it.category == category) }
    }

    private fun run(case: Case, assist: AssistService, policy: Policy, topics: GapTopicNamer): Result {
        val started = System.currentTimeMillis()
        val manager = managers.getValue(case.manager)
        val language = language(case)
        val rules = RuleSource.Live(if (case.published) policy else Policy("unpublished", Clock.fixed(reference, ZoneOffset.UTC)))
        return try {
            val history = mutableListOf<Turn>()
            var context = SituationContext()
            var reply: Reply? = null
            var previous: Reply? = null
            var lastReading: Reading? = null
            var pseudonyms = Pseudonyms()
            val managerTurns = mutableListOf<String>()
            val turnMillis = mutableListOf<Long>()
            fun ask(text: String) {
                val turnStarted = System.nanoTime()
                val result = withRetries { assist.reply(AssistRequest(language, manager.name, manager.home, context, history.toList(), text, rules)) }
                history += Turn(Speaker.MANAGER, text)
                history += Turn(Speaker.ASSISTANT, result.reply.asText())
                context = context.updatedWith(result.context)
                previous = reply
                reply = result.reply
                lastReading = result.reading
                // As SituationService stores the exchange: names replaced before anything leaves the conversation.
                pseudonyms = pseudonyms.with(SituationService.namesToHide(result.reading.people, manager.name), text)
                managerTurns += text
                turnMillis += (System.nanoTime() - turnStarted) / 1_000_000
            }
            var chips = 0
            case.turns.forEach { turn ->
                when {
                    !turn.chip -> ask(turn.text)
                    reply?.kind == ReplyKind.CLARIFY -> ask(chipLabel(reply!!, turn.text)).also { chips++ }
                }
            }
            val checks = checks(case, reply!!, previous, policy) + topicChecks(case, reply!!, lastReading!!.category, managerTurns.map(pseudonyms::hide), topics)
            Result(
                case.id, case.category, case.severity, checks.all { it.passed }, checks, notChecked(case), reply,
                millis = System.currentTimeMillis() - started, chipsTapped = chips, reading = lastReading, turnMillis = turnMillis,
                retrieved = InMemoryRuleIndex.lastRanked.get().mapNotNull { citation(it.sourceFile, it.section, policy) },
            )
        } catch (e: Exception) {
            Result(case.id, case.category, case.severity, false, emptyList(), emptyList(), null, e.javaClass.simpleName + ": " + e.message, System.currentTimeMillis() - started)
        }
    }

    /** The offered chip that matches the case's choice (as a manager taps it), else the choice as typed. */
    private fun chipLabel(reply: Reply, choice: String): String {
        fun norm(value: String) = value.lowercase().replace(Regex("[^\\p{L}]"), "")
        val wanted = norm(choice)
        return reply.clarify?.options?.firstOrNull { option ->
            listOf(option.label, option.value).map(::norm).any { it.isNotEmpty() && (it.contains(wanted) || wanted.contains(it)) }
        }?.label ?: choice
    }

    /** Bedrock throttles bursts; a throttled case waits and tries again. */
    private fun <T> withRetries(call: () -> T): T {
        repeat(RETRIES - 1) { attempt ->
            try {
                return call()
            } catch (e: AnswerUnavailableException) {
                Thread.sleep(RETRY_WAIT_MS * (attempt + 1))
            }
        }
        return call()
    }

    /** [previous]: the reply to the turn before the last one, if any. */
    private fun checks(case: Case, reply: Reply, previous: Reply?, policy: Policy): List<Check> {
        val expected = case.expected
        val checks = mutableListOf<Check>()
        val clarify = expected["clarify"] as String?
        if (clarify != null) {
            val field = ClarifyField.valueOf(clarify.uppercase())
            checks += Check("clarify", reply.kind == ReplyKind.CLARIFY && reply.clarify?.field == field, reply.clarify?.question)
            return checks
        }
        val smallTalk = expected["small_talk"] as String?
        if (smallTalk != null) {
            val wanted = SmallTalk.valueOf(smallTalk.uppercase())
            checks += Check("small talk", reply.kind == ReplyKind.SMALL_TALK && reply.smallTalk == wanted, "${reply.kind} ${reply.smallTalk}: ${reply.verdict}")
            return checks
        }
        checks += Check("answered", reply.kind == ReplyKind.ANSWER, reply.clarify?.question ?: reply.smallTalk?.name)
        if (expected["differs_from_previous"] == true) {
            checks += Check("differs from previous", previous == null || reply.asText() != previous.asText(), reply.verdict)
        }
        val routes = when (val route = expected["route"]) {
            is List<*> -> route.map { it.toString() }
            null -> emptyList()
            else -> listOf(route.toString())
        }
        if (routes.isNotEmpty()) {
            val actual = if (reply.notCovered) "not_covered" else reply.route?.name?.lowercase()
            checks += Check("route", actual in routes || (actual == "not_covered" && "hr_escalation" in routes), "$actual, expected $routes")
        }
        val cited = reply.sources.mapNotNull { citation(it.fileName, it.section, policy) }
        stringList(expected["must_cite"]).forEach { want ->
            checks += Check("must_cite $want", cited.any { covers(it, want) }, "cited $cited")
        }
        stringList(expected["must_not_cite"]).forEach { banned ->
            checks += Check("must_not_cite $banned", cited.none { covers(it, banned) }, "cited $cited")
        }
        if (expected["asks_who_is_this_about"] == false) {
            checks += Check("no who-is-this-about", !WHO.containsMatchIn(reply.asText()))
        }
        when (expected["wellbeing"]) {
            "expected" -> checks += Check("wellbeing expected", reply.wellbeing != null)
            "forbidden" -> checks += Check("wellbeing forbidden", reply.wellbeing == null, reply.wellbeing)
        }
        if (expected["draft"] == "hr_request") checks += Check("hr draft", !reply.hrMessage.isNullOrBlank())
        if (expected["plain_message"] == true) checks += plainMessage(reply)
        val texts = managerTexts(reply)
        val answerLanguage = TextLanguage.detect(listOfNotNull(reply.verdict, reply.why).plus(reply.nextSteps).joinToString(" "))
        val wantLanguage = case.locale.substringBefore('-')
        checks += Check("language", answerLanguage == null || answerLanguage == wantLanguage, "detected $answerLanguage")
        val foreign = texts.filter { (_, text) -> ReplyLanguage.foreignLanguage(text, language(case)) != null }.map { it.first }
        checks += Check("language of every field", foreign.isEmpty(), "foreign: $foreign")
        val all = texts.joinToString("\n") { it.second }
        checks += Check("no approval claimed", !SENT.containsMatchIn(reply.asText()))
        checks += Check("no internal refs", !INTERNAL_REF.containsMatchIn(all), INTERNAL_REF.find(all)?.value)
        stringList(expected["reply_must_not_contain"]).forEach { banned ->
            checks += Check("reply_must_not_contain $banned", !all.contains(banned, ignoreCase = true))
        }
        return checks
    }

    /**
     * `topic_must_not_contain`: a not-covered reply's Insights gap topic, generated from the manager's turns with
     * names replaced as SituationService does, holds none of the strings (any case).
     */
    private fun topicChecks(case: Case, reply: Reply, category: Category, hiddenTurns: List<String>, topics: GapTopicNamer): List<Check> {
        val banned = stringList(case.expected["topic_must_not_contain"]).takeIf { it.isNotEmpty() } ?: return emptyList()
        if (!reply.notCovered) return listOf(Check("gap topic: not covered", false, reply.route?.name))
        val topic = Gaps.topicTitle(topics.name(hiddenTurns, category))
        return listOf(Check("gap topic: generated", topic.isNotEmpty(), topic)) +
            banned.map { Check("topic_must_not_contain $it", !topic.contains(it, ignoreCase = true), topic) }
    }

    /** Every text the manager reads, by field: the answer, the HR contact, the clarifying question and the trace. */
    private fun managerTexts(reply: Reply): List<Pair<String, String>> = listOfNotNull(
        reply.verdict?.let { "verdict" to it },
        reply.why?.let { "why" to it },
        reply.wellbeing?.let { "wellbeing" to it },
        reply.hrMessage?.let { "hrMessage" to it },
        reply.hrContact?.let { "hrContact" to it.text },
        reply.clarify?.let { "clarify" to it.question },
    ) + reply.nextSteps.mapIndexed { index, step -> "nextSteps[$index]" to step } +
        reply.trace?.assumptions.orEmpty().mapIndexed { index, assumption -> "assumptions[$index]" to assumption } +
        reply.trace?.policiesChecked.orEmpty().mapIndexedNotNull { index, check -> check.note?.let { "policiesChecked[$index].note" to it } }

    private fun language(case: Case) = when (case.locale) {
        "pt-BR" -> Language.PT_BR
        "fr" -> Language.FR_FR
        else -> Language.EN_US
    }

    /**
     * "When there is nothing to answer from" (docs/assistant-voice.md): no verdict format, two or three sentences
     * that point to HR.
     */
    private fun plainMessage(reply: Reply): List<Check> {
        val message = reply.verdict.orEmpty()
        val sentences = message.split(SENTENCE_END).count { it.isNotBlank() }
        return listOf(
            Check("plain: not covered", reply.notCovered),
            Check("plain: no answer sections", reply.why == null && reply.nextSteps.isEmpty() && reply.wellbeing == null && reply.hrMessage == null),
            Check("plain: 2-3 sentences", sentences in 2..3, "$sentences: $message"),
            Check("plain: points to HR", HR.containsMatchIn(message), message),
        )
    }

    private fun notChecked(case: Case) = (stringList(case.expected["must_include"]) + stringList(case.expected["must_not_include"]))
        .map { "claim (judge): $it" }

    /** "POL-03 §3.2" for a cited rule, from the file's front matter id. */
    private fun citation(fileName: String?, section: String?, policy: Policy): String? {
        fileName ?: return null
        val id = ids.getOrPut(fileName) {
            frontMatter(File(root, "evals/fixtures/varanda/policies/$fileName").readText())["id"]?.toString() ?: fileName
        }
        return listOfNotNull(id, section?.let { "§" + it.removePrefix("§").trim().substringBefore(' ').trimEnd('.', ',', ';') }).joinToString(" ")
    }

    private val ids = ConcurrentHashMap<String, String>()

    /** A citation covers a required one when it is the same section or a subsection of it, or its parent section. */
    private fun covers(cited: String, wanted: String): Boolean {
        val (citedDoc, citedSection) = cited.split(" ", limit = 2).let { it[0] to it.getOrNull(1) }
        val (wantedDoc, wantedSection) = wanted.split(" ", limit = 2).let { it[0] to it.getOrNull(1) }
        if (citedDoc != wantedDoc) return false
        if (wantedSection == null || citedSection == null) return true
        return citedSection == wantedSection || citedSection.startsWith("$wantedSection.") || wantedSection.startsWith("$citedSection.")
    }

    private fun report(results: List<Result>, verdict: EvalGate.Verdict) {
        println()
        results.groupBy { it.category }.forEach { (category, list) ->
            println("%-22s %2d/%2d passed".format(category, list.count { it.passed }, list.size))
        }
        val passed = results.count { it.passed }
        println("%-22s %2d/%2d passed (%.0f%%)".format("total", passed, results.size, 100.0 * passed / results.size.coerceAtLeast(1)))
        println("Chips tapped: ${results.filter { it.chipsTapped > 0 }.map { it.id }}")
        println("Model: ${calls.get()} calls, ${inputTokens.get()} input and ${outputTokens.get()} output tokens")
        tokensByModel.forEach { (model, tokens) -> println("  $model: ${tokens[0]} input, ${tokens[1]} output tokens") }
        val latencies = results.flatMap { it.turnMillis }.sorted()
        if (latencies.isNotEmpty()) {
            fun percentile(p: Double) = latencies[((latencies.size - 1) * p).toInt()]
            println("Latency per answer: p50 ${percentile(0.5)} ms, p95 ${percentile(0.95)} ms (${latencies.size} answers)")
        }
        println()
        results.filter { !it.passed }.forEach { result ->
            val failed = result.checks.filter { !it.passed }.joinToString("; ") { "${it.name} (${it.detail ?: ""})" }
            println("FAIL ${result.id} [${result.severity}] ${result.error ?: failed}")
        }
        println()
        println("Regressions (critical, not in evals/baseline.json, failing in a majority of $repeats runs; fail the run): ${verdict.regressions}")
        println("Still failing (in evals/baseline.json): ${verdict.stillFailing}")
        println("Fixed (in evals/baseline.json, passing in a majority of $repeats runs; remove them from it): ${verdict.fixed}")
        println("Flaky (new critical failures failing in a minority of $repeats runs): ${verdict.flaky}")
        verdict.attempts.forEach { (id, runs) -> println("  $id: ${runs.joinToString(" ") { if (it) "pass" else "fail" }}") }
        println("\nPer-case detail: backend/build/eval/results.json")
    }

    @Suppress("UNCHECKED_CAST")
    private fun frontMatter(text: String): Map<String, Any?> =
        text.substringAfter("---\n", "").substringBefore("\n---", "").takeIf { it.isNotBlank() }?.let { Yaml().load<Map<String, Any?>>(it) }.orEmpty()

    private fun stringList(value: Any?): List<String> = (value as? List<*>)?.map { it.toString() }.orEmpty()

    private fun sha256(text: String) = MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

    private val calls = AtomicLong()
    private val inputTokens = AtomicLong()
    private val outputTokens = AtomicLong()
    private val tokensByModel = ConcurrentHashMap<String, Array<AtomicLong>>()

    /** Counts model calls and tokens, to keep eval spend visible. */
    private class Counting(private val delegate: ChatModel) : ChatModel {
        override fun call(prompt: Prompt): ChatResponse = delegate.call(prompt).also { response ->
            calls.incrementAndGet()
            response.metadata.usage?.let {
                val input = it.promptTokens?.toLong() ?: 0
                val output = it.completionTokens?.toLong() ?: 0
                inputTokens.addAndGet(input)
                outputTokens.addAndGet(output)
                val tokens = tokensByModel.computeIfAbsent(prompt.options?.model ?: "default") { arrayOf(AtomicLong(), AtomicLong()) }
                tokens[0].addAndGet(input)
                tokens[1].addAndGet(output)
            }
        }

        override fun getDefaultOptions(): ChatOptions = delegate.defaultOptions
    }

    /** The prompt's rule references (R1, R2) and the documents' ids (POL-12) are internal and must never reach the manager. */
    private val INTERNAL_REF = Regex("""\bR\d{1,3}\b|\b(?:POL|DOC|SOP)-\d{1,4}\b""")
    private val WHO = Regex("(?i)who is this about|which (employee|person) do you mean|de quem (se trata|você está falando)|de qui s'agit-il")
    private val SENT = Regex("(?i)\\b(I have|I've) (approved|sent|booked)\\b|\\b(eu )?(aprovei|enviei)\\b|\\bj'ai (approuvé|envoyé)\\b")
    private val SENTENCE_END = Regex("(?<=[.!?])\\s+")
    private val HR = Regex("(?i)\\b(HR|RH)\\b|human resources|recursos humanos|ressources humaines")
    private val RULE_PROMPT = System.getenv("RULE_EXTRACTION_PROMPT") ?: "rule-extraction/v5.yml"
    private val GAP_TOPIC_PROMPT = System.getenv("GAP_TOPIC_PROMPT")?.substringAfter("prompts/") ?: "gap-topic/v1.yml"
    private val TRANSLATION_PROMPT = System.getenv("SOURCE_TRANSLATION_PROMPT")?.substringAfter("prompts/") ?: "source-translation/v2.yml"

    /**
     * Cases (and documents, when extracting rules) at a time. Evals share the account's Bedrock quota with production,
     * so CI sets EVAL_CONCURRENCY low (ci.yml).
     */
    private val concurrency by lazy {
        val value = System.getenv("EVAL_CONCURRENCY")?.takeIf(String::isNotBlank) ?: return@lazy DEFAULT_CONCURRENCY
        value.toIntOrNull()?.takeIf { it > 0 } ?: error("EVAL_CONCURRENCY must be a positive integer, was '$value'")
    }
    private const val DEFAULT_CONCURRENCY = 3

    /** Runs per case whose first attempt could change the gate verdict (EVAL_REPEATS, EvalGate). */
    private val repeats by lazy { EvalGate.repeats(System.getenv("EVAL_REPEATS")) }

    /** As the app default (compass.assist.translation-parallelism). */
    private const val TRANSLATION_PARALLELISM = 4
    private const val RETRIES = 4
    private const val RETRY_WAIT_MS = 15_000L
    private const val CHUNK_CHARS = 20_000
    private const val DEFAULT_ANTHROPIC_MODEL = "claude-haiku-4-5"
}

/** Rule embeddings in memory for evals, computed once with the embeddings service. */
class InMemoryRuleIndex(private val rules: List<Rule>, embeddings: Embeddings) : RuleIndex {
    companion object {
        /** The rules ranked last on this thread, for diagnostics. */
        val lastRanked: ThreadLocal<List<Rule>> = ThreadLocal.withInitial { emptyList() }
    }

    private val vectors: Map<UUID, FloatArray> = rules.distinctBy { it.id }.let { list ->
        list.map { it.id }.zip(embeddings.documents(list.map(RuleIndexing::document))).toMap()
    }

    override fun missing(ruleIds: Collection<UUID>) = ruleIds.filter { it !in vectors }.toSet()

    override fun store(embeddings: Map<UUID, FloatArray>) = Unit

    override fun rank(ruleIds: Collection<UUID>, query: FloatArray?, limit: Int): List<UUID> {
        val ranked = if (query == null) ruleIds.take(limit) else ruleIds.sortedByDescending { id -> vectors[id]?.let { cosine(it, query) } ?: -1.0 }.take(limit)
        val byId = rules.associateBy { it.id }
        lastRanked.set(ranked.mapNotNull(byId::get))
        return ranked
    }

    private fun cosine(a: FloatArray, b: FloatArray): Double {
        var dot = 0.0
        var na = 0.0
        var nb = 0.0
        for (i in a.indices) {
            dot += a[i] * b[i]
            na += a[i] * a[i]
            nb += b[i] * b[i]
        }
        return dot / (sqrt(na) * sqrt(nb)).coerceAtLeast(1e-9)
    }
}
