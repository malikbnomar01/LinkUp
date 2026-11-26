package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.text.format.DateFormat
import android.view.View
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R

object LinkUpHomeWidgetUpdater {

    const val ACTION_OPEN_HOME_FROM_WIDGET = "com.example.widget.ACTION_OPEN_HOME_FROM_WIDGET"
    const val EXTRA_OPEN_HOME_SCREEN = "extra_open_home_screen"
    const val ACTION_MIDNIGHT_REFRESH = "com.example.widget.ACTION_LINKUP_HOME_WIDGET_MIDNIGHT"
    const val ACTION_WISDOM_REFRESH = "com.example.widget.ACTION_LINKUP_HOME_WIDGET_WISDOM"

    private const val REQ_OPEN_HOME_SCREEN = 3101
    private const val MAX_PARTIAL_UPDATES_BEFORE_FULL_RESET = 180

    private val COLON_BRIGHT_COLOR = Color.parseColor("#E638E8FF")
    private val COLON_SOFT_COLOR = Color.parseColor("#9938E8FF")

    @Volatile
    private var cachedLogoBitmap: Bitmap? = null

    fun createOpenHomeIntent(context: Context): Intent {
        return Intent(context.applicationContext, MainActivity::class.java).apply {
            action = ACTION_OPEN_HOME_FROM_WIDGET
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_OPEN_HOME_SCREEN, true)
        }
    }

    fun createOpenHomePendingIntent(context: Context): PendingIntent {
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getActivity(
            context.applicationContext,
            REQ_OPEN_HOME_SCREEN,
            createOpenHomeIntent(context),
            flags
        )
    }

    fun attachHomeClickPendingIntent(context: Context, views: RemoteViews) {
        val clickPendingIntent = createOpenHomePendingIntent(context)
        val clickableIds = intArrayOf(
            android.R.id.background,
            R.id.widget_content_root,
            R.id.widget_header_row,
            R.id.widget_brand_logo,
            R.id.widget_header_clock_icon,
            R.id.widget_clock_container,
            R.id.widget_date_row,
            R.id.widget_date_text,
            R.id.widget_wisdom_card,
            R.id.widget_wisdom_flipper,
            R.id.widget_wisdom_slot_0,
            R.id.widget_wisdom_slot_1,
            R.id.widget_wisdom_text_0,
            R.id.widget_wisdom_text_1
        )
        clickableIds.forEach { viewId ->
            views.setOnClickPendingIntent(viewId, clickPendingIntent)
        }
    }

    fun buildFullRemoteViews(
        context: Context,
        snapshot: ClockWidgetSnapshot,
        wisdom: WisdomSelection
    ): RemoteViews {
        val appContext = context.applicationContext
        val views = RemoteViews(appContext.packageName, R.layout.widget_linkup_home)

        getOrDecodeRoundedBrandLogo(appContext)?.let { logoBitmap ->
            views.setImageViewBitmap(R.id.widget_brand_logo, logoBitmap)
        }

        views.setInt(R.id.widget_flipper_h1, "setDisplayedChild", snapshot.digits.h1)
        views.setInt(R.id.widget_flipper_h2, "setDisplayedChild", snapshot.digits.h2)
        views.setInt(R.id.widget_flipper_m1, "setDisplayedChild", snapshot.digits.m1)
        views.setInt(R.id.widget_flipper_m2, "setDisplayedChild", snapshot.digits.m2)
        views.setInt(R.id.widget_flipper_s1, "setDisplayedChild", snapshot.digits.s1)
        views.setInt(R.id.widget_flipper_s2, "setDisplayedChild", snapshot.digits.s2)

        val colonColor = if (snapshot.isEvenSecond) COLON_BRIGHT_COLOR else COLON_SOFT_COLOR
        views.setTextColor(R.id.widget_colon_1, colonColor)
        views.setTextColor(R.id.widget_colon_2, colonColor)

        if (snapshot.is24HourFormat || snapshot.amPmLabel.isEmpty()) {
            views.setViewVisibility(R.id.widget_ampm_badge, View.GONE)
        } else {
            views.setViewVisibility(R.id.widget_ampm_badge, View.VISIBLE)
            views.setTextViewText(R.id.widget_ampm_badge, snapshot.amPmLabel)
        }

        views.setTextViewText(R.id.widget_date_text, snapshot.formattedDate)

        val formattedQuote = LinkUpWisdomCatalog.formatHighlightedQuote(wisdom.quoteEntry)
        views.setTextViewText(R.id.widget_wisdom_text_0, formattedQuote)
        views.setTextViewText(R.id.widget_wisdom_text_1, formattedQuote)
        views.setInt(R.id.widget_wisdom_flipper, "setDisplayedChild", wisdom.activeFlipperSlot)

        attachHomeClickPendingIntent(appContext, views)
        return views
    }

    fun buildPartialRemoteViews(
        context: Context,
        changedDigits: Set<DigitSlot>,
        snapshot: ClockWidgetSnapshot,
        dateChanged: Boolean,
        wisdom: WisdomSelection
    ): RemoteViews {
        val appContext = context.applicationContext
        val views = RemoteViews(appContext.packageName, R.layout.widget_linkup_home)

        for (slot in changedDigits) {
            views.setInt(flipperIdForSlot(slot), "setDisplayedChild", snapshot.digits.digitFor(slot))
        }

        val colonColor = if (snapshot.isEvenSecond) COLON_BRIGHT_COLOR else COLON_SOFT_COLOR
        views.setTextColor(R.id.widget_colon_1, colonColor)
        views.setTextColor(R.id.widget_colon_2, colonColor)

        if (snapshot.is24HourFormat || snapshot.amPmLabel.isEmpty()) {
            views.setViewVisibility(R.id.widget_ampm_badge, View.GONE)
        } else {
            views.setViewVisibility(R.id.widget_ampm_badge, View.VISIBLE)
            views.setTextViewText(R.id.widget_ampm_badge, snapshot.amPmLabel)
        }

        if (dateChanged) {
            views.setTextViewText(R.id.widget_date_text, snapshot.formattedDate)
        }

        if (wisdom.changedFromPrevious) {
            val targetTextId = if (wisdom.activeFlipperSlot == 0) {
                R.id.widget_wisdom_text_0
            } else {
                R.id.widget_wisdom_text_1
            }
            views.setTextViewText(targetTextId, LinkUpWisdomCatalog.formatHighlightedQuote(wisdom.quoteEntry))
            views.setInt(R.id.widget_wisdom_flipper, "setDisplayedChild", wisdom.activeFlipperSlot)
        }

        return views
    }

    fun getActiveWidgetIds(context: Context, manager: AppWidgetManager? = null): IntArray {
        return try {
            val appWidgetManager = manager ?: AppWidgetManager.getInstance(context.applicationContext)
                ?: return IntArray(0)
            appWidgetManager.getAppWidgetIds(
                ComponentName(context.applicationContext, LinkUpHomeWidgetProvider::class.java)
            ) ?: IntArray(0)
        } catch (_: Throwable) {
            IntArray(0)
        }
    }

    @Synchronized
    fun updateWidgets(
        context: Context,
        appWidgetManager: AppWidgetManager? = null,
        appWidgetIds: IntArray? = null,
        nowMillis: Long = System.currentTimeMillis(),
        forceFullUpdate: Boolean = false
    ) {
        val appContext = context.applicationContext
        val manager = appWidgetManager ?: AppWidgetManager.getInstance(appContext) ?: return
        val ids = appWidgetIds ?: getActiveWidgetIds(appContext, manager)
        if (ids.isEmpty()) return

        val stateStore = LinkUpHomeWidgetStateStore(appContext)
        val prevState = stateStore.loadState()
        val is24Hour = try {
            DateFormat.is24HourFormat(appContext)
        } catch (_: Throwable) {
            true
        }
        val snapshot = LinkUpHomeWidgetLogic.formatClockWidgetSnapshot(
            nowMillis = nowMillis,
            is24HourFormat = is24Hour
        )
        val wisdom = LinkUpHomeWidgetLogic.resolveWisdomForPeriod(
            periodId = snapshot.wisdomPeriodId,
            previousPeriodId = prevState.wisdomPeriodId,
            previousQuoteIndex = prevState.wisdomQuoteIndex,
            previousFlipperSlot = prevState.wisdomFlipperSlot
        )

        val changedDigits = LinkUpHomeWidgetLogic.computeChangedDigitSlots(prevState.digits, snapshot.digits)
        val dateChanged = prevState.dayKey == null || prevState.dayKey != snapshot.localDayKey

        val shouldUsePartial = !forceFullUpdate &&
            prevState.digits != null &&
            (prevState.partialUpdateCount < MAX_PARTIAL_UPDATES_BEFORE_FULL_RESET || wisdom.changedFromPrevious)

        if (shouldUsePartial) {
            val partialViews = buildPartialRemoteViews(
                context = appContext,
                changedDigits = changedDigits,
                snapshot = snapshot,
                dateChanged = dateChanged,
                wisdom = wisdom
            )
            try {
                manager.partiallyUpdateAppWidget(ids, partialViews)
                stateStore.saveState(
                    digits = snapshot.digits,
                    dayKey = snapshot.localDayKey,
                    wisdomPeriodId = wisdom.periodId,
                    wisdomQuoteIndex = wisdom.quoteIndex,
                    wisdomFlipperSlot = wisdom.activeFlipperSlot,
                    partialUpdateCount = prevState.partialUpdateCount + 1
                )
                return
            } catch (_: Throwable) {
            }
        }

        val fullViews = buildFullRemoteViews(appContext, snapshot, wisdom)
        try {
            manager.updateAppWidget(ids, fullViews)
            stateStore.saveState(
                digits = snapshot.digits,
                dayKey = snapshot.localDayKey,
                wisdomPeriodId = wisdom.periodId,
                wisdomQuoteIndex = wisdom.quoteIndex,
                wisdomFlipperSlot = wisdom.activeFlipperSlot,
                partialUpdateCount = 0
            )
        } catch (_: Throwable) {
        }
    }

    fun requestPinLinkUpHomeWidget(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        return try {
            val appContext = context.applicationContext
            val manager = AppWidgetManager.getInstance(appContext) ?: return false
            if (!manager.isRequestPinAppWidgetSupported) return false
            val provider = ComponentName(appContext, LinkUpHomeWidgetProvider::class.java)
            manager.requestPinAppWidget(provider, null, null)
        } catch (_: Throwable) {
            false
        }
    }

    fun flipperIdForSlot(slot: DigitSlot): Int = when (slot) {
        DigitSlot.H1 -> R.id.widget_flipper_h1
        DigitSlot.H2 -> R.id.widget_flipper_h2
        DigitSlot.M1 -> R.id.widget_flipper_m1
        DigitSlot.M2 -> R.id.widget_flipper_m2
        DigitSlot.S1 -> R.id.widget_flipper_s1
        DigitSlot.S2 -> R.id.widget_flipper_s2
    }

    private fun getOrDecodeRoundedBrandLogo(context: Context): Bitmap? {
        cachedLogoBitmap?.let { if (!it.isRecycled) return it }
        return try {
            val targetPx = 48
            val opts = BitmapFactory.Options().apply {
                inSampleSize = 2
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            val src = BitmapFactory.decodeResource(context.resources, R.drawable.ic_linkup_official, opts)
                ?: return null
            val out = Bitmap.createBitmap(targetPx, targetPx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            val shader = BitmapShader(src, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            val scale = maxOf(targetPx.toFloat() / src.width, targetPx.toFloat() / src.height)
            val dx = (targetPx - src.width * scale) / 2f
            val dy = (targetPx - src.height * scale) / 2f
            val matrix = Matrix().apply {
                setScale(scale, scale)
                postTranslate(dx, dy)
            }
            shader.setLocalMatrix(matrix)
            paint.shader = shader
            val radius = targetPx * 0.24f
            canvas.drawRoundRect(RectF(0f, 0f, targetPx.toFloat(), targetPx.toFloat()), radius, radius, paint)
            src.recycle()
            cachedLogoBitmap = out
            out
        } catch (_: Throwable) {
            null
        }
    }
}
