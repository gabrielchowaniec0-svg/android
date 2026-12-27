import com.google.ai.edge.litertlm.*
import com.kinetic.launcher.search.AiTools
import kotlinx.coroutines.runBlocking
import java.net.HttpURLConnection
import java.net.URL
import java.time.*
fun get(u: String): String { try { return get0(u) } catch (x: Throwable) { println("   NET $x $u"); throw x } }
fun get0(u: String): String { val c = URL(u).openConnection() as HttpURLConnection; c.connectTimeout = 7000; c.readTimeout = 12000
  c.setRequestProperty("User-Agent", "Kinetic-Launcher (https://github.com/gabrielchowaniec0-svg/android)")
  if (c.responseCode != 200) { println("   HTTP ${c.responseCode} $u"); error("http") }; return c.inputStream.readBytes().toString(Charsets.UTF_8) }
val phone = object : AiTools.Phone {
  override fun now() = ZonedDateTime.now(ZoneId.of("America/Chicago"))
  override fun where() = AiTools.Place("Chicago", 41.88, -87.63)
  override fun fahrenheit() = true
  override fun battery() = "64%, not charging"
  override fun events(from: LocalDate, until: LocalDate) = listOf("${from} 4:30 PM Dentist", "${from} 7:00 PM Hockey practice")
  override fun calculate(sum: String): String? = if (sum.replace(" ", "") == "17*24") "408" else if ("80" in sum) "12" else null
}
fun main(args: Array<String>) = runBlocking {
  println("== RAW TOOLS"); val raw = AiTools(phone, ::get, true, onSource = { t, u -> println("   src $t | $u") })
  for ((t, a) in listOf("search_web" to "pope", "search_web" to "when did chopin die", "search_web" to "president of poland", "search_web" to "united airlines ceo", "get_news" to "space", "get_news" to "poland", "get_news" to "chicago bears", "get_news" to "boeing", "get_news" to "sports", "get_news" to "krakow")) {
    raw.fresh(); println("-- $t($a)\n" + raw.all.first { it.name == t }.call("{\"x\":\"$a\"}").take(650)) }
  val e = Engine(EngineConfig(modelPath = args[0], backend = Backend.CPU(), maxNumTokens = 4096, cacheDir = "/tmp")); e.initialize(); println("== ENGINE OK")
  val qs = listOf(listOf("who is the pope"), listOf("who is the president of poland"), listOf("who is the ceo of united airlines"), listOf("what year did chopin die", "how old was he?"), listOf("how old is taylor swift"), listOf("how tall is the willis tower", "when was it built?"),
    listOf("any news about space"), listOf("latest news about poland"), listOf("chicago bears news"), listOf("what's new with boeing"), listOf("what is happening in the news today"), listOf("kto napisa\u0142 pana tadeusza"), listOf("who invented the telephone"), listOf("what is the population of chicago"), listOf("who won the world cup in 2022"), listOf("what is a winglet"), listOf("who is the prime minister of canada"))
  for (net in listOf(true, false)) for (conv in if (net) qs else listOf(listOf("what is the weather in paris"), listOf("what is the time in tokyo"), listOf("who won the world cup in 2022"))) {
    val tools = AiTools(phone, ::get, net, onStatus = { println("   [$it]") }, onSource = { t, _ -> println("   src $t") })
    val c = e.createConversation(ConversationConfig(systemInstruction = Contents.of(AiTools.instructions(phone.now(), "Chicago", net)),
      tools = tools.all.map { t -> tool(object : OpenApiTool { override fun getToolDescriptionJsonString() = t.json(); override fun execute(paramsJsonString: String): String { println("   CALL ${t.name} $paramsJsonString"); return t.call(paramsJsonString) } }) },
      samplerConfig = SamplerConfig(topK = 40, topP = 0.95, temperature = 0.3)))
    for (q in conv) { tools.fresh(); println("\nQ: $q"); val t0 = System.currentTimeMillis(); val sb = StringBuilder(); var n = 0
      try { c.sendMessageAsync(q).collect { sb.append(it.toString()); n++ } } catch (x: Throwable) { println("   ERR $x") }
      println("A: $sb   (${(System.currentTimeMillis() - t0) / 100 / 10.0}s, $n chunks)") }
    c.close()
  }
  System.out.flush(); Runtime.getRuntime().halt(0)
}
