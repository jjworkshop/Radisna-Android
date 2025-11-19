package com.jjworkshop.android.radiosnap.main

import android.annotation.SuppressLint
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.animation.AlphaAnimation
import android.view.animation.Animation
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.jjworkshop.android.radiosnap.App
import com.jjworkshop.android.radiosnap.R
import com.jjworkshop.android.radiosnap.XLog
import com.jjworkshop.android.radiosnap.common.CommonView
import com.jjworkshop.android.radiosnap.main.MainActivity.Companion.TAG
import com.jjworkshop.android.radiosnap.main.downloader.AudioConversionService
import com.jjworkshop.android.radiosnap.settings.SettingsActivity
import com.jjworkshop.android.radiosnap.settings.SettingsActivity.Companion
import com.jjworkshop.android.radiosnap.settings.SettingsPresenter
import kotlin.math.max

class MainView(private val activity: MainActivity): CommonView() {

    private val licenseUserLabel: TextView by lazy { activity.findViewById(R.id.main_info_user) }
    private val dlPossibleLabel: TextView by lazy { activity.findViewById(R.id.main_dl_possible) }
    private val couponGetLabel: TextView by lazy { activity.findViewById(R.id.main_coupon_get3) }
    val donationBtn: ImageButton by lazy { activity.findViewById(R.id.main_donation_btn) }
    val stopBtn: ImageView by lazy { activity.findViewById(R.id.main_header_stop) }
    val playlistBtn: ImageView by lazy { activity.findViewById(R.id.main_header_playlist) }
    val settingsBtn: ImageView by lazy { activity.findViewById(R.id.main_header_settings) }
    val swapBtn: ImageView by lazy { activity.findViewById(R.id.main_header_swap) }
    val prefLabel: TextView by lazy { activity.findViewById(R.id.main_header_pref) }
    val swRefresh: SwipeRefreshLayout by lazy { activity.findViewById(R.id.main_swipe_refresh) }
    val plusBtn: ImageView by lazy { activity.findViewById(R.id.main_plus)}
    val playListBtn: ImageView by lazy { activity.findViewById(R.id.main_playlist)}
    private val addInfoLabel: TextView by lazy { activity.findViewById(R.id.main_add_info) }
    val bImage: ImageView by lazy { activity.findViewById(R.id.main_bg_img) }

    var recyclerView: RecyclerView? = null

    // Viewの初期設定
    fun setup() {
        swRefresh.setColorSchemeColors(Color.RED, Color.GREEN, Color.BLUE)
    }

    // オフライン時のインフォメーション
    fun offlineInformation() {
        MaterialAlertDialogBuilder(activity, R.style.CustomMaterialDialog)
            .setTitle(R.string.WARNING)
            .setMessage(R.string.is_offline)
            .setPositiveButton(R.string.recheck_online) { _, _ ->
                // オンライン再チェック
                activity.checkOffline()
            }.show()
    }

    // テキストの点滅（duration マイナス値で非表示）
    fun blinkText(duration: Long, offset: Long) {
        if (duration > 0) {
            addInfoLabel.visibility = View.VISIBLE
            val anm = AlphaAnimation(0.0f, 1.0f)
            anm.duration = duration
            anm.startOffset = offset
            anm.repeatMode = Animation.REVERSE
            anm.repeatCount = Animation.INFINITE
            addInfoLabel.startAnimation(anm)
        }
        else {
            addInfoLabel.animation?.cancel()
            addInfoLabel.visibility = View.GONE
        }
    }

    // カードのトップへ
    fun toTopCard() {
        Handler(Looper.getMainLooper()).postDelayed({
            recyclerView?.smoothScrollToPosition(0)
            // recyclerView?.scrollToPosition(0)
        }, 200)
    }

    // ヘッダ下の情報エリアに、ラインセンスユーザー情報の表示
    @SuppressLint("SetTextI18n")
    fun showLicenseUser(licenseKey: String? = null) {
        licenseUserLabel.text = "USER: unregistered"
        licenseUserLabel.visibility = View.VISIBLE
        licenseKey?.let { key ->
            SettingsPresenter.checkLicenseKey(key) { email ->
                if (email != null) {
                    // ライセンスキーが有効な場合
                    var user = "unknown user"
                    val pear = email.split("@")
                    if (pear.size == 2 && pear[0].isNotEmpty()) {
                        user = pear[0]
                    }
                    licenseUserLabel.text = "USER: $user"
                    licenseUserLabel.visibility = View.VISIBLE
                    donationBtn.visibility = View.GONE
                    // クーポン更新
                    val cnt = App.MAX_COUPON - App.numberOfDownloadCoupon
                    updateNumberOfDownloadCoupon(cnt)
                    // 同時ダウンロード数を更新
                    AudioConversionService.THREAD_MAX = 6
                }
            }
        }
    }

    // ヘッダ下の情報エリアに、ダウンロードクーポン数を表示
    fun showNumberOfDownloadCoupon() {
        dlPossibleLabel.text = App.numberOfDownloadCoupon.toString()
    }

    // クーポン数増減（UIスレッドじゃないとだめよ！）
    fun updateNumberOfDownloadCoupon(count: Int) {
        val cnt = App.numberOfDownloadCoupon + count
        App.numberOfDownloadCoupon = max(0, cnt)
        XLog.d(TAG,"クーポン数: ${App.numberOfDownloadCoupon}  - ${activity.checkThread()}")
        showNumberOfDownloadCoupon()
    }

    // ドネーションボタンの表示・非表示
    fun donationBtnShow(show: Boolean) {
        couponGetLabel.visibility = if (show) View.VISIBLE  else View.INVISIBLE
        donationBtn.visibility = if (show) View.VISIBLE  else View.INVISIBLE
    }
}