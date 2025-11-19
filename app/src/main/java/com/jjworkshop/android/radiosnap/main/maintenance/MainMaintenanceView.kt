package com.jjworkshop.android.radiosnap.main.maintenance

import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.animation.AlphaAnimation
import android.view.animation.Animation
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.jjworkshop.android.radiosnap.App
import com.jjworkshop.android.radiosnap.R
import com.jjworkshop.android.radiosnap.XLog
import com.jjworkshop.android.radiosnap.common.CommonView
import com.jjworkshop.android.radiosnap.main.MainActivity.Companion.TAG
import kotlin.math.max

class MainMaintenanceView(private val activity: MainMaintenanceActivity): CommonView() {

    val cancelBtn: ImageView by lazy { activity.findViewById(R.id.main_mt_header_cancel) }
    val doneBtn: ImageView by lazy { activity.findViewById(R.id.main_mt_header_done) }
    val loading: ConstraintLayout by lazy { activity.findViewById(R.id.now_loading) }
    var recyclerView: RecyclerView? = null

    // カードのトップへ
    fun toTopCard() {
        Handler(Looper.getMainLooper()).postDelayed({
            recyclerView?.smoothScrollToPosition(0)
            // recyclerView?.scrollToPosition(0)
        }, 200)
    }
}