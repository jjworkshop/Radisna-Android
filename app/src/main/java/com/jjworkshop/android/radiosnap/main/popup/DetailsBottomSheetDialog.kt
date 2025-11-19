package com.jjworkshop.android.radiosnap.main.popup

import android.annotation.SuppressLint
import android.app.SearchManager
import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.ContextCompat
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.jakewharton.rxbinding2.view.RxView
import com.jjworkshop.android.radiosnap.App
import com.jjworkshop.android.radiosnap.R
import com.jjworkshop.android.radiosnap.XLog
import com.jjworkshop.android.radiosnap.common.model.BookingItem
import com.jjworkshop.android.radiosnap.main.CropTransformation
import com.jjworkshop.android.radiosnap.common.model.TimeTableHelper
import com.jjworkshop.android.radiosnap.common.model.XRadiSnaDB
import com.squareup.picasso.Picasso
import io.reactivex.android.schedulers.AndroidSchedulers
import io.reactivex.disposables.CompositeDisposable
import io.reactivex.subjects.BehaviorSubject
import io.reactivex.subjects.Subject
import java.util.Calendar
import kotlin.math.*

@SuppressLint("InflateParams", "MissingInflatedId")
class DetailsBottomSheetDialog(context: Context, private val item: BookingItem) {

    companion object {
        const val TAG = "MainActivity_POP"
    }

    private val dialog = BottomSheetDialog(context)
    private val view: View by lazy { LayoutInflater.from(context).inflate(R.layout.detail_bottom_sheet, null)}
    private val titleLabel: TextView by lazy { view.findViewById(R.id.dbs_title) }
    private val pageLabel: TextView by lazy { view.findViewById(R.id.dbs_page) }
    private val closeBtn: ImageButton by lazy { view.findViewById(R.id.dbs_close_btn) }
    private val backBtn: ImageButton by lazy { view.findViewById(R.id.dbs_back_btn) }
    private val nextBtn: ImageButton by lazy { view.findViewById(R.id.dbs_next_btn) }
    private val bannerImg: ImageView by lazy { view.findViewById(R.id.dbs_banner) }
    private val stationLabel: TextView by lazy { view.findViewById(R.id.dbs_station_name) }
    private val dateTimeLabel: TextView by lazy { view.findViewById(R.id.dbs_date_time) }
    private val pfmLabel: TextView by lazy { view.findViewById(R.id.dbs_pfm) }
    private val updateBtn: TextView by lazy { view.findViewById(R.id.dbs_update_btn) }
    private val deleteBtn: TextView by lazy { view.findViewById(R.id.dbs_delete_btn) }
    private val loading: ConstraintLayout by lazy { view.findViewById(R.id.now_loading) }

    private var disposeBag = CompositeDisposable()
    private var newItem = item.copy()

    // 番組情報のヘルパー
    private val ttHelper: TimeTableHelper by lazy { TimeTableHelper(item.stationId) }
    private val isLoaded: Subject<Boolean> = BehaviorSubject.create()
    private val changedIndex: Subject<Int> = BehaviorSubject.create()

    // 取得した番組で、同じ開始時間でタイトルが８０％マッチしたデータのリスト
    private var matchList: List<Map<String, Any>>? = null
    // 現在表示中の matchList のインデックス
    private var currentIdx = -1
    private var originalIdx = -1

    // キャンセルリスナーのインターフェース
    var onCancelListener: SearchManager.OnCancelListener? = null
    interface OnCancelListener {
        fun onCancel()
    }
    // Dismissリスナーのインターフェース
    var onDismissListener: OnDismissListener? = null
    interface OnDismissListener {
        fun onDismiss()
    }
    // データ返却リスナーのインターフェース
    private var onDataPasslistener: OnDataPassListener? = null
    interface OnDataPassListener {
        fun onDataPass(bookingItem: BookingItem)
    }

    init {
        dialog.setContentView(view)
        // 外側をタップしてキャンセル可能にする
        dialog.setCanceledOnTouchOutside(true)
        // キャンセル時のコールバックを設定
        dialog.setOnCancelListener {
            onCancelListener?.onCancel()
        }
        // Dismiss時のコールバックを設定
        dialog.setOnDismissListener {
            XLog.d(TAG,"オブザーバを破棄")
            disposeBag.dispose()   // オブザーバを破棄
            onDismissListener?.onDismiss()
        }
        // 最初にボタンを非表示
        nextBtn.visibility = View.INVISIBLE
        backBtn.visibility = View.INVISIBLE
        updateBtn.visibility = View.INVISIBLE
        deleteBtn.visibility = View.INVISIBLE
        // 初期表示設定
        setDetailsInfo(item)
        // オブザーバーの設定
        setupObservers()
        // 番組ヘルパーにデータ読み込み（StationIDはコンストラクタで設定済）
        isLoaded.onNext(false)
        ttHelper.getTimeTable {
            isLoaded.onNext(true)
        }
    }

    // オブザーバーの設定
    private fun setupObservers() {

        val isLoadedObs = isLoaded
            .observeOn(AndroidSchedulers.mainThread())
            .subscribe { finish ->
                XLog.d(TAG,"番組取得完了！: $finish")
                loading.visibility = if (finish) View.GONE else View.VISIBLE
                if (finish) {
                    // データ設定
                    dataSetUp()
                    selectedDataShow(originalIdx)
                }
            }

        val changedIndexObs = changedIndex
            .observeOn(AndroidSchedulers.mainThread())
            .subscribe { idx ->
                if (idx != currentIdx) {
                    XLog.d(TAG,"インデックス変更: $currentIdx --> $idx")
                    currentIdx = idx
                    // 選択したインデクスのデータを表示
                    selectedDataShow(idx)
                }

            }

        val closeBtnObs = RxView.clicks(closeBtn)
            .subscribe {
                dialog.dismiss()
            }
        val backBtnObs = RxView.clicks(backBtn)
            .subscribe {
                matchList?.let {
                    val idx = max(currentIdx - 1, 0)
                    changedIndex.onNext(idx)
                }
            }
        val nextBtnObs = RxView.clicks(nextBtn)
            .subscribe {
                matchList?.let {list ->
                    val idx = min(currentIdx + 1, list.count() -1)
                    changedIndex.onNext(idx)
                }
            }
        val deleteBtnObs = RxView.clicks(deleteBtn)
            .subscribe {
                XLog.d(TAG,"削除通知")
                item.status = -1 // 削除依頼
                onDataPasslistener?.onDataPass(item)
                dialog.dismiss()
            }
        val updateBtnObs = RxView.clicks(updateBtn)
            .subscribe {
                XLog.d(TAG,"更新通知")
                onDataPasslistener?.onDataPass(newItem)
                dialog.dismiss()
            }

        // 全ての subscribe の破棄を登録
        disposeBag.addAll(
            changedIndexObs, isLoadedObs,
            closeBtnObs, backBtnObs, nextBtnObs,
            deleteBtnObs, updateBtnObs
        )
    }

    // 読み込んだ番組データから対象となるデータを抽出してセットアップ
    private fun dataSetUp() {
        if (matchList != null)  return  // 番兵（一度だけ処理）
        val startTime = item.startDt.takeLast(6)
        if (startTime.length == 6) {
            matchList = ttHelper.getMatchingData(item.title, startTime)
            currentIdx = matchList!!.indexOfFirst { it["ft"] == item.startDt }
            XLog.d(TAG, "マッチデータ[count=${matchList?.count()} idx=$currentIdx time=$startTime - ${item.title}]\n$matchList")
            if (currentIdx >= 0) {
                originalIdx = currentIdx
                XLog.d(TAG, "カレントデータ:${matchList!![currentIdx]}")
            }
        }
    }

    // 選択したインデクスのデータを表示
    @SuppressLint("SetTextI18n")
    private fun selectedDataShow(newIdx: Int) {
        // UIパーツの有効無効設定（矢印他…）
        nextBtn.visibility = View.INVISIBLE
        backBtn.visibility = View.INVISIBLE
        matchList?.let {
            if (it.size <= 1)   return@let
            when (newIdx) {
                0 -> {
                    nextBtn.visibility = View.VISIBLE
                }
                it.size -1 -> {
                    backBtn.visibility = View.VISIBLE
                }
                else -> {
                    nextBtn.visibility = View.VISIBLE
                    backBtn.visibility = View.VISIBLE
                }
            }
        }
        val isCurrent = newIdx == originalIdx
        updateBtn.visibility = if (isCurrent) View.INVISIBLE else View.VISIBLE
        deleteBtn.visibility = if (isCurrent) View.VISIBLE else View.INVISIBLE
        // 画面表示
        pageLabel.text = ""
        if (newIdx < 0) {
            matchList?.let {
                if (it.isNotEmpty()) pageLabel.text = "?/${it.size}"
            }
            return
        }
        val program = matchList?.get(newIdx)
        program?.let { data ->
            // MAPアイテムの辞書データからBookingItemを作成
            val bookingItem = BookingItem(
                uuid = item.uuid,
                seqNo = item.seqNo,
                stationId = item.stationId,
                startDt = data["ft"] as String,
                endDt = data["to"] as String,
                title = data["title"] as String,
                bcDate = data["day"] as String,
                bcTime = data["from_to"] as String,
                url = data["url"] as String,
                pfm = data["pfm"] as String,
                imgUrl = data["img"] as String,
                status = 0
            )
            // 更新による同一番組のチェック
            if (updateBtn.visibility == View.VISIBLE) {
                val db = XRadiSnaDB.instance
                if (db.bkExist(bookingItem.stationId, bookingItem.startDt)) {
                    // 同じ番組がカードに既に有る
                    updateBtn.visibility = View.INVISIBLE
                }
            }
            // 画面へ表示
            setDetailsInfo(bookingItem)
            // ページ表示
            pageLabel.text = "${newIdx+1}/${matchList!!.size}"
        }
    }

    // 番組情報をダイアログに設定
    @SuppressLint("SetTextI18n")
    private fun setDetailsInfo(bookingItem: BookingItem) {
        newItem = bookingItem.copy()
        titleLabel.text = bookingItem.title
        stationLabel.text = App.getStationNameById(dialog.context, bookingItem.stationId)
        dateTimeLabel.text = "${bookingItem.bcDate} ${bookingItem.bcTime}"
        pfmLabel.text = bookingItem.pfm
        Picasso.get()
            .load(bookingItem.imgUrl)
            .placeholder(R.drawable.img_loading)
            .error(R.drawable.img_noimage)
            .transform(CropTransformation())
            .into(bannerImg)
        // 番組開始日時により dateTimeLabel のテキストカラー変更
        val date = App.calendar
        var dateStr = App.toYMDHMS(App.calendar)
        if (bookingItem.endDt >= dateStr) {
            // 未来
            dateTimeLabel.setTextColor(ContextCompat.getColor(dialog.context, R.color.colorLabel))
        }
        else {
            // 過去データ
            date.add(Calendar.DAY_OF_MONTH, -7)
            dateStr = App.toYMD(date) + "050000"
            if (bookingItem.startDt < dateStr) {
                // １周間より前
                dateTimeLabel.setTextColor(ContextCompat.getColor(dialog.context, R.color.colorDisableText))
            }
            else {
                // １周間以内
                dateTimeLabel.setTextColor(ContextCompat.getColor(dialog.context, R.color.colorGreenText))
            }
        }
    }

    fun show() {
        dialog.show()
    }

    fun setOnDataPassListener(listener: OnDataPassListener) {
        this.onDataPasslistener = listener
    }

}