package com.jjworkshop.android.radiosnap.common

import android.animation.ObjectAnimator
import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.transition.ChangeBounds
import android.transition.TransitionManager
import android.view.View
import android.view.animation.LinearInterpolator
import android.view.inputmethod.InputMethodManager
import android.widget.HorizontalScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.constraintlayout.widget.ConstraintSet
import com.jjworkshop.android.radiosnap.App
import com.jjworkshop.android.radiosnap.R
import com.jjworkshop.android.radiosnap.XLog
import io.reactivex.disposables.CompositeDisposable
import io.reactivex.subjects.BehaviorSubject
import io.reactivex.subjects.Subject


open class CommonActivity: AppCompatActivity() {

    companion object {
        const val TAG = "CommonActivity"
    }

    private var settingUp = false       // 初期画面設定完了ワンタイムフラグ


    internal var disposeBag = CompositeDisposable()

    // オフライン通知
    val offLine: Subject<Boolean> = BehaviorSubject.create()

    var adSizeHeight = 50.0f

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.Theme_RadioSnap)
        super.onCreate(savedInstanceState)

    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)

        if (settingUp) return
        // 一度だけ処理
        initialLayout()
        settingUp = true
    }

    // 一度だけの処理（オーバーライドする）
    open fun initialLayout() {}

    override fun onDestroy() {
        super.onDestroy()
        XLog.d(TAG, "onDestroy()")
        disposeBag.dispose()   // オブザーバを破棄
    }

    // トーストメッセージの表示
    fun shortMessage(context: Context, rno: Int, duration: Int = Toast.LENGTH_SHORT) {
        Toast.makeText(context, rno, duration).show()
    }

    // 短いバイブレーション
    fun shortVibration() {
        val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vibratorManager =
                getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
            vibratorManager.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(VIBRATOR_SERVICE) as Vibrator
        }
        val vibrationEffect = VibrationEffect.createOneShot(100,
            VibrationEffect.DEFAULT_AMPLITUDE)
        vib.vibrate(vibrationEffect)
    }

    // ソフトキーを表示
    fun showKeyboard(v: View) {
        // ソフトキーボードを表示
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.showSoftInput(v, 0)
    }

    // ソフトキーを非表示に
    fun hideKeyboard(v: View) {
        // ソフトキーボードを非表示にする
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(v.windowToken, InputMethodManager.HIDE_NOT_ALWAYS)
    }

    // オンラインチェック
    fun checkOffline() {
        offLine.onNext(!App.isOnline)
    }

    // UIスレッドをチェック
    private fun isCurrent(): Boolean {
        return Thread.currentThread() == mainLooper.thread
    }
    fun checkThread() : String {
        return when {
            isCurrent() -> "UI"
            else -> "Worker"
        }
    }

    // Activityが表示中かどうか判定
    fun isSpecificActivityVisible(context: Context, activityClass: Class<out Activity>): Boolean {
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val tasks = activityManager.appTasks
        for (task in tasks) {
            val topActivity = task.taskInfo.topActivity
            if (topActivity?.className == activityClass.name) {
                return true
            }
        }
        return false
    }

    // Serviceが稼働中か判定
    fun isServiceRunning(context: Context, serviceClass: Class<*>): Boolean {
        val intent = Intent(context, serviceClass)
        val componentName = intent.component
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val runningServices = activityManager.getRunningServices(Integer.MAX_VALUE)
        for (service in runningServices) {
            if (service.service.className == componentName?.className) {
                return true
            }
        }
        return false
    }

    // VPN接続かどうか確認
    fun isVpnConnected(context: Context): Boolean {
        val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val activeNetwork = connectivityManager.activeNetwork ?: return false
        val networkCapabilities = connectivityManager.getNetworkCapabilities(activeNetwork) ?: return false
        return networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
    }

    // 指定のVIEWをロールアップ
    fun animateBottomToTopConstraint(view: View, duration: Long = 500) {
        val constraintLayout = view.parent as ConstraintLayout
        val constraintSet = ConstraintSet()
        constraintSet.clone(constraintLayout)
        // アニメーションの開始状態を設定
        constraintSet.clear(view.id, ConstraintSet.BOTTOM)
        constraintSet.connect(view.id, ConstraintSet.TOP, ConstraintSet.PARENT_ID, ConstraintSet.BOTTOM)
        constraintSet.applyTo(constraintLayout)
        // アニメーションの終了状態を設定
        val constraintSetEnd = ConstraintSet()
        constraintSetEnd.clone(constraintLayout)
        constraintSetEnd.clear(view.id, ConstraintSet.TOP)
        constraintSetEnd.connect(view.id, ConstraintSet.BOTTOM, ConstraintSet.PARENT_ID, ConstraintSet.BOTTOM)
        // トランジションを設定
        val transition = ChangeBounds()
        transition.duration = duration
        TransitionManager.beginDelayedTransition(constraintLayout, transition)
        constraintSetEnd.applyTo(constraintLayout)
    }

    // 指定のVIEWをロールダウン
    fun animateTopToBottomConstraint(view: View, duration: Long = 500) {
        val constraintLayout = view.parent as ConstraintLayout
        val constraintSet = ConstraintSet()
        constraintSet.clone(constraintLayout)
        // アニメーションの開始状態を設定
        constraintSet.clear(view.id, ConstraintSet.TOP)
        constraintSet.connect(view.id, ConstraintSet.BOTTOM, ConstraintSet.PARENT_ID, ConstraintSet.BOTTOM)
        constraintSet.applyTo(constraintLayout)
        // アニメーションの終了状態を設定
        val constraintSetEnd = ConstraintSet()
        constraintSetEnd.clone(constraintLayout)
        constraintSetEnd.clear(view.id, ConstraintSet.BOTTOM)
        constraintSetEnd.connect(view.id, ConstraintSet.TOP, ConstraintSet.PARENT_ID, ConstraintSet.BOTTOM)
        // トランジションを設定
        val transition = ChangeBounds()
        transition.duration = duration
        TransitionManager.beginDelayedTransition(constraintLayout, transition)
        constraintSetEnd.applyTo(constraintLayout)
    }
}