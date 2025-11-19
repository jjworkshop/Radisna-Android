package com.jjworkshop.android.radiosnap.timetable

import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.jjworkshop.android.radiosnap.R
import com.jjworkshop.android.radiosnap.common.CommonView

class TimetableView(private val activity: TimetableActivity): CommonView() {

    val titleLabel: TextView by lazy { activity.findViewById(R.id.tt_header_title) }
    val backBtn: ImageView by lazy { activity.findViewById(R.id.tt_header_back) }
    val filterBtn: ImageView by lazy { activity.findViewById(R.id.tt_header_filter) }
    val swRefresh: SwipeRefreshLayout by lazy { activity.findViewById(R.id.tt_swipe_refresh) }
    val bImage: ImageView by lazy { activity.findViewById(R.id.tt_bg_img) }
    val searchEdit: EditText by lazy { activity.findViewById(R.id.tt_search) }
    val editClearBtn: ImageView by lazy { activity.findViewById(R.id.tt_search_clear) }
    val dateBtn: ImageView by lazy { activity.findViewById(R.id.tt_search_date_btn) }
    val dateLabel: TextView by lazy { activity.findViewById(R.id.tt_search_date) }
    val loading: ConstraintLayout by lazy { activity.findViewById(R.id.now_loading) }

    val addInfoFrame: ConstraintLayout by lazy { activity.findViewById(R.id.tt_add_info) }
    val addCountLabel: TextView by lazy { activity.findViewById(R.id.tt_add_count) }
    val cancelBtn: TextView by lazy { activity.findViewById(R.id.tt_del_btn) }
    val allAddBtn: TextView by lazy { activity.findViewById(R.id.tt_add_btn) }

    var recyclerView: RecyclerView? = null

    // Viewの初期設定
    fun setup() {
        swRefresh.setColorSchemeColors(Color.RED, Color.GREEN, Color.BLUE)
    }

    // カードのトップへ
    fun toTopCard() {
        Handler(Looper.getMainLooper()).postDelayed({
            recyclerView?.smoothScrollToPosition(0)
            // recyclerView?.scrollToPosition(0)
        }, 200)
    }

}