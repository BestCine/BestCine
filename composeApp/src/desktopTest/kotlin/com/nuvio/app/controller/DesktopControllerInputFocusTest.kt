package com.nuvio.app.controller

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopControllerInputFocusTest {

    @Test
    fun unfocusedWindowDropsEventsAndResetsScrollOnFocusLoss() {
        var focused = false
        val events = mutableListOf<ControllerEvent>()
        val pad = DesktopControllerInput.PadState { events += it }
        val analog = DesktopControllerInput.AnalogScrollState { events += it }
        var focusLostCalls = 0
        val gate = DesktopControllerInput.FocusInputGate { focused }

        // While another app/game has focus, no events should be dispatched.
        val step1 = gate.step {
            focusLostCalls += 1
            pad.reset()
            analog.reset()
        }
        assertEquals(false to false, step1)
        assertEquals(0, focusLostCalls)
        assertTrue(events.isEmpty())

        // Focus moves to BestCine: first frame syncs held inputs without emitting, second emits normally.
        focused = true
        val step2 = gate.step {
            focusLostCalls += 1
            pad.reset()
            analog.reset()
        }
        assertEquals(true to false, step2)
        pad.update(setOf(ControllerDirection.Up), setOf(XboxButton.A), now = 100L, emitEvents = step2.second)
        assertTrue(events.isEmpty())

        val step3 = gate.step {
            focusLostCalls += 1
            pad.reset()
            analog.reset()
        }
        assertEquals(true to true, step3)
        pad.update(setOf(ControllerDirection.Up), setOf(XboxButton.A, XboxButton.X), now = 110L, emitEvents = step3.second)
        analog.update(0.75f, 0f, now = 110L)
        assertEquals(
            listOf<ControllerEvent>(
                ControllerEvent.ButtonPressed(XboxButton.X),
                ControllerEvent.AnalogScroll(0.75f, 0f),
            ),
            events,
        )
        events.clear()

        // Alt-tab back to the game: resets held buttons/directions and stops active analog scroll once.
        focused = false
        val step4 = gate.step {
            focusLostCalls += 1
            pad.reset()
            analog.reset()
        }
        assertEquals(false to false, step4)
        assertEquals(1, focusLostCalls)
        assertEquals(listOf<ControllerEvent>(ControllerEvent.AnalogScroll(0f, 0f)), events)
        events.clear()

        // Subsequent polls while unfocused do not re-trigger resets or dispatch events.
        val step5 = gate.step {
            focusLostCalls += 1
            pad.reset()
            analog.reset()
        }
        assertEquals(false to false, step5)
        assertEquals(1, focusLostCalls)
        assertTrue(events.isEmpty())
    }

    @Test
    fun backgroundMonitorWindowCheckReturnsFalseWhenAppIsNotFocused() {
        // Under headless unit tests without a visible AWT active window, polling must stay gated off.
        assertFalse(DesktopControllerInput.isAppWindowFocused())
    }
}
