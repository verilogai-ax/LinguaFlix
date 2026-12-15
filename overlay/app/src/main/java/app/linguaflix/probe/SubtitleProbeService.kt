package app.linguaflix.probe

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import app.linguaflix.netflix.NetflixSession

/**
 * SPIKE (throwaway): finds out whether Netflix exposes its on-screen subtitle text to accessibility,
 * and from which view. Listens to the Netflix app only; everything stays in memory on the phone.
 */
class SubtitleProbeService : AccessibilityService() {
    private lateinit var session: NetflixSession

    override fun onServiceConnected() {
        session = NetflixSession(this)
        ProbeLog.connected = true
    }

    override fun onDestroy() {
        ProbeLog.connected = false
        super.onDestroy()
    }

    override fun onInterrupt() {}

    private companion object { const val NETFLIX = "com.netflix.mediaclient" }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        ProbeLog.events++
        ProbeLog.eventTypes.merge(AccessibilityEvent.eventTypeToString(event.eventType), 1, Int::plus)
        val seen = mutableMapOf<String, String>()
        // Netflix windows only: our own band, the launcher and system UI are left out.
        val roots = buildList {
            runCatching { windows.mapNotNull { it.root } }.getOrDefault(emptyList()).forEach(::add)
            rootInActiveWindow?.let(::add)
            event.source?.let(::add)
        }.filter { it.packageName == NETFLIX }.distinctBy { it.windowId }
        for (root in roots) collect(root, seen, 0)
        val pos = runCatching { session.snapshot().positionMs }.getOrDefault(-1)
        ProbeLog.record(seen, pos, SystemClock.elapsedRealtime())
    }

    private fun collect(node: AccessibilityNodeInfo, out: MutableMap<String, String>, depth: Int) {
        if (depth > 40) return
        val text = (node.text ?: node.contentDescription)?.toString()?.replace("\uFEFF", "")?.trim().orEmpty()
        val r = Rect(); node.getBoundsInScreen(r)
        // One key per text box: id or class, plus where it sits (rounded), so boxes are not merged.
        val name = node.viewIdResourceName?.substringAfterLast('/') ?: node.className?.toString()?.substringAfterLast('.') ?: "?"
        val key = "$name@${r.left / 100 * 100},${r.top / 100 * 100}"
        if (text.isNotEmpty()) {
            ProbeLog.bounds[key] = r.flattenToString()
            out[key] = out[key]?.let { if (text in it) it else "$it ⏎ $text" } ?: text
        } else {
            ProbeLog.silentViews.merge(key, 1, Int::plus)
        }
        for (i in 0 until node.childCount) node.getChild(i)?.let { collect(it, out, depth + 1) }
    }
}
