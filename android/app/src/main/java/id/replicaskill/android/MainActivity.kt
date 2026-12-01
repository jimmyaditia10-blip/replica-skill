package id.replicaskill.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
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

private data class Msg(val role: String, val content: String)
private data class Agent(val id: String, val title: String, val summary: String)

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

class MainActivity : ComponentActivity() {
    private val prefs by lazy {
        val key = MasterKey.Builder(this).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        EncryptedSharedPreferences.create(this, "replica_secure", key,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM)
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
    val messages = remember { mutableStateListOf<Msg>() }
    var prompt by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(read("agent", "replica-recon")) }
    var expanded by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var settings by remember { mutableStateOf(false) }
    var endpoint by remember { mutableStateOf(read("endpoint","https://openrouter.ai/api/v1/chat/completions")) }
    var model by remember { mutableStateOf(read("model","")) }
    var apiKey by remember { mutableStateOf(read("key","")) }
    var error by remember { mutableStateOf("") }

    fun send() {
        val question = prompt.trim()
        if (question.isEmpty() || busy) return
        if (apiKey.isBlank() || model.isBlank()) { settings = true; error = "Isi API key dan model di Pengaturan."; return }
        prompt = ""
        messages.add(Msg("user", question))
        busy = true
        error = ""
        scope.launch {
            try {
                val answer = withContext(Dispatchers.IO) {
                    val agent = agents.first { it.id == selected }
                    val skillUrl = "https://raw.githubusercontent.com/jimmyaditia10-blip/replica-skill/main/${agent.id}/SKILL.md"
                    val client = OkHttpClient.Builder().connectTimeout(25,TimeUnit.SECONDS).readTimeout(120,TimeUnit.SECONDS).build()
                    val skillRequest = Request.Builder().url(skillUrl).get().build()
                    val skillText = client.newCall(skillRequest).execute().use { r ->
                        if (!r.isSuccessful) throw IllegalStateException("Gagal memuat skill ${agent.id}: HTTP ${r.code}")
                        r.body?.string().orEmpty()
                    }
                    val history = JSONArray()
                    history.put(JSONObject().put("role","system").put("content",
                        "You are the ${agent.title} agent in Replica Skill. Follow this skill specification carefully.\n\n${skillText}\n\nWork safely, use clean-room implementation, do not claim tools ran unless actually executed. Respond in Indonesian unless asked otherwise."))
                    messages.takeLast(20).forEach { history.put(JSONObject().put("role",it.role).put("content",it.content)) }
                    val body = JSONObject().put("model",model).put("messages",history).put("temperature",0.3)
                    val req = Request.Builder().url(endpoint).header("Authorization","Bearer $apiKey")
                        .header("Content-Type","application/json")
                        .post(body.toString().toRequestBody("application/json".toMediaType())).build()
                    client.newCall(req).execute().use { r ->
                        val raw = r.body?.string().orEmpty()
                        if (!r.isSuccessful) throw IllegalStateException("Provider HTTP ${r.code}: $raw")
                        JSONObject(raw).getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content")
                    }
                }
                messages.add(Msg("assistant", answer))
            } catch (t: Throwable) { error = t.message ?: "Permintaan gagal." }
            finally { busy = false }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(title = { Column {
                Text("Replica Skill AI", fontWeight = FontWeight.Bold)
                Text("11 agent workflows", fontSize = 11.sp, color = Color.LightGray)
            } }, actions = { IconButton(onClick = { settings = true }) { Icon(Icons.Default.Settings, "Pengaturan") } })
        },
        bottomBar = {
            Column(Modifier.fillMaxWidth().background(Color(0xFF101418)).padding(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box {
                        OutlinedButton(onClick = { expanded = true }) { Text(agents.first { it.id == selected }.title + "  ▾") }
                        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                            agents.forEach { a -> DropdownMenuItem(text = { Column {
                                Text(a.title, fontWeight = FontWeight.SemiBold)
                                Text(a.summary, fontSize = 11.sp, color = Color.Gray)
                            } }, onClick = { selected = a.id; write("agent",selected); expanded = false }) }
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Text("Pilih agent", color = Color.Gray, fontSize = 11.sp)
                }
                Spacer(Modifier.height(8.dp))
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
            Column(Modifier.fillMaxSize().padding(pad).padding(22.dp), verticalArrangement=Arrangement.Center, horizontalAlignment=Alignment.CenterHorizontally) {
                Text("11 AI AGENTS",fontSize=25.sp,fontWeight=FontWeight.Bold,color=Color.White)
                Spacer(Modifier.height(10.dp))
                Text("Pilih salah satu workflow Replica Skill, lalu berikan tugas.",color=Color.LightGray)
                Spacer(Modifier.height(16.dp))
                agents.forEach { Text("• ${it.title} — ${it.summary}",color=Color.Gray,fontSize=12.sp,modifier=Modifier.padding(2.dp)) }
            }
        } else {
            LazyColumn(Modifier.fillMaxSize().padding(pad).padding(12.dp), verticalArrangement=Arrangement.spacedBy(10.dp)) {
                items(messages) { m ->
                    val isUser = m.role == "user"
                    Column(Modifier.fillMaxWidth().background(if(isUser) Color(0xFF263B50) else Color(0xFF1B2228),RoundedCornerShape(16.dp)).padding(13.dp)) {
                        Text(if(isUser) "Kamu" else "Replica AI",color=Color(0xFF9CC7FF),fontSize=11.sp,fontWeight=FontWeight.Bold)
                        Spacer(Modifier.height(5.dp))
                        Text(m.content,color=Color.White,fontSize=14.sp,lineHeight=20.sp)
                    }
                }
                if(busy) item { Text("Agent sedang bekerja…",color=Color.LightGray) }
            }
        }
    }

    if(settings) AlertDialog(onDismissRequest={settings=false},title={Text("Pengaturan AI provider")},
        text={ Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(endpoint,{endpoint=it},label={Text("Chat completions URL")},singleLine=true)
            OutlinedTextField(model,{model=it},label={Text("Model")},singleLine=true)
            OutlinedTextField(apiKey,{apiKey=it},label={Text("API key")},singleLine=true)
        } },
        confirmButton={TextButton(onClick={
            write("endpoint",endpoint);write("model",model);write("key",apiKey);settings=false
        }){Text("Simpan")}},
        dismissButton={TextButton(onClick={settings=false}){Text("Batal")}}
    )
}
