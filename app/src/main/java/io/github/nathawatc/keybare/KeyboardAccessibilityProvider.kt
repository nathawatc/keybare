package io.github.nathawatc.keybare

import android.content.Context
import android.graphics.Rect
import android.icu.lang.UCharacter
import android.os.Build
import android.os.Bundle
import android.view.MotionEvent
import android.view.ViewParent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import android.view.accessibility.AccessibilityNodeProvider

/**
 * Platform [AccessibilityNodeProvider] exposing individual enabled primary keys and
 * active secondary-panel items as epoch-tagged virtual descendants without AndroidX.
 */
class KeyboardAccessibilityProvider(
    private val view: KeyboardView,
) : AccessibilityNodeProvider() {
    private val accessibilityManager =
        view.context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager

    private val localRect = Rect()
    private val windowRect = Rect()
    private val screenRect = Rect()
    private val winPos = IntArray(2)
    private val screenPos = IntArray(2)

    private var accessibilityFocusedId: Int = INVALID_ID
    private var hoveredVirtualId: Int = INVALID_ID

    override fun createAccessibilityNodeInfo(virtualViewId: Int): AccessibilityNodeInfo? {
        val geom = view.currentGeometry
        val spec = view.currentLayoutSpec
        val epoch = view.currentLayoutEpoch

        view.getLocationInWindow(winPos)
        view.getLocationOnScreen(screenPos)

        if (virtualViewId == HOST_VIEW_ID) {
            val host = AccessibilityNodeInfo(view)
            host.packageName = view.context.packageName
            host.className = KeyboardView::class.java.name
            host.setSource(view)
            host.isEnabled = true
            localRect.set(0, 0, view.width, view.height)
            applyBounds(host, localRect)
            if (geom.isUsable) {
                for (i in 0 until spec.keyCount) {
                    host.addChild(view, encodePrimaryId(epoch, i))
                }
                val openKey = view.openPanelKeyIndex
                if (openKey >= 0) {
                    for (j in 0 until view.openPanelItemCount) {
                        host.addChild(view, encodeSecondaryId(epoch, openKey, j))
                    }
                }
            }
            return host
        }

        if (virtualViewId < 0 || !geom.isUsable || decodeEpoch(virtualViewId) != (epoch and EPOCH_MASK)) {
            return null
        }

        return if (isSecondaryId(virtualViewId)) {
            createSecondaryNode(virtualViewId, spec)
        } else {
            createPrimaryNode(virtualViewId, spec, geom)
        }
    }

    override fun performAction(virtualViewId: Int, action: Int, arguments: Bundle?): Boolean {
        if (virtualViewId == HOST_VIEW_ID) {
            return when (action) {
                AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS -> {
                    if (accessibilityFocusedId == HOST_VIEW_ID) return false
                    accessibilityFocusedId = HOST_VIEW_ID
                    view.invalidate()
                    sendVirtualEvent(
                        HOST_VIEW_ID,
                        AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED
                    )
                    true
                }

                AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS -> {
                    if (accessibilityFocusedId != HOST_VIEW_ID) return false
                    accessibilityFocusedId = INVALID_ID
                    view.invalidate()
                    sendVirtualEvent(
                        HOST_VIEW_ID,
                        AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED
                    )
                    true
                }

                else -> false
            }
        }

        val epoch = view.currentLayoutEpoch
        val geom = view.currentGeometry
        if (virtualViewId < 0 || !geom.isUsable || decodeEpoch(virtualViewId) != (epoch and EPOCH_MASK)) {
            return false
        }

        return if (isSecondaryId(virtualViewId)) {
            performSecondaryAction(virtualViewId, action, epoch)
        } else {
            performPrimaryAction(virtualViewId, action, epoch)
        }
    }

    fun handleHoverEvent(event: MotionEvent): Boolean {
        if (accessibilityManager?.isTouchExplorationEnabled != true) {
            return false
        }
        val hitVirtualId = hitTestVirtualId(event.x, event.y)
        when (event.actionMasked) {
            MotionEvent.ACTION_HOVER_ENTER,
            MotionEvent.ACTION_HOVER_MOVE,
                -> {
                if (hitVirtualId != hoveredVirtualId) {
                    if (hoveredVirtualId != INVALID_ID) {
                        sendVirtualEvent(hoveredVirtualId, AccessibilityEvent.TYPE_VIEW_HOVER_EXIT)
                    }
                    hoveredVirtualId = hitVirtualId
                    if (hitVirtualId != INVALID_ID) {
                        sendVirtualEvent(hitVirtualId, AccessibilityEvent.TYPE_VIEW_HOVER_ENTER)
                    }
                }
                return hitVirtualId != INVALID_ID
            }

            MotionEvent.ACTION_HOVER_EXIT -> {
                if (hoveredVirtualId != INVALID_ID) {
                    val prev = hoveredVirtualId
                    hoveredVirtualId = INVALID_ID
                    sendVirtualEvent(prev, AccessibilityEvent.TYPE_VIEW_HOVER_EXIT)
                    return true
                }
                return false
            }
        }
        return false
    }

    fun clearFocusAndHover() {
        val prevFocus = accessibilityFocusedId
        val prevHover = hoveredVirtualId
        accessibilityFocusedId = INVALID_ID
        hoveredVirtualId = INVALID_ID
        if (prevHover != INVALID_ID) {
            sendVirtualEvent(prevHover, AccessibilityEvent.TYPE_VIEW_HOVER_EXIT)
        }
        if (prevFocus != INVALID_ID) {
            sendVirtualEvent(prevFocus, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED)
        }
    }

    fun notifyLayoutChanged() {
        accessibilityFocusedId = INVALID_ID
        hoveredVirtualId = INVALID_ID
        sendWindowContentChanged()
    }

    private fun createPrimaryNode(
        virtualViewId: Int,
        spec: LayoutSpec,
        geom: LayoutGeometry,
    ): AccessibilityNodeInfo? {
        val keyIndex = decodePrimaryKeyIndex(virtualViewId)
        if (keyIndex !in 0 until spec.keyCount) {
            return null
        }

        val node = AccessibilityNodeInfo(view, virtualViewId)
        node.packageName = view.context.packageName
        node.className = "android.widget.Button"
        node.setParent(view)
        node.setSource(view, virtualViewId)
        node.isEnabled = true
        node.isClickable = true
        node.isFocusable = true
        node.isVisibleToUser = view.isShown
        node.isAccessibilityFocused = (accessibilityFocusedId == virtualViewId)

        geom.copyVisualRect(keyIndex, localRect)
        applyBounds(node, localRect)

        node.contentDescription = describePrimaryKey(spec, keyIndex)

        when (spec.kind(keyIndex)) {
            LayoutSpec.KEY_SHIFT -> when (view.currentPage) {
                KeyboardPage.ALPHABET -> {
                    val active = view.currentShiftState != ShiftState.OFF
                    node.isCheckable = true
                    applyCheckedState(node, active)
                    node.isSelected = view.currentShiftState == ShiftState.LOCKED
                }

                KeyboardPage.SYMBOLS -> {
                    node.isCheckable = true
                    applyCheckedState(node, view.currentSymbolsShifted)
                    node.isSelected = view.currentSymbolsShifted
                }

                KeyboardPage.NUMERIC -> Unit
            }

            LayoutSpec.KEY_LANGUAGE -> {
                node.isSelected = view.currentEffectiveSubtype == SubtypeId.TH_TH
            }
        }

        node.addAction(AccessibilityAction.ACTION_CLICK)
        if (spec.hasSecondaries(keyIndex) && spec.secondaryCount(keyIndex) > 0) {
            node.isLongClickable = true
            node.addAction(AccessibilityAction.ACTION_LONG_CLICK)
        }
        if (view.openPanelKeyIndex == keyIndex) {
            node.addAction(AccessibilityAction.ACTION_DISMISS)
        }
        addFocusAction(node, virtualViewId)
        return node
    }

    private fun createSecondaryNode(
        virtualViewId: Int,
        spec: LayoutSpec,
    ): AccessibilityNodeInfo? {
        val parentKey = decodeSecondaryParentKey(virtualViewId)
        val secIndex = decodeSecondaryIndex(virtualViewId)
        if (view.openPanelKeyIndex != parentKey ||
            parentKey !in 0 until spec.keyCount ||
            secIndex !in 0 until view.openPanelItemCount ||
            secIndex !in 0 until spec.secondaryCount(parentKey)
        ) {
            return null
        }
        if (!view.copySecondaryCellRect(secIndex, localRect)) {
            return null
        }

        val node = AccessibilityNodeInfo(view, virtualViewId)
        node.packageName = view.context.packageName
        node.className = "android.widget.Button"
        node.setParent(view)
        node.setSource(view, virtualViewId)
        node.isEnabled = true
        node.isClickable = true
        node.isFocusable = true
        node.isVisibleToUser = view.isShown
        node.isSelected = (view.openPanelSelectedIndex == secIndex)
        node.isAccessibilityFocused = (accessibilityFocusedId == virtualViewId)
        applyBounds(node, localRect)

        node.contentDescription = when (spec.secondaryKind(parentKey, secIndex)) {
            LayoutSpec.KEY_PASTE -> spec.secondaryLabel(parentKey, secIndex)
            else -> describeTextOutput(spec.secondaryOutput(parentKey, secIndex))
        }
        node.addAction(AccessibilityAction.ACTION_CLICK)
        node.addAction(AccessibilityAction.ACTION_DISMISS)
        addFocusAction(node, virtualViewId)
        return node
    }

    private fun performPrimaryAction(virtualViewId: Int, action: Int, epoch: Int): Boolean {
        val spec = view.currentLayoutSpec
        val keyIndex = decodePrimaryKeyIndex(virtualViewId)
        if (keyIndex !in 0 until spec.keyCount) {
            return false
        }

        return when (action) {
            AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS -> focusVirtualNode(virtualViewId)
            AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS -> clearFocusVirtualNode(
                virtualViewId
            )

            AccessibilityNodeInfo.ACTION_CLICK -> {
                if (view.openPanelKeyIndex == keyIndex) {
                    view.closeSecondaryPanelForAccessibility()
                    sendWindowContentChanged()
                    return true
                }
                val gen = view.currentGeneration
                val ok = view.performAccessiblePrimaryKey(keyIndex, epoch, gen)
                if (ok) {
                    sendVirtualEvent(virtualViewId, AccessibilityEvent.TYPE_VIEW_CLICKED)
                    if (view.currentLayoutEpoch != epoch) {
                        notifyLayoutChanged()
                    }
                }
                ok
            }

            AccessibilityNodeInfo.ACTION_LONG_CLICK -> {
                if (!spec.hasSecondaries(keyIndex) || spec.secondaryCount(keyIndex) <= 0) {
                    return false
                }
                if (!view.openSecondaryPanelForAccessibility(keyIndex)) {
                    return false
                }
                sendWindowContentChanged()
                val firstSecondaryId = encodeSecondaryId(epoch, keyIndex, 0)
                focusVirtualNode(firstSecondaryId)
                true
            }

            AccessibilityNodeInfo.ACTION_DISMISS -> {
                if (view.openPanelKeyIndex != keyIndex) return false
                view.closeSecondaryPanelForAccessibility()
                sendWindowContentChanged()
                focusVirtualNode(virtualViewId)
                true
            }

            else -> false
        }
    }

    private fun performSecondaryAction(virtualViewId: Int, action: Int, epoch: Int): Boolean {
        val parentKey = decodeSecondaryParentKey(virtualViewId)
        val secIndex = decodeSecondaryIndex(virtualViewId)
        if (view.openPanelKeyIndex != parentKey || secIndex !in 0 until view.openPanelItemCount) {
            return false
        }

        return when (action) {
            AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS -> focusVirtualNode(virtualViewId)
            AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS -> clearFocusVirtualNode(
                virtualViewId
            )

            AccessibilityNodeInfo.ACTION_CLICK -> {
                val gen = view.currentGeneration
                view.closeSecondaryPanelForAccessibility()
                val ok = view.performAccessibleSecondaryKey(parentKey, secIndex, epoch, gen)
                sendVirtualEvent(virtualViewId, AccessibilityEvent.TYPE_VIEW_CLICKED)
                sendWindowContentChanged()
                focusVirtualNode(encodePrimaryId(view.currentLayoutEpoch, parentKey))
                ok
            }

            AccessibilityNodeInfo.ACTION_DISMISS -> {
                view.closeSecondaryPanelForAccessibility()
                sendWindowContentChanged()
                focusVirtualNode(encodePrimaryId(view.currentLayoutEpoch, parentKey))
                true
            }

            else -> false
        }
    }

    private fun hitTestVirtualId(x: Float, y: Float): Int {
        val epoch = view.currentLayoutEpoch
        val openKey = view.openPanelKeyIndex
        if (openKey >= 0) {
            for (j in 0 until view.openPanelItemCount) {
                if (view.copySecondaryCellRect(j, localRect) &&
                    x >= localRect.left && x < localRect.right &&
                    y >= localRect.top && y < localRect.bottom
                ) {
                    return encodeSecondaryId(epoch, openKey, j)
                }
            }
        }
        val key = view.currentGeometry.findKeyAt(x, y)
        return if (key in 0 until view.currentLayoutSpec.keyCount) {
            encodePrimaryId(epoch, key)
        } else {
            INVALID_ID
        }
    }

    private fun focusVirtualNode(virtualViewId: Int): Boolean {
        if (accessibilityFocusedId == virtualViewId) return false
        val prev = accessibilityFocusedId
        accessibilityFocusedId = virtualViewId
        view.invalidate()
        if (prev != INVALID_ID) {
            sendVirtualEvent(prev, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED)
        }
        sendVirtualEvent(virtualViewId, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED)
        return true
    }

    private fun clearFocusVirtualNode(virtualViewId: Int): Boolean {
        if (accessibilityFocusedId != virtualViewId) return false
        accessibilityFocusedId = INVALID_ID
        view.invalidate()
        sendVirtualEvent(virtualViewId, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED)
        return true
    }

    private fun addFocusAction(node: AccessibilityNodeInfo, virtualViewId: Int) {
        if (accessibilityFocusedId == virtualViewId) {
            node.addAction(AccessibilityAction.ACTION_CLEAR_ACCESSIBILITY_FOCUS)
        } else {
            node.addAction(AccessibilityAction.ACTION_ACCESSIBILITY_FOCUS)
        }
    }

    private fun applyCheckedState(node: AccessibilityNodeInfo, checked: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            node.setChecked(
                if (checked) AccessibilityNodeInfo.CHECKED_STATE_TRUE else AccessibilityNodeInfo.CHECKED_STATE_FALSE,
            )
        } else {
            @Suppress("DEPRECATION")
            node.isChecked = checked
        }
    }

    private fun applyBounds(node: AccessibilityNodeInfo, local: Rect) {
        windowRect.set(local)
        windowRect.offset(winPos[0], winPos[1])
        node.setBoundsInWindow(windowRect)

        screenRect.set(local)
        screenRect.offset(screenPos[0], screenPos[1])
        node.setBoundsInScreen(screenRect)
    }

    private fun sendVirtualEvent(virtualViewId: Int, eventType: Int) {
        if (accessibilityManager?.isEnabled != true) return
        val parent: ViewParent = view.parent ?: return
        val event = AccessibilityEvent(eventType).apply {
            packageName = view.context.packageName
            className = if (virtualViewId == HOST_VIEW_ID) {
                KeyboardView::class.java.name
            } else {
                "android.widget.Button"
            }
            setSource(view, virtualViewId)
        }
        parent.requestSendAccessibilityEvent(view, event)
    }

    private fun sendWindowContentChanged() {
        if (accessibilityManager?.isEnabled != true) return
        val parent: ViewParent = view.parent ?: return
        val event = AccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED).apply {
            packageName = view.context.packageName
            className = KeyboardView::class.java.name
            contentChangeTypes = AccessibilityEvent.CONTENT_CHANGE_TYPE_SUBTREE
            setSource(view)
        }
        parent.requestSendAccessibilityEvent(view, event)
    }

    private fun describePrimaryKey(spec: LayoutSpec, keyIndex: Int): String =
        when (spec.kind(keyIndex)) {
            LayoutSpec.KEY_ENTER -> when (view.currentEnterAction) {
                EnterAction.DONE, EnterAction.CUSTOM_ACTION -> "Done"
                EnterAction.GO -> "Go"
                EnterAction.SEARCH -> "Search"
                EnterAction.SEND -> "Send"
                EnterAction.NEXT -> "Next"
                EnterAction.PREVIOUS -> "Previous"
                EnterAction.NEWLINE, EnterAction.LEGACY_KEY_EVENT -> "Enter"
            }

            LayoutSpec.KEY_SHIFT -> if (view.currentPage == KeyboardPage.SYMBOLS) {
                if (view.currentSymbolsShifted) "Primary symbols" else "More symbols"
            } else {
                when (view.currentShiftState) {
                    ShiftState.LOCKED -> "Shift locked"
                    ShiftState.ONE_SHOT -> "Shift on"
                    ShiftState.OFF -> "Shift"
                }
            }

            LayoutSpec.KEY_LANGUAGE -> {
                val lang =
                    if (view.currentEffectiveSubtype == SubtypeId.TH_TH) "Thai" else "English"
                "Switch language, $lang"
            }

            LayoutSpec.KEY_TEXT -> {
                val output = if (spec.isContextualPunctuation(keyIndex)) {
                    view.currentContextualPunctuation
                } else {
                    spec.primaryOutput(keyIndex)
                }
                describeTextOutput(output) ?: spec.accessibilityDescription(keyIndex)
            }

            else -> spec.accessibilityDescription(keyIndex)
        }

    private fun describeTextOutput(output: String?): String? {
        if (output.isNullOrEmpty()) return null
        if (output.codePointCount(0, output.length) == 1) {
            val cp = output.codePointAt(0)
            if (cp in 0x0E00..0x0E7F) {
                return UCharacter.getName(cp) ?: output
            }
        }
        return output
    }

    companion object {
        const val INVALID_ID = -1
        private const val EPOCH_MASK = 0x7FFF
        private const val SECONDARY_FLAG = 0x800
        private const val PRIMARY_KEY_MASK = 0x3FF
        private const val SECONDARY_PARENT_MASK = 0x3F
        private const val SECONDARY_INDEX_MASK = 0xF

        fun encodePrimaryId(epoch: Int, keyIndex: Int): Int =
            ((epoch and EPOCH_MASK) shl 12) or (keyIndex and PRIMARY_KEY_MASK)

        fun encodeSecondaryId(epoch: Int, parentKeyIndex: Int, secondaryIndex: Int): Int =
            ((epoch and EPOCH_MASK) shl 12) or
                    SECONDARY_FLAG or
                    ((parentKeyIndex and SECONDARY_PARENT_MASK) shl 4) or
                    (secondaryIndex and SECONDARY_INDEX_MASK)

        fun decodeEpoch(virtualId: Int): Int = (virtualId ushr 12) and EPOCH_MASK

        fun isSecondaryId(virtualId: Int): Boolean = (virtualId and SECONDARY_FLAG) != 0

        fun decodePrimaryKeyIndex(virtualId: Int): Int = virtualId and PRIMARY_KEY_MASK

        fun decodeSecondaryParentKey(virtualId: Int): Int =
            (virtualId ushr 4) and SECONDARY_PARENT_MASK

        fun decodeSecondaryIndex(virtualId: Int): Int = virtualId and SECONDARY_INDEX_MASK
    }
}
