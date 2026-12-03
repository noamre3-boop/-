package com.noam.gemma

import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.ExperimentalApi
import com.google.ai.edge.litertlm.ExperimentalFlags
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.MessageCallback
import com.google.ai.edge.litertlm.SamplerConfig
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * "Turbo" engine: Google LiteRT-LM running Gemma 4 on the phone GPU (OpenCL) with the
 * built-in MTP drafter (speculative decoding). Official model, so it is not uncensored.
 */
object TurboEngine {
    interface Callback {
        fun onToken(text: String): Boolean
    }

    private var engine: Engine? = null
    private var loadedPath: String? = null
    private var backendName = ""
    @Volatile private var current: Conversation? = null

    @JvmStatic fun isLoaded(): Boolean = engine != null
    @JvmStatic fun backend(): String = backendName

    @OptIn(ExperimentalApi::class)
    @JvmStatic
    fun load(path: String, cacheDir: String, mtp: Boolean): String {
        if (engine != null && loadedPath == path) return ""
        close()
        val attempts = listOf("GPU" to true, "GPU" to false, "CPU" to false)
        var last = ""
        for ((kind, spec) in attempts) {
            if (spec && !mtp) continue
            try {
                ExperimentalFlags.enableSpeculativeDecoding = spec
                val cfg = EngineConfig(
                    modelPath = path,
                    backend = if (kind == "GPU") Backend.GPU() else Backend.CPU(),
                    visionBackend = Backend.GPU(),
                    cacheDir = cacheDir,
                )
                val e = Engine(cfg)
                e.initialize()
                engine = e
                loadedPath = path
                backendName = kind + if (spec) "+MTP" else ""
                return ""
            } catch (t: Throwable) {
                last = t.message ?: t.toString()
            }
        }
        return "טעינת מנוע טורבו נכשלה: $last"
    }

    @JvmStatic
    fun close() {
        try { current?.close() } catch (_: Throwable) {}
        current = null
        try { engine?.close() } catch (_: Throwable) {}
        engine = null
        loadedPath = null
        backendName = ""
    }

    @JvmStatic
    fun cancel() {
        val c = current ?: return
        // cancel if this version of the API supports it
        try { c.javaClass.getMethod("cancelProcess").invoke(c) } catch (_: Throwable) {}
    }

    /**
     * roles: "user" / "model"; the last entry must be "user" and is the message sent now.
     * Returns "" on success or an error message. Blocks until generation finishes.
     */
    @JvmStatic
    fun generate(system: String, roles: Array<String>, texts: Array<String>, image: ByteArray?,
                 temp: Float, cb: Callback): String {
        val e = engine ?: return "מנוע טורבו לא טעון"
        val history = ArrayList<Message>()
        for (i in 0 until roles.size - 1) {
            history.add(if (roles[i] == "model") Message.model(texts[i]) else Message.user(texts[i]))
        }
        val cfg = ConversationConfig(
            systemInstruction = Contents.of(system),
            initialMessages = history,
            samplerConfig = SamplerConfig(topK = 40, topP = 0.95, temperature = temp.toDouble().coerceAtLeast(0.01)),
        )
        val conv = e.createConversation(cfg)
        current = conv
        val done = CountDownLatch(1)
        var err = ""
        val stopFlag = java.util.concurrent.atomic.AtomicBoolean(false)
        val callback = object : MessageCallback {
            override fun onMessage(message: Message) {
                if (stopFlag.get()) return
                if (!cb.onToken(message.toString())) { stopFlag.set(true); cancel() }
            }
            override fun onDone() { done.countDown() }
            override fun onError(throwable: Throwable) {
                if (!stopFlag.get()) err = throwable.message ?: throwable.toString()
                done.countDown()
            }
        }
        val last = texts[texts.size - 1]
        try {
            if (image != null) conv.sendMessageAsync(Contents.of(Content.ImageBytes(image), Content.Text(last)), callback)
            else conv.sendMessageAsync(last, callback)
            done.await(30, TimeUnit.MINUTES)
        } catch (t: Throwable) {
            err = t.message ?: t.toString()
        } finally {
            try { conv.close() } catch (_: Throwable) {}
            current = null
        }
        return err
    }
}
