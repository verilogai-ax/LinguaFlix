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

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        ProbeLog.events++
        ProbeLog.eventTypes.merge(AccessibilityEvent.eventTypeToString(event.eventType), 1, Int::plus)
        val seen = mutableMapOf<String, String>()
        val roots = buildList {
            event.source?.let(::add)
            runCatching { windows.mapNotNull { it.root } }.getOrDefault(emptyList()).forEach(::add)
            rootInActiveWindow?.let(::add)
        }
        for (root in roots) collect(root, seen, 0)
        val pos = runCatching { session.snapshot().positionMs }.getOrDefault(-1)
        ProbeLog.record(seen, pos, SystemClock.elapsedRealtime())
    }

    private fun collect(node: AccessibilityNodeInfo, out: MutableMap<String, String>, depth: Int) {
        if (depth > 40) return
        val text = (node.text ?: node.contentDescription)?.toString()?.trim().orEmpty()
        val key = node.viewIdResourceName?.substringAfterLast('/') ?: node.className?.toString()?.substringAfterLast('.') ?: "?"
        if (text.isNotEmpty()) {
            val r = Rect(); node.getBoundsInScreen(r)
            ProbeLog.bounds[key] = r.flattenToString()
            out[key] = out[key]?.let { if (text in it) it else "$it ⏎ $text" } ?: text
        } else {
            ProbeLog.silentViews.merge(key, 1, Int::plus)
        }
        for (i in 0 until node.childCount) node.getChild(i)?.let { collect(it, out, depth + 1) }
    }
}
