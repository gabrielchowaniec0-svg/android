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
  for ((t, a) in listOf("get_time" to "Krakow", "get_time" to "Tokyo", "get_weather" to "Paris, Texas", "get_news" to "top", "get_news" to "space", "get_news" to "Chicago Bears", "get_news" to "united airlines", "search_web" to "tallest building in Poland", "read_page" to "https://www.bbc.com/news")) {
    raw.fresh(); println("-- $t($a)\n" + raw.all.first { it.name == t }.call("{\"x\":\"$a\"}").take(900)) }
  val e = Engine(EngineConfig(modelPath = args[0], backend = Backend.CPU(), maxNumTokens = 4096, cacheDir = "/tmp")); e.initialize(); println("== ENGINE OK")
  val qs = listOf(listOf("who is the pope"), listOf("who is the president of poland"), listOf("any news about space"), listOf("latest news about poland"), listOf("will it snow in chicago this week"), listOf("do i need an umbrella tomorrow"),
    listOf("what do i have tomorrow", "look up what a dentist does on the web"), listOf("summarize https://en.wikipedia.org/wiki/Winglet"), listOf("how far is the moon"), listOf("explain how jet engines work simply"), listOf("kto napisa\u0142 pana tadeusza"), listOf("what is 15% of 80"), listOf("what year did chopin die", "how old was he?"), listOf("hello how are you"), listOf("tell me a joke about planes"))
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
