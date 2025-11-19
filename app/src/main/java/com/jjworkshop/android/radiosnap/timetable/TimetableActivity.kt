package com.jjworkshop.android.radiosnap.timetable

import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS
import android.text.InputFilter
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.afollestad.materialdialogs.MaterialDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.jakewharton.rxbinding2.view.RxView
import com.jakewharton.rxbinding2.widget.RxTextView
import com.jjworkshop.android.radiosnap.R
import com.jjworkshop.android.radiosnap.XLog
import com.jjworkshop.android.radiosnap.common.CommonActivity
import com.jjworkshop.android.radiosnap.common.model.BookingItem
import com.jjworkshop.android.radiosnap.common.model.StationDB
import com.jjworkshop.android.radiosnap.common.model.StationLocalDB
import com.jjworkshop.android.radiosnap.common.model.XRadiSnaDB
import com.jjworkshop.android.radiosnap.main.MainActivity
import com.jjworkshop.android.radiosnap.timetable.popup.ProgramInfoBottomSheetDialog
import io.reactivex.android.schedulers.AndroidSchedulers
import java.util.concurrent.TimeUnit
import kotlin.math.max

class TimetableActivity : CommonActivity() {

    companion object {
        const val TAG = "TimetableActivity"
    }

    // Presenter
    private val presenter = TimetablePresenter()

    // View
    private val mainView = TimetableView(this)

    // Adapter
    private lateinit var viewAdapter: TimetableListAdapter
    private lateinit var stationViewAdapter: ImageButtonAdapter

    // 曜日変換テーブル
    private val weekStrTbl by lazy {  arrayOf(
        resources.getString(R.string.week_all),
        resources.getString(R.string.week_1),
        resources.getString(R.string.week_2),
        resources.getString(R.string.week_3),
        resources.getString(R.string.week_4),
        resources.getString(R.string.week_5),
        resources.getString(R.string.week_6),
        resources.getString(R.string.week_7)
    )}
    
    // 追加したかどうか
    private var isAdded = false
    
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_timetable)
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

    // レイアウト確定後にする処理（一度だけ）
    override fun initialLayout() {
        if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            // パーミッションが許可されていない場合の処理
            MaterialDialog.Builder(this)
                .title(R.string.NOTICE)
                .content(resources.getString(R.string.need_gps_permission))
                .positiveText(resources.getString(R.string.ENTER))
                .onPositive { _, _ ->
                    // 設定画面を開く
                    val intent = Intent(ACTION_APPLICATION_DETAILS_SETTINGS)
                    val uri = Uri.fromParts("package", packageName, null)
                    intent.data = uri
                    startActivity(intent)
                    Handler(Looper.getMainLooper()).postDelayed({
                        finish()
                    }, 300)
                }
                .negativeText(resources.getString(R.string.CANCEL))
                .build()
                .show()
        }
    }

    // 初期セットアップ
    private fun setup() {
        // カードリストアダプタ設定
        viewAdapter = TimetableListAdapter(this)
        // オブザーバーの設定
        setupObservers()
        // 放送局リストの設定
        setupStationListEnvironment()
        // 番組リストの設定
        setupTimetableListEnvironment()
        // 初期検索条件の画面設定
        mainView.searchEdit.setText(presenter.currentSearchStr)
        val suffix = resources.getString(R.string.week)
        var dateLabel = weekStrTbl[0] + suffix
        presenter.currentWeekStr?.let{
            dateLabel = it + suffix
        }
        mainView.dateLabel.text = dateLabel
        // ビューセットアップ
        mainView.setup()
    }

    // 放送局バナーリストの設定
    @SuppressLint("NotifyDataSetChanged")
    private fun setupStationListEnvironment() {
        val recyclerView = findViewById<RecyclerView>(R.id.tt_station_list)
        recyclerView.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        recyclerView.adapter = ImageButtonAdapter(this) {stationId, position ->
            // タップされた
            showTimeTableOf(stationId, position)
        }
        stationViewAdapter = recyclerView.adapter as ImageButtonAdapter
        // 受信している場所による放送局のデータチェック
        val sldb = StationLocalDB.instance
        val stations = sldb.getAllKeys(this).toList()
        if (stations.isEmpty()) {
            shortMessage(this, R.string.toast_no_station, Toast.LENGTH_LONG)
            return
        }
        else {
            if (viewAdapter.currentStationId == null) {
                viewAdapter.currentStationId = stations[0]
            }
        }
        val currentStationId = viewAdapter.currentStationId!!
        // 放送局のImageButtonを追加
        var firstStationId: String? = null
        for (i in 1..stations.size) {
            val item = sldb.getData(this, stations[i-1])
            item?.let {
                if (firstStationId == null) firstStationId = it.id
                stationViewAdapter.addImageButton(item.logoImgUrl, it.id)
            }
            stationViewAdapter.notifyDataSetChanged()
        }
        // 左右無限スクロールに見せかけるため、あらかじめ右に位置までスクロール
        val startPos = stations.size * 100
        val foundPos = stationViewAdapter.findPositionAfter(startPos, currentStationId) ?: startPos
        XLog.d(TAG, "スクロール:$foundPos")
        recyclerView.scrollToPosition(foundPos)
        showTimeTableOf(currentStationId, foundPos)
    }

    // 番組一覧リストの設定
    @SuppressLint("ClickableViewAccessibility")
    private fun setupTimetableListEnvironment() {
        // カードリスト作成
        val viewManager = LinearLayoutManager(this, LinearLayoutManager.VERTICAL, false)
        mainView.recyclerView = findViewById<RecyclerView>(R.id.tt_timetable_list).apply {
            setHasFixedSize(true)
            layoutManager = viewManager
            adapter = viewAdapter
            addItemDecoration(TimetablePressListDecoration(-12))
        }
        // カードアイテムの追加ボタンタップハンドラー
        viewAdapter.setOnAddClickListener(object : TimetableListAdapter.OnAddClickListener {
            override fun onAddClickListener(view: View, item: ProgramItem, position: Int) {
                addTimetable(item, position)
            }
        })
        // バナーイメージタップハンドラー
        viewAdapter.setOnImageClickListener(object : TimetableListAdapter.OnImageClickListener {
            override fun onImageClickListener(view: View, item: ProgramItem) {
                showProgramInfo(item)
            }
        })
        // スワイプリフレッシュ
        mainView.swRefresh.setOnRefreshListener {
            // カード報更新
            XLog.d(MainActivity.TAG, "カード情報更新[SW]")
            reloadCardData()
        }
        // カード登録件数通知
        val dataCountObs = viewAdapter.dataCount
            .observeOn(AndroidSchedulers.mainThread())
            .subscribe { count ->
                XLog.d(TAG, "カード件数:$count")
                mainView.bImage.visibility = if (count == 0) View.VISIBLE else View.GONE
            }
        disposeBag.add(dataCountObs)
    }

    // オブザーバーの設定
    @SuppressLint("SetTextI18n")
    private fun setupObservers() {

        // 戻るボタン
        val backBtnObs = RxView.clicks(mainView.backBtn)
            .subscribe {
                finish()
            }

        // フィルターボタン
        val filterBtnObs = RxView.clicks(mainView.filterBtn)
            .subscribe {
                presenter.currentSearchStr = null
                presenter.currentWeekStr = null
                reloadCardData()
                mainView.searchEdit.setText("")
                mainView.searchEdit.clearFocus()
                presenter.searchText.onNext("")
                val suffix = resources.getString(R.string.week)
                mainView.dateLabel.text = weekStrTbl[0] + suffix
            }

        // カレンダーボタン
        val dateBtnObs = RxView.clicks(mainView.dateBtn)
            .subscribe {
                showDayOfWeekSelectionDialog()
            }

        val allAddBtnObs = RxView.clicks(mainView.allAddBtn)
            .subscribe {
                addSelectedProgram()
            }

        val cancelBtnObs = RxView.clicks(mainView.cancelBtn)
            .subscribe {
                clearSelectedProgram()
            }

        // 番組表ローディング中
        val isLoadingObs = viewAdapter.isLoading
            .observeOn(AndroidSchedulers.mainThread())
            .subscribe { on ->
                XLog.d(TAG,"番組取得中: $on")
                mainView.loading.visibility = if (on) View.VISIBLE else View.GONE
                mainView.searchEdit.isEnabled = !on
                mainView.dateBtn.isEnabled = !on
                mainView.filterBtn.isEnabled = !on
            }

        // 検索フィルターチェック
        val searchFilterCheckObs = presenter.searchFilterCheck
            .observeOn(AndroidSchedulers.mainThread())
            .subscribe { _ ->
                XLog.d(TAG, "フィルターチェック: T=${presenter.currentSearchStr} W=${presenter.currentWeekStr}")
                val isOff = presenter.currentSearchStr == null && presenter.currentWeekStr == null
                mainView.filterBtn.visibility = if (isOff) View.INVISIBLE else View.VISIBLE
            }

        // 検索文字通知
        val searchTextObs = presenter.searchText
            .observeOn(AndroidSchedulers.mainThread())
            .subscribe { text ->
                XLog.d(TAG, "検索文字: $text")
                presenter.currentSearchStr = text
                reloadCardData()
            }

        // サーチテキストエディット
        mainView.searchEdit.filters = arrayOf<InputFilter>(InputFilter.LengthFilter(50))
        val editorActionsObs = RxTextView.editorActions(mainView.searchEdit)
            .filter { actionId ->
                actionId == EditorInfo.IME_ACTION_DONE || actionId == EditorInfo.IME_ACTION_SEARCH
            }
            .map { mainView.searchEdit.text.toString() }
            .observeOn(AndroidSchedulers.mainThread())
            .subscribe { text ->
                // エンターキーが押されたときの処理
                presenter.searchText.onNext(text)
            }
        val searchEditObs = RxTextView.textChanges(mainView.searchEdit)
            .debounce(300, TimeUnit.MILLISECONDS)
            .map { charSequence -> charSequence.toString() }
            .distinctUntilChanged() // 同じ文字をフィルタリング
            .observeOn(AndroidSchedulers.mainThread())
            .subscribe { text ->
                // クリアボタンの表示／非表示
                mainView.editClearBtn.let {
                    it.visibility = if (text.isEmpty()) View.INVISIBLE else View.VISIBLE
                }
            }

        // サーチテキストエディットクリアボタン
        val editClearBtnObs = RxView.clicks(mainView.editClearBtn)
            .subscribe {
                mainView.searchEdit.text = null
                presenter.searchText.onNext("")
            }

        // 全ての subscribe の破棄を登録
        disposeBag.addAll(backBtnObs, filterBtnObs, dateBtnObs,
            allAddBtnObs, cancelBtnObs,
            searchTextObs, editorActionsObs, searchEditObs, editClearBtnObs,
            isLoadingObs, searchFilterCheckObs
        )
    }

    // カードリストをリロード
    private fun reloadCardData() {
        XLog.d(TAG, "カードリストリロード:${viewAdapter.currentStationId}")
        presenter.searchFilterCheck.onNext(true)
        viewAdapter.loadData(viewAdapter.currentStationId,
                             presenter.currentWeekStr, presenter.currentSearchStr) {
            val count = viewAdapter.itemCount
            viewAdapter.notifyItemRangeChanged(0, count)
            // スワイプリフレッシュを消す
            if (mainView.swRefresh.isRefreshing) {
                mainView.swRefresh.isRefreshing = false
            }
            XLog.d(TAG, "リロード結果: $it　count=$count")
        }
    }

    // 放送局アイコンをタップ
    @SuppressLint("SetTextI18n")
    private fun showTimeTableOf(stationId: String, pos: Int?) {
        XLog.d(TAG, "放送局選択:$stationId")
        viewAdapter.currentStationId = stationId
        // タイトル更新
        val sdb = StationDB.instance
        val name = sdb.getName(this, stationId)
        mainView.titleLabel.text = name + getString(R.string.timetable_title)
        reloadCardData()
        pos?.let { stationViewAdapter.notifyDataSetChangedItem(it) }
    }

    // カレンダーボタンをタップ
    @SuppressLint("SetTextI18n")
    private fun showDayOfWeekSelectionDialog() {
        val suffix = resources.getString(R.string.week)
        val items = weekStrTbl.map { "$it$suffix" }.toTypedArray()
        // デフォルト曜日
        var default = convertWeekStrToWeekNum(presenter.currentWeekStr)
        MaterialAlertDialogBuilder(this, R.style.CustomMaterialDialog)
            .setTitle(resources.getString(R.string.WEEK_PTN))
            .setSingleChoiceItems(items, default) { dialog, which ->
                default = which
                XLog.d(TAG, "曜日:${weekStrTbl[default]}")
                val str = if (default == 0) null else weekStrTbl[default]
                presenter.currentWeekStr = str
                mainView.dateLabel.text = weekStrTbl[default] + suffix
                reloadCardData()
                dialog?.dismiss()
            }
            .show()
    }

    // weekStr から weekNum への変換
    private fun convertWeekStrToWeekNum(input: String?): Int {
        val num = weekStrTbl.indexOf(input)
        XLog.d(TAG, "変換　str=$input -> num:$num")
        return max(0, num)
    }

    // 番組を追加
    @SuppressLint("SetTextI18n")
    private fun addTimetable(item: ProgramItem, position: Int) {
        XLog.d(TAG, "番組追加[$viewAdapter.currentStationId]:title=${item.title}")
        viewAdapter.currentStationId?.let {
            // 追加か削除かモードを判定
            val alreadyAdded = viewAdapter.existBookingItem(it, item.startDt)
            when (alreadyAdded) {
                true -> {
                    // すでにあるので削除
                    viewAdapter.removeBookingItem(it, item.startDt)
                }
                false -> {
                    // 追加のチェック
                    val db = XRadiSnaDB.instance
                    if (db.bkExist(it, item.startDt)) {
                        // すでに存在するの
                        shortMessage(this, R.string.toast_already_bk_err)
                        return
                    }
                    else {
                        viewAdapter.addBookingItem(BookingItem(
                            uuid = "",  // DB追加時に決定
                            seqNo = -1, // DB追加時に決定
                            stationId = it,
                            startDt = item.startDt,
                            endDt = item.endDt,
                            title =item.title,
                            bcDate = item.bcDate,
                            bcTime = item.bcTime,
                            url = item.url,
                            pfm = item.pfm,
                            imgUrl = item.imgUrl,
                            status = 0
                        ))
                    }
                }
            }
            // リストを更新
            viewAdapter.notifyDataSetChangedItem(position)
            // 番組情報の表示／非表示
            mainView.addCountLabel.text = "${viewAdapter.numberOfBookingItem}"
            if (viewAdapter.numberOfBookingItem == 0) {
                animateTopToBottomConstraint(mainView.addInfoFrame)
            }
            else {
                animateBottomToTopConstraint(mainView.addInfoFrame)
            }
        }
    }

    // 選択している番組をカードに追加（DBに追加）
    private fun addSelectedProgram() {
        if (viewAdapter.numberOfBookingItem == 0)   return // 番兵
        isAdded = true
        XLog.d(TAG, "番組をカードに追加: ${viewAdapter.numberOfBookingItem}")
        // Booking テーブルに追加
        val db = XRadiSnaDB.instance
        viewAdapter.bookingItemList.let {
            for(item in it) {
                if (db.bkExist(item.stationId, item.startDt)) {
                    // 本来は無いと思うけど念の為
                    XLog.d(TAG, "番組をカード既に存在: ${item.title}")
                }
                else {
                    db.bkStoreData(item)
                }
            }
        }
        animateTopToBottomConstraint(mainView.addInfoFrame)
        Handler(Looper.getMainLooper()).postDelayed({
            finish()
        }, 500)
    }

    // 選択している番組カードを全てキャンセル
    @SuppressLint("NotifyDataSetChanged")
    private fun clearSelectedProgram() {
        viewAdapter.removeAllBookingItem()
        viewAdapter.notifyDataSetChanged()
        animateTopToBottomConstraint(mainView.addInfoFrame)
    }

    // 番組のURLから番組情報をポップアップ
    private fun showProgramInfo(item: ProgramItem) {
        XLog.d(TAG, "番組情報: ${item.title} - ${item.url}")
        if (item.url.isEmpty()) {
            shortMessage(this, R.string.toast_not_pgm_info)
            return
        }
        val bottomSheetDialog = ProgramInfoBottomSheetDialog(this, item)
        bottomSheetDialog.show()
    }

    private fun exitCheck(callback: () -> Unit) {
        if (isAdded) {
            callback()
            return
        }
        if (viewAdapter.numberOfBookingItem != 0) {
            MaterialDialog.Builder(this)
                .title(R.string.NOTICE)
                .content(resources.getString(R.string.exist_selected_data))
                .positiveText(resources.getString(R.string.YES))
                .onPositive { dlg, _ ->
                    dlg.dismiss()
                    Handler(Looper.getMainLooper()).postDelayed({
                        callback()
                    }, 300)
                }
                .negativeText(resources.getString(R.string.NO))
                .build()
                .show()
        }
        else { callback() }
    }

    override fun finish() {
        exitCheck {
            if (isAdded) {
                val intent = Intent()
                intent.putExtra("ADDED_BOOKING", true)
                setResult(RESULT_OK, intent)
            }
            super.finish()
            viewAdapter.removeAllBookingItem()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) { // APIレベル34以上
                overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, R.anim.top_in, R.anim.bottom_out)
            } else { // APIレベル34未満
                @Suppress("DEPRECATION")
                overridePendingTransition(R.anim.top_in, R.anim.bottom_out)
            }
        }
    }

}