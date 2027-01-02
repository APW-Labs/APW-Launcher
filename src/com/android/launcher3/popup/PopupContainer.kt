/*
 * Copyright (C) 2025 The Android Open Source Project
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

package com.android.launcher3.popup

import android.animation.AnimatorSet
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.Trace
import androidx.core.graphics.Insets
import android.transition.Fade
import android.transition.TransitionManager
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.annotation.CallSuper
import androidx.annotation.VisibleForTesting
import androidx.compose.ui.platform.ComposeView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.android.launcher3.AbstractFloatingView
import com.android.launcher3.DragSource
import com.android.launcher3.DropTarget.DragObject
import com.android.launcher3.Flags
import com.android.launcher3.LauncherPrefs
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_CUSTOM_VIEW
import com.android.launcher3.R
import com.android.launcher3.Utilities
import com.android.launcher3.dragndrop.DragController
import com.android.launcher3.dragndrop.DragOptions
import com.android.launcher3.folder.Folder
import com.android.launcher3.logging.StatsLogManager.LauncherEvent
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.IGNORE
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.model.data.ItemInfoWithIcon
import com.android.launcher3.model.data.WorkspaceItemInfo
import com.android.launcher3.popup.ui.ComposePopup
import com.android.launcher3.popup.ui.DeepShortcutClickEvent
import com.android.launcher3.popup.ui.PopupItem
import com.android.launcher3.popup.ui.PopupViewModel
import com.android.launcher3.popup.ui.SystemShortcutClickEvent
import com.android.launcher3.shortcuts.DeepShortcutView
import com.android.launcher3.util.ShortcutUtil
import com.android.launcher3.util.TouchUtil.isMouseRightClickDownOrMove
import com.android.launcher3.views.ActivityContext
import com.android.launcher3.views.BaseDragLayer

/**
 * Base popup container for shortcuts associated with the item {@code originalView}
 *
 * @param <T> The activity on which the popup shows </T>
 * @param context The context in which the popup is created.
 * @param originalView The view from which this popup was opened.
 */
open class PopupContainer<T : ActivityContext>(
    context: Context?,
    val originalView: View,
    val itemInfo: ItemInfo,
    var updateIconUi: Boolean,
) : ArrowPopup<T>(context), DragSource, DragController.DragSessionListener, Popup {
    var deepShortcutDragHandler: DeepShortcutDragHandler? = null

    @VisibleForTesting
    var systemShortcutsCount = 0
        private set

    /** Here we hold the system shortcuts that we show for the Popup. */
    // TODO b/441320297
    var systemShortcutContainer: ViewGroup? = null

    /** If the distance the user drags surpasses this number, then we should start drag. */
    val startDragThreshold =
        originalView.context.resources.getDimensionPixelSize(
            R.dimen.deep_shortcuts_start_drag_threshold
        )

    private val iconViewController: IconViewController? = originalView as? IconViewController

    val viewModel = PopupViewModel()

    private val animationProxyView by lazy { View(context).apply { visibility = INVISIBLE } }

    private var fixedDragLayerPos: Rect? = null
    private var suppressArrow = false

    override fun shouldAddArrow(): Boolean = if (suppressArrow) false else super.shouldAddArrow()

    /** Handles a deep shortcut click event. */
    private fun onDeepShortcutClick(item: WorkspaceItemInfo, iconBounds: Rect) {
        if (animationProxyView.parent == null) {
            popupContainer.addView(animationProxyView)
        }

        val dlPos = IntArray(2).also { popupContainer.getLocationInWindow(it) }
        animationProxyView.apply {
            tag = item
            layoutParams =
                (layoutParams as? BaseDragLayer.LayoutParams ?: BaseDragLayer.LayoutParams(0, 0))
                    .apply {
                        width = iconBounds.width()
                        height = iconBounds.height()
                        x = iconBounds.left - dlPos[0]
                        y = iconBounds.top - dlPos[1]
                        customPosition = true
                        ignoreInsets = true
                    }
        }
        mActivityContext.itemOnClickListener.onClick(animationProxyView)
    }

    private fun canAddShortcut(): Boolean {
        val isPinnable =
            (originalView.tag as? ItemInfoWithIcon)?.let {
                (it.runtimeStatusFlags and ItemInfoWithIcon.FLAG_NOT_PINNABLE) == 0
            } == true
        return mActivityContext.canAddWorkspaceShortcut() && isPinnable
    }

    fun showForSystemShortcuts(
        systemShortcuts: List<PopupData>,
        activityContext: ActivityContext,
        itemView: View,
        groupedCards: Boolean = false
    ) {
        if (Flags.expandableLongPressMenu()) {
            showPopupData(systemShortcuts)
        } else if (!groupedCards) {
            // Anchored menu for widgets, QSB, accessibility actions and extra home items.
            systemShortcutsCount = systemShortcuts.size
            systemShortcutContainer = inflateAndAdd(R.layout.system_shortcut_rows_container, this)
            systemShortcuts.forEach { systemShortcut ->
                val view: DeepShortcutView =
                    inflateAndAdd(R.layout.system_shortcut, systemShortcutContainer)
                view.iconView.setBackgroundResource(systemShortcut.iconResId)
                view.bubbleText.text = systemShortcut.label.getText(context)
                view.tag = systemShortcut

                view.setOnClickListener {
                    if (systemShortcut.eventId != IGNORE) {
                        activityContext.statsLogManager
                            .logger()
                            .withItemInfo(itemInfo)
                            .log(systemShortcut.eventId)
                    }
                    systemShortcut.popupAction.invoke(activityContext, itemInfo, itemView)
                }
            }
            show()
        } else {
            systemShortcutsCount = systemShortcuts.size
            val container = inflateAndAdd<ViewGroup>(R.layout.system_shortcut_rows_container, this)
            systemShortcutContainer = container

            // Exact Pixel / Android 17 QPR2 M3 Expressive grouped menu:
            // - Wide floating cards spanning screen width minus 32dp (max 380dp)
            // - Transparent outer container so the live wallpaper shows in the 4dp gaps
            // - Pure OLED black cards in dark mode / pure white cards in light mode
            // - First card unites the real recent wallpaper carousel + "Wallpaper and style"
            val density = context.resources.displayMetrics.density
            val cardWidthPx = resources.getDimensionPixelSize(R.dimen.bg_popup_item_width)
            val outerRadius = 22f * density
            val innerRadius = 6f * density
            val itemGapPx = (2f * density).toInt()
            val rowHeightPx = (52f * density).toInt()

            val isNightMode =
                (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                        Configuration.UI_MODE_NIGHT_YES
            val cardColor = if (isNightMode) Color.BLACK else Color.WHITE
            val textColor = if (isNightMode) Color.WHITE else Color.rgb(28, 27, 31)
            val rippleColor =
                if (isNightMode) Color.argb(46, 255, 255, 255) else Color.argb(28, 0, 0, 0)

            // Transparent container: NO dark outer box behind the cards!
            container.background = null
            container.tag = null
            container.setPadding(0, 0, 0, 0)
            container.clipToPadding = false
            container.clipChildren = false
            container.elevation = 0f
            suppressArrow = true
            mArrow.visibility = GONE

            val wallpaperShortcut =
                systemShortcuts.firstOrNull { it.iconResId == R.drawable.ic_palette }

            systemShortcuts.forEachIndexed { index, systemShortcut ->
                val isFirst = index == 0
                val isLast = index == systemShortcuts.lastIndex
                val topR = if (isFirst) outerRadius else innerRadius
                val botR = if (isLast) outerRadius else innerRadius
                val radii = floatArrayOf(topR, topR, topR, topR, botR, botR, botR, botR)

                if (isFirst && wallpaperShortcut != null && systemShortcut === wallpaperShortcut) {
                    // Card 1: unified container holding optional REAL recent wallpaper thumbnails
                    // directly above the "Wallpaper and style" row (zero gap inside Card 1).
                    val headerCard =
                        LinearLayout(context).apply {
                            orientation = LinearLayout.VERTICAL
                            layoutParams =
                                LinearLayout.LayoutParams(
                                    cardWidthPx,
                                    ViewGroup.LayoutParams.WRAP_CONTENT,
                                )
                                    .apply { bottomMargin = if (isLast) 0 else itemGapPx }
                            background =
                                GradientDrawable().apply {
                                    shape = GradientDrawable.RECTANGLE
                                    cornerRadii = radii
                                    setColor(cardColor)
                                }
                            elevation = 8f * density
                        }

                    val thumbnailSlot =
                        FrameLayout(context).apply {
                            layoutParams =
                                LinearLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.WRAP_CONTENT,
                                )
                            visibility = GONE
                        }
                    headerCard.addView(thumbnailSlot)

                    val rowView =
                        inflateShortcutRow(
                            systemShortcut = systemShortcut,
                            activityContext = activityContext,
                            itemView = itemView,
                            parent = headerCard,
                            widthPx = ViewGroup.LayoutParams.MATCH_PARENT,
                            heightPx = rowHeightPx,
                            topR = 0f,
                            botR = botR,
                            cardColor = Color.TRANSPARENT,
                            rippleColor = rippleColor,
                            textColor = textColor,
                            bottomMarginPx = 0,
                            elevationPx = 0f,
                        )
                    headerCard.addView(rowView)
                    container.addView(headerCard)

                    // Populate ONLY with real recent wallpaper bitmaps (never fake color boxes).
                    RecentWallpapersLoader.loadAsync(context) { items ->
                        if (!isAttachedToWindow || items.isEmpty()) return@loadAsync
                        if (!hasRoomForWallpaperStrip()) return@loadAsync
                        val strip =
                            buildRealWallpaperStrip(
                                items = items,
                                wallpaperShortcut = wallpaperShortcut,
                                activityContext = activityContext,
                                itemView = itemView,
                                density = density,
                                isNightMode = isNightMode,
                            )
                        thumbnailSlot.removeAllViews()
                        thumbnailSlot.addView(strip)
                        TransitionManager.beginDelayedTransition(headerCard, Fade())
                        thumbnailSlot.visibility = VISIBLE
                        // Re-center popup after height grows.
                        post {
                            centerHorizontallyInDragLayer()
                            keepAboveBottomInset()
                        }
                    }
                } else {
                    val view =
                        inflateShortcutRow(
                            systemShortcut = systemShortcut,
                            activityContext = activityContext,
                            itemView = itemView,
                            parent = container,
                            widthPx = cardWidthPx,
                            heightPx = rowHeightPx,
                            topR = topR,
                            botR = botR,
                            cardColor = cardColor,
                            rippleColor = rippleColor,
                            textColor = textColor,
                            bottomMarginPx = if (isLast) 0 else itemGapPx,
                            elevationPx = 8f * density,
                        )
                    container.addView(view)
                }
            }
            show()
            post {
                centerHorizontallyInDragLayer()
                keepAboveBottomInset()
            }
        }
    }

    private fun hasRoomForWallpaperStrip(): Boolean {
        val dl = parent as? View ?: return false
        val stripHeight = (WALLPAPER_STRIP_HEIGHT_DP * resources.displayMetrics.density).toInt()
        val insets = systemBarInsets()

        return height + stripHeight <= dl.height - insets.top - insets.bottom
    }

    private fun keepAboveBottomInset() {
        val dl = parent as? View ?: return
        val insets = systemBarInsets()
        val maxY = (dl.height - insets.bottom - height).toFloat()
        y = y.coerceAtMost(maxY).coerceAtLeast(insets.top.toFloat())
    }

    private fun systemBarInsets(): Insets =
        ViewCompat.getRootWindowInsets(this)?.getInsets(WindowInsetsCompat.Type.systemBars())
            ?: Insets.NONE

    private fun inflateShortcutRow(
        systemShortcut: PopupData,
        activityContext: ActivityContext,
        itemView: View,
        parent: ViewGroup,
        widthPx: Int,
        heightPx: Int,
        topR: Float,
        botR: Float,
        cardColor: Int,
        rippleColor: Int,
        textColor: Int,
        bottomMarginPx: Int,
        elevationPx: Float,
    ): DeepShortcutView {
        val view =
            mInflater.inflate(R.layout.system_shortcut, parent, false) as DeepShortcutView
        val radii = floatArrayOf(topR, topR, topR, topR, botR, botR, botR, botR)
        val cardBg =
            GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadii = radii
                setColor(cardColor)
            }
        val mask =
            GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadii = radii
                setColor(Color.WHITE)
            }
        view.background = RippleDrawable(ColorStateList.valueOf(rippleColor), cardBg, mask)
        view.elevation = elevationPx
        view.minimumHeight = heightPx
        view.layoutParams =
            LinearLayout.LayoutParams(widthPx, heightPx).apply { bottomMargin = bottomMarginPx }

        val iconResId =
            when (systemShortcut.iconResId) {
                R.drawable.ic_palette -> R.drawable.ic_popup_palette_outlined
                R.drawable.ic_widget -> R.drawable.ic_popup_widgets_outlined
                R.drawable.ic_apps -> R.drawable.ic_popup_apps_outlined
                R.drawable.ic_setting -> R.drawable.ic_popup_settings_outlined
                else -> systemShortcut.iconResId
            }
        view.iconView.setBackgroundResource(iconResId)
        view.iconView.backgroundTintList = ColorStateList.valueOf(textColor)
        view.bubbleText.text = systemShortcut.label.getText(context)
        view.bubbleText.setTextColor(textColor)
        view.bubbleText.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        view.bubbleText.textSize = 15f
        view.bubbleText.letterSpacing = 0.01f
        view.bubbleText.background = null

        view.tag = systemShortcut
        view.setOnClickListener {
            if (systemShortcut.eventId != IGNORE) {
                activityContext.statsLogManager
                    .logger()
                    .withItemInfo(itemInfo)
                    .log(systemShortcut.eventId)
            }
            systemShortcut.popupAction.invoke(activityContext, itemInfo, itemView)
        }
        return view
    }

    private fun buildRealWallpaperStrip(
        items: List<RecentWallpapersLoader.RecentWallpaperItem>,
        wallpaperShortcut: PopupData,
        activityContext: ActivityContext,
        itemView: View,
        density: Float,
        isNightMode: Boolean,
    ): View {
        val pad = (12f * density).toInt()
        val tileGap = (8f * density).toInt()
        val rowHeight = (132f * density).toInt()
        val badgeSize = (32f * density).toInt()

        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(pad, pad, pad, (4f * density).toInt())
            layoutParams =
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    rowHeight + pad + (4f * density).toInt(),
                )

            items.take(4).forEachIndexed { idx, item ->
                val isActive = item.isActive
                val cornerRadius = if (isActive) 16f * density else 12f * density
                val tile =
                    FrameLayout(context).apply {
                        val weight = if (isActive) 1.85f else 1f
                        layoutParams =
                            LinearLayout.LayoutParams(
                                0,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                weight,
                            )
                                .apply { if (idx < items.lastIndex && idx < 3) marginEnd = tileGap }
                        outlineProvider =
                            object : ViewOutlineProvider() {
                                override fun getOutline(v: View, outline: Outline) {
                                    outline.setRoundRect(0, 0, v.width, v.height, cornerRadius)
                                }
                            }
                        clipToOutline = true
                        contentDescription =
                            context.getString(R.string.styles_wallpaper_button_text) +
                                    " ${idx + 1}"
                        isSelected = isActive
                        setOnClickListener {
                            val applied =
                                !isActive &&
                                        RecentWallpapersLoader.tryApplyRecentWallpaper(
                                            context,
                                            item
                                        )
                            if (applied) {
                                close(true)
                            } else {
                                wallpaperShortcut.popupAction.invoke(
                                    activityContext,
                                    itemInfo,
                                    itemView,
                                )
                            }
                        }
                    }

                val imageView =
                    ImageView(context).apply {
                        layoutParams =
                            FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            )
                        scaleType = ImageView.ScaleType.CENTER_CROP
                        setImageBitmap(item.bitmap)
                    }
                tile.addView(imageView)

                if (isActive) {
                    val badge =
                        ImageView(context).apply {
                            setImageResource(R.drawable.ic_qsb_check)
                            imageTintList =
                                ColorStateList.valueOf(
                                    if (isNightMode) Color.rgb(28, 27, 31) else Color.WHITE
                                )
                            val iconPad = (7f * density).toInt()
                            setPadding(iconPad, iconPad, iconPad, iconPad)
                            background =
                                GradientDrawable().apply {
                                    shape = GradientDrawable.OVAL
                                    setColor(
                                        if (isNightMode) Color.argb(220, 232, 234, 246)
                                        else Color.argb(220, 28, 27, 31)
                                    )
                                }
                            layoutParams =
                                FrameLayout.LayoutParams(badgeSize, badgeSize, Gravity.CENTER)
                        }
                    tile.addView(badge)
                }
                addView(tile)
            }
        }
    }

    private fun centerHorizontallyInDragLayer() {
        val parent = parent as? ViewGroup ?: return
        if (width <= 0 || parent.width <= 0) return
        val targetX = ((parent.width - width) / 2f).coerceAtLeast(0f)
        x = targetX
    }

    fun showPopupData(systemShortcuts: List<PopupData>, deepShortcutCount: Int = 0) {
        showComposePopup(systemShortcuts.map { it.toPopupItem() }, deepShortcutCount)
    }

    open fun showComposePopup(systemShortcuts: List<PopupItem>, deepShortcutCount: Int = 0) {
        systemShortcutsCount = systemShortcuts.size
        mElevation = context.resources.getDimension(R.dimen.deep_shortcuts_elevation)
        elevation = mElevation
        mIsOpen = true
        popupContainer.addView(this)
        visibility = GONE
        val lp = layoutParams
        lp.width = LayoutParams.WRAP_CONTENT
        lp.height = LayoutParams.WRAP_CONTENT
        layoutParams = lp

        val availableHeightDp =
            Utilities.dpiFromPx(
                mActivityContext.deviceProfile.deviceProperties.availableHeightPx.toFloat(),
                context.resources.displayMetrics.densityDpi,
            )
        viewModel.init(
            systemShortcuts,
            deepShortcutCount,
            availableHeightDp,
            LauncherPrefs.get(context),
        )

        val blurBackgroundHelper = mActivityContext.activityComponent.getBlurBackgroundHelper()
        blurBackgroundHelper.prepareToOpenContextualMenu()

        val composePopup =
            ComposeView(context).apply {
                // Ignore the ComposeView wrapper container itself so that TalkBack focus
                // bypasses the container and lands directly on the first actionable item
                // inside the Compose layout semantics tree.
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO

                setContent {
                    ComposePopup(
                        viewModel = viewModel,
                        onClickListener = { clickedItem ->
                            when (clickedItem) {
                                is SystemShortcutClickEvent -> {
                                    clickedItem.item.popupAction()
                                }

                                is DeepShortcutClickEvent -> {
                                    (clickedItem.item as? WorkspaceItemInfo)?.let {
                                        onDeepShortcutClick(it, clickedItem.iconBounds)
                                    }
                                }
                            }
                            close(true)
                        },
                        onAddIconClick =
                            if (canAddShortcut())
                                { clickedItem ->
                                    mActivityContext.addToWorkspace(clickedItem) {
                                        mActivityContext.statsLogManager
                                            .logger()
                                            .withItemInfo(clickedItem)
                                            .log(LauncherEvent.LAUNCHER_TAP_TO_ADD_DEEP_SHORTCUT)
                                    }
                                    // If we have an open folder, don't animate the popup closing.
                                    val folder = getOpenView<Folder>(mActivityContext, TYPE_FOLDER)
                                    close(folder == null)
                                    folder?.close(true)
                                }
                            else null,
                        onDeepShortcutLongPress = { itemInfoWithIcon, event ->
                            deepShortcutDragHandler?.onDeepShortcutLongPress(
                                itemInfoWithIcon,
                                event,
                            )
                        },
                        onMaxHeightMeasured = { maxHeightPx -> positionAndShow(maxHeightPx) },
                        // TODO(b/501271377): explore using CompositionLocal instead of passing
                        //  blurBackgroundHelper along.
                        blurBackgroundHelper = blurBackgroundHelper,
                    )
                }
            }

        addView(composePopup)
    }

    @CallSuper
    override fun handleClose(animate: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Trace.beginAsyncSection("dismissPopupMenu", hashCode())
        }
        super.handleClose(animate)
    }

    @CallSuper
    override fun closeComplete() {
        super.closeComplete()
        popupContainer.removeView(animationProxyView)
        mActivityContext?.dragController?.removeDragSessionListener(this)
        val openPopup = getOpen(mActivityContext)
        if (openPopup == null || openPopup.originalView !== iconViewController) {
            iconViewController?.getFloatingViewTextAlpha()?.value = 1f
            iconViewController?.setForceHideDot(false)
        }
        logEvent(mActivityContext.statsLogManager, itemInfo.itemType, PopupEvent.CLOSE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Trace.endAsyncSection("dismissPopupMenu", hashCode())
        }
    }

    @CallSuper
    override fun onCreateCloseAnimation(anim: AnimatorSet) {
        // Animate original icon's text back in.
        anim.play(iconViewController?.getFloatingViewTextAlpha()?.animateToValue(1f))
        iconViewController?.setForceHideDot(false)
    }

    override fun getAccessibilityInitialFocusView(): View {
        return systemShortcutContainer?.let { findFirstClickable(it) }
            ?: super.getAccessibilityInitialFocusView()
    }

    private fun findFirstClickable(view: View): View? {
        if (view.visibility != VISIBLE) return null
        if (view.isClickable) return view

        val group = view as? ViewGroup ?: return null

        for (i in 0 until group.childCount) {
            findFirstClickable(group.getChildAt(i))?.let {
                return it
            }
        }
        return null
    }

    @CallSuper
    override fun onControllerInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (ev.action == MotionEvent.ACTION_DOWN) {
            val dl = popupContainer
            if (!dl.isEventOverView(this, ev)) {
                // TODO: add WW log if want to log if tap closed deep shortcut container.
                close(true)

                // We let touches on the original view go through so that users can launch
                // the item with one tap.
                return !dl.isEventOverView(originalView, ev)
            } else if (isMouseRightClickDownOrMove(ev)) {
                close(true)
                return true
            }
        }
        return false
    }

    @CallSuper
    override fun getTargetObjectLocation(outPos: Rect) {
        fixedDragLayerPos?.let {
            outPos.set(it)
            return
        }
        popupContainer.getDescendantRectRelativeToSelf(originalView, outPos)
        outPos.top += originalView.paddingTop
        outPos.left += originalView.paddingLeft
        outPos.right -= originalView.paddingRight
        val iconHeight = iconViewController?.getIconHeight()
        outPos.bottom =
            outPos.top +
                    if (iconHeight != null && iconHeight > 0) iconHeight else originalView.height
    }

    override fun isOfType(type: Int): Boolean {
        return (type and AbstractFloatingView.TYPE_ACTION_POPUP) != 0
    }

    @CallSuper
    override fun onDragSessionStart(dragObject: DragObject, options: DragOptions) {
        // Either the original item or one of the shortcuts was dragged.
        // Hide the container, but don't remove it yet because that interferes with touch events.
        mDeferContainerRemoval = true
        handleClose(/* animate */ true)
    }

    override fun onDropCompleted(target: View?, d: DragObject, success: Boolean) {}

    @CallSuper
    override fun onDragSessionEnd() {
        if (!isOpen) {
            if (mOpenCloseAnimator != null) {
                // Close animation is running.
                mDeferContainerRemoval = false
            } else {
                // Close animation is not running.
                if (mDeferContainerRemoval) {
                    closeComplete()
                }
            }
        }
    }

    /**
     * Determines when the deferred drag should be started.
     *
     * Current behavior:
     * - Start the drag if the touch passes a certain distance from the original touch down.
     */
    override fun createPreDragCondition(): DragOptions.PreDragCondition {
        return object : DragOptions.PreDragCondition {
            override fun shouldStartDrag(distanceDragged: Double): Boolean {
                return distanceDragged > startDragThreshold
            }

            override fun onPreDragStart(dragObject: DragObject, options: DragOptions) {
                if (iconViewController == null || !updateIconUi || options.hasStartDragOffset())
                    return
                iconViewController.setForceHideDot(true)
                if (mIsAboveIcon) {
                    // Hide only the icon, keep the text visible.
                    iconViewController.setIconVisible(false)
                    originalView.visibility = VISIBLE
                } else {
                    // Hide both the icon and text.
                    originalView.visibility = INVISIBLE
                }
            }

            override fun onPreDragEnd(dragObject: DragObject, dragStarted: Boolean) {
                if (iconViewController == null || !updateIconUi) return
                iconViewController.setIconVisible(true)
                if (dragStarted) {
                    // Make sure we keep the original icon hidden while it is being dragged.
                    originalView.visibility = INVISIBLE
                } else {
                    if (!mIsAboveIcon) {
                        // Show the icon but keep the text hidden.
                        originalView.visibility = VISIBLE
                        iconViewController.getFloatingViewTextAlpha()?.value = 0f
                    }
                }
            }
        }
    }

    private fun PopupData.toPopupItem() =
        PopupItem(
            iconResId = iconResId,
            label = label,
            category = category,
            popupAction = {
                popupAction.invoke(mActivityContext, itemInfo, originalView)
                if (eventId != IGNORE) {
                    mActivityContext.statsLogManager.logger().withItemInfo(itemInfo).log(eventId)
                }
            },
        )

    companion object {
        private const val WALLPAPER_STRIP_HEIGHT_DP = 148

        /** Returns a PopupContainer which is already open or null */
        @JvmStatic
        fun getOpen(context: ActivityContext): PopupContainer<*>? =
            getOpenView(context, TYPE_ACTION_POPUP)

        /** Dismisses the popup if it is no longer valid */
        @JvmStatic
        fun dismissInvalidPopup(activity: ActivityContext) {
            val popup = getOpen(activity)
            val view = popup?.originalView ?: return
            if (!view.isAttachedToWindow || !ShortcutUtil.supportsShortcuts(popup.itemInfo)) {
                popup.handleClose(/* animate */ true)
            }
        }

        /**
         * Creates a new instance of [PopupContainer].
         *
         * @param context The context in which the popup will be created.
         * @param originalView The view that the popup is associated with.
         * @param updateIconUi Whether to update the icon UI during drag and drop.
         * @return A new instance of [PopupContainer].
         */
        fun <T : ActivityContext> create(
            context: Context,
            originalView: View,
            itemInfo: ItemInfo,
            updateIconUi: Boolean = true,
        ): PopupContainer<T> {
            val container = PopupContainer<T>(context, originalView, itemInfo, updateIconUi)
            container.id = R.id.popup_container
            container.clipChildren = false
            container.clipToPadding = false
            container.orientation = VERTICAL
            container.layoutParams =
                LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
            return container
        }

        /**
         * Shows a menu for the [view] with the provided [items]
         *
         * @param popupPos Position of the event relative to dragLayer, where the popup should be
         *   anchored
         */
        @JvmOverloads
        fun showForMenuItems(
            activity: ActivityContext,
            view: View,
            items: List<PopupData>,
            popupPos: Rect? = null,
            groupedCards: Boolean = false
        ): PopupContainer<ActivityContext>? {
            if (items.isEmpty()) return null
            return create<ActivityContext>(
                activity.asContext(),
                view,
                view.tag as? ItemInfo ?: ItemInfo().apply { itemType = ITEM_TYPE_CUSTOM_VIEW },
            )
                .apply {
                    fixedDragLayerPos = popupPos
                    showForSystemShortcuts(items, activity, view, groupedCards)
                }
        }
    }
}
