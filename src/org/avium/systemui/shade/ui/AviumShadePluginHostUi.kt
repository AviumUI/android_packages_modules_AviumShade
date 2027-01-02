/*
 * Copyright (C) 2026 The AviumUI Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package org.avium.systemui.shade.ui

import android.content.Context
import android.content.res.Configuration
import android.graphics.drawable.Animatable
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.activity.setViewTreeOnBackPressedDispatcherOwner
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.RememberObserver
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asAndroidColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.compositionContext
import androidx.compose.ui.platform.createLifecycleAwareWindowRecomposer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.android.internal.R as InternalR
import kotlin.math.roundToInt
import org.avium.systemui.plugin.shade.AviumShadeHostBridge

internal data class AviumSurfaceColors(
    val surfaceEffect1: Color,
    val surfaceEffect2: Color,
)

internal fun interface AviumModalDialogOpener {
    fun showDialog(
        anchorView: View?,
        onDismissed: () -> Unit,
        content: @Composable (dismiss: () -> Unit) -> Unit,
    ): Runnable?
}

internal val LocalAviumShadeHost =
    staticCompositionLocalOf<AviumShadeHostBridge> {
        error("LocalAviumShadeHost not provided")
    }

internal val LocalAviumHostContext =
    staticCompositionLocalOf<Context> {
        error("LocalAviumHostContext not provided")
    }

internal val LocalAviumSurfaceColors =
    staticCompositionLocalOf<AviumSurfaceColors> {
        error("LocalAviumSurfaceColors not provided")
    }

internal val LocalAviumModalDialogOpener =
    staticCompositionLocalOf<AviumModalDialogOpener> {
        error("LocalAviumModalDialogOpener not provided")
    }

/**
 * Exact AOSP Dual Shade tile geometry constants matching `shade_dimens.xml` and `CommonTile.kt`.
 */
internal object AviumTileDefaults {
    val TileHeight = 72.dp
    val ActiveTileCornerRadius = 24.dp
    val InactiveTileCornerRadius = 50.dp
    val ActiveIconCornerRadius = 16.dp
    val InactiveIconCornerRadius = 50.dp
    val ToggleTargetSize = 56.dp
    val StartPadding = 8.dp
    val TileEndPadding = 12.dp
    val DualTargetEndPadding = 8.dp
    val SmallIconSize = 32.dp
    val LargeTileIconSize = 28.dp
    val TileMarginHorizontal = 8.dp
    val TileMarginVertical = 8.dp
    val HorizontalPadding = 16.dp
    val TileArrangementPadding = 6.dp
    val CurrentTilesGridPadding = 10.dp
    val GridBackgroundCornerRadius = 28.dp
    const val AvailableTilesGridAlpha = 0.32f
    val MediaDefaultHeight = 176.dp
    val ToolbarMinimumSize = 48.dp
    val ToolbarColoredBackgroundSize = 36.dp
    val ToolbarIconSize = 24.dp
}

/**
 * Self-contained ViewTree lifecycle / saved-state / back-pressed owner for plugin [ComposeView]s
 * embedded inside host [ViewGroup]s.
 *
 * Transitions cleanly across attach/detach cycles (`ON_CREATE -> ON_START -> ON_RESUME` on attach;
 * `ON_PAUSE -> ON_STOP` on detach) and permanently releases resources on [onDestroy].
 */
internal class ShadeViewTreeOwner :
    LifecycleOwner,
    SavedStateRegistryOwner,
    OnBackPressedDispatcherOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateRegistryController =
        SavedStateRegistryController.create(this).apply {
            performAttach()
            performRestore(null)
        }
    override val onBackPressedDispatcher: OnBackPressedDispatcher = OnBackPressedDispatcher()

    override val lifecycle: Lifecycle
        get() = lifecycleRegistry

    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateRegistryController.savedStateRegistry

    fun onAttached() {
        val state = lifecycleRegistry.currentState
        if (state == Lifecycle.State.DESTROYED) return
        if (state == Lifecycle.State.INITIALIZED) {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        }
        if (lifecycleRegistry.currentState == Lifecycle.State.CREATED) {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        }
        if (lifecycleRegistry.currentState == Lifecycle.State.STARTED) {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }
    }

    fun onDetached() {
        val state = lifecycleRegistry.currentState
        if (state == Lifecycle.State.DESTROYED) return
        if (state.isAtLeast(Lifecycle.State.RESUMED)) {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        }
        if (lifecycleRegistry.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        }
    }

    fun onDestroy() {
        val state = lifecycleRegistry.currentState
        if (state == Lifecycle.State.DESTROYED) return
        if (state == Lifecycle.State.INITIALIZED) {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        }
        if (lifecycleRegistry.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        }
        if (lifecycleRegistry.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        }
        if (lifecycleRegistry.currentState != Lifecycle.State.DESTROYED) {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        }
    }
}

/**
 * Isolated View-Slot container wrapping a plugin [ComposeView] with its own [ShadeViewTreeOwner],
 * lifecycle-aware [Recomposer], dynamic Monet dark/light [MaterialTheme], and configuration tracking.
 */
internal class AviumShadePluginViewHost(
    private val host: AviumShadeHostBridge,
    private val hostContext: Context,
    private val basePluginContext: Context,
    private val modalDialogOpener: AviumModalDialogOpener,
    matchParentWidth: Boolean = true,
    private val content: @Composable () -> Unit,
) : FrameLayout(hostContext) {

    private var activePluginContext by mutableStateOf(basePluginContext)
    private var configVersion by mutableIntStateOf(0)
    private val viewTreeOwner = ShadeViewTreeOwner()
    private var recomposer: Recomposer? = null
    private var contentInitialized = false
    @Volatile private var destroyed = false
    private var onDestroyCallback: (() -> Unit)? = null

    private val composeView =
        ComposeView(hostContext).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            clipChildren = false
            clipToPadding = false
            fitsSystemWindows = false
            layoutParams =
                LayoutParams(
                    if (matchParentWidth) LayoutParams.MATCH_PARENT else LayoutParams.WRAP_CONTENT,
                    LayoutParams.WRAP_CONTENT,
                )
        }

    init {
        clipChildren = false
        clipToPadding = false
        fitsSystemWindows = false
        layoutParams =
            ViewGroup.LayoutParams(
                if (matchParentWidth) ViewGroup.LayoutParams.MATCH_PARENT
                else ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        setViewTreeLifecycleOwner(viewTreeOwner)
        setViewTreeSavedStateRegistryOwner(viewTreeOwner)
        setViewTreeOnBackPressedDispatcherOwner(viewTreeOwner)
        addView(composeView)
    }

    fun setOnDestroyCallback(callback: (() -> Unit)?) {
        onDestroyCallback = callback
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (destroyed) return
        setViewTreeLifecycleOwner(viewTreeOwner)
        setViewTreeSavedStateRegistryOwner(viewTreeOwner)
        setViewTreeOnBackPressedDispatcherOwner(viewTreeOwner)
        viewTreeOwner.onAttached()
        if (recomposer == null) {
            val created = createLifecycleAwareWindowRecomposer(lifecycle = viewTreeOwner.lifecycle)
            recomposer = created
            compositionContext = created
        }
        if (!contentInitialized) {
            contentInitialized = true
            composeView.setContent {
                val currentPluginCtx = activePluginContext
                val isDark = isSystemInDarkTheme()
                val assetsSeq = LocalConfiguration.current.assetsSeq
                val ver = configVersion
                val colorScheme =
                    remember(hostContext, isDark, assetsSeq, ver) {
                        if (isDark) dynamicDarkColorScheme(hostContext)
                        else dynamicLightColorScheme(hostContext)
                    }
                val surfaceColors =
                    remember(hostContext, isDark, assetsSeq, ver, colorScheme) {
                        val se1 =
                            runCatching {
                                Color(hostContext.getColor(InternalR.color.customColorSurfaceEffect1))
                            }.getOrElse { colorScheme.surfaceContainerHighest.copy(alpha = 0.72f) }
                        val se2 =
                            runCatching {
                                Color(hostContext.getColor(InternalR.color.customColorSurfaceEffect2))
                            }.getOrElse { colorScheme.surfaceContainerHigh }
                        AviumSurfaceColors(surfaceEffect1 = se1, surfaceEffect2 = se2)
                    }
                CompositionLocalProvider(
                    LocalContext provides currentPluginCtx,
                    LocalAviumHostContext provides hostContext,
                    LocalAviumShadeHost provides host,
                    LocalAviumSurfaceColors provides surfaceColors,
                    LocalAviumModalDialogOpener provides modalDialogOpener,
                ) {
                    MaterialTheme(colorScheme = colorScheme) {
                        content()
                    }
                }
            }
        }
    }

    override fun onDetachedFromWindow() {
        if (!destroyed) {
            viewTreeOwner.onDetached()
        }
        super.onDetachedFromWindow()
    }

    override fun onConfigurationChanged(newConfig: Configuration?) {
        super.onConfigurationChanged(newConfig)
        if (destroyed) return
        if (newConfig != null) {
            activePluginContext =
                runCatching { basePluginContext.createConfigurationContext(newConfig) }
                    .getOrDefault(basePluginContext)
        }
        configVersion++
    }

    fun destroy() {
        if (destroyed) return
        destroyed = true
        runCatching { onDestroyCallback?.invoke() }
        onDestroyCallback = null
        runCatching { composeView.disposeComposition() }
        runCatching { recomposer?.cancel() }
        recomposer = null
        runCatching { viewTreeOwner.onDestroy() }
        setViewTreeLifecycleOwner(null)
        setViewTreeSavedStateRegistryOwner(null)
        setTag(androidx.activity.R.id.view_tree_on_back_pressed_dispatcher_owner, null)
        compositionContext = null
        contentInitialized = false
        removeAllViews()
    }
}

/**
 * Safely embeds a host-owned [View] slot (e.g. carrier, status icons, actions, status row) inside
 * plugin Compose UI, detaching it cleanly from any previous parent on mount and removing it from
 * the local wrapper on release without destroying the host-owned instance.
 */
@Composable
internal fun AviumHostSlotView(
    slotView: View?,
    modifier: Modifier = Modifier,
    fillWidth: Boolean = false,
) {
    if (slotView == null) return
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            FrameLayout(ctx).apply {
                clipChildren = false
                clipToPadding = false
                attachSlotView(this, slotView, fillWidth)
            }
        },
        update = { container ->
            attachSlotView(container, slotView, fillWidth)
        },
        onRelease = { container ->
            container.removeAllViews()
        },
    )
}

private fun attachSlotView(container: FrameLayout, slotView: View, fillWidth: Boolean) {
    val desiredWidth =
        if (fillWidth) FrameLayout.LayoutParams.MATCH_PARENT
        else FrameLayout.LayoutParams.WRAP_CONTENT
    if (slotView.parent === container) {
        val lp = slotView.layoutParams
        if (lp != null && lp.width != desiredWidth) {
            lp.width = desiredWidth
            slotView.layoutParams = lp
        }
        return
    }
    (slotView.parent as? ViewGroup)?.removeView(slotView)
    container.removeAllViews()
    container.addView(
        slotView,
        FrameLayout.LayoutParams(desiredWidth, FrameLayout.LayoutParams.WRAP_CONTENT),
    )
}

/**
 * Self-contained Compose [Painter] for Android [Drawable]s (VectorDrawable, BitmapDrawable,
 * AnimatedVectorDrawable, StateListDrawable) with proper tinting and alpha propagation.
 */
private class AviumDrawablePainter(
    private val drawable: Drawable,
) : Painter(), RememberObserver {

    private var drawInvalidateTick by mutableIntStateOf(0)
    private var drawableIntrinsicSize by mutableStateOf(drawable.intrinsicSize())

    private val callback =
        object : Drawable.Callback {
            override fun invalidateDrawable(d: Drawable) {
                drawInvalidateTick++
                drawableIntrinsicSize = d.intrinsicSize()
            }

            override fun scheduleDrawable(d: Drawable, what: Runnable, time: Long) {
                android.os.Handler(android.os.Looper.getMainLooper()).postAtTime(what, time)
            }

            override fun unscheduleDrawable(d: Drawable, what: Runnable) {
                android.os.Handler(android.os.Looper.getMainLooper()).removeCallbacks(what)
            }
        }

    init {
        if (drawable.intrinsicWidth >= 0 && drawable.intrinsicHeight >= 0) {
            drawable.setBounds(0, 0, drawable.intrinsicWidth, drawable.intrinsicHeight)
        }
    }

    override fun onRemembered() {
        drawable.callback = callback
        drawable.setVisible(true, true)
        if (drawable is Animatable) drawable.start()
    }

    override fun onAbandoned() = onForgotten()

    override fun onForgotten() {
        if (drawable is Animatable) drawable.stop()
        drawable.setVisible(false, false)
        drawable.callback = null
    }

    override fun applyAlpha(alpha: Float): Boolean {
        drawable.alpha = (alpha * 255f).roundToInt().coerceIn(0, 255)
        return true
    }

    override fun applyColorFilter(colorFilter: ColorFilter?): Boolean {
        drawable.colorFilter = colorFilter?.asAndroidColorFilter()
        return true
    }

    override val intrinsicSize: Size
        get() = drawableIntrinsicSize

    override fun DrawScope.onDraw() {
        drawIntoCanvas { canvas ->
            // Observe invalidations triggered by animated drawables.
            drawInvalidateTick
            drawable.setBounds(0, 0, size.width.roundToInt(), size.height.roundToInt())
            canvas.save()
            drawable.draw(canvas.nativeCanvas)
            canvas.restore()
        }
    }
}

private fun Drawable.intrinsicSize(): Size =
    if (intrinsicWidth >= 0 && intrinsicHeight >= 0) {
        Size(intrinsicWidth.toFloat(), intrinsicHeight.toFloat())
    } else {
        Size.Unspecified
    }

@Composable
internal fun rememberAviumDrawablePainter(drawable: Drawable?): Painter? {
    return remember(drawable) {
        drawable?.constantState?.newDrawable()?.mutate()?.let { AviumDrawablePainter(it) }
            ?: drawable?.let { AviumDrawablePainter(it) }
    }
}

@Composable
internal fun AviumDrawableIcon(
    drawable: Drawable?,
    contentDescription: String?,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    val painter = rememberAviumDrawablePainter(drawable) ?: return
    Icon(
        painter = painter,
        contentDescription = contentDescription,
        tint = tint,
        modifier = modifier,
    )
}

/**
 * Lightweight tooltip wrapper safe inside SystemUI overlay windows (avoids Popup window token
 * crashes while preserving full TalkBack / accessibility descriptions on wrapped targets).
 */
@Composable
internal fun AviumTooltip(
    @Suppress("UNUSED_PARAMETER") text: String,
    @Suppress("UNUSED_PARAMETER") enabled: Boolean = true,
    content: @Composable (Modifier) -> Unit,
) {
    content(Modifier)
}

/** Material Symbols rounded sliders/dashboard-gear icon for Control Center Shade Settings. */
internal val AviumDashboard2GearIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "AviumDashboard2Gear",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        // Top-left tile
        path(
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.9f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(4f, 5.5f)
            curveTo(4f, 4.67f, 4.67f, 4f, 5.5f, 4f)
            horizontalLineTo(9.5f)
            curveTo(10.33f, 4f, 11f, 4.67f, 11f, 5.5f)
            verticalLineTo(9.5f)
            curveTo(11f, 10.33f, 10.33f, 11f, 9.5f, 11f)
            horizontalLineTo(5.5f)
            curveTo(4.67f, 11f, 4f, 10.33f, 4f, 9.5f)
            close()
        }
        // Top-right tile
        path(
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.9f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(13f, 5.5f)
            curveTo(13f, 4.67f, 13.67f, 4f, 14.5f, 4f)
            horizontalLineTo(18.5f)
            curveTo(19.33f, 4f, 20f, 4.67f, 20f, 5.5f)
            verticalLineTo(9.5f)
            curveTo(20f, 10.33f, 19.33f, 11f, 18.5f, 11f)
            horizontalLineTo(14.5f)
            curveTo(13.67f, 11f, 13f, 10.33f, 13f, 9.5f)
            close()
        }
        // Bottom-left tile
        path(
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.9f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(4f, 14.5f)
            curveTo(4f, 13.67f, 4.67f, 13f, 5.5f, 13f)
            horizontalLineTo(9.5f)
            curveTo(10.33f, 13f, 11f, 13.67f, 11f, 14.5f)
            verticalLineTo(18.5f)
            curveTo(11f, 19.33f, 10.33f, 20f, 9.5f, 20f)
            horizontalLineTo(5.5f)
            curveTo(4.67f, 20f, 4f, 19.33f, 4f, 18.5f)
            close()
        }
        // Bottom-right gear ring + 6 teeth (center 16.5, 16.5)
        path(
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.75f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(18.4f, 16.5f)
            arcTo(1.9f, 1.9f, 0f, isMoreThanHalf = true, isPositiveArc = true, 14.6f, 16.5f)
            arcTo(1.9f, 1.9f, 0f, isMoreThanHalf = true, isPositiveArc = true, 18.4f, 16.5f)
            moveTo(16.5f, 13.2f); verticalLineTo(14.3f)
            moveTo(16.5f, 18.7f); verticalLineTo(19.8f)
            moveTo(13.6f, 14.8f); lineTo(14.55f, 15.35f)
            moveTo(18.45f, 17.65f); lineTo(19.4f, 18.2f)
            moveTo(19.4f, 14.8f); lineTo(18.45f, 15.35f)
            moveTo(14.55f, 17.65f); lineTo(13.6f, 18.2f)
        }
    }.build()
}
