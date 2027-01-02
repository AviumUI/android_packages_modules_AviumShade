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

package org.avium.systemui.shade

import android.content.Context
import android.graphics.RenderEffect
import android.util.Log
import android.view.View
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import java.util.Collections
import java.util.IdentityHashMap
import java.util.function.Consumer
import org.avium.systemui.plugin.shade.AviumShadeHostBridge
import org.avium.systemui.plugin.shade.AviumShadePlugin
import org.avium.systemui.plugin.shade.ShadeEditActionListener
import org.avium.systemui.plugin.shade.ShadeEditGridState
import org.avium.systemui.plugin.shade.ShadeGridState
import org.avium.systemui.plugin.shade.ShadeModularStoreListener
import org.avium.systemui.plugin.shade.ShadeNotificationPolicy
import org.avium.systemui.plugin.shade.ShadeNotificationWaterfall
import org.avium.systemui.plugin.shade.ShadePaginationConfig
import org.avium.systemui.shade.notifications.AviumNotificationPolicyImpl
import org.avium.systemui.shade.notifications.AviumNotificationShadeClearAllButton
import org.avium.systemui.shade.notifications.AviumNotificationShadeHeader
import org.avium.systemui.shade.notifications.AviumNotificationWaterfallControllerImpl
import org.avium.systemui.shade.notifications.AviumProgressiveEdgeFade
import org.avium.systemui.shade.qs.AviumModular2DQsGrid
import org.avium.systemui.shade.qs.AviumNativeAvailableWidgetsCard
import org.avium.systemui.shade.qs.AviumQsModularStore
import org.avium.systemui.shade.qs.AviumQuickSettingsHeader
import org.avium.systemui.shade.qs.AviumShadeSettingsButton
import org.avium.systemui.shade.qs.ModularPagedCurrentTilesGrid
import org.avium.systemui.shade.qs.aviumWidgetIdFromSpec
import org.avium.systemui.shade.qs.isAviumCompactPhoneLandscape
import org.avium.systemui.shade.qs.isAviumWidgetSpec
import org.avium.systemui.shade.qs.removeAviumWidgetFromStore
import org.avium.systemui.shade.qs.removeRegularTileFromStore
import org.avium.systemui.shade.ui.AviumModalDialogOpener
import org.avium.systemui.shade.ui.AviumShadePluginViewHost

/**
 * Standalone, independently updatable SystemUI plugin entrypoint for AviumUI Shade & Control Center.
 *
 * Kept in proguard.flags so R8 preserves the public no-arg constructor loaded reflectively by
 * AviumSystemUI's plugin loader.
 */
class AviumShadePluginImpl : AviumShadePlugin {

    private var hostBridge: AviumShadeHostBridge? = null
    private var hostContext: Context? = null
    private var pluginContext: Context? = null
    private var notificationPolicyImpl: AviumNotificationPolicyImpl = AviumNotificationPolicyImpl()
    private var notificationWaterfallImpl: AviumNotificationWaterfallControllerImpl? = null

    private val lock = Any()
    private val activeViews: MutableSet<AviumShadePluginViewHost> =
        Collections.newSetFromMap(IdentityHashMap())
    private val gridStatesByView = IdentityHashMap<View, MutableState<ShadeGridState>>()
    private val editGridStatesByView = IdentityHashMap<View, MutableState<ShadeEditGridState>>()
    private val availableWidgetsStatesByView =
        IdentityHashMap<View, MutableState<AvailableWidgetsCardState>>()
    private val activeModalDialogs = IdentityHashMap<AviumShadePluginViewHost, Runnable>()

    @Volatile private var destroyed = false

    private data class AvailableWidgetsCardState(
        val columns: Int,
        val selectedSpec: String?,
        val actionListener: ShadeEditActionListener,
    )

    private val modalDialogOpener =
        AviumModalDialogOpener { anchorView, onDismissed, content ->
            showTrackedModalDialog(anchorView, onDismissed, content)
        }

    override fun getApiVersion(): Int = AviumShadePlugin.API_VERSION

    override fun onCreate(
        host: AviumShadeHostBridge,
        hostContext: Context,
        pluginContext: Context,
    ) {
        Log.i(TAG, "Creating AviumShadePlugin (hostApi=${host.hostApiVersion})")
        destroyed = false
        this.hostBridge = host
        this.hostContext = hostContext
        this.pluginContext = pluginContext
        this.notificationPolicyImpl = AviumNotificationPolicyImpl()
        this.notificationWaterfallImpl = AviumNotificationWaterfallControllerImpl(host)
    }

    override fun getNotificationPolicy(): ShadeNotificationPolicy = notificationPolicyImpl

    override fun getNotificationWaterfall(): ShadeNotificationWaterfall {
        val existing = notificationWaterfallImpl
        if (existing != null) return existing
        val host = requireHost()
        return AviumNotificationWaterfallControllerImpl(host).also {
            notificationWaterfallImpl = it
        }
    }

    override fun createNotificationEdgeFadeRenderEffect(
        statusBarTopPx: Float,
        headerBottomPx: Float,
        navBarBottomPx: Float,
        viewportHeightPx: Float,
        density: Float,
    ): RenderEffect? =
        AviumProgressiveEdgeFade.createRenderEffect(
            statusBarTopPx = statusBarTopPx,
            headerBottomPx = headerBottomPx,
            navBarBottomPx = navBarBottomPx,
            viewportHeightPx = viewportHeightPx,
            density = density,
        )

    override fun isCompactLandscapeControlCenter(
        screenWidthDp: Int,
        screenHeightDp: Int,
    ): Boolean = isAviumCompactPhoneLandscape(screenWidthDp, screenHeightDp)

    override fun computeQsPaginationConfig(
        containerHeightDp: Float,
        statusBarTopDp: Float,
        navBarBottomDp: Float,
        verticalPaddingDp: Float,
        tileHeightDp: Float,
        tileVerticalMarginDp: Float,
        screenWidthDp: Int,
        screenHeightDp: Int,
    ): ShadePaginationConfig {
        val isCompactLandscape = isAviumCompactPhoneLandscape(screenWidthDp, screenHeightDp)
        val editorialHeaderReserve = 84f + verticalPaddingDp
        val pagerAndBottomReserve = 64f + navBarBottomDp + verticalPaddingDp
        val rowPitch = (tileHeightDp + tileVerticalMarginDp).coerceAtLeast(1f)
        val availableGridHeightDp =
            (containerHeightDp - statusBarTopDp - editorialHeaderReserve - pagerAndBottomReserve)
                .coerceAtLeast(tileHeightDp * 2f + tileVerticalMarginDp)
        val maxRows =
            if (isCompactLandscape) {
                3
            } else {
                ((availableGridHeightDp + tileVerticalMarginDp) / rowPitch)
                    .toInt()
                    .coerceIn(3, 7)
            }
        return ShadePaginationConfig(maxRows, availableGridHeightDp, isCompactLandscape)
    }

    // ---- Modular layout store ----

    override fun isWidgetSpec(spec: String): Boolean = isAviumWidgetSpec(spec)

    override fun isActiveWidgetSpec(context: Context, spec: String): Boolean {
        val widgetId = aviumWidgetIdFromSpec(spec) ?: return false
        return widgetId !in AviumQsModularStore.currentState(context).disabledWidgets
    }

    override fun removeWidget(context: Context, spec: String) {
        aviumWidgetIdFromSpec(spec)?.let { removeAviumWidgetFromStore(context, it) }
    }

    override fun removeRegularTile(context: Context, spec: String) {
        removeRegularTileFromStore(context, spec)
    }

    override fun resetModularLayout(context: Context) {
        AviumQsModularStore.reset(context)
    }

    override fun undoModularStore(context: Context) {
        AviumQsModularStore.undo(context)
    }

    override fun addModularStoreListener(listener: ShadeModularStoreListener) {
        AviumQsModularStore.addListener(listener)
    }

    override fun removeModularStoreListener(listener: ShadeModularStoreListener) {
        AviumQsModularStore.removeListener(listener)
    }

    // ---- View-Slot UI Factories ----

    override fun createModular2DGridView(
        hostContext: Context,
        initialState: ShadeGridState,
    ): View {
        val stateHolder = mutableStateOf(initialState)
        val view =
            createTrackedPluginView(hostContext, matchParentWidth = true) {
                AviumModular2DQsGrid(
                    state = stateHolder.value,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        synchronized(lock) { gridStatesByView[view] = stateHolder }
        return view
    }

    override fun updateModular2DGridView(view: View, state: ShadeGridState) {
        val stateHolder = synchronized(lock) { gridStatesByView[view] }
        stateHolder?.value = state
    }

    override fun createModularEditGridView(
        hostContext: Context,
        initialState: ShadeEditGridState,
    ): View {
        val stateHolder = mutableStateOf(initialState)
        val view =
            createTrackedPluginView(hostContext, matchParentWidth = true) {
                ModularPagedCurrentTilesGrid(state = stateHolder.value)
            }
        synchronized(lock) { editGridStatesByView[view] = stateHolder }
        return view
    }

    override fun updateModularEditGridView(view: View, state: ShadeEditGridState) {
        val stateHolder = synchronized(lock) { editGridStatesByView[view] }
        stateHolder?.value = state
    }

    override fun createAvailableModularWidgetsCardView(
        hostContext: Context,
        columns: Int,
        selectedSpec: String?,
        actionListener: ShadeEditActionListener,
    ): View {
        val stateHolder =
            mutableStateOf(AvailableWidgetsCardState(columns, selectedSpec, actionListener))
        val view =
            createTrackedPluginView(hostContext, matchParentWidth = true) {
                val cur = stateHolder.value
                AviumNativeAvailableWidgetsCard(
                    columns = cur.columns,
                    selectedSpec = cur.selectedSpec,
                    actionListener = cur.actionListener,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        synchronized(lock) { availableWidgetsStatesByView[view] = stateHolder }
        return view
    }

    override fun updateAvailableModularWidgetsCardView(
        view: View,
        columns: Int,
        selectedSpec: String?,
        actionListener: ShadeEditActionListener,
    ) {
        val stateHolder = synchronized(lock) { availableWidgetsStatesByView[view] }
        stateHolder?.value = AvailableWidgetsCardState(columns, selectedSpec, actionListener)
    }

    override fun createQuickSettingsHeaderView(
        hostContext: Context,
        actionsSlot: View?,
        statusRowSlot: View?,
        carrierSlot: View?,
        statusIconsSlot: View?,
    ): View =
        createTrackedPluginView(hostContext, matchParentWidth = true) {
            AviumQuickSettingsHeader(
                actionsSlot = actionsSlot,
                statusRowSlot = statusRowSlot,
                carrierSlot = carrierSlot,
                statusIconsSlot = statusIconsSlot,
                modifier = Modifier.fillMaxWidth(),
            )
        }

    override fun createNotificationShadeHeaderView(
        hostContext: Context,
        carrierSlot: View?,
        statusIconsSlot: View?,
        onClockClicked: Runnable,
    ): View =
        createTrackedPluginView(hostContext, matchParentWidth = true) {
            AviumNotificationShadeHeader(
                carrierSlot = carrierSlot,
                statusIconsSlot = statusIconsSlot,
                onClockClicked = { onClockClicked.run() },
                modifier = Modifier.fillMaxWidth(),
            )
        }

    override fun createNotificationClearAllButtonView(
        hostContext: Context,
        onClearAll: Consumer<Boolean>,
    ): View =
        createTrackedPluginView(hostContext, matchParentWidth = false) {
            AviumNotificationShadeClearAllButton(
                onClearAll = { hideSilent -> onClearAll.accept(hideSilent) },
            )
        }

    override fun createShadeSettingsButtonView(
        hostContext: Context,
        onClicked: Consumer<View>,
    ): View =
        createTrackedPluginView(hostContext, matchParentWidth = false) {
            AviumShadeSettingsButton(
                onClicked = { anchor -> onClicked.accept(anchor) },
            )
        }

    override fun destroyPluginView(view: View) {
        val hostView = view as? AviumShadePluginViewHost
        synchronized(lock) {
            gridStatesByView.remove(view)
            editGridStatesByView.remove(view)
            availableWidgetsStatesByView.remove(view)
            if (hostView != null) {
                activeViews.remove(hostView)
                activeModalDialogs.remove(hostView)
            }
        }
        runCatching { hostView?.destroy() }
    }

    override fun onDestroy() {
        if (destroyed) return
        destroyed = true
        Log.i(TAG, "Destroying AviumShadePlugin")

        val dialogsToDismiss: List<Pair<AviumShadePluginViewHost, Runnable>>
        val viewsToDestroy: List<AviumShadePluginViewHost>
        synchronized(lock) {
            dialogsToDismiss = activeModalDialogs.entries.map { it.key to it.value }
            activeModalDialogs.clear()
            viewsToDestroy = activeViews.toList()
            activeViews.clear()
            gridStatesByView.clear()
            editGridStatesByView.clear()
            availableWidgetsStatesByView.clear()
        }

        for ((dialogView, dismissRunnable) in dialogsToDismiss) {
            runCatching { dismissRunnable.run() }
            runCatching { dialogView.destroy() }
        }
        for (view in viewsToDestroy) {
            runCatching { view.destroy() }
        }

        runCatching { notificationWaterfallImpl?.destroy() }
        notificationWaterfallImpl = null

        runCatching { AviumQsModularStore.clearListenersAndUnregister() }

        hostBridge = null
        hostContext = null
        pluginContext = null
    }

    private fun showTrackedModalDialog(
        anchorView: View?,
        onDismissed: () -> Unit,
        content: @Composable (dismiss: () -> Unit) -> Unit,
    ): Runnable? {
        if (destroyed) return null
        val host = hostBridge ?: return null
        val hCtx = anchorView?.context ?: hostContext ?: return null
        val pCtx = pluginContext ?: hCtx

        var dismissAction: Runnable? = null
        lateinit var dialogHost: AviumShadePluginViewHost
        dialogHost =
            AviumShadePluginViewHost(
                host = host,
                hostContext = hCtx,
                basePluginContext = pCtx,
                modalDialogOpener = modalDialogOpener,
                matchParentWidth = true,
            ) {
                content { dismissAction?.run() }
            }

        val cleanupAndNotify = Runnable {
            synchronized(lock) {
                activeModalDialogs.remove(dialogHost)
                activeViews.remove(dialogHost)
            }
            runCatching { dialogHost.destroy() }
            runCatching { onDismissed() }
        }

        synchronized(lock) { activeViews.add(dialogHost) }
        val hostDismiss =
            runCatching {
                host.showShadeModalDialog(anchorView, dialogHost, cleanupAndNotify)
            }.getOrNull()

        if (hostDismiss == null) {
            cleanupAndNotify.run()
            return null
        }

        dismissAction = hostDismiss
        synchronized(lock) {
            if (destroyed) {
                activeViews.remove(dialogHost)
            } else {
                activeModalDialogs[dialogHost] = hostDismiss
            }
        }
        if (destroyed) {
            runCatching { hostDismiss.run() }
            runCatching { dialogHost.destroy() }
            return null
        }
        return hostDismiss
    }

    private fun createTrackedPluginView(
        viewHostContext: Context,
        matchParentWidth: Boolean,
        content: @Composable () -> Unit,
    ): AviumShadePluginViewHost {
        val host = requireHost()
        val pCtx = pluginContext ?: viewHostContext
        val view =
            AviumShadePluginViewHost(
                host = host,
                hostContext = viewHostContext,
                basePluginContext = pCtx,
                modalDialogOpener = modalDialogOpener,
                matchParentWidth = matchParentWidth,
                content = content,
            )
        synchronized(lock) {
            if (!destroyed) {
                activeViews.add(view)
            }
        }
        return view
    }

    private fun requireHost(): AviumShadeHostBridge =
        checkNotNull(hostBridge) { "AviumShadePlugin.onCreate() has not been called" }

    companion object {
        private const val TAG = "AviumShadePlugin"
    }
}
