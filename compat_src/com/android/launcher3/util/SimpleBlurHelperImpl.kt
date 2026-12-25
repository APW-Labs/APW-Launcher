package com.android.launcher3.util

import android.content.Context
import android.graphics.drawable.Drawable
import android.view.View
import javax.inject.Inject

/** Standalone no-op implementation of [SimpleBlurHelper] without hidden platform blur APIs. */
class SimpleBlurHelperImpl @Inject constructor() : SimpleBlurHelper {
    override fun createBlurDrawable(view: View, blurRadius: Int, cornerRadius: Float): Drawable? =
        null

    override fun isBlurEnabled(context: Context): Boolean = false
}
