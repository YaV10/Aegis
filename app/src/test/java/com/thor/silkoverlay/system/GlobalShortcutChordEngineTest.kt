package com.thor.silkoverlay.system

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GlobalShortcutChordEngineTest {

    private class FakeClockAndScheduler {
        var nowMs: Long = 1_000L
        private data class Task(val tag: String, val runAtMs: Long, val action: () -> Unit)
        private val tasks = mutableListOf<Task>()

        fun schedule(tag: String, delayMs: Long, action: () -> Unit) {
            tasks.removeAll { it.tag == tag }
            tasks.add(Task(tag, nowMs + delayMs, action))
        }

        fun cancel(tag: String) {
            tasks.removeAll { it.tag == tag }
        }

        fun advanceBy(ms: Long) {
            val target = nowMs + ms
            while (true) {
                val next = tasks.filter { it.runAtMs <= target }.minByOrNull { it.runAtMs } ?: break
                tasks.remove(next)
                nowMs = next.runAtMs
                next.action()
            }
            nowMs = target
        }
    }

    private fun createEngine(
        scheduler: FakeClockAndScheduler,
        enabled: () -> Boolean = { true },
        bindings: () -> List<GlobalShortcutBinding> = { GlobalShortcutsCodec.defaults() },
        overlayOpen: () -> Boolean = { false },
        homeMode: () -> HomeActivationMode = { HomeActivationMode.SINGLE_PRESS },
        executed: MutableList<GlobalShortcutAction>,
        overlayOpened: MutableList<Int>,
        backPassthrough: MutableList<Int>,
        standaloneHome: MutableList<Pair<Boolean, Boolean>> = mutableListOf()
    ) = GlobalShortcutChordEngine(
        schedule = scheduler::schedule,
        cancel = scheduler::cancel,
        nowMs = { scheduler.nowMs },
        isEnabled = enabled,
        bindingsProvider = bindings,
        isOverlayOpen = overlayOpen,
        homeModeProvider = homeMode,
        onExecuteAction = { executed.add(it) },
        onHomeStandaloneEvent = { d, r ->
            standaloneHome.add(d to r)
            true
        },
        onBackShortTapPassthrough = { backPassthrough.add(1) },
        onHomeQuickTapOpenOverlay = { overlayOpened.add(1) }
    )

    @Test
    fun codec_roundTripsAndFillsMissingActionsWithDefaults() {
        val custom = GlobalShortcutsCodec.defaults().map {
            if (it.action == GlobalShortcutAction.SWAP_SCREENS) {
                it.copy(enabled = false, modifier = ShortcutModifier.SELECT, trigger = ShortcutTrigger.B)
            } else it
        }
        val encoded = GlobalShortcutsCodec.encode(custom)
        val decoded = GlobalShortcutsCodec.decode(encoded)
        assertEquals(custom, decoded)

        val partial = GlobalShortcutsCodec.decode("vol_up=0:back:r1")
        val volUp = partial.first { it.action == GlobalShortcutAction.VOLUME_UP }
        assertFalse(volUp.enabled)
        assertEquals(ShortcutModifier.BACK, volUp.modifier)
        assertEquals(ShortcutTrigger.R1, volUp.trigger)
        assertEquals(GlobalShortcutAction.entries.size, partial.size)
    }

    @Test
    fun homeShortTap_opensOverlay_andHomePlusR1_stepsVolumeWithoutOpeningOverlay() {
        val sched = FakeClockAndScheduler()
        val executed = mutableListOf<GlobalShortcutAction>()
        val opened = mutableListOf<Int>()
        val backs = mutableListOf<Int>()
        val engine = createEngine(sched, executed = executed, overlayOpened = opened, backPassthrough = backs)

        // Short Home tap
        assertTrue(engine.onKeyEvent(KeyEvent.KEYCODE_HOME, isDown = true))
        sched.advanceBy(120L)
        assertTrue(engine.onKeyEvent(KeyEvent.KEYCODE_HOME, isDown = false))
        assertEquals(1, opened.size)
        assertTrue(executed.isEmpty())

        // Home + R1 held (should repeat VOLUME_UP and NEVER open overlay)
        assertTrue(engine.onKeyEvent(KeyEvent.KEYCODE_HOME, isDown = true))
        assertTrue(engine.onKeyEvent(KeyEvent.KEYCODE_BUTTON_R1, isDown = true))
        sched.advanceBy(120L) // past 110ms disambig window
        assertEquals(listOf(GlobalShortcutAction.VOLUME_UP), executed)
        sched.advanceBy(420L) // initial repeat (320ms) + 1 interval (95ms)
        assertTrue(executed.size >= 2)
        assertTrue(engine.onKeyEvent(KeyEvent.KEYCODE_BUTTON_R1, isDown = false))
        assertTrue(engine.onKeyEvent(KeyEvent.KEYCODE_HOME, isDown = false))
        assertEquals(1, opened.size)
    }

    @Test
    fun homePlusL1R1Combo_firesScreenshotOnly_noVolumeLeak() {
        val sched = FakeClockAndScheduler()
        val executed = mutableListOf<GlobalShortcutAction>()
        val opened = mutableListOf<Int>()
        val backs = mutableListOf<Int>()
        val engine = createEngine(sched, executed = executed, overlayOpened = opened, backPassthrough = backs)

        assertTrue(engine.onKeyEvent(KeyEvent.KEYCODE_HOME, isDown = true))
        assertTrue(engine.onKeyEvent(KeyEvent.KEYCODE_BUTTON_L1, isDown = true))
        sched.advanceBy(45L) // within 110ms disambig window
        assertTrue(engine.onKeyEvent(KeyEvent.KEYCODE_BUTTON_R1, isDown = true))
        sched.advanceBy(200L)
        assertEquals(listOf(GlobalShortcutAction.SCREENSHOT_TOP), executed)
        assertTrue(engine.onKeyEvent(KeyEvent.KEYCODE_BUTTON_L1, isDown = false))
        assertTrue(engine.onKeyEvent(KeyEvent.KEYCODE_BUTTON_R1, isDown = false))
        assertTrue(engine.onKeyEvent(KeyEvent.KEYCODE_HOME, isDown = false))
        assertTrue(opened.isEmpty())
    }

    @Test
    fun backShortTap_passesThrough_heldOrChord_neverPassesThrough() {
        val sched = FakeClockAndScheduler()
        val executed = mutableListOf<GlobalShortcutAction>()
        val opened = mutableListOf<Int>()
        val backs = mutableListOf<Int>()
        val engine = createEngine(sched, executed = executed, overlayOpened = opened, backPassthrough = backs)

        // Short tap < 300ms -> Back passthrough
        assertTrue(engine.onKeyEvent(KeyEvent.KEYCODE_BACK, isDown = true))
        sched.advanceBy(120L)
        assertTrue(engine.onKeyEvent(KeyEvent.KEYCODE_BACK, isDown = false))
        assertEquals(1, backs.size)

        // Held > 300ms without combo -> suppressed (no Back sent to game!)
        assertTrue(engine.onKeyEvent(KeyEvent.KEYCODE_BACK, isDown = true))
        sched.advanceBy(400L)
        assertTrue(engine.onKeyEvent(KeyEvent.KEYCODE_BACK, isDown = false))
        assertEquals(1, backs.size)

        // Back + L3 -> swaps screens and suppresses Back
        assertTrue(engine.onKeyEvent(KeyEvent.KEYCODE_BACK, isDown = true))
        assertTrue(engine.onKeyEvent(KeyEvent.KEYCODE_BUTTON_THUMBL, isDown = true))
        assertEquals(listOf(GlobalShortcutAction.SWAP_SCREENS), executed)
        assertTrue(engine.onKeyEvent(KeyEvent.KEYCODE_BUTTON_THUMBL, isDown = false))
        assertTrue(engine.onKeyEvent(KeyEvent.KEYCODE_BACK, isDown = false))
        assertEquals(1, backs.size)
    }

    @Test
    fun disabledShortcuts_passKeysStraightThrough() {
        val sched = FakeClockAndScheduler()
        val executed = mutableListOf<GlobalShortcutAction>()
        val opened = mutableListOf<Int>()
        val backs = mutableListOf<Int>()
        val engine = createEngine(
            sched,
            enabled = { false },
            executed = executed,
            overlayOpened = opened,
            backPassthrough = backs
        )

        assertFalse(engine.onKeyEvent(KeyEvent.KEYCODE_BACK, isDown = true))
        assertFalse(engine.onKeyEvent(KeyEvent.KEYCODE_BUTTON_L1, isDown = true))

        // Master enabled, but all BACK bindings disabled -> BACK passes straight through
        val noBackBindings = GlobalShortcutsCodec.defaults().map {
            if (it.modifier == ShortcutModifier.BACK) it.copy(enabled = false) else it
        }
        val engine2 = createEngine(
            sched,
            enabled = { true },
            bindings = { noBackBindings },
            executed = executed,
            overlayOpened = opened,
            backPassthrough = backs
        )
        assertFalse(engine2.onKeyEvent(KeyEvent.KEYCODE_BACK, isDown = true))
    }

    @Test
    fun customReboundShortcut_selectPlusB_triggersCleanly() {
        val sched = FakeClockAndScheduler()
        val executed = mutableListOf<GlobalShortcutAction>()
        val opened = mutableListOf<Int>()
        val backs = mutableListOf<Int>()
        val customBindings = GlobalShortcutsCodec.defaults().map {
            if (it.action == GlobalShortcutAction.MUSIC_PLAY_PAUSE) {
                it.copy(modifier = ShortcutModifier.SELECT, trigger = ShortcutTrigger.B)
            } else it
        }
        val engine = createEngine(
            sched,
            bindings = { customBindings },
            executed = executed,
            overlayOpened = opened,
            backPassthrough = backs
        )

        assertTrue(engine.onKeyEvent(KeyEvent.KEYCODE_BUTTON_SELECT, isDown = true))
        assertTrue(engine.onKeyEvent(KeyEvent.KEYCODE_BUTTON_B, isDown = true))
        assertEquals(listOf(GlobalShortcutAction.MUSIC_PLAY_PAUSE), executed)
        // Release SELECT first -> orphan B UP must still be consumed!
        assertTrue(engine.onKeyEvent(KeyEvent.KEYCODE_BUTTON_SELECT, isDown = false))
        assertTrue(engine.onKeyEvent(KeyEvent.KEYCODE_BUTTON_B, isDown = false))
    }
}
