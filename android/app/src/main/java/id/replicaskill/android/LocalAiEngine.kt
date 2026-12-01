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
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import java.util.concurrent.Executors

/**
 * LiteRT-LM runtime. Engine and Conversation are confined to one dispatcher.
 * Engine.initialize() is called exactly once; changing agents only recreates
 * the Conversation and never reinitializes the already-running Engine.
 */
class LocalAiEngine(context: Context) {
    private val appContext = context.applicationContext
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "replica-litert").apply { isDaemon = true }
    }
    private val dispatcher = executor.asCoroutineDispatcher()
    private var engine: Engine? = null
    private var conversation: Conversation? = null
    private var activeSystemInstruction: String? = null
    private val modelFile = File(appContext.filesDir, MODEL_FILE)

    val isModelInstalled: Boolean
        get() = modelFile.exists() && modelFile.length() > MIN_MODEL_BYTES
    val modelPath: String get() = modelFile.absolutePath

    suspend fun load(systemInstruction: String = DEFAULT_SYSTEM) = withContext(dispatcher) {
        if (engine != null && conversation != null && activeSystemInstruction == systemInstruction) {
            return@withContext
        }

        conversation?.close()
        conversation = null
        activeSystemInstruction = null

        var currentEngine = engine
        if (currentEngine == null) {
            currentEngine = Engine(
                EngineConfig(
                    modelPath = modelFile.absolutePath,
                    backend = Backend.CPU(),
                    cacheDir = appContext.cacheDir.absolutePath
                )
            )
            // Keep the instance only after successful initialization.
            currentEngine.initialize()
            engine = currentEngine
        }

        val newConversation = currentEngine.createConversation(
            ConversationConfig(
                systemInstruction = Contents.of(systemInstruction),
                samplerConfig = SamplerConfig(topK = 40, topP = 0.9, temperature = 0.7)
            )
        )
        conversation = newConversation
        activeSystemInstruction = systemInstruction
    }

    suspend fun send(text: String, onChunk: (String) -> Unit) = withContext(dispatcher) {
        val chat = checkNotNull(conversation) { "Model AI belum dimuat. Muat model terlebih dahulu." }
        withTimeout(INFERENCE_TIMEOUT_MS) {
            chat.sendMessageAsync(text).collect { chunk ->
                onChunk(chunk.toString())
            }
        }
    }

    suspend fun close() = withContext(dispatcher) {
        conversation?.close()
        conversation = null
        activeSystemInstruction = null
        engine?.close()
        engine = null
    }

    fun shutdown() {
        dispatcher.close()
    }

    companion object {
        const val MODEL_FILE = "qwen3-0.6b.litertlm"
        const val MODEL_URL = "https://huggingface.co/litert-community/Qwen3-0.6B/resolve/main/Qwen3-0.6B.litertlm"
        const val MIN_MODEL_BYTES = 500L * 1024L * 1024L
        const val INFERENCE_TIMEOUT_MS = 180_000L
        const val MODEL_SIZE_LABEL = "sekitar 586 MB"
        const val DEFAULT_SYSTEM = "Kamu adalah Replica AI, asisten berbahasa Indonesia yang membantu pengguna secara akurat, ringkas, dan jujur. Jangan mengaku menjalankan tool jika tidak benar-benar dijalankan. 11 agent Replica Skill adalah peran kerja; jelaskan keterbatasan model lokal."
    }
}
