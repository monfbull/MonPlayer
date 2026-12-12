package com.nuvio.tv.remote

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import android.view.ViewConfiguration

fun interface RemoteInputScheduler {
    fun after(delayMillis: Long, task: () -> Unit): AutoCloseable
}

private class MainRemoteInputScheduler : RemoteInputScheduler {
    private val handler = Handler(Looper.getMainLooper())
    override fun after(delayMillis: Long, task: () -> Unit): AutoCloseable {
        val runnable = Runnable(task)
        handler.postDelayed(runnable, delayMillis)
        return AutoCloseable { handler.removeCallbacks(runnable) }
    }
}

/**
 * A per-Activity, main-thread dispatcher. Unchanged input goes straight to the host.
 * Only explicitly customized gestures are buffered. Their other gesture retains native behavior.
 */
class RemoteInputRouter(
    private val configuration: () -> RemoteConfiguration,
    private val replay: (KeyEvent) -> Boolean,
    private val longPressTimeoutMillis: Long = ViewConfiguration.getLongPressTimeout().toLong(),
    private val scheduler: RemoteInputScheduler = MainRemoteInputScheduler()
) : AutoCloseable {
    private class Route(
        val screen: RemoteScreen,
        val active: () -> Boolean,
        val action: (RemoteAction) -> Boolean,
        val defaults: () -> List<RemoteDefaultBinding>,
        val nativeCancel: () -> Unit,
        val canHandleAction: (RemoteAction) -> Boolean,
        val canRemapButton: (RemoteButton) -> Boolean
    )
    private data class PhysicalKey(val device: Int, val code: Int, val scan: Int, val downAt: Long) {
        companion object { fun of(event: KeyEvent) = PhysicalKey(event.deviceId, event.keyCode, event.scanCode, event.downTime) }
    }
    private class Pending(
        val physical: PhysicalKey,
        val button: RemoteButton,
        val route: Route,
        val configuration: RemoteConfiguration,
        val down: KeyEvent,
        val once: RemoteAction?,
        val hold: RemoteAction?,
        val defaultHold: RemoteAction?,
        val thresholdMillis: Long
    ) {
        var longReached = false
        var nativeHolding = false
        var timer: AutoCloseable? = null
    }

    private val routes = mutableListOf<Route>()
    private val draining = linkedSetOf<PhysicalKey>()
    private var pending: Pending? = null
    private var suspensions = 0
    private var replaying = false
    private var closed = false

    fun register(
        screen: RemoteScreen,
        active: () -> Boolean,
        onAction: (RemoteAction) -> Boolean,
        defaults: () -> List<RemoteDefaultBinding> = { RemoteCatalog.defaults(screen) },
        onNativeCancel: () -> Unit = { },
        canHandleAction: (RemoteAction) -> Boolean = { true },
        canRemapButton: (RemoteButton) -> Boolean = { true }
    ): AutoCloseable {
        if (closed) return AutoCloseable { }
        val route = Route(screen, active, onAction, defaults, onNativeCancel, canHandleAction, canRemapButton)
        routes += route
        return AutoCloseable {
            routes.remove(route)
            if (pending?.route === route) cancelPending()
        }
    }

    fun hasActiveHost(screen: RemoteScreen): Boolean = activeRoute()?.screen == screen

    fun defaultsFor(screen: RemoteScreen, fallback: List<RemoteDefaultBinding> = RemoteCatalog.defaults(screen)): List<RemoteDefaultBinding> {
        val route = activeRoute()?.takeIf { it.screen == screen } ?: return fallback
        return try { route.defaults().toList() } catch (_: Exception) { fallback }
    }

    /** True when a changed press of this button does something on the screen in front right now. */
    fun wouldRemap(button: RemoteButton): Boolean {
        if (closed || suspensions > 0) return false
        val route = activeRoute() ?: return false
        val canonical = button.canonical()
        if (RemoteCatalog.isProtected(route.screen, canonical) || !canRemap(route, canonical)) return false
        return configuration().bindings.any {
            it.screen == route.screen && it.button.canonical() == canonical && canHandle(route, it.action)
        }
    }

    fun suspendRemapping(): AutoCloseable {
        cancelPending()
        suspensions++
        var released = false
        return AutoCloseable { if (!released) { released = true; suspensions = (suspensions - 1).coerceAtLeast(0) } }
    }

    fun dispatch(event: KeyEvent): Boolean {
        if (closed || replaying || event.action != KeyEvent.ACTION_DOWN && event.action != KeyEvent.ACTION_UP) return false
        if (pending == null && draining.isEmpty()) {
            if (suspensions > 0 || event.action != KeyEvent.ACTION_DOWN || event.repeatCount != 0 || configuration().bindings.isEmpty()) return false
        }
        val physical = PhysicalKey.of(event)
        if (consumeDrained(event)) return true
        var current = pending
        if (current != null && !valid(current)) { cancelPending(); current = null }
        if (current != null) {
            if (physical != current.physical) {
                // Some remotes emit two keys for one press. Don't fire two customized actions.
                cancelPending()
                if (event.action == KeyEvent.ACTION_DOWN) drain(physical)
                return true
            }
            if (event.action == KeyEvent.ACTION_UP) {
                if (!event.isCanceled) {
                    if (!current.longReached && event.eventTime - current.down.downTime >= current.thresholdMillis) reachLong(current, event)
                    if (pending === current && valid(current)) {
                        if (current.nativeHolding) native(event)
                        else if (!current.longReached) {
                            if (current.once != null) perform(current, current.once)
                            else { native(current.down); native(event) }
                        }
                    }
                } else if (current.nativeHolding) cancelNative(current)
                finish(current)
                return true
            }
            val nativeRepeat = current.hold == null && current.defaultHold == null && event.repeatCount > 0
            if (!current.longReached && (nativeRepeat || current.hold != null && event.isLongPress || event.eventTime - current.down.downTime >= current.thresholdMillis)) reachLong(current, event)
            else if (current.nativeHolding) native(event)
            return true
        }
        if (physical in draining) {
            if (event.action == KeyEvent.ACTION_UP) draining.remove(physical)
            return true
        }
        if (suspensions > 0 || event.action != KeyEvent.ACTION_DOWN || event.repeatCount != 0) return false
        val route = activeRoute() ?: return false
        val button = RemoteButton.from(event) ?: return false
        if (RemoteCatalog.isProtected(route.screen, button) || !canRemap(route, button)) return false
        val config = configuration()
        val once = config.bindings.firstOrNull { it.screen == route.screen && it.press == RemotePress.ONCE && it.button.canonical() == button }?.action?.takeIf { canHandle(route, it) }
        val hold = config.bindings.firstOrNull { it.screen == route.screen && it.press == RemotePress.HOLD && it.button.canonical() == button }?.action?.takeIf { canHandle(route, it) }
        if (once == null && hold == null) return false
        val nativeHold = if (hold == null) try { route.defaults().firstOrNull { it.button.canonical() == button && it.press == RemotePress.HOLD } }
            catch (_: Exception) { null } else null
        val threshold = if (hold == null && nativeHold != null && nativeHold.holdMillis > 0)
            nativeHold.holdMillis.coerceIn(1, 5000) else longPressTimeoutMillis
        val semanticHold = nativeHold?.takeIf { !it.repeatable && canHandle(route, it.action) }?.action
        val next = Pending(physical, button, route, config, KeyEvent(event),
            once, hold, semanticHold, threshold)
        pending = next
        next.timer = scheduler.after(threshold) { if (pending === next && valid(next)) reachLong(next) else if (pending === next) cancelPending() }
        return true
    }

    /** Cancels on navigation, lifecycle loss, editing, or configuration replacement; trailing releases are consumed. */
    fun cancelPending() {
        val current = pending ?: return
        drain(current.physical)
        pending = null
        current.timer?.close()
        cancelNative(current)
    }

    /** Also usable by a dialog window: a release abandoned by learning must not activate its focused row. */
    fun consumeDrained(event: KeyEvent): Boolean {
        val physical = PhysicalKey.of(event)
        if (physical !in draining) return false
        if (event.action == KeyEvent.ACTION_UP) draining.remove(physical)
        return true
    }

    internal fun blockUntilRelease(device: Int, code: Int, scan: Int, downAt: Long) = drain(PhysicalKey(device, code, scan, downAt))

    override fun close() { cancelPending(); routes.clear(); closed = true }

    private fun reachLong(current: Pending, trigger: KeyEvent? = null) {
        if (pending !== current || current.longReached || !valid(current)) return
        current.longReached = true
        current.timer?.close()
        if (current.hold != null) perform(current, current.hold)
        else if (current.defaultHold != null) perform(current, current.defaultHold)
        else {
            // Re-enter the unchanged host handler with a complete native down/long sequence.
            // Once native holding begins, repeats and the release follow that same host route.
            current.nativeHolding = true
            native(current.down)
            if (pending === current && valid(current)) {
                if (trigger != null && trigger.action == KeyEvent.ACTION_DOWN && (trigger.repeatCount > 0 || trigger.isLongPress)) native(trigger)
                else {
                    val at = trigger?.eventTime ?: maxOf(SystemClock.uptimeMillis(), current.down.eventTime + current.thresholdMillis)
                    val repeated = KeyEvent(current.down.downTime, at, KeyEvent.ACTION_DOWN, current.down.keyCode, 1,
                        current.down.metaState, current.down.deviceId, current.down.scanCode,
                        current.down.flags or KeyEvent.FLAG_LONG_PRESS, current.down.source)
                    native(repeated)
                }
            }
        }
    }

    private fun perform(current: Pending, action: RemoteAction) {
        if (!valid(current) || action == RemoteAction.NONE) return
        try { current.route.action(action) }
        catch (_: Exception) { Log.w("RemoteControls", "Remote action unavailable: ${current.route.screen.name}/${action.name}") }
    }

    private fun native(event: KeyEvent) {
        replaying = true
        try { replay(event) } finally { replaying = false }
    }

    private fun finish(current: Pending) {
        if (pending !== current) return
        pending = null
        current.timer?.close()
    }

    private fun valid(current: Pending): Boolean = !closed && suspensions == 0 &&
        routes.contains(current.route) && activeRoute() === current.route && configuration() == current.configuration &&
        canRemap(current.route, current.button) &&
        // The original held handler may itself enter browse/seek state. Once native input owns
        // this gesture, the unused custom short action no longer decides its eligibility.
        (current.nativeHolding ||
            (current.once == null || canHandle(current.route, current.once)) &&
            (current.hold == null || canHandle(current.route, current.hold)))

    private fun cancelNative(current: Pending) {
        if (!current.nativeHolding) return
        current.nativeHolding = false
        try { current.route.nativeCancel() }
        catch (_: Exception) { Log.w("RemoteControls", "Native remote gesture cleanup failed: ${current.route.screen.name}") }
    }

    private fun canHandle(route: Route, action: RemoteAction): Boolean = try { route.canHandleAction(action) } catch (_: Exception) { false }
    private fun canRemap(route: Route, button: RemoteButton): Boolean = try { route.canRemapButton(button) } catch (_: Exception) { false }

    private fun activeRoute(): Route? {
        for (index in routes.indices.reversed()) {
            val route = routes[index]
            if (try { route.active() } catch (_: Exception) { false }) return route
        }
        return null
    }

    private fun drain(key: PhysicalKey) { if (draining.size >= 16) draining.remove(draining.first()); draining += key }
}

