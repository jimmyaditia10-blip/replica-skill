package id.replicaskill.android

import android.content.Context
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.SamplerConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors

/**
 * Single-owner local inference runtime. All engine and conversation operations
 * are serialized on one worker thread, as required by LiteRT-LM.
 */
class LocalAiEngine(context: Context) {
    private val appContext = context.applicationContext
    private val worker = Executors.newSingleThreadExecutor()
    private var engine: Engine? = null
    private var conversation: Conversation? = null
    private var activeSystemInstruction: String? = null
    private val modelFile = File(appContext.filesDir, MODEL_FILE)

    val isModelInstalled: Boolean get() = modelFile.exists() && modelFile.length() > MIN_MODEL_BYTES
    val modelPath: String get() = modelFile.absolutePath

    suspend fun load(systemInstruction: String = DEFAULT_SYSTEM): Unit = withContext(Dispatchers.IO) {
        worker.submit<Unit> {
            if (engine != null && conversation != null && activeSystemInstruction == systemInstruction) return@submit
            if (conversation != null && activeSystemInstruction != systemInstruction) {
                conversation?.close()
                conversation = null
            }
            val created = engine ?: Engine(
                EngineConfig(
                    modelPath = modelFile.absolutePath,
                    backend = Backend.CPU(),
                    cacheDir = appContext.cacheDir.absolutePath
                )
            )
            try {
                created.initialize()
                val chat = created.createConversation(
                    ConversationConfig(
                        systemInstruction = Contents.of(systemInstruction),
                        samplerConfig = SamplerConfig(topK = 40, topP = 0.9, temperature = 0.7)
                    )
                )
                engine = created
                conversation = chat
                activeSystemInstruction = systemInstruction
            } catch (t: Throwable) {
                // Do not close an Engine whose initialize() failed.
                throw t
            }
        }.get()
    }

    suspend fun send(text: String, onChunk: (String) -> Unit): Unit = withContext(Dispatchers.IO) {
        worker.submit<Unit> {
            val chat = checkNotNull(conversation) { "Model AI belum dimuat." }
            // The flow is collected on the single owner thread.
            kotlinx.coroutines.runBlocking {
                chat.sendMessageAsync(text).collect { chunk -> onChunk(chunk.toString()) }
            }
        }.get()
    }

    suspend fun close() = withContext(Dispatchers.IO) {
        worker.submit<Unit> {
            conversation?.close()
            conversation = null
            activeSystemInstruction = null
            engine?.close()
            engine = null
        }.get()
    }

    fun shutdown() {
        worker.shutdown()
    }

    companion object {
        const val MODEL_FILE = "qwen3-0.6b.litertlm"
        const val MODEL_URL = "https://huggingface.co/litert-community/Qwen3-0.6B/resolve/main/Qwen3-0.6B.litertlm"
        const val MIN_MODEL_BYTES = 500L * 1024L * 1024L
        const val MODEL_SIZE_LABEL = "sekitar 586 MB"
        const val DEFAULT_SYSTEM = "Kamu adalah Replica AI, asisten berbahasa Indonesia yang membantu pengguna secara akurat, ringkas, dan jujur. Jangan mengaku menjalankan tool jika tidak benar-benar dijalankan. 11 agent Replica Skill adalah peran kerja; jelaskan keterbatasan model lokal."
    }
}
