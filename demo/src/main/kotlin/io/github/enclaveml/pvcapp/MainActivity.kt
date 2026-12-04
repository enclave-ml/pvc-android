// The demo's only screen: connect to the PVC deployment, then chat with its model.
package io.github.enclaveml.pvcapp

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import io.github.enclaveml.pvc.PvcClient
import io.github.enclaveml.pvc.PvcClient.Status
import io.github.enclaveml.pvc.PvcConfig
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class MainActivity : Activity() {
    private val scope = MainScope()
    private var client: PvcClient? = null
    private var statusJob: Job? = null
    private val settings by lazy { getSharedPreferences("deployment", MODE_PRIVATE) }
    private lateinit var chat: ChatView

    private lateinit var statusText: TextView
    private lateinit var logText: TextView
    private lateinit var protectionText: TextView
    private lateinit var refreshButton: Button
    private lateinit var promptField: EditText
    private lateinit var actions: List<Button>
    private lateinit var serverButton: Button
    private lateinit var sendButton: Button

    /** An operation is running; buttons stay disabled until it ends. */
    private var busy = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(layout())
        openClient()
    }

    /** Makes a client for the current settings, replacing any earlier one. */
    private fun openClient() {
        statusJob?.cancel()
        client?.close()
        client = try {
            PvcClient(config())
        } catch (e: IllegalArgumentException) {
            appendLog("Configuration error: ${e.message}")
            null
        }
        val pvc = client
        if (pvc == null) {
            render(Status.Failed("Not configured"))
        } else {
            statusJob = scope.launch { pvc.status.collect { render(it) } }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        client?.close()
        super.onDestroy()
    }

    /** The deployment from the Server settings. */
    private fun config() = PvcConfig(
        identityServerUrl = setting("identity_url"),
        ohttpGatewayUrl = setting("gateway_url"),
        relayUrl = setting("relay_url"),
        target = setting("target").ifEmpty { throw IllegalArgumentException("enter the target in Server") },
        log = { line -> runOnUiThread { appendLog(line) } },
    )

    private fun layout(): View {
        statusText = TextView(this).apply { textSize = 16f }
        val connect = button("Connect") {
            launchOperation("Connect") {
                client?.connect()
                showEvidence()
            }
        }
        val disconnect = button("Disconnect") { launchOperation("Disconnect") { client?.disconnect() } }
        actions = listOf(connect, disconnect)
        serverButton = button("Server") { editServer() }

        chat = ChatView(this)
        chat.add(fromUser = false, "Connect, then ask me something.")
        logText = TextView(this).apply {
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
        }
        protectionText = TextView(this).apply {
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
            text = "Connect to see the server's attestation."
        }
        refreshButton = button("Refresh evidence") { launchOperation("Refresh") { showEvidence() } }
        val protection = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(refreshButton)
            addView(protectionText)
        }
        val pages = listOf(chat.container, protection, logText).map { ScrollView(this).apply { addView(it) } }
        val pager = FrameLayout(this).apply { pages.forEach { addView(it) } }
        val tabs = listOf("Chat", "Protection", "Log").mapIndexed { index, name -> button(name) { showPage(pages, index) } }
        showPage(pages, 0)

        promptField = EditText(this).apply {
            hint = "Ask the model"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            maxLines = 4
        }
        sendButton = button("Send") { send() }

        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
                view.setPadding(32, 32 + bars.top, 32, 32 + bars.bottom)
                insets
            }
            addView(TextView(context).apply { text = "PVC chat"; textSize = 24f })
            addView(statusText)
            addView(row(connect, disconnect, serverButton))
            addView(row(*tabs.toTypedArray()))
            addView(pager, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            addView(row(promptField, sendButton, weights = listOf(1f, 0f)))
        }
    }

    private fun render(status: Status) {
        statusText.text = when (status) {
            Status.Disconnected -> "Disconnected"
            Status.Connecting -> "Attesting the server and connecting"
            Status.Connected -> "Connected to ${setting("target")}"
            is Status.Failed -> "Failed: ${status.message}"
        }
        actions.forEach { it.isEnabled = !busy && client != null }
        serverButton.isEnabled = !busy
        sendButton.isEnabled = !busy && status is Status.Connected
        refreshButton.isEnabled = !busy && status is Status.Connected
        if (status !is Status.Connected) protectionText.text = "Connect to see the server's attestation."
    }

    /**
     * Shows the claims of fresh evidence from the server. PVC checks that the evidence is
     * genuine and bound to this request, but not which software it describes.
     */
    private suspend fun showEvidence() {
        val pvc = client ?: return
        protectionText.text = "Requesting evidence…"
        val evidence = try {
            pvc.attest()
        } catch (e: Exception) {
            protectionText.text = "Evidence request failed: ${e.message}"
            appendLog("Evidence request failed: ${e.message}")
            return
        }
        protectionText.text = buildString {
            append("Sources: ${evidence.joinToString { it.source }}\n")
            evidence.forEach { append("\n${it.source}:\n${it.claims.toString(2)}\n") }
        }
        appendLog("Received evidence from ${evidence.joinToString { it.source }}")
    }

    /** Runs one client operation, keeping the buttons disabled until it ends. */
    private fun launchOperation(name: String, block: suspend () -> Unit) {
        val pvc = client ?: return
        busy = true
        render(pvc.status.value)
        scope.launch {
            try {
                block()
            } catch (e: Exception) {
                appendLog("$name failed: ${e.message}")
            } finally {
                busy = false
                render(pvc.status.value)
            }
        }
    }

    private fun send() {
        val pvc = client ?: return
        val prompt = promptField.text.toString().trim()
        if (prompt.isEmpty()) return
        promptField.text.clear()
        chat.add(fromUser = true, prompt)
        val answer = chat.add(fromUser = false, "…")
        val started = System.currentTimeMillis()
        val text = StringBuilder()
        launchOperation("Generate") {
            try {
                pvc.generate(prompt).collect { piece ->
                    text.append(piece)
                    answer.text = text
                    chat.scrollToEnd()
                }
            } finally {
                val seconds = (System.currentTimeMillis() - started) / 1000.0
                answer.text = "${text.ifEmpty { "(no answer)" }}\n%.1f s".format(Locale.US, seconds)
            }
        }
    }

    /** The saved value, or the default if none is saved or it is empty. */
    private fun setting(key: String): String =
        settings.getString(key, null)?.ifEmpty { null } ?: SETTINGS.first { it.key == key }.default

    /** Shows the deployment's addresses for editing, and uses them once saved. */
    private fun editServer() {
        val inputs = SETTINGS.map { field ->
            EditText(this).apply {
                setText(setting(field.key))
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
                isSingleLine = true
            }
        }
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 16, 48, 0)
            SETTINGS.zip(inputs).forEach { (field, input) ->
                addView(TextView(context).apply { text = field.label })
                addView(input)
            }
        }
        AlertDialog.Builder(this)
            .setTitle("Server")
            .setView(form)
            .setPositiveButton("Save") { _, _ ->
                settings.edit().apply {
                    SETTINGS.zip(inputs).forEach { (field, input) -> putString(field.key, input.text.toString().trim()) }
                }.apply()
                openClient()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun appendLog(line: String) {
        val time = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        logText.append("$time  $line\n")
    }

    private fun showPage(pages: List<View>, index: Int) {
        pages.forEachIndexed { i, page -> page.visibility = if (i == index) View.VISIBLE else View.GONE }
    }

    private fun button(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        setOnClickListener { onClick() }
    }

    private fun row(vararg views: View, weights: List<Float> = views.map { 1f }) = LinearLayout(this).apply {
        views.zip(weights).forEach { (view, weight) ->
            addView(view, LinearLayout.LayoutParams(if (weight > 0) 0 else WRAP_CONTENT, WRAP_CONTENT, weight))
        }
    }

    private class Setting(val key: String, val label: String, val default: String)

    private companion object {
        /** The deployment's addresses. The defaults fit PVC on minikube, forwarded with adb reverse. */
        val SETTINGS = listOf(
            Setting("identity_url", "Identity server", "http://127.0.0.1:8000"),
            Setting("gateway_url", "Gateway", "http://127.0.0.1:8082"),
            Setting("relay_url", "Relay", "http://127.0.0.1:8787"),
            Setting("target", "Target (host:port)", "pvc-tee-server:9000"),
        )
    }
}
