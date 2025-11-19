package com.jjworkshop.android.radiosnap.main

import android.annotation.SuppressLint
import android.Manifest
import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Point
import android.graphics.PorterDuff
import android.location.Location
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewTreeObserver
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.core.app.ActivityOptionsCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.afollestad.materialdialogs.MaterialDialog
import com.jakewharton.rxbinding2.view.RxView
import com.jjworkshop.android.radiosnap.App
import com.jjworkshop.android.radiosnap.R
import com.jjworkshop.android.radiosnap.XLog
import com.jjworkshop.android.radiosnap.common.CommonActivityWithGPS
import com.jjworkshop.android.radiosnap.common.model.BookingItem
import com.jjworkshop.android.radiosnap.common.model.Region
import com.jjworkshop.android.radiosnap.common.model.XRadiSnaDB
import com.jjworkshop.android.radiosnap.main.downloader.AudioConversionService
import com.jjworkshop.android.radiosnap.main.downloader.ProgressViewModel
import com.jjworkshop.android.radiosnap.main.downloader.RadikoDownloader
import com.jjworkshop.android.radiosnap.main.downloader.ViewModelSingleton
import com.jjworkshop.android.radiosnap.main.maintenance.MainMaintenanceActivity
import com.jjworkshop.android.radiosnap.main.popup.DetailsBottomSheetDialog
import com.jjworkshop.android.radiosnap.playlist.PlaylistActivity
import com.jjworkshop.android.radiosnap.playlist.player.MediaPlayerService
import com.jjworkshop.android.radiosnap.settings.SettingsActivity
import com.jjworkshop.android.radiosnap.timetable.TimetableActivity
import io.reactivex.Observable
import io.reactivex.android.schedulers.AndroidSchedulers
import io.reactivex.schedulers.Schedulers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.Calendar

class MainActivity : CommonActivityWithGPS(), DetailsBottomSheetDialog.OnDataPassListener {

    companion object {
        const val TAG = "MainActivity"
        const val useSampleData = false
    }

    // Presenter
    private val presenter = MainPresenter(this)
    // View
    private val mainView = MainView(this)
    // Adapter
    private lateinit var viewAdapter: MainBookingListAdapter
    // ダウンロード通知モデル
    private lateinit var progressViewModel: ProgressViewModel
    // ダウンローダ
    private val downloader = RadikoDownloader(this)
    private var loginErr = false

    private var isAlreadyUseApp = false
    private var allDone = false // 全ての準備が終わった

    private var displayedDownloadList = false   // 起動時にダウンロードリストを表示した

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)
        val rootView = findViewById<View>(R.id.main_view)

        // MediaPlayerの通知モードを設定
        App.currentNotificationMode = App.notificationMode

        // edge-to-edge 対応（API 35 / Android 14）
        ViewCompat.setOnApplyWindowInsetsListener(rootView) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }
        window.isNavigationBarContrastEnforced = false

        // 初めての起動かどうかチェック
        isAlreadyUseApp = isAlreadyUseAppUse()

        // カードリストアダプタ設定
        viewAdapter = MainBookingListAdapter(this)

        rootView.viewTreeObserver.addOnGlobalLayoutListener(object : ViewTreeObserver.OnGlobalLayoutListener {
            override fun onGlobalLayout() {
                XLog.d(TAG, "レイアウト完了")
                // リスナーを削除
                rootView.viewTreeObserver.removeOnGlobalLayoutListener(this)
            }
        })

        // 準備完了までスプラッシュを表示
        val content: View = findViewById(android.R.id.content)
        content.viewTreeObserver.addOnPreDrawListener(
            object : ViewTreeObserver.OnPreDrawListener {
                override fun onPreDraw(): Boolean {
                    return if (allDone) {
                        // The content is ready; start drawing.
                        content.viewTreeObserver.removeOnPreDrawListener(this)
                        true
                    } else {
                        // The content is not ready; suspend.
                        false
                    }
                }
            }
        )

        // LiveDataを管理するためのViewModelをインタンス化
        progressViewModel = ViewModelProvider(this)[ProgressViewModel::class.java]
        ViewModelSingleton.progressViewModel = progressViewModel

    }

    // レイアウト確定後にする処理（一度だけ）
    override fun initialLayout() {
        // 画面サイズを保存しておく（色々便利なので）
        val windowMetrics = this.windowManager.currentWindowMetrics
        App.windowSize = Point(windowMetrics.bounds.width(), windowMetrics.bounds.height())
        XLog.d(TAG, "windowSize %d - %d".format(App.windowSize!!.x, App.windowSize!!.y))
        presenter.oneTimeFlg.onNext(true)
        // アプリニュースの最終投稿日チェック
        presenter.checkAppNewsDate()
    }

    override fun onPause() {
        super.onPause()
        XLog.d(TAG, "onPause")
    }

    override fun onResume() {
        super.onResume()
        XLog.d(TAG, "onResume")
        if (allDone) {
            // 全ての準備が終わったときになにか処理があればここに記述
            // １日１度クーポン追加
            if (App.numberOfDownloadCoupon < App.MAX_COUPON) {
                presenter.runOncePerDay(this) {
                    var cnt = App.DAILY_COUPON
                    if (mainView.donationBtn.visibility == View.GONE || App.preferentialMode) {
                        cnt = App.MAX_COUPON - App.numberOfDownloadCoupon
                    }
                    mainView.updateNumberOfDownloadCoupon(cnt)
                    XLog.d(TAG, "Dailyクーポン $cnt 枚追加！")
                }
            }
            mainView.showNumberOfDownloadCoupon()
            // アプリニュースの最終投稿日チェック
            presenter.checkAppNewsDate()
        }
        else {
            // 起動時にダウンロードリスト表示
            if (App.showDownloadListWhenStart &&
                !displayedDownloadList &&
                !isSpecificActivityVisible(this, TimetableActivity::class.java) &&
                !isSpecificActivityVisible(this, PlaylistActivity::class.java) &&
                !isSpecificActivityVisible(this, SettingsActivity::class.java))
            {
                presenter.show1StDownloadList.onNext(true)
            }
        }
        // サービスの稼働中をチェック
        val isServiceRunning = AudioConversionService.isRunning(this)
        XLog.d(TAG, "サービスの稼働中？: $isServiceRunning")
        // デバイスがサスペンドしていたときのダウンロードの後始末
        downloadCleanup(isServiceRunning)
    }

    override fun onDestroy() {
        super.onDestroy()
        // アクティビティ終了時にRunnableを削除
        // handler.removeCallbacks(runnable)
        // サービスを停止
        stopService(Intent(this, MediaPlayerService::class.java))
    }

    // パーミッションのチェック
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    override fun checkAdditionalPermission(permissions: ArrayList<String>) {
        // メディアAUDIOへの権限
        if (ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            XLog.d(TAG, "メディアAUDIO許可(Already)")
        } else {
            // 拒否していた場合
            permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // パーミッションリクエスト結果の受け取り
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_PERMISSION) {
            for ((idx, permission) in permissions.withIndex()) {
                if (permission == Manifest.permission.POST_NOTIFICATIONS) {
                    if (grantResults[idx] == PackageManager.PERMISSION_GRANTED) {
                        XLog.d(TAG, "通知許可(User resulted)")
                    } else {
                        XLog.d(TAG, "通知拒否(User resulted)")
                    }
                }
            }
        }
    }

    // 最初の起動かどうかチェック
    private fun isAlreadyUseAppUse(): Boolean {
        val prefs = this.getSharedPreferences(App.APP_PREFS, Context.MODE_PRIVATE)
        val isAlreadyUseApp = prefs.getBoolean(App.IS_ALREADY_PREF, false)
        if (!isAlreadyUseApp) {
            // 利用中にする
            val editor = prefs.edit()
            editor.putBoolean(App.IS_ALREADY_PREF, true)
            editor.apply()
            // v1.0.2-R14 初回のログインDialogを出さない
            App.radikoLoginInfo = "\t"
        }
        return isAlreadyUseApp
    }

    // 初期セットアップ
    @SuppressLint("BatteryLife")
    override fun setup(savedInstanceState: Bundle?) {
        // DBの初期設定
        val db = XRadiSnaDB.instance
        repairCardItem()
        // カード更新タイムStamp初期設定
        App.lastWeatherCheckTime = System.currentTimeMillis()
        // オブザーバーの設定
        setupObservers()
        // サンプルデータ挿入チェック
        checkToNeedSampleData(db) {
            // 放送局コードを読み込み設定
            presenter.getAllStationAndSave(this) {
                // ダウンロード予約リストの設定
                XLog.d(TAG, "放送局データ取得:$it")
                setupBookingListEnvironment()
            }
        }
        // オンラインチェック
        checkOffline()
        // ビューセットアップ
        mainView.setup()
        mainView.showLicenseUser(App.licenseKey)
        mainView.showNumberOfDownloadCoupon()
        // バッテリー最適化の状態を確認
        /* ダウンロードをServiceとしたので、この設定は不要となる
        val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        if (!powerManager.isIgnoringBatteryOptimizations(packageName)) {
            val intent = Intent(ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
            intent.data = Uri.parse("package:$packageName")
            startActivity(intent)
        }
        */
        // セットアップ完了
        allDone = true
    }

    // サンプルデータ挿入チェック
    private fun checkToNeedSampleData(db: XRadiSnaDB, callback: () -> Unit) {
        val dataCount = db.bkNumberOfData
        XLog.d(TAG, "予約データ数:$dataCount")
        if (!isAlreadyUseApp && dataCount == 0 && useSampleData) {
            XLog.d(TAG, "サンプルデータ挿入!!")
            val handler = Handler(Looper.getMainLooper())
            Thread {
                // サンプルデータを挿入（スレッドで処理）
                val today = App.getTodayWithoutTime()
                val dayOfWeek = today.get(Calendar.DAY_OF_WEEK)
                // 日曜日データ
                var daysToSubtract = if (dayOfWeek == Calendar.SUNDAY) 7 else dayOfWeek - Calendar.SUNDAY
                val lastSunday = today.clone() as Calendar
                lastSunday.add(Calendar.DAY_OF_MONTH, -daysToSubtract)
                db.bkStoreData(
                    "LFR",
                    App.toYMD(lastSunday) + "223000",
                    App.toYMD(lastSunday) + "230000",
                    "みちょパラ",
                    App.toMdE(lastSunday) + "",
                    "22時30分〜23時00分",
                    "https://www.1242.com/michopa/",
                    "池田美優",
                    "https://program-static.cf.radiko.jp/khedijkis6.jpg",
                    0
                )
                db.bkStoreData(
                    "FMT",
                    App.toYMD(lastSunday) + "170000",
                    App.toYMD(lastSunday) + "175500",
                    "NISSAN あ、安部礼司 ～BEYOND THE AVERAGE～",
                    App.toMdE(lastSunday) + "",
                    "17時00分〜17時55分",
                    "https://www.tfm.co.jp/abe/",
                    "安部礼司",
                    "https://program-static.cf.radiko.jp/mwhj02cc9r.png",
                    0
                )
                // 月曜日データ
                daysToSubtract = if (dayOfWeek == Calendar.MONDAY) 7 else dayOfWeek - Calendar.MONDAY
                val lastMonday = today.clone() as Calendar
                lastMonday.add(Calendar.DAY_OF_MONTH, -daysToSubtract)
                val nextDay = lastMonday.clone() as Calendar
                nextDay.add(Calendar.DAY_OF_MONTH, 1)
                db.bkStoreData(
                    "TBS",
                    App.toYMD(nextDay) + "010000",
                    App.toYMD(nextDay) + "030000",
                    "JUNK 伊集院光・深夜の馬鹿力）",
                    App.toMdE(lastMonday) + "",
                    "25時00分〜27時00分",
                    "https://www.tbsradio.jp/junk/",
                    "伊集院光",
                    "https://program-static.cf.radiko.jp/03vpfhnnfg.jpg",
                    0
                )
                // 火曜日データ
                db.bkStoreData(
                    "LFR",
                    App.toYMD(nextDay) + "173000",
                    App.toYMD(nextDay) + "180000",
                    "伊集院光のタネ",
                    App.toMdE(nextDay) + "",
                    "17時30分〜18時00分",
                    "https://www.1242.com/ij/",
                    "伊集院光",
                    "https://program-static.cf.radiko.jp/zxdrhk7jgr.jpg",
                    0
                )
                handler.post {
                    // メインスレッド処理
                    callback()
                }
            }.start()
        }
        else {
            callback()
        }
    }

    // ダウンロード予約リスト（viewManager）の設定
    @SuppressLint("ClickableViewAccessibility")
    private fun setupBookingListEnvironment() {
        // カードリスト作成
        val viewManager = LinearLayoutManager(this, LinearLayoutManager.VERTICAL, false)
        viewAdapter.loadData()
        mainView.recyclerView = findViewById<RecyclerView>(R.id.main_booking_list).apply {
            setHasFixedSize(true)
            layoutManager = viewManager
            adapter = viewAdapter
            addItemDecoration(MainPressListDecoration(-12))
        }
        // カードアイテムのダウンロードボタンタップハンドラー
        viewAdapter.setOnDownloadClickListener(object : MainBookingListAdapter.OnDownloadClickListener {
            override fun onDownloadClickListener(view: View, id: String) {
                // ダウンロードorプレイ - ボタンタップ
                if (!showDownloadListAndPlay(id)) {
                    // プレイでなければ、ダウンロード処理
                    checkRadikoLogin(id)
                }
            }
        })
        // カードアイテムの詳細ボタンタップハンドラー
        viewAdapter.setOnDetailClickListener(object : MainBookingListAdapter.OnDetailClickListener {
            override fun onDetailClickListener(view: View, id: String) {
                // カードの詳細表示
                showItemDetailDialog(id)
            }
        })
        // スワイプリフレッシュ
        mainView.swRefresh.setOnRefreshListener {
            // カード情報更新
            XLog.d(TAG, "カード情報更新[SW]")
            repairCardItem()
            reloadCardData()
        }
        // カード登録件数通知
        val dataCountObs = viewAdapter.dataCount
            .observeOn(AndroidSchedulers.mainThread())
            .subscribe { count ->
                XLog.d(TAG, "カード件数:$count")
                when(count) {
                    in 0..0 -> {    // １枚でもあるとブリンクしない（枚数かえるには右の数値）
                        mainView.blinkText(800L, 1000L)
                    }
                    else -> {
                        mainView.blinkText(-1, 0)
                    }
                }
                mainView.bImage.visibility = if (count == 0) View.VISIBLE else View.GONE
            }
        disposeBag.add(dataCountObs)
    }

    // オブザーバーの設定
    private fun setupObservers() {

        // デバイスのオンライン通知
        val offLineObs = offLine
            .observeOn(Schedulers.newThread())
            .subscribe { offline ->
                XLog.d(TAG, "デバイス:${if (offline) "オフライン" else "オンライン"}")
                if (offline) {
                    Handler(Looper.getMainLooper()).post {
                        // メインスレッドで処理
                        mainView.offlineInformation()
                    }
                }
                else {
                    // VPNチェック
                    if (isVpnConnected(this)) {
                        Handler(Looper.getMainLooper()).postDelayed({
                            shortMessage(this, R.string.toast_vpn_info, Toast.LENGTH_LONG)
                        }, 1000)
                    }
                }
            }
        val cannotCheckOnlineObs = presenter.cannotCheckOnline
            .observeOn(AndroidSchedulers.mainThread())
            .subscribe {
                // 通信状態を確認できません、アプリを再起動してみて下さい
                MaterialDialog.Builder(this)
                    .title(R.string.NOTICE)
                    .content(R.string.can_not_check_online)
                    .positiveText(R.string.YES)
                    .show()
            }

        // 現在地取得
        val canGetCurrentLocationObs = Observable.combineLatest(
            allowedGps, offLine) { v1, v2 -> v1 && !v2}
            .subscribe { on ->
                XLog.d(TAG, "現在地取得:$on")
                if (on) {
                    updateGPS()
                }
                else {
                    shortMessage(this, R.string.toast_not_allow_gps)
                    mainView.prefLabel.text = resources.getString(R.string.UNKNOWN)
                }
                // 初回メッセージ
                showConfirmDialog()
            }

        // プレイリストボタン
        val playlistBtnObs = RxView.clicks(mainView.playlistBtn)
            .subscribe {
                showPlaylist()
            }
        val playListBtnObs = RxView.clicks(mainView.playListBtn)
            .subscribe {
                showPlaylist()
            }

        // 設定ボタン
        val settingsBtnObs = RxView.clicks(mainView.settingsBtn)
            .subscribe {
                showSettings()
            }

        // カード入れ替えボタン
        val swapBtnObs = RxView.clicks(mainView.swapBtn)
            .subscribe {
                mainView.toTopCard()
                Handler(Looper.getMainLooper()).postDelayed({
                    showMaintenance()
                }, 500)
            }

        // ダウンロード中断ボタン
        val stopBtnObs = RxView.clicks(mainView.stopBtn)
            .subscribe {
                downloadCancel()
            }

        // donationボタン
        val donationBtnObs = RxView.clicks(mainView.donationBtn)
            .subscribe {
                showDonation()
            }

        // 番組追加ボタン（＋ボタン）
        val plusBtnObs = RxView.clicks(mainView.plusBtn)
            .subscribe {
                showTimetable()
            }

        // ダウンロード中の進捗通知
        progressViewModel.progressLiveData.observe(this) { p ->
            updateDownloadProgress(p)
        }

        //  ダウンローダーの稼働数を通知
        val runningCountObs = presenter.runningCount
            .observeOn(AndroidSchedulers.mainThread())
            .subscribe { cnt ->
                XLog.d(TAG, "ダウンロードキュー:$cnt - [${AudioConversionService.requestQueue.size}]")
                // ダウンロード中は色々できなくする
                val isIdle = cnt == 0
                mainView.swRefresh.isEnabled = isIdle
                mainView.stopBtn.visibility = if (isIdle) View.INVISIBLE else View.VISIBLE
                mainView.swapBtn.visibility = if (!isIdle) View.GONE else View.VISIBLE
                mainView.settingsBtn.visibility = if (!isIdle) View.GONE else View.VISIBLE
                mainView.donationBtn.isEnabled = isIdle
                mainView.donationBtn.alpha = if (isIdle) 1.0f else 0f
                if (cnt == 0) {
                    // 念の為プログレスバーを全て消す
                    hideAllProgressBar()
                }
            }

        // 番組追加時の更新リクエスト（複合条件の完了チェック）
        val finishedLoadingsObs = Observable.combineLatest(
            presenter.reloadRequest,
            presenter.runningCount) { v1, v2 -> v1 && v2 == 0 }
            .subscribe{ finished ->
                XLog.d(TAG, "リロードリクエスト:$finished")
                if (finished) {
                    reloadCardData()
                    mainView.toTopCard()
                }
            }

        val show1StDownloadListObs = presenter.show1StDownloadList
            .observeOn(AndroidSchedulers.mainThread())
            .subscribe { _ ->
                XLog.d(TAG, "ダウンロード一覧表示リクエスト:$displayedDownloadList")
                displayedDownloadList = true
                showPlaylist()
            }

        val specialUserObs = presenter.specialUser
            .observeOn(AndroidSchedulers.mainThread())
            .subscribe { on ->
                // スペシャルユーザー
                App.preferentialMode = on
                XLog.d(TAG, "スペシャルUSER:$on")
            }

        val appNewsExistObs = presenter.appNewsExist
            .observeOn(AndroidSchedulers.mainThread())
            .subscribe { on ->
                // アプリの最新ニュース有無
                mainView.settingsBtn.setColorFilter(
                    ContextCompat.getColor(
                        this@MainActivity,
                        if (on) R.color.colorOrangeText else R.color.colorLabel
                    ), PorterDuff.Mode.SRC_IN
                )
            }

        // 全ての subscribe の破棄を登録
        disposeBag.addAll(
            offLineObs, cannotCheckOnlineObs, canGetCurrentLocationObs,
            playlistBtnObs, playListBtnObs, settingsBtnObs, swapBtnObs, stopBtnObs, donationBtnObs, plusBtnObs,
            runningCountObs, finishedLoadingsObs, show1StDownloadListObs,
            specialUserObs, appNewsExistObs
        )
    }

    // 位置情報を即時更新
    private  fun updateGPS() {
        // 位置情報取得開始（60分毎）
        stopLocationUpdates()
        setupLocationClient()
        startLocationUpdates()
    }

    // 位置情報の取得
    override fun onLocation(location: Location) {
        super.onLocation(location)
        XLog.d(TAG, "現在位置: ${location.latitude} - ${location.longitude}")
        // 現在位置から放送局をセットアップ
        getStationData(location) {
            // 都道府県表示
            mainView.prefLabel.text = it ?: resources.getString(R.string.UNKNOWN)
        }
    }

    // 放送局をセットアップ（Appに保管）
    private fun getStationData(location: Location, callback: (String?) -> Unit) {
        // 現在位置から都道府県情報を取得
        presenter.getRegionCodeAt(location.latitude, location.longitude) {region: Region? ->
            region?.also{
                XLog.d(TAG, "都道府県情報を取得: ${it.name} - ${checkThread()}")
                callback(it.name)
                if (App.region?.pcd != region.pcd) {
                    App.region = region
                    // 都道府県情報から放送局データを取得
                    presenter.getStationListAt(this, region) { isOk ->
                        if (isOk) {
                            XLog.d(TAG, "放送局データを取得: region=${region.pcd} - ${checkThread()}")
                            // ブッキングリストの放送局名を更新
                            val count = viewAdapter.itemCount
                            viewAdapter.notifyItemRangeChanged(0, count)
                        }
                    }
                }
            } ?: run {
                callback(null)
            }
        }
    }

    // カードリストをリロード
    private fun reloadCardData() {
        XLog.d(TAG, "カードリストリロード")
        if (presenter.runningCount.value!! > 0) return  // 番兵
        viewAdapter.loadData()
        val count = viewAdapter.itemCount
        viewAdapter.notifyItemRangeChanged(0, count)
        // カード更新タイムStamp更新
        App.lastWeatherCheckTime = System.currentTimeMillis()
        // スワイプリフレッシュを消す
        if (mainView.swRefresh.isRefreshing) {
            mainView.swRefresh.isRefreshing = false
        }
        // リクエストを落としておく
        presenter.reloadRequest.onNext(false)
    }

    // エラー等で中断した場合のカードデータを修復
    private fun repairCardItem() {
        val db = XRadiSnaDB.instance
        val list = db.bkGetAll()
        for (uuid in list) {
            db.bkGetItem(uuid)?.let {
                val fileName = App.makeDlFileName(it.stationId, it.startDt)
                val exists = RadikoDownloader.isFileExists(this, fileName)
                when (it.status) {
                    // ダウンロード済
                    1 -> {
                        // ファイルが内場合はエラー
                        if (!exists) { db.bkUpdateStatus(it.uuid, 9) } else {}
                    }
                    // キャンセル、ダウロード中、エラーはここで予約に戻す
                    2,8,9 -> {
                        db.bkUpdateStatus(it.uuid, 0)
                    }
                    else -> {}
                }
            }
        }
    }

    // デバイスがサスペンドしていたときのダウンロードの後始末
    private fun downloadCleanup(isRunning: Boolean) {
        if (mainView.stopBtn.visibility == View.VISIBLE) {
            if (isRunning) {
                // サスペンド復帰してもまだダウンロード中
                XLog.d(TAG, "サスペンド中にダウンロード未完有り")
                // 部分的に終わっているダウンロードのプログレスを消す
                val db = XRadiSnaDB.instance
                val list = db.bkGetAll()
                for (uuid in list) {
                    db.bkGetItem(uuid)?.let {
                        if (it.status == 1 || it.status == 9) {
                            // ダウンロード中だったのだ何かは分からないので済とエラーをリフレッシュする
                            viewAdapter.getItemPosition(it.uuid)?.let { position ->
                                viewAdapter.notifyDataSetChangedItem(position)
                            }
                        }
                    }
                }
                // クーポンの数を表示を更新
                mainView.showNumberOfDownloadCoupon()
            } else {
                // サスペンド中に全てのダウンロードが終わった
                XLog.d(TAG, "サスペンド中に全てのダウンロード完了")
                presenter.resetRunningCount()
                reloadCardData()
            }
        }

    }

    // 初回起動時の確認メッセージ（個人利用だけよみたいな）
    private fun showConfirmDialog() {
        if (App.showConfirmDialog) {
            MaterialDialog.Builder(this)
                .title(R.string.NOTICE)
                .content(resources.getString(R.string.first_msg))
                .positiveText(resources.getString(R.string.CLOSE))
                .checkBoxPrompt(resources.getString(R.string.confirmed), false) { _, on ->
                    XLog.d(TAG, "初回起動✓:$on")
                    App.showConfirmDialog = !on
                }
                .build()
                .show()
        }
    }

    // ドネーション依頼ダイアログ
    private fun showDonation() {
        MaterialDialog.Builder(this)
            .title(R.string.dn_title)
            .content(R.string.dn_content)
            .positiveText(R.string.DONATE)
            .onPositive { dialog, _ ->
                dialog.dismiss()
                Handler(Looper.getMainLooper()).postDelayed({
                    // 少し遅延
                    donation()
                }, 300)
            }
            .negativeText(R.string.ATODE)
            .onNegative { dialog, _ ->
                dialog.dismiss()
            }
            .build()
            .show()
    }
    // ドネーションメール作成ダイアログ
    private fun donation() {
        MaterialDialog.Builder(this)
            .title(R.string.dn_mail_title)
            .content(R.string.dn_mail_content)
            .positiveText(R.string.SEND)
            .onPositive { dialog, _ ->
                dialog.dismiss()
                sendEmailViaGmail()
            }
            .negativeText(R.string.CANCEL)
            .onNegative { dialog, _ ->
                dialog.dismiss()
            }
            .build()
            .show()
    }
    // Gmailを開いてドネーションメールを表示
    private fun sendEmailViaGmail() {
        // TODO: URL設定（<your site>はSAMPLE）
        val recipientEmail = "info@<your site>.com"
        val subject = "らじすなドネーション"
        val body = "「らじすな」のドネーションの申し込みをします。"

        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "message/rfc822"
            putExtra(Intent.EXTRA_EMAIL, arrayOf(recipientEmail))
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, body)
            setPackage("com.google.android.gm") // Gmailのパッケージ名を指定
        }

        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            // Gmailがインストールされていない場合のフォールバック
            startActivity(Intent.createChooser(intent, "メールアプリを選択"))
        }
    }

    // カードメンテナンス面表示
    private fun showMaintenance() {
        val intent = Intent(this, MainMaintenanceActivity::class.java)
        val options = ActivityOptionsCompat.makeCustomAnimation(this, R.anim.fade_in, R.anim.fade_out)
        maintenanceResultLauncher.launch(intent, options)
    }
    private val maintenanceResultLauncher: ActivityResultLauncher<Intent> =
        registerForActivityResult(
            ActivityResultContracts.StartActivityForResult()
        ) { result: ActivityResult ->
            // カードメンテナンス画面からの戻り
            if (result.resultCode == RESULT_OK) {
                result.data?.let {
                    // 変更があった
                    XLog.d(TAG,"MainMaintenance: 更新")
                    reloadCardData()
                    Handler(Looper.getMainLooper()).postDelayed({
                        mainView.toTopCard()
                    }, 200)
                }
            }
        }

    // ダウンロード一覧画面表示
    private fun showPlaylist() {
        val intent = Intent(this, PlaylistActivity::class.java)
        val options = ActivityOptionsCompat.makeCustomAnimation(this, R.anim.right_in, R.anim.left_out)
        playlistResultLauncher.launch(intent, options)
    }
    private val playlistResultLauncher: ActivityResultLauncher<Intent> =
        registerForActivityResult(
            ActivityResultContracts.StartActivityForResult()
        ) { result: ActivityResult ->
            // ダウンロード一覧画面からの戻り
            if (result.resultCode == RESULT_OK) {
                result.data?.let {
                    // 削除があった
                    if (presenter.runningCount.value!! > 0) {
                        // ダウンロード中のため更新リクエスト
                        shortMessage(this, R.string.toast_after_reload, Toast.LENGTH_LONG)
                        presenter.reloadRequest.onNext(true)
                    }
                    else {
                        reloadCardData()
                    }
                }
            }
        }

    // 番組一覧画面表示
    private fun showTimetable() {
        val intent = Intent(this, TimetableActivity::class.java)
        val options = ActivityOptionsCompat.makeCustomAnimation(this, R.anim.bottom_in, R.anim.top_out)
        timetableResultLauncher.launch(intent, options)
    }
    private val timetableResultLauncher: ActivityResultLauncher<Intent> =
        registerForActivityResult(
            ActivityResultContracts.StartActivityForResult()
        ) { result: ActivityResult ->
            // 番組一覧画面からの戻り
            if (result.resultCode == RESULT_OK) {
                result.data?.let {
                    // 追加があった
                    if (presenter.runningCount.value!! > 0) {
                        // ダウンロード中のため更新リクエスト
                        shortMessage(this, R.string.toast_after_reload, Toast.LENGTH_LONG)
                        presenter.reloadRequest.onNext(true)
                    }
                    else {
                        reloadCardData()
                        mainView.toTopCard()
                    }
                }
            }
        }

    // 設定画面表示
    private fun showSettings() {
        val intent = Intent(this, SettingsActivity::class.java)
        val options = ActivityOptionsCompat.makeCustomAnimation(this, R.anim.right_in, R.anim.left_out)
        settingsResultLauncher.launch(intent, options)
    }
    private val settingsResultLauncher: ActivityResultLauncher<Intent> =
        registerForActivityResult(
            ActivityResultContracts.StartActivityForResult()
        ) { _: ActivityResult ->
            // 設定画面からの戻り
            viewAdapter.forceLoadData()
            // ライセンスユーザー情報更新
            mainView.showLicenseUser(App.licenseKey)   // ライセンスユーザー情報更新
        }

    // radikoのログイン登録チェック
    private fun checkRadikoLogin(id: String) {
        if (App.numberOfDownloadCoupon <= 0) {
            // クーポン数が足りない
            MaterialDialog.Builder(this)
                .content(R.string.download_coupon_0)
                .positiveText(R.string.CLOSE)
                .show()
            return
        }
        val remaining = App.numberOfDownloadCoupon - presenter.runningCount.value!!
        if (remaining <= 0) {
            // 予約数がクーポンに達した
            shortMessage(this, R.string.toast_max_dl_over)
            return
        }
        // ダウンロード開始（エラーだった場合は確認ダイアログ）
        if (loginErr) {
            MaterialDialog.Builder(this)
                .title(R.string.NOTICE)
                .content(resources.getString(R.string.login_err_msg))
                .positiveText(resources.getString(R.string.RE_LOGIN))
                .onPositive { dlg, _ ->
                    dlg.dismiss()
                    Handler(Looper.getMainLooper()).postDelayed({
                        downloadBookingItem(id, "", "")
                    }, 300)
                }
                .negativeText(resources.getString(R.string.CANCEL))
                .onNegative { dlg , _ ->
                    dlg.dismiss()
                }
                .build()
                .show()
        }
        else {
            downloadBookingItem(id, "", "")
            return
        }
    }

    // 番組のダウンロード
    private fun downloadBookingItem(id: String, mail: String, psw: String) {
        loginErr = false
        val db = XRadiSnaDB.instance
        val item = db.bkGetItem(id)
        item?.let {
            // ダウンロードするファイル名を組み立て
            val fileName = App.makeDlFileName(it.stationId, it.startDt)
            XLog.d(TAG,"DL: $fileName")
            // Bookingテーブルを更新（処理中）
            db.bkUpdateStatus(it.uuid, 8)
            // ダウンロード開始
            downloader.downloadRequest(mail, psw, item, fileName)
            presenter.updateRunningCount(1)
            val pos = viewAdapter.getItemPosition(item.uuid)
            pos?.let {
                Handler(Looper.getMainLooper()).postDelayed({
                    // 少し遅延してからカード更新
                    viewAdapter.notifyDataSetChangedItem(it)
                }, 300)
            }
        }
    }

    // ダウンロードの進捗表示他
    private fun updateDownloadProgress(dp: DlProgress) {
        val pos = viewAdapter.getItemPosition(dp.id)
        pos?.let {
            val vh = mainView.recyclerView?.findViewHolderForAdapterPosition(pos) as? MainBookingListViewHolder
            vh?.let {
                when {
                    dp.progress == RadikoDownloader.FINISH_DOWNLOAD -> {
                        // ダウンロード完了
                        presenter.updateRunningCount(-1)
                        vh.loadingProgress.visibility = View.INVISIBLE
                        vh.loadingProgress.progress = 0
                        vh.downloadBtn.visibility = View.INVISIBLE
                        vh.downloadBtnBg.visibility = View.INVISIBLE
                        vh.detailBtn.visibility = View.VISIBLE
                        Handler(Looper.getMainLooper()).postDelayed({
                            mainView.showNumberOfDownloadCoupon()
                            viewAdapter.notifyDataSetChangedItem(pos)
                            if (!AudioConversionService.isRunning(this)) {
                                // サスペンド中にこの通知が来ないことがあるので
                                // このタイミングでダウンロード中を０にリセットしている
                                presenter.resetRunningCount()
                            }
                        }, 1000)
                    }
                    dp.progress == RadikoDownloader.FINISH_DOWNLOAD_CANCEL -> {
                        // ダウンロードキャンセル
                        presenter.updateRunningCount(-1)
                        vh.loadingProgress.visibility = View.INVISIBLE
                        vh.loadingProgress.progress = 0
                        vh.downloadBtn.visibility = View.VISIBLE
                        vh.downloadBtnBg.visibility = View.VISIBLE
                        vh.detailBtn.visibility = View.VISIBLE
                        viewAdapter.notifyDataSetChangedItem(pos)
                    }
                    dp.progress < 0 -> {
                        // エラーケース
                        presenter.updateRunningCount(-1)
                        loginErr = true
                        if (dp.progress == RadikoDownloader.FINISH_LOGIN_ERR){
                            shortMessage(this, R.string.toast_login_err2)
                        }
                        else {
                            shortMessage(this, R.string.toast_download_err)
                        }
                        vh.loadingProgress.visibility = View.INVISIBLE
                        vh.loadingProgress.progress = 0
                        vh.downloadBtn.visibility = View.VISIBLE
                        vh.downloadBtnBg.visibility = View.VISIBLE
                        vh.detailBtn.visibility = View.VISIBLE
                        viewAdapter.notifyDataSetChangedItem(pos)
                    }
                    else -> {
                        // 進捗を通知
                        if (vh.loadingProgress.visibility == View.INVISIBLE) {
                            vh.loadingProgress.visibility = View.VISIBLE
                        }
                        vh.loadingProgress.progress = dp.progress
                        vh.downloadBtn.visibility = View.INVISIBLE
                        vh.downloadBtnBg.visibility = View.INVISIBLE
                        vh.detailBtn.visibility = View.INVISIBLE
                        // XLog.d(TAG, "ダウンロード中: ${dp.progress}%")
                    }
                }

            }
        }
    }

    // ダウンロード中の処理をキャンセル
    private fun downloadCancel() {
        if (!AudioConversionService.isRunning(this)) {
            // サービスが稼働していない（とりあえず念の為）
            presenter.resetRunningCount()   // これで全てのプログレスバーも消える
            return
        }
        // バックグラウンドで動いているダウンロードをキャンセル
        downloader.cancelDownload()
        Handler(Looper.getMainLooper()).postDelayed({
            // 少し遅延してから
            presenter.resetRunningCount()
            // 残っているプログレスをすべて消す
            val db = XRadiSnaDB.instance
            for (pos in 0 until viewAdapter.itemCount) {
                val vh =
                    mainView.recyclerView?.findViewHolderForAdapterPosition(pos) as? MainBookingListViewHolder
                vh?.let {
                    val uuid = viewAdapter.currentList[pos]
                    db.bkGetItem(uuid)?.let { item ->
                        if (item.status == 8) {
                            it.loadingProgress.visibility = View.INVISIBLE
                            it.loadingProgress.progress = 0
                            it.downloadBtn.visibility = View.VISIBLE
                            it.downloadBtnBg.visibility = View.VISIBLE
                            it.detailBtn.visibility = View.VISIBLE
                        }
                    }
                }
            }
            shortMessage(this, R.string.toast_download_all_cancel)
        }, 1000)
    }

    // プログレスをすべて消す
    private fun hideAllProgressBar() {
        for (pos in 0 until viewAdapter.itemCount) {
            val vh =
                mainView.recyclerView?.findViewHolderForAdapterPosition(pos) as? MainBookingListViewHolder
            vh?.let {
                it.loadingProgress.visibility = View.INVISIBLE
                it.loadingProgress.progress = 0
            }
        }
    }

    // ダウンロード一覧画面へ遷移後に再生（現在未使用）
    private fun showDownloadListAndPlay(id: String): Boolean {
        val db = XRadiSnaDB.instance
        val item = db.bkGetItem(id)
        item?.let {
            val fileName = App.makeDlFileName(it.stationId, it.startDt)
            if (it.status == 1 &&
                db.dlExist(item.stationId, item.startDt) != null &&
                RadikoDownloader.isFileExists(this, fileName)) {
                // ファイルが存在する場合のみ
                // （Bookingがダウンロード済になっていて、Downloadテーブルにデータがある場合）
                XLog.d(TAG, "ダウンロード一覧へ遷移＆再生")
                // 現在未使用だけど、連件するなら、ここでパラメタを渡して画面遷移
                return true
            }
        }
        return false
    }

    // カードの詳細表示（編集や削除等）
    private fun showItemDetailDialog(id: String) {
        val db = XRadiSnaDB.instance
        val item = db.bkGetItem(id)
        item?.let {
            XLog.d(TAG, "カードの詳細POPUP:title=${it.title}")
            val bottomSheetDialog = DetailsBottomSheetDialog(this, it)
            bottomSheetDialog.onCancelListener = object : DetailsBottomSheetDialog.OnCancelListener,
                SearchManager.OnCancelListener {
                override fun onCancel() {
                    XLog.d(TAG,"カードの詳細表示:キャンセル")
                }
            }
            bottomSheetDialog.onDismissListener = object : DetailsBottomSheetDialog.OnDismissListener {
                override fun onDismiss() {
                    // 閉じる時の処理を記述
                    XLog.d(TAG, "カードの詳細表示:Dismiss")
                }
            }
            bottomSheetDialog.setOnDataPassListener(this)
            bottomSheetDialog.show()
        }
    }
    // カードの詳細表示からの通知
    override fun onDataPass(bookingItem: BookingItem) {
        viewAdapter.getItemPosition(bookingItem.uuid)?.let { position ->
            if (bookingItem.status == -1) {
                // カード削除
                XLog.d(TAG, "カード削除:${bookingItem.bcDate} - ${bookingItem.title}")
                viewAdapter.removeData(position)
            } else {
                // カード更新（削除して新規登録）
                XLog.d(TAG, "カード更新:${bookingItem.bcDate} - ${bookingItem.title}")
                addCard(bookingItem, true)
                viewAdapter.notifyDataSetChangedItem(position)
            }
        }
    }

    // カードDB追加（と更新）
    private fun addCard(bookingItem: BookingItem, isUpdate: Boolean = false) {
        val db = XRadiSnaDB.instance
        if (isUpdate) db.bkRemove(bookingItem.uuid) // 更新の場合は最初に削除（uuidとseqNoは引継ぐ）
        db.bkStoreData(
            uuid = if (isUpdate) bookingItem.uuid else null,
            seqNo = if (isUpdate) bookingItem.seqNo else null,
            stationId = bookingItem.stationId,
            startDt = bookingItem.startDt,
            endDt = bookingItem.endDt,
            title = bookingItem.title,
            bcDate = bookingItem.bcDate,
            bcTime = bookingItem.bcTime,
            url = bookingItem.url,
            pfm = bookingItem.pfm,
            imgUrl = bookingItem.imgUrl,
            status = 0
        )
    }
}