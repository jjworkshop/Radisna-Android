package com.jjworkshop.android.radiosnap.main.maintenance

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import androidx.activity.enableEdgeToEdge
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.jakewharton.rxbinding2.view.RxView
import com.jjworkshop.android.radiosnap.R
import com.jjworkshop.android.radiosnap.XLog
import com.jjworkshop.android.radiosnap.common.CommonActivity
import com.jjworkshop.android.radiosnap.common.model.XRadiSnaDB
import com.jjworkshop.android.radiosnap.main.MainPressListDecoration
import io.reactivex.android.schedulers.AndroidSchedulers

class MainMaintenanceActivity : CommonActivity() {

    companion object {
        const val TAG = "MainMaintenanceActivity"
    }

    // View
    private val mainView = MainMaintenanceView(this)
    // Adapter
    private lateinit var viewAdapter: MainMaintenanceListAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main_mt)
        val rootView = findViewById<View>(R.id.main_view)

        // edge-to-edge 対応（API 35 / Android 14）
        ViewCompat.setOnApplyWindowInsetsListener(rootView) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }
        window.isNavigationBarContrastEnforced = false

        // 初期設定
        setup()
    }

    // 初期セットアップ
    private fun setup() {
        // カードリストアダプタ設定
        viewAdapter = MainMaintenanceListAdapter(this)
        // オブザーバーの設定
        setupObservers()
        // ダウンロード予約リストの設定
        setupBookingListEnvironment()
    }

    // ダウンロード予約リスト（viewManager）の設定
    @SuppressLint("ClickableViewAccessibility")
    private fun setupBookingListEnvironment() {
        // カードリスト作成
        val viewManager = LinearLayoutManager(this, LinearLayoutManager.VERTICAL, false)
        viewAdapter.loadData()
        mainView.recyclerView = findViewById<RecyclerView>(R.id.main_mt_booking_list).apply {
            setHasFixedSize(true)
            val callback = ItemMoveCallback(viewAdapter)
            val touchHelper = ItemTouchHelper(callback)
            touchHelper.attachToRecyclerView(this)
            viewAdapter.itemTouchHelper = touchHelper
            layoutManager = viewManager
            adapter = viewAdapter
            addItemDecoration(MainPressListDecoration(-12))
            // スクロール中はドラッグを無効にする
            addOnItemTouchListener(object : RecyclerView.OnItemTouchListener {
                override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
                    if (e.action == MotionEvent.ACTION_MOVE) {
                        rv.parent.requestDisallowInterceptTouchEvent(true)
                    }
                    return false
                }
                override fun onTouchEvent(rv: RecyclerView, e: MotionEvent) {}
                override fun onRequestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {}
            })
        }
    }

    // オブザーバーの設定
    private fun setupObservers() {

        // キャンセルボタン
        val cancelBtnBtnObs = RxView.clicks(mainView.cancelBtn)
            .subscribe {
                finish()
            }

        // 決定ボタン
        val doneBtnObs = RxView.clicks(mainView.doneBtn)
            .subscribe {
                mainView.toTopCard()
                // DBの更新
                Handler(Looper.getMainLooper()).postDelayed({
                    renumberingSeqNo {
                        finish()
                    }
                }, 500)
            }

        // リストの変更を通知
        val listChangedObs = viewAdapter.listChanged
            .observeOn(AndroidSchedulers.mainThread())
            .subscribe { dirty ->
                XLog.d(TAG, "リスト変更通知: $dirty")
                mainView.doneBtn.visibility = if (dirty) View.VISIBLE else View.GONE
            }

        // 全ての subscribe の破棄を登録
        disposeBag.addAll(cancelBtnBtnObs, doneBtnObs, listChangedObs)
    }

    // テーブルのseqNoを付け替える
    private fun renumberingSeqNo(callback: () -> Unit) {
        mainView.loading.visibility = View.VISIBLE
        Thread {
            val db = XRadiSnaDB.instance
            db.beginTransaction()
            try {
                for ((seqNo, id) in viewAdapter.currentList.asReversed().withIndex()) {
                    val item = db.bkGetItem(id)
                    item?.let {
                        // seqNoを再付番
                        XLog.d(TAG, "KEY: $seqNo - ${it.uuid} - ${it.title}")
                        db.bkUpdateSeqNo(item.uuid, seqNo)
                    }
                }
                db.setTransactionSuccessful()
            } catch (e: Exception) {
                // 失敗したら自動でロールバック
                XLog.d(TAG, "Transaction failed: ${e.message}")
            } finally {
                db.endTransaction()
            }
            Handler(Looper.getMainLooper()).post {
                // メインスレッドで処理
                mainView.loading.visibility = View.GONE
                callback()
            }
        }.start()
    }

    override fun finish() {
        if (viewAdapter.isDirty) {
            val intent = Intent()
            intent.putExtra("CHANGE_LIST", true)
            setResult(RESULT_OK, intent)
        }
        super.finish()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) { // APIレベル34以上
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, R.anim.fade_in, R.anim.fade_out)
        } else { // APIレベル34未満
            @Suppress("DEPRECATION")
            overridePendingTransition(R.anim.fade_in, R.anim.fade_out)
        }
    }
}