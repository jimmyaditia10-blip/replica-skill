package id.replicaskill.android

import android.os.Bundle
import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

private fun appendMarkdownInline(builder: androidx.compose.ui.text.AnnotatedString.Builder, line: String) {
    val pattern = Regex("""(\*\*[^*]+\*\*|`[^`]+`|\*[^*]+\*)""")
    var cursor = 0
    pattern.findAll(line).forEach { match ->
        builder.append(line.substring(cursor, match.range.first))
        val token = match.value
        when {
            token.startsWith("**") -> {
                builder.pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold))
                builder.append(token.removeSurrounding("**")); builder.pop()
            }
            token.startsWith("`") -> {
                builder.pushStyle(androidx.compose.ui.text.SpanStyle(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, background = androidx.compose.ui.graphics.Color(0xFF303942)))
                builder.append(token.removeSurrounding("`")); builder.pop()
            }
            token.startsWith("*") -> {
                builder.pushStyle(androidx.compose.ui.text.SpanStyle(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic))
                builder.append(token.removeSurrounding("*")); builder.pop()
            }
        }
        cursor = match.range.last + 1
    }
    builder.append(line.substring(cursor))
}

private fun markdownText(source: String): androidx.compose.ui.text.AnnotatedString =
    androidx.compose.ui.text.buildAnnotatedString {
        var inCode = false
        val lines = source.lines()
        lines.forEachIndexed { index, raw ->
            val line = raw.trimEnd()
            if (line.trimStart().startsWith("```")) {
                inCode = !inCode
            } else if (inCode) {
                pushStyle(androidx.compose.ui.text.SpanStyle(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, background = androidx.compose.ui.graphics.Color(0xFF202A32)))
                append(line); pop()
            } else {
                val heading = Regex("^(#{1,3})\\s+(.+)$").find(line)
                when {
                    heading != null -> {
                        pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold))
                        append(heading.groupValues[2]); pop()
                    }
                    line.startsWith("- ") || line.startsWith("* ") -> {
                        append("• "); appendMarkdownInline(this, line.drop(2))
                    }
                    else -> appendMarkdownInline(this, line)
                }
            }
            if (index < lines.lastIndex) append("\n")
        }
    }

private data class Msg(
    val role: String,
    val content: String,
    val toolCalls: String? = null,
    val toolCallId: String? = null,
    val toolName: String? = null
)
private data class Agent(val id: String, val title: String, val summary: String)

private fun restoreMessages(raw: String): List<Msg> = try {
    val json = JSONArray(raw)
    (0 until json.length()).map { i ->
        val item = json.getJSONObject(i)
        Msg(item.optString("role"), item.optString("content"),
            item.optString("toolCalls").takeIf { it.isNotBlank() },
            item.optString("toolCallId").takeIf { it.isNotBlank() },
            item.optString("toolName").takeIf { it.isNotBlank() })
    }
} catch (_: Throwable) { emptyList() }

private fun persistMessages(messages: List<Msg>): String {
    val json = JSONArray()
    messages.forEach { m ->
        val item = JSONObject().put("role", m.role).put("content", m.content)
        m.toolCalls?.let { item.put("toolCalls", it) }
        m.toolCallId?.let { item.put("toolCallId", it) }
        m.toolName?.let { item.put("toolName", it) }
        json.put(item)
    }
    return json.toString()
}

private val agents = listOf(
    Agent("replica-recon","Recon","Petakan layar, fitur, alur, dan data aplikasi."),
    Agent("replica-architect","Architect","Rancang stack, database, dan API."),
    Agent("replica-design","Design","Bangun design system dan komponen UI."),
    Agent("replica-build","Build","Implementasikan aplikasi dari spesifikasi."),
    Agent("replica-backend","Backend","Auth, database, pembayaran, dan integrasi."),
    Agent("replica-test","Test","Uji alur, edge case, dan temukan bug."),
    Agent("replica-diff","Diff","Bandingkan hasil dan hitung feature parity."),
    Agent("replica-entrepreneur","Entrepreneur","Analisis ulasan dan peluang perbaikan."),
    Agent("replica-brand","Brand","Buat identitas merek orisinal."),
    Agent("replica-launch","Launch","Siapkan landing page dan listing toko."),
    Agent("replica-deploy","Deploy","Checklist rilis dan deployment.")
)

private fun toolSpec(name: String, description: String, properties: JSONObject, required: List<String>) =
    JSONObject().put("type","function").put("function",
        JSONObject().put("name",name).put("description",description)
            .put("parameters",JSONObject().put("type","object").put("properties",properties)
                .put("required",JSONArray(required)).put("additionalProperties",false)))

private fun stringProp(description: String) = JSONObject().put("type","string").put("description",description)
private fun arrayProp(description: String) = JSONObject().put("type","array")
    .put("description",description).put("items",JSONObject().put("type","string"))

private fun pluginToolSpec(name: String, description: String, properties: JSONObject, required: List<String>) =
    JSONObject().put("type","function").put("function", JSONObject().put("name",name).put("description",description)
        .put("parameters",JSONObject().put("type","object").put("properties",properties).put("required",JSONArray(required)).put("additionalProperties",false)))

private fun pluginTools(): JSONArray {
    val tools = JSONArray()
    tools.put(pluginToolSpec("web_search","Search public web using DuckDuckGo instant answers.",JSONObject().put("query",stringProp("Search query")),listOf("query")))
    tools.put(pluginToolSpec("read_url","Read text from a public HTTP or HTTPS webpage.",JSONObject().put("url",stringProp("Public webpage URL")),listOf("url")))
    tools.put(pluginToolSpec("github_repo","Read metadata and README from a public GitHub repository.",JSONObject().put("repository",stringProp("owner/repository")),listOf("repository")))
    tools.put(pluginToolSpec("current_datetime","Get current device date, time, and timezone.",JSONObject(),emptyList()))
    return tools
}

private fun runPluginTool(name: String, args: JSONObject, client: OkHttpClient): String {
    fun get(url: String): String {
        val request = Request.Builder().url(url).header("User-Agent","ReplicaSkill-Android").get().build()
        return client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw IllegalStateException("Plugin HTTP " + response.code + ": " + body.take(800))
            body.take(18000)
        }
    }
    return when (name) {
        "current_datetime" -> JSONObject().put("iso",java.time.OffsetDateTime.now().toString()).put("timezone",java.time.ZoneId.systemDefault().id).toString()
        "web_search" -> {
            val query = java.net.URLEncoder.encode(args.getString("query"),"UTF-8")
            val data = JSONObject(get("https://api.duckduckgo.com/?q=" + query + "&format=json&no_html=1&skip_disambig=1"))
            val related = JSONArray()
            fun collect(items: JSONArray) {
                for (i in 0 until items.length()) {
                    val item = items.optJSONObject(i) ?: continue
                    if (item.has("Text")) related.put(JSONObject().put("text",item.optString("Text")).put("url",item.optString("FirstURL")))
                    item.optJSONArray("Topics")?.let { collect(it) }
                }
            }
            collect(data.optJSONArray("RelatedTopics") ?: JSONArray())
            JSONObject().put("query",args.getString("query")).put("abstract",data.optString("AbstractText"))
                .put("abstract_url",data.optString("AbstractURL")).put("related_topics",related)
                .put("source","DuckDuckGo Instant Answer API").toString()
        }
        "read_url" -> {
            val raw = args.getString("url")
            val uri = android.net.Uri.parse(raw)
            val scheme = uri.scheme?.lowercase()
            val host = uri.host?.lowercase().orEmpty()
            if (scheme !in listOf("http","https") || host.isBlank() || host == "localhost" ||
                host.endsWith(".localhost") || host.endsWith(".local") || host == "127.0.0.1" ||
                host == "::1" || host.startsWith("10.") || host.startsWith("192.168.") ||
                host.startsWith("169.254.") || Regex("^172\\.(1[6-9]|2[0-9]|3[01])\\.").containsMatchIn(host)) {
                throw IllegalArgumentException("Hanya URL publik HTTP/HTTPS yang diizinkan.")
            }
            val html = get(raw)
            val plain = html.replace(Regex("(?is)<script[^>]*>.*?</script>|<style[^>]*>.*?</style>")," ")
                .replace(Regex("<[^>]+>")," ").replace("&nbsp;"," ").replace("&amp;","&")
                .replace("&quot;","\"").replace("&#39;","'").replace(Regex("\\s+")," ").trim()
            JSONObject().put("url",raw).put("text",plain.take(14000)).toString()
        }
        "github_repo" -> {
            val repo = args.getString("repository").trim()
            if (!Regex("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$").matches(repo))
                throw IllegalArgumentException("Format repositori harus owner/repository.")
            val meta = JSONObject(get("https://api.github.com/repos/" + repo))
            val readme = try {
                val r = JSONObject(get("https://api.github.com/repos/" + repo + "/readme"))
                String(android.util.Base64.decode(r.optString("content").replace("\n",""),android.util.Base64.DEFAULT),Charsets.UTF_8).take(12000)
            } catch (_: Throwable) { "README tidak tersedia atau tidak dapat dibaca." }
            JSONObject().put("name",meta.optString("full_name")).put("description",meta.optString("description"))
                .put("html_url",meta.optString("html_url")).put("default_branch",meta.optString("default_branch"))
                .put("stars",meta.optInt("stargazers_count")).put("readme",readme).toString()
        }
        else -> throw IllegalArgumentException("Plugin tidak dikenal: " + name)
    }
}

private fun replicaTools(): JSONArray {
    val tools = JSONArray()
    tools.put(toolSpec("contrast_check","Run the official WCAG contrast checker on design tokens JSON.",
        JSONObject().put("tokens_json",stringProp("Complete design token JSON including colors and optional pairs.")),listOf("tokens_json")))
    tools.put(toolSpec("parity_score","Run the official weighted feature-parity scorer on a CSV matrix.",
        JSONObject().put("features_csv",stringProp("CSV with feature,priority,clone and optional area,original,notes columns.")),listOf("features_csv")))
    tools.put(toolSpec("listing_lint","Run the official App Store and Google Play listing linter.",
        JSONObject().put("listing_json",stringProp("Listing JSON with app_store and/or google_play fields."))
            .put("avoid_names",arrayProp("Original app or company names which must not appear.")),listOf("listing_json")))
    tools.put(toolSpec("brand_sweep","Run the official brand sweep against source files supplied as relative-path to text map.",
        JSONObject().put("project_files",JSONObject().put("type","object").put("description","Map of relative file paths to UTF-8 text contents."))
            .put("avoid_names",arrayProp("Names to search for.")).put("domains",arrayProp("Domains to search for."))
            .put("colors",arrayProp("Hex colors to search for.")),listOf("project_files","avoid_names")))
    tools.put(toolSpec("reviews_analyze","Analyze user-supplied, linked reviews with the official review ranking script. Never invent review data.",
        JSONObject().put("reviews_csv",stringProp("CSV columns: source,url,date,rating,text. Each row must have a real http(s) URL and exact review text."))
            .put("themes_json",stringProp("Optional custom themes JSON; omit to use the bundled theme set."))
            .put("months",JSONObject().put("type","integer").put("description","Age threshold for half-weighting old reviews; default 18.")),listOf("reviews_csv")))
    tools.put(toolSpec("screenshot_diff","Compare two supplied PNG screenshots using the official layout/pixel diff tool. Pass raw PNG bytes as base64.",
        JSONObject().put("original_png_base64",stringProp("Base64-encoded original PNG screenshot."))
            .put("clone_png_base64",stringProp("Base64-encoded clone PNG screenshot."))
            .put("mode",JSONObject().put("type","string").put("enum",JSONArray(listOf("layout","pixel")))),listOf("original_png_base64","clone_png_base64")))
    return tools
}

class MainActivity : ComponentActivity() {
    private val prefs by lazy {
        val key = MasterKey.Builder(this).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        EncryptedSharedPreferences.create(this, "replica_secure", key,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM)
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!Python.isStarted()) Python.start(AndroidPlatform(this))
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                primary = Color(0xFF9CC7FF), background = Color(0xFF101418), surface = Color(0xFF192128)
            )) {
                ReplicaChat(
                    read = { k, d -> prefs.getString(k, d) ?: d },
                    write = { k, v -> prefs.edit().putString(k, v).apply() }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReplicaChat(read: (String,String)->String, write: (String,String)->Unit) {
    val scope = rememberCoroutineScope()
    val messages = remember { mutableStateListOf<Msg>().apply { addAll(restoreMessages(read("chat_history", "[]"))) } }
    val listState = rememberLazyListState()
    LaunchedEffect(messages.size) {
        write("chat_history", persistMessages(messages.takeLast(80)))
        if (messages.isNotEmpty()) listState.animateScrollToItem((messages.size - 1).coerceAtLeast(0))
    }
    var prompt by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(read("agent", "replica-recon")) }
    var expanded by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var settings by remember { mutableStateOf(false) }
    var endpoint by remember { mutableStateOf(read("endpoint","https://openrouter.ai/api/v1/chat/completions")) }
    var model by remember { mutableStateOf(read("model","")) }
    var apiKey by remember { mutableStateOf(read("key","")) }
    var error by remember { mutableStateOf("") }
    val context = LocalContext.current
    val localEngine = remember(context) { LocalAiEngine(context) }
    var modelInstalled by remember { mutableStateOf(localEngine.isModelInstalled) }
    var modelDownloading by remember { mutableStateOf(false) }
    var modelProgress by remember { mutableStateOf(0f) }
    DisposableEffect(localEngine) {
        onDispose {
            scope.launch {
                try { localEngine.close() } catch (_: Throwable) {}
                localEngine.shutdown()
            }
        }
    }
    var originalPng by remember { mutableStateOf("") }
    var clonePng by remember { mutableStateOf("") }

    fun loadPng(uri: android.net.Uri?, isOriginal: Boolean) {
        if (uri == null) return
        try {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: throw IllegalStateException("File gambar tidak bisa dibaca.")
            val isPng = bytes.size >= 8 && bytes[0] == 0x89.toByte() &&
                bytes[1] == 0x50.toByte() && bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte()
            if (!isPng) throw IllegalArgumentException("Pilih screenshot PNG. Format JPEG belum didukung tool diff.")
            val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
            if (isOriginal) originalPng = encoded else clonePng = encoded
            error = ""
        } catch (t: Throwable) {
            error = t.message ?: "Gagal membaca screenshot."
        }
    }
    val originalPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) {
        loadPng(it, true)
    }
    val clonePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) {
        loadPng(it, false)
    }

    fun send() {
        val question = prompt.trim()
        if (question.isEmpty() || busy) return
        val useLocal = modelInstalled && localEngine.isModelInstalled
        if (!useLocal && (apiKey.isBlank() || model.isBlank())) { settings = true; error = "Unduh model AI lokal gratis atau isi konfigurasi provider."; return }
        prompt = ""
        val attachedOriginal = originalPng
        val attachedClone = clonePng
        val effectiveQuestion = if (attachedOriginal.isNotBlank() && attachedClone.isNotBlank()) {
            question + "\n\nTwo PNG screenshots are attached in the app UI (original and clone). If relevant, call screenshot_diff; the app will inject the image bytes into the tool call."
        } else question
        messages.add(Msg("user", effectiveQuestion))
        val conversationSnapshot = messages.toList()
        val toolTranscript = mutableListOf<Msg>()
        busy = true
        error = ""
        scope.launch {
            try {
                val answer = withContext(Dispatchers.IO) {
                    val agent = agents.first { it.id == selected }
                    val client = OkHttpClient.Builder().connectTimeout(25,TimeUnit.SECONDS).readTimeout(120,TimeUnit.SECONDS).build()
                    // Local mode must work without network access. Only provider mode fetches
                    // the full remote SKILL.md; local mode uses the bundled agent description.
                    val skillText = if (useLocal) {
                        agent.summary + "\\n\\nBantu pengguna menyelesaikan tugas langkah demi langkah. Berikan jawaban konkret, jangan mengarang hasil eksekusi, dan jelaskan jika tugas memerlukan data atau tool yang tidak tersedia."
                    } else {
                        val skillUrl = "https://raw.githubusercontent.com/jimmyaditia10-blip/replica-skill/main/${agent.id}/SKILL.md"
                        val skillRequest = Request.Builder().url(skillUrl).get().build()
                        client.newCall(skillRequest).execute().use { r ->
                            if (!r.isSuccessful) throw IllegalStateException("Gagal memuat skill ${agent.id}: HTTP ${r.code}")
                            r.body?.string().orEmpty()
                        }
                    }
                    val system = "You are the ${agent.title} agent in Replica Skill. Follow this skill specification carefully.\n\n${skillText}\n\nYou have six executable local tools: contrast_check, parity_score, listing_lint, brand_sweep, reviews_analyze, screenshot_diff. Use them when the user supplies the required input. Never fabricate results. If a tool needs files or data not supplied, ask for them rather than pretending. The six utilities are the original repository scripts. Respond in Indonesian unless asked otherwise. Respect clean-room rules: do not copy proprietary code, branding, private APIs, or assets."
                    if (useLocal) {
                        val localSystem = "Kamu adalah agent ${agent.title} dari Replica Skill. Ikuti spesifikasi skill berikut. Jangan mengaku menjalankan tool atau plugin karena mode lokal ini belum mendukung eksekusi tool. Jawab bahasa Indonesia, jujur, dan ringkas.\n\n${skillText}"
                        localEngine.load(localSystem)
                        val output = StringBuilder()
                        localEngine.send(question) { chunk -> output.append(chunk) }
                        return@withContext output.toString().ifBlank { "Model lokal tidak menghasilkan teks. Coba lagi." }
                    }
                    val history = JSONArray()
                    history.put(JSONObject().put("role","system").put("content",system))
                    conversationSnapshot.takeLast(40).forEach { m ->
                        val item = JSONObject().put("role",m.role)
                        if (m.role == "tool") {
                            item.put("tool_call_id",m.toolCallId).put("name",m.toolName).put("content",m.content)
                        } else {
                            item.put("content",m.content)
                            if (m.toolCalls != null) item.put("tool_calls",JSONArray(m.toolCalls))
                        }
                        history.put(item)
                    }
                    val availableTools = replicaTools()
                    val extraTools = pluginTools()
                    for (i in 0 until extraTools.length()) availableTools.put(extraTools.getJSONObject(i))
                    var finalText = ""
                    var rounds = 0
                    while (rounds < 5) {
                        val body = JSONObject().put("model",model).put("messages",history)
                            .put("temperature",0.25).put("tools",availableTools).put("tool_choice","auto")
                        val req = Request.Builder().url(endpoint).header("Authorization","Bearer $apiKey")
                            .header("Content-Type","application/json")
                            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
                        val payload = client.newCall(req).execute().use { r ->
                            val raw = r.body?.string().orEmpty()
                            if (!r.isSuccessful) throw IllegalStateException("Provider HTTP ${r.code}: $raw")
                            JSONObject(raw)
                        }
                        val choice = payload.getJSONArray("choices").getJSONObject(0)
                        val msg = choice.getJSONObject("message")
                        val calls = msg.optJSONArray("tool_calls")
                        val contentText = msg.optString("content","")
                        if (calls == null || calls.length() == 0) {
                            finalText = contentText.ifBlank { "Model tidak mengirim jawaban teks." }
                            break
                        }
                        history.put(JSONObject().put("role","assistant").put("content",if(contentText.isBlank()) JSONObject.NULL else contentText).put("tool_calls",calls))
                        toolTranscript.add(Msg("assistant",contentText.ifBlank { "Menjalankan tool yang diminta…" },toolCalls=calls.toString()))
                        for (i in 0 until calls.length()) {
                            val call = calls.getJSONObject(i)
                            val callId = call.getString("id")
                            val fn = call.getJSONObject("function")
                            val toolName = fn.getString("name")
                            val args = JSONObject(fn.optString("arguments","{}"))
                            if (toolName == "screenshot_diff") {
                                if (attachedOriginal.isBlank() || attachedClone.isBlank()) {
                                    throw IllegalStateException("Pilih screenshot PNG Original dan Clone terlebih dahulu.")
                                }
                                args.put("original_png_base64", attachedOriginal)
                                args.put("clone_png_base64", attachedClone)
                            }
                            val toolResult = try {
                                if (toolName in listOf("web_search","read_url","github_repo","current_datetime")) {
                                    runPluginTool(toolName,args,client)
                                } else {
                                    Python.getInstance().getModule("replica_tools")
                                        .callAttr("run_tool",toolName,args.toString()).toString()
                                }
                            } catch (t: Throwable) {
                                JSONObject().put("error",t.message ?: "Plugin gagal dijalankan").toString()
                            }
                            history.put(JSONObject().put("role","tool").put("tool_call_id",callId)
                                .put("name",toolName).put("content",toolResult))
                            toolTranscript.add(Msg("tool",toolResult,toolCallId=callId,toolName=toolName))
                        }
                        rounds++
                    }
                    if (finalText.isBlank()) finalText = "Batas pemanggilan tool tercapai. Lanjutkan dengan instruksi berikutnya."
                    finalText
                }
                messages.addAll(toolTranscript)
                messages.add(Msg("assistant", answer))
            } catch (t: Throwable) { error = t.message ?: "Permintaan gagal." }
            finally { busy = false }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(title = { Column {
                Text("Replica Skill", fontWeight = FontWeight.Bold)
                Text(agents.first { it.id == selected }.title + " · AI assistant", fontSize = 11.sp, color = Color.LightGray)
            } }, actions = {
                Box {
                    TextButton(onClick = { expanded = true }) { Text("Agent ▾") }
                    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        agents.forEach { a -> DropdownMenuItem(text = { Column {
                            Text(a.title, fontWeight = FontWeight.SemiBold)
                            Text(a.summary, fontSize = 11.sp, color = Color.Gray)
                        } }, onClick = { selected = a.id; write("agent",selected); expanded = false }) }
                    }
                }
                TextButton(onClick = { messages.clear(); originalPng = ""; clonePng = ""; error = "" }) { Text("＋") }
                IconButton(onClick = { settings = true }) { Icon(Icons.Default.Settings, "Pengaturan") }
            })
        },
        bottomBar = {
            Column(Modifier.fillMaxWidth().background(Color(0xFF101418)).padding(10.dp)) {
                if (originalPng.isNotBlank() || clonePng.isNotBlank()) {
                    Text("Lampiran: " + (if (originalPng.isNotBlank()) "Original PNG " else "") +
                        (if (clonePng.isNotBlank()) "Clone PNG" else ""), color = Color(0xFF9CC7FF), fontSize = 11.sp)
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = { originalPicker.launch("image/png") }, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                        Text(if (originalPng.isBlank()) "＋ Original PNG" else "✓ Original", fontSize = 11.sp)
                    }
                    OutlinedButton(onClick = { clonePicker.launch("image/png") }, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                        Text(if (clonePng.isBlank()) "＋ Clone PNG" else "✓ Clone", fontSize = 11.sp)
                    }
                    if (originalPng.isNotBlank() || clonePng.isNotBlank()) {
                        TextButton(onClick = { originalPng = ""; clonePng = "" }) { Text("Hapus", fontSize = 11.sp) }
                    }
                }
                if (error.isNotBlank()) Text(error, color = Color(0xFFFF8A80), fontSize = 11.sp)
                Row(Modifier.fillMaxWidth().background(Color(0xFF20282F), RoundedCornerShape(22.dp)).padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    BasicTextField(value=prompt,onValueChange={prompt=it},modifier=Modifier.weight(1f).padding(10.dp),
                        textStyle=androidx.compose.ui.text.TextStyle(color=Color.White,fontSize=15.sp),
                        decorationBox={ inner -> if(prompt.isEmpty()) Text("Tulis instruksi untuk agent…",color=Color.Gray); inner() })
                    IconButton(onClick={send()},enabled=!busy) { Icon(Icons.Default.Send,"Kirim",tint=Color(0xFF9CC7FF)) }
                }
            }
        },
        containerColor = Color(0xFF101418)
    ) { pad ->
        if (messages.isEmpty()) {
            Column(Modifier.fillMaxSize().padding(pad).padding(horizontal = 22.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Halo, ada yang bisa saya bantu?",fontSize=24.sp,fontWeight=FontWeight.SemiBold,color=Color.White)
                Spacer(Modifier.height(8.dp))
                Text("Gunakan Replica Skill untuk merencanakan, membangun, menguji, dan meluncurkan aplikasi.",color=Color.LightGray,fontSize=14.sp)
                Spacer(Modifier.height(22.dp))
                listOf(
                    "Analisis aplikasi dan petakan fiturnya",
                    "Rancang UI modern untuk aplikasi saya",
                    "Periksa kualitas dan bug pada proyek",
                    "Bandingkan screenshot original dan clone"
                ).forEach { suggestion ->
                    OutlinedButton(onClick = { prompt = suggestion }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        shape = RoundedCornerShape(14.dp), contentPadding = PaddingValues(14.dp)) {
                        Text(suggestion, color = Color(0xFFDCE7F2), fontSize = 13.sp)
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text("Agent aktif: " + agents.first { it.id == selected }.title + " · 6 tools lokal tersedia",
                    color=Color(0xFF9CC7FF),fontSize=11.sp)
            }
        } else {
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize().padding(pad).padding(12.dp), verticalArrangement=Arrangement.spacedBy(10.dp)) {
                items(messages) { m ->
                    val isUser = m.role == "user"
                    val isTool = m.role == "tool"
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start) {
                        Column(Modifier.widthIn(max = 340.dp).fillMaxWidth(if (isUser) 0.88f else 1f)
                            .background(
                                when { isUser -> Color(0xFF263B50); isTool -> Color(0xFF202B25); else -> Color(0xFF192128) },
                                RoundedCornerShape(if (isUser) 20.dp else 14.dp)).padding(14.dp)) {
                            Text(when { isUser -> "Kamu"; isTool -> "HASIL TOOL · " + (m.toolName ?: "Tool"); else -> "REPLICA AI" },
                                color=if(isTool) Color(0xFFB8E6A3) else Color(0xFF9CC7FF),fontSize=10.sp,fontWeight=FontWeight.Bold)
                            Spacer(Modifier.height(6.dp))
                            Text(text = markdownText(if(isTool) m.content else if(m.content.isBlank() && m.toolCalls != null) "Sedang menjalankan tool…" else m.content),
                                color=Color.White,fontSize=14.sp,lineHeight=21.sp)
                        }
                    }
                }
                if(busy) item {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = Color(0xFF9CC7FF))
                        Text("Sedang berpikir…",color=Color.LightGray,fontSize=12.sp)
                    }
                }
            }
        }
    }

    if(settings) AlertDialog(onDismissRequest={settings=false},title={Text("AI gratis di perangkat")},
        text={ Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text(if (modelInstalled) "Model lokal siap digunakan. Chat berjalan di perangkat tanpa API key dan tanpa biaya layanan." else "Unduh model AI lokal Qwen3 0.6B INT8 (sekitar 586 MB). Model disimpan di penyimpanan internal aplikasi; siapkan ruang kosong minimal 1 GB.",fontSize=12.sp)
            if (modelDownloading) {
                LinearProgressIndicator(progress=modelProgress,modifier=Modifier.fillMaxWidth())
                Text("Mengunduh model: ${(modelProgress*100).toInt()}%",fontSize=11.sp,color=Color.Gray)
            } else if (!modelInstalled) {
                Button(onClick={
                    modelDownloading=true; modelProgress=0f; error=""
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) {
                                val target=java.io.File(context.filesDir,LocalAiEngine.MODEL_FILE)
                                val temp=java.io.File(context.filesDir,LocalAiEngine.MODEL_FILE+".download")
                                val request=Request.Builder().url(LocalAiEngine.MODEL_URL).get().build()
                                OkHttpClient.Builder().connectTimeout(30,TimeUnit.SECONDS).readTimeout(0,TimeUnit.MILLISECONDS).build()
                                    .newCall(request).execute().use { response ->
                                        if (!response.isSuccessful) throw IllegalStateException("Unduhan gagal: HTTP ${response.code}")
                                        val body=response.body ?: throw IllegalStateException("File model kosong.")
                                        val total=body.contentLength()
                                        if (total > 0 && context.filesDir.usableSpace < total + 300L*1024L*1024L)
                                            throw IllegalStateException("Ruang penyimpanan tidak cukup. Butuh sekitar 1 GB ruang kosong.")
                                        body.byteStream().use { input ->
                                            temp.outputStream().buffered().use { output ->
                                                val buffer=ByteArray(256*1024); var count:Long=0
                                                while (true) {
                                                    val n=input.read(buffer); if (n<0) break
                                                    output.write(buffer,0,n); count+=n
                                                    if (total > 0 && count % (2L*1024L*1024L) < buffer.size) {
                                                        val p=(count.toFloat()/total).coerceIn(0f,1f)
                                                        withContext(Dispatchers.Main) { modelProgress=p }
                                                    }
                                                }
                                            }
                                        }
                                        if (temp.length() < LocalAiEngine.MIN_MODEL_BYTES) throw IllegalStateException("Ukuran model tidak valid (${temp.length()} byte).")
                                        if (target.exists()) target.delete()
                                        if (!temp.renameTo(target)) throw IllegalStateException("Gagal menyimpan model ke penyimpanan aplikasi.")
                                    }
                            }
                            modelInstalled=localEngine.isModelInstalled
                            if (!modelInstalled) throw IllegalStateException("Verifikasi model gagal.")
                        } catch (t:Throwable) {
                            error=t.message ?: "Unduhan model gagal."
                            java.io.File(context.filesDir,LocalAiEngine.MODEL_FILE+".download").delete()
                        } finally { modelDownloading=false }
                    }
                },enabled=!modelDownloading,modifier=Modifier.fillMaxWidth()) { Text("Unduh model AI gratis · 586 MB") }
            } else {
                Text("Mode aktif: lokal / CPU · tanpa API key",color=Color(0xFF9CC7FF),fontSize=12.sp)
            }
            Text("Catatan: model 0.6B lebih kecil daripada ChatGPT. Dalam mode lokal, 11 agent memberi panduan berbasis skill, tetapi 6 tool Python dan 4 plugin online belum dijalankan oleh model lokal.",fontSize=11.sp,color=Color.Gray)
            Divider()
            Text("Provider eksternal (opsional)",fontWeight=FontWeight.SemiBold,fontSize=12.sp)
            OutlinedTextField(endpoint,{endpoint=it},label={Text("Chat completions URL")},singleLine=true)
            OutlinedTextField(model,{model=it},label={Text("Nama model provider")},singleLine=true)
            OutlinedTextField(apiKey,{apiKey=it},label={Text("API key opsional")},singleLine=true,visualTransformation=PasswordVisualTransformation())
        } },
        confirmButton={TextButton(onClick={
            write("endpoint",endpoint);write("model",model);write("key",apiKey);settings=false
        }){Text("Simpan")}},
        dismissButton={TextButton(onClick={settings=false}){Text("Tutup")}}
    )
}
