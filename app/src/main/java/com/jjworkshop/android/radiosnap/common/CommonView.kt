package com.jjworkshop.android.radiosnap.common

import android.content.Context
import android.graphics.PorterDuff
import android.view.View
import android.view.animation.Animation
import android.widget.ImageView
import android.widget.ProgressBar
import androidx.core.content.ContextCompat
import com.jjworkshop.android.radiosnap.R

open class CommonView : Any() {

    internal var animeLeftIn: Animation? = null
    internal var animeRightOut: Animation? = null
    internal var animeRightIn: Animation? = null
    internal var animeLeftOut: Animation? = null
    internal var animeTopIn: Animation? = null
    internal var animeTopOut: Animation? = null
    internal var animeBottomIn: Animation? = null
    internal var animeBottomOut: Animation? = null
    internal var animeFadeIn: Animation? = null
    internal var animeFadeOut: Animation? = null

    private var indicatorCounter = 0

    // アイコン（ImageView）の有効／無効
    fun iconEnable(activity: Context, imageView: ImageView, isEnable: Boolean) {
        imageView.isEnabled = isEnable
        val colorRef = if (isEnable) {
            ContextCompat.getColor(activity, R.color.colorTitleIcon)
        }
        else {
            ContextCompat.getColor(activity,R.color.colorTitleIconDisable)
        }
        imageView.setColorFilter(colorRef, PorterDuff.Mode.SRC_IN)
    }

    // インジケーター（ActivityIndicator）の表示管理
    // どの画面でもクルクルインジケーターが必要なときに利用できるようにしている
    fun showIndicator(indicator: ProgressBar) {
        if (indicatorCounter == 0) {
            indicator.visibility = View.VISIBLE
        }
        indicatorCounter += 1
    }
    fun hideIndicator(indicator: ProgressBar) {
        indicatorCounter -= 1
        if (indicatorCounter <= 0) {
            indicatorCounter = 0
            indicator.visibility = View.GONE
        }
    }
    // クルクルの停止
    fun forceIndicatorToHide(indicator: ProgressBar) {
        // 強制停止
        indicator.visibility = View.GONE
        indicatorCounter = 0
    }

}