package com.example

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Looper
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.ViewFlipper
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.example.data.local.AuthManager
import com.example.data.local.AuthSessionStorage
import com.example.widget.ClockDigits
import com.example.widget.DigitSlot
import com.example.widget.LinkUpHomeWidgetLogic
import com.example.widget.LinkUpHomeWidgetProvider
import com.example.widget.LinkUpHomeWidgetStateStore
import com.example.widget.LinkUpHomeWidgetUpdater
import com.example.widget.LinkUpWidgetScreenMonitor
import com.example.widget.LinkUpWisdomCatalog
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class LinkUpHomeWidgetTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private lateinit var context: Context

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        AuthManager.seedAuthenticatedSessionForTesting(context)
        LinkUpHomeWidgetStateStore(context).clear()
        LinkUpWidgetScreenMonitor.stopAll(context)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    @After
    fun tearDown() {
        LinkUpWidgetScreenMonitor.stopAll(context)
        LinkUpHomeWidgetStateStore(context).clear()
        AuthSessionStorage(context).clearSession()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun widgetLayoutRenders24hAnd12hTimeDateCalendarAndWisdomWithAnimations() {
        val tz = TimeZone.getTimeZone("America/Los_Angeles")
        val cal = Calendar.getInstance(tz, Locale.US).apply {
            set(2026, Calendar.NOVEMBER, 25, 23, 12, 8)
            set(Calendar.MILLISECOND, 0)
        }
        val snapshot24 = LinkUpHomeWidgetLogic.formatClockWidgetSnapshot(
            nowMillis = cal.timeInMillis,
            timeZone = tz,
            locale = Locale.US,
            is24HourFormat = true
        )
        assertEquals("23:12:08", snapshot24.digits.toFormattedTime())
        assertEquals("Wednesday, November 25, 2026", snapshot24.formattedDate)
        assertEquals("", snapshot24.amPmLabel)

        val wisdom = LinkUpHomeWidgetLogic.resolveWisdomForPeriod(
            periodId = snapshot24.wisdomPeriodId,
            previousPeriodId = -1L,
            previousQuoteIndex = -1,
            previousFlipperSlot = 0
        )

        val container = LinearLayout(context)
        val inflated24 = LinkUpHomeWidgetUpdater.buildFullRemoteViews(context, snapshot24, wisdom)
            .apply(context, container)

        assertEquals(2, inflated24.findViewById<ViewFlipper>(R.id.widget_flipper_h1).displayedChild)
        assertEquals(3, inflated24.findViewById<ViewFlipper>(R.id.widget_flipper_h2).displayedChild)
        assertEquals(1, inflated24.findViewById<ViewFlipper>(R.id.widget_flipper_m1).displayedChild)
        assertEquals(2, inflated24.findViewById<ViewFlipper>(R.id.widget_flipper_m2).displayedChild)
        assertEquals(0, inflated24.findViewById<ViewFlipper>(R.id.widget_flipper_s1).displayedChild)
        assertEquals(8, inflated24.findViewById<ViewFlipper>(R.id.widget_flipper_s2).displayedChild)
        assertEquals(View.GONE, inflated24.findViewById<TextView>(R.id.widget_ampm_badge).visibility)

        // Check animations configured on hour, minute, second, and wisdom flippers
        assertNotNull(inflated24.findViewById<ViewFlipper>(R.id.widget_flipper_h1).inAnimation)
        assertNotNull(inflated24.findViewById<ViewFlipper>(R.id.widget_flipper_m1).inAnimation)
        assertNotNull(inflated24.findViewById<ViewFlipper>(R.id.widget_flipper_s2).inAnimation)
        assertNotNull(inflated24.findViewById<ViewFlipper>(R.id.widget_wisdom_flipper).inAnimation)
        assertNotNull(inflated24.findViewById<ViewFlipper>(R.id.widget_wisdom_flipper).outAnimation)

        assertEquals(
            "Wednesday, November 25, 2026",
            inflated24.findViewById<TextView>(R.id.widget_date_text).text.toString()
        )
        assertNotNull(inflated24.findViewById<ImageView>(R.id.widget_calendar_icon))
        assertTrue(
            inflated24.findViewById<TextView>(R.id.widget_wisdom_text_0).text.toString()
                .contains(wisdom.quoteEntry.text)
        )

        // Verify 12-hour format shows 11:12:08 PM with visible badge
        val snapshot12 = LinkUpHomeWidgetLogic.formatClockWidgetSnapshot(
            nowMillis = cal.timeInMillis,
            timeZone = tz,
            locale = Locale.US,
            is24HourFormat = false
        )
        assertEquals("11:12:08", snapshot12.digits.toFormattedTime())
        assertEquals("PM", snapshot12.amPmLabel)

        val inflated12 = LinkUpHomeWidgetUpdater.buildFullRemoteViews(context, snapshot12, wisdom)
            .apply(context, LinearLayout(context))
        val badge12 = inflated12.findViewById<TextView>(R.id.widget_ampm_badge)
        assertEquals(View.VISIBLE, badge12.visibility)
        assertEquals("PM", badge12.text.toString())
    }

    @Test
    fun digitDiffAnimatesOnlyChangedSecondsMinutesAndHourSlots() {
        val t1 = ClockDigits(2, 3, 1, 2, 0, 8)
        val t2 = ClockDigits(2, 3, 1, 2, 0, 9)
        assertEquals(
            setOf(DigitSlot.S2),
            LinkUpHomeWidgetLogic.computeChangedDigitSlots(t1, t2)
        )

        val t3 = ClockDigits(2, 3, 1, 2, 1, 0)
        assertEquals(
            setOf(DigitSlot.S1, DigitSlot.S2),
            LinkUpHomeWidgetLogic.computeChangedDigitSlots(t2, t3)
        )

        val t4 = ClockDigits(2, 3, 1, 3, 0, 0)
        assertEquals(
            setOf(DigitSlot.M2, DigitSlot.S1, DigitSlot.S2),
            LinkUpHomeWidgetLogic.computeChangedDigitSlots(ClockDigits(2, 3, 1, 2, 5, 9), t4)
        )

        val t5 = ClockDigits(0, 0, 0, 0, 0, 0)
        assertEquals(
            setOf(DigitSlot.H1, DigitSlot.H2, DigitSlot.M1, DigitSlot.M2, DigitSlot.S1, DigitSlot.S2),
            LinkUpHomeWidgetLogic.computeChangedDigitSlots(ClockDigits(2, 3, 5, 9, 5, 9), t5)
        )

        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.US).apply {
            set(2026, Calendar.NOVEMBER, 25, 23, 12, 10)
            set(Calendar.MILLISECOND, 0)
        }
        val snapshot = LinkUpHomeWidgetLogic.formatClockWidgetSnapshot(
            nowMillis = cal.timeInMillis,
            timeZone = TimeZone.getTimeZone("UTC"),
            locale = Locale.US,
            is24HourFormat = true
        )
        val wisdom = LinkUpHomeWidgetLogic.resolveWisdomForPeriod(snapshot.wisdomPeriodId, snapshot.wisdomPeriodId, 0, 0)

        val container = LinearLayout(context)
        val baseViews = LinkUpHomeWidgetUpdater.buildFullRemoteViews(
            context,
            snapshot.copy(digits = t2),
            wisdom
        )
        val rootView = baseViews.apply(context, container)

        val changedSlots = LinkUpHomeWidgetLogic.computeChangedDigitSlots(t2, t3)
        val partial = LinkUpHomeWidgetUpdater.buildPartialRemoteViews(
            context = context,
            changedDigits = changedSlots,
            snapshot = snapshot.copy(digits = t3),
            dateChanged = false,
            wisdom = wisdom
        )
        partial.reapply(context, rootView)

        assertEquals(2, rootView.findViewById<ViewFlipper>(R.id.widget_flipper_h1).displayedChild)
        assertEquals(3, rootView.findViewById<ViewFlipper>(R.id.widget_flipper_h2).displayedChild)
        assertEquals(1, rootView.findViewById<ViewFlipper>(R.id.widget_flipper_m1).displayedChild)
        assertEquals(2, rootView.findViewById<ViewFlipper>(R.id.widget_flipper_m2).displayedChild)
        assertEquals(1, rootView.findViewById<ViewFlipper>(R.id.widget_flipper_s1).displayedChild)
        assertEquals(0, rootView.findViewById<ViewFlipper>(R.id.widget_flipper_s2).displayedChild)
    }

    @Test
    fun wisdomCatalogHasAtLeast100QuotesAcross10ThemesAndRotatesInFixed8HourDailyPeriods() {
        assertTrue(LinkUpWisdomCatalog.quotes.size >= 100)
        val expectedThemes = setOf(
            "Discipline", "Patience", "Learning", "Courage", "Focus",
            "Growth", "Time", "Friendship", "Success", "Self-improvement"
        )
        assertEquals(expectedThemes, LinkUpWisdomCatalog.quotes.map { it.theme }.toSet())

        val tz = TimeZone.getTimeZone("America/Los_Angeles")
        fun millisAt(day: Int, hour: Int, min: Int, sec: Int): Long {
            return Calendar.getInstance(tz, Locale.US).apply {
                set(2026, Calendar.NOVEMBER, day, hour, min, sec)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
        }

        // 00:00–07:59 must stay identical throughout period 0
        val p0Start = LinkUpHomeWidgetLogic.computeWisdomPeriodId(millisAt(25, 0, 0, 0), tz)
        val p0End = LinkUpHomeWidgetLogic.computeWisdomPeriodId(millisAt(25, 7, 59, 59), tz)
        assertEquals(p0Start, p0End)

        // 08:00–15:59 must be p0 + 1 and stable throughout
        val p1Start = LinkUpHomeWidgetLogic.computeWisdomPeriodId(millisAt(25, 8, 0, 0), tz)
        val p1End = LinkUpHomeWidgetLogic.computeWisdomPeriodId(millisAt(25, 15, 59, 59), tz)
        assertEquals(p0Start + 1, p1Start)
        assertEquals(p1Start, p1End)

        // 16:00–23:59 must be p1 + 1 and stable throughout
        val p2Start = LinkUpHomeWidgetLogic.computeWisdomPeriodId(millisAt(25, 16, 0, 0), tz)
        val p2End = LinkUpHomeWidgetLogic.computeWisdomPeriodId(millisAt(25, 23, 59, 59), tz)
        assertEquals(p1Start + 1, p2Start)
        assertEquals(p2Start, p2End)

        // Next day 00:00 must be p2 + 1
        val nextDayP0 = LinkUpHomeWidgetLogic.computeWisdomPeriodId(millisAt(26, 0, 0, 0), tz)
        assertEquals(p2Start + 1, nextDayP0)

        // Verify exact boundary timing helper
        val nextBoundFromMorning = LinkUpHomeWidgetLogic.computeNextWisdomBoundaryMillis(millisAt(25, 6, 30, 0), tz)
        val expected0800 = millisAt(25, 8, 0, 0)
        assertTrue(nextBoundFromMorning in expected0800..(expected0800 + 500L))

        // Verify quote stays same inside 00:00–07:59, changes at 08:00, and avoids consecutive repeats
        val w0 = LinkUpHomeWidgetLogic.resolveWisdomForPeriod(p0Start, -1L, -1, 0)
        val w0Later = LinkUpHomeWidgetLogic.resolveWisdomForPeriod(p0End, w0.periodId, w0.quoteIndex, w0.activeFlipperSlot)
        assertEquals(w0.quoteIndex, w0Later.quoteIndex)
        assertFalse(w0Later.changedFromPrevious)

        var prev = w0Later
        for (offset in 1L..50L) {
            val next = LinkUpHomeWidgetLogic.resolveWisdomForPeriod(
                periodId = p0Start + offset,
                previousPeriodId = prev.periodId,
                previousQuoteIndex = prev.quoteIndex,
                previousFlipperSlot = prev.activeFlipperSlot
            )
            assertTrue(next.changedFromPrevious)
            assertNotEquals(prev.quoteIndex, next.quoteIndex)
            assertNotEquals(prev.quoteEntry.text, next.quoteEntry.text)
            assertNotEquals(prev.activeFlipperSlot, next.activeFlipperSlot)
            prev = next
        }
    }

    @Test
    fun dateUpdatesAcrossMidnightAndFollowsTimeZoneAndLocale() {
        val tz = TimeZone.getTimeZone("America/Los_Angeles")
        val beforeMidnight = Calendar.getInstance(tz, Locale.US).apply {
            set(2026, Calendar.NOVEMBER, 25, 23, 59, 59)
            set(Calendar.MILLISECOND, 0)
        }
        val snapBefore = LinkUpHomeWidgetLogic.formatClockWidgetSnapshot(
            beforeMidnight.timeInMillis,
            timeZone = tz,
            locale = Locale.US
        )
        val snapAfter = LinkUpHomeWidgetLogic.formatClockWidgetSnapshot(
            beforeMidnight.timeInMillis + 1_500L,
            timeZone = tz,
            locale = Locale.US
        )
        assertEquals("Wednesday, November 25, 2026", snapBefore.formattedDate)
        assertEquals("Thursday, November 26, 2026", snapAfter.formattedDate)
        assertNotEquals(snapBefore.localDayKey, snapAfter.localDayKey)

        // Locale formatting changes automatically with device locale
        val snapFrench = LinkUpHomeWidgetLogic.formatClockWidgetSnapshot(
            beforeMidnight.timeInMillis,
            timeZone = tz,
            locale = Locale.FRANCE
        )
        assertTrue(snapFrench.formattedDate.contains("2026"))
        assertNotEquals(snapBefore.formattedDate, snapFrench.formattedDate)
    }

    @Test
    fun tappingWidgetOpensHomeScreenWithoutDuplicatingActivity() {
        val widgetLaunchIntent = LinkUpHomeWidgetUpdater.createOpenHomeIntent(context)

        ActivityScenario.launch<MainActivity>(widgetLaunchIntent).use { scenario ->
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("home_screen").assertIsDisplayed()
            composeRule.onNodeWithTag("nav_tab_home").assertIsDisplayed()

            var firstActivity: MainActivity? = null
            scenario.onActivity { firstActivity = it }

            // Navigate away to Settings tab
            composeRule.onNodeWithTag("nav_tab_settings").performClick()
            composeRule.waitForIdle()
            composeRule.onAllNodesWithTag("home_screen").assertCountEquals(0)

            // Tap widget while app is already open -> brings existing MainActivity back to Home
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            scenario.onActivity { activity ->
                assertTrue(activity === firstActivity)
                instrumentation.callActivityOnNewIntent(
                    activity,
                    LinkUpHomeWidgetUpdater.createOpenHomeIntent(context)
                )
            }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("home_screen").assertIsDisplayed()
        }
    }

    @Test
    fun widgetProviderSurvivesBootTimeAndLocaleBroadcastsAndFullWidgetIsClickable() {
        val manager = AppWidgetManager.getInstance(context)
        val shadowManager = Shadows.shadowOf(manager)
        shadowManager.createWidgets(
            LinkUpHomeWidgetProvider::class.java,
            R.layout.widget_linkup_home,
            1
        )
        val createdIds = manager.getAppWidgetIds(ComponentName(context, LinkUpHomeWidgetProvider::class.java))
        assertTrue(createdIds.isNotEmpty())

        val provider = LinkUpHomeWidgetProvider()
        provider.onUpdate(context, manager, createdIds)

        listOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_LOCALE_CHANGED
        ).forEach { sysAction ->
            provider.onReceive(context, Intent(sysAction))
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val updatedView = shadowManager.getViewFor(createdIds.first())
        assertNotNull(updatedView)
        assertTrue(updatedView.findViewById<FrameLayout>(android.R.id.background).hasOnClickListeners())
        assertTrue(updatedView.findViewById<LinearLayout>(R.id.widget_content_root).hasOnClickListeners())
        assertTrue(updatedView.findViewById<LinearLayout>(R.id.widget_header_row).hasOnClickListeners())
        assertTrue(updatedView.findViewById<ImageView>(R.id.widget_brand_logo).hasOnClickListeners())
        assertTrue(updatedView.findViewById<LinearLayout>(R.id.widget_clock_container).hasOnClickListeners())
        assertTrue(updatedView.findViewById<LinearLayout>(R.id.widget_date_row).hasOnClickListeners())
        assertTrue(updatedView.findViewById<TextView>(R.id.widget_date_text).hasOnClickListeners())
        assertTrue(updatedView.findViewById<LinearLayout>(R.id.widget_wisdom_card).hasOnClickListeners())
        assertTrue(updatedView.findViewById<ViewFlipper>(R.id.widget_wisdom_flipper).hasOnClickListeners())
        assertTrue(updatedView.findViewById<TextView>(R.id.widget_wisdom_text_0).hasOnClickListeners())
    }
}
