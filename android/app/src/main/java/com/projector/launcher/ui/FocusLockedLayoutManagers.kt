package com.projector.launcher.ui

import android.content.Context
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

/**
 * Returns [view] if it is focusable and visible, otherwise returns the first focusable visible
 * descendant in traversal order.
 */
internal fun firstFocusableView(view: View): View? {
    if (view.visibility != View.VISIBLE) return null
    if (view.isFocusable) return view
    if (view is ViewGroup) {
        for (i in 0 until view.childCount) {
            val found = firstFocusableView(view.getChildAt(i))
            if (found != null) return found
        }
    }
    return null
}

/**
 * Horizontal [LinearLayoutManager] for TV D-pad navigation that keeps `FOCUS_LEFT` / `FOCUS_RIGHT`
 * locked strictly inside the rail so rapid scrolling never lets `FocusFinder` jump to the top bar.
 */
class FocusLockedHorizontalLayoutManager(
    context: Context,
    private val allowRightEscapeAtEnd: Boolean = false
) : LinearLayoutManager(context, HORIZONTAL, false) {

    override fun onInterceptFocusSearch(focused: View, direction: Int): View? {
        if (direction != View.FOCUS_LEFT && direction != View.FOCUS_RIGHT) {
            return super.onInterceptFocusSearch(focused, direction)
        }
        val itemView = findContainingItemView(focused) ?: return focused
        val pos = getPosition(itemView)
        if (pos == RecyclerView.NO_POSITION) return focused

        val targetPos = if (direction == View.FOCUS_RIGHT) pos + 1 else pos - 1
        if (targetPos < 0) return focused
        if (targetPos >= itemCount) {
            return if (allowRightEscapeAtEnd) super.onInterceptFocusSearch(focused, direction) else focused
        }

        val targetItem = findViewByPosition(targetPos)
        if (targetItem != null) {
            return firstFocusableView(targetItem) ?: focused
        }

        val rv = itemView.parent as? RecyclerView
        scrollToPosition(targetPos)
        rv?.post {
            findViewByPosition(targetPos)?.let(::firstFocusableView)?.requestFocus()
        }
        return focused
    }
}

/**
 * [GridLayoutManager] for TV D-pad navigation that keeps `FOCUS_LEFT` / `FOCUS_RIGHT` inside card
 * rows and leaves nested horizontal [RecyclerView] shelves untouched.
 */
class FocusLockedGridLayoutManager(
    context: Context,
    spanCount: Int,
    private val isCardPosition: (Int) -> Boolean
) : GridLayoutManager(context, spanCount) {

    override fun onInterceptFocusSearch(focused: View, direction: Int): View? {
        if (direction != View.FOCUS_LEFT && direction != View.FOCUS_RIGHT) {
            return super.onInterceptFocusSearch(focused, direction)
        }
        val itemView = findContainingItemView(focused) ?: return super.onInterceptFocusSearch(focused, direction)
        if (itemView is RecyclerView) return super.onInterceptFocusSearch(focused, direction)

        val pos = getPosition(itemView)
        if (pos == RecyclerView.NO_POSITION || !isCardPosition(pos)) {
            return super.onInterceptFocusSearch(focused, direction)
        }

        val spanIdx = spanSizeLookup.getSpanIndex(pos, spanCount)
        if (direction == View.FOCUS_LEFT) {
            if (spanIdx == 0 || pos - 1 < 0 || !isCardPosition(pos - 1)) return focused
            val targetItem = findViewByPosition(pos - 1)
            return targetItem?.let(::firstFocusableView) ?: focused
        }

        if (spanIdx == spanCount - 1 || pos + 1 >= itemCount || !isCardPosition(pos + 1)) return focused
        val targetItem = findViewByPosition(pos + 1)
        if (targetItem != null) {
            return firstFocusableView(targetItem) ?: focused
        }

        val rv = itemView.parent as? RecyclerView
        scrollToPosition(pos + 1)
        rv?.post {
            findViewByPosition(pos + 1)?.let(::firstFocusableView)?.requestFocus()
        }
        return focused
    }
}
