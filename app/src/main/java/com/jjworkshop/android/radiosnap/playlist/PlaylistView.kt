package com.jjworkshop.android.radiosnap.playlist

import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.widget.ImageView
import android.widget.SeekBar
import android.widget.TextView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.jjworkshop.android.radiosnap.R
import com.jjworkshop.android.radiosnap.common.CommonView

class PlaylistView(private val activity: PlaylistActivity): CommonView() {

    val backBtn: ImageView by lazy { activity.findViewById(R.id.pl_header_back) }
    val removeBtn: ImageView by lazy { activity.findViewById(R.id.pl_header_remove) }
    val menuBtn: ImageView by lazy { activity.findViewById(R.id.pl_header_menu) }
    val swRefresh: SwipeRefreshLayout by lazy { activity.findViewById(R.id.pl_swipe_refresh) }
    val bImage: ImageView by lazy { activity.findViewById(R.id.pl_bg_img) }

    val playFrame: ConstraintLayout by lazy { activity.findViewById(R.id.pl_player_frame) }
    val playInfoLabel: TextView by lazy { activity.findViewById(R.id.plp_info_label) }
    val seekbar: SeekBar by lazy { activity.findViewById(R.id.plp_seek_bar) }
    val playTime: TextView by lazy { activity.findViewById(R.id.plp_play_time) }
    val remainingTime: TextView by lazy { activity.findViewById(R.id.plp_remaining_time) }
    val rewindBtn: ImageView by lazy { activity.findViewById(R.id.plp_rewind) }
    val playBtn: ImageView by lazy { activity.findViewById(R.id.plp_play) }
    val pauseBtn: ImageView by lazy { activity.findViewById(R.id.plp_pause) }
    val forwardBtn: ImageView by lazy { activity.findViewById(R.id.plp_forward) }

    var recyclerView: RecyclerView? = null

    // Viewの初期設定
    fun setup() {
        swRefresh.setColorSchemeColors(Color.RED, Color.GREEN, Color.BLUE)
        playInfoLabel.ellipsize = TextUtils.TruncateAt.MARQUEE;
        playInfoLabel.isSingleLine = true;
        playInfoLabel.isSelected = true;
        playInfoLabel.marqueeRepeatLimit = -1;
    }

    // カードのトップへ
    fun toTopCard() {
        Handler(Looper.getMainLooper()).postDelayed({
            recyclerView?.smoothScrollToPosition(0)
            // recyclerView?.scrollToPosition(0)
        }, 200)
    }

}