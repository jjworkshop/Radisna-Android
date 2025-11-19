package com.jjworkshop.android.radiosnap.playlist

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.View
import android.widget.SeekBar
import androidx.activity.enableEdgeToEdge
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.afollestad.materialdialogs.MaterialDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.jakewharton.rxbinding2.view.RxView
import com.jjworkshop.android.radiosnap.App
import com.jjworkshop.android.radiosnap.R
import com.jjworkshop.android.radiosnap.XLog
import com.jjworkshop.android.radiosnap.common.CommonActivity
import com.jjworkshop.android.radiosnap.common.model.DownloadItem
import com.jjworkshop.android.radiosnap.common.model.XRadiSnaDB
import com.jjworkshop.android.radiosnap.main.MainActivity
import com.jjworkshop.android.radiosnap.main.downloader.RadikoDownloader
import com.jjworkshop.android.radiosnap.playlist.player.MediaPlayerService
import com.jjworkshop.android.radiosnap.playlist.popup.PlayBottomSheetDialog
import io.reactivex.Observable
import io.reactivex.android.schedulers.AndroidSchedulers
import java.io.File
import java.util.Timer
import java.util.TimerTask
import java.util.concurrent.TimeUnit
import kotlin.math.max

class PlaylistActivity : CommonActivity(), PlayBottomSheetDialog.OnDataPassListener {

    companion object {
        const val TAG = "PlaylistActivity"
    }

    // Presenter
    private val presenter = PlaylistPresenter()

    // View
    private val mainView = PlaylistView(this)

    // Adapter
    private lateinit var viewAdapter: PlaylistListAdapter

    // リストの更新フラグ（削除したときに true）
    private var updateList = false

    // Play中のアイテム
    private var playingItem: DownloadItem? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_playlist)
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
        // 再接続チェック
        presenter.playingCheck.onNext(true)
    }

    override fun onResume() {
        super.onResume()
        // 再接続チェック
        presenter.playingCheck.onNext(true)
    }

    override fun onStart() {
        super.onStart()
        if (!App.externalPlayer) {
            Intent(this, MediaPlayerService::class.java).also { intent ->
                bindService(intent, connection, Context.BIND_AUTO_CREATE)
            }
        }
    }

    override fun onStop() {
        super.onStop()
        if (!App.externalPlayer) {
            if (isBound) {
                unbindService(connection)
                isBound = false
            }
            stopSeekBarUpdate()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (!App.externalPlayer) {
            stopSeekBarUpdate()
        }
    }

    // 初期セットアップ
    private fun setup() {
        // カードリストアダプタ設定
        viewAdapter = PlaylistListAdapter(this)
        // オブザーバーの設定
        setupObservers()
        setupObserversForPlayer()
        // ダウンロードリストの設定
        setupPlaylistListEnvironment()
        // ビューセットアップ
        mainView.setup()
        // 再生済みをチェック
        presenter.isPlaying.onNext(false)
        checkPlayedCount()
    }

    // ダウンロードリストの設定
    @SuppressLint("ClickableViewAccessibility")
    private fun setupPlaylistListEnvironment() {
        // カードリスト作成
        val viewManager = LinearLayoutManager(this, LinearLayoutManager.VERTICAL, false)
        viewAdapter.loadData(presenter.downloadDataSortPattern)
        mainView.recyclerView = findViewById<RecyclerView>(R.id.pl_download_list).apply {
            setHasFixedSize(true)
            layoutManager = viewManager
            adapter = viewAdapter
            addItemDecoration(PlaylistPressListDecoration(-12))
        }
        // カードアイテムのプレイボタンタップハンドラー
        viewAdapter.setOnPlayClickListener(object : PlaylistListAdapter.OnPlayClickListener {
            override fun onPlayClickListener(view: View, id: String) {
                downloadItemPlay(id)
            }
        })
        // カードアイテムのメニューボタンタップハンドラー
        viewAdapter.setOnMenuClickListener(object : PlaylistListAdapter.OnMenuClickListener {
            override fun onMenuClickListener(view: View, id: String) {
                showItemOperationDialog(id)
            }
        })
        // スワイプリフレッシュ
        mainView.swRefresh.setOnRefreshListener {
            // カード情報更新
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
    private fun setupObservers() {

        // 戻るボタン
        val backBtnObs = RxView.clicks(mainView.backBtn)
            .subscribe {
                finish()
            }

        // 再生済削除ボタン
        val removeBtnObs = RxView.clicks(mainView.removeBtn)
            .subscribe {
                showRemovePlayed()
            }

        // ソートメニューボタン
        val menuBtnObs = RxView.clicks(mainView.menuBtn)
            .subscribe {
                selectSortPattern()
            }

        // 再生中チェック
        val playingCheckObs = presenter.playingCheck
            .observeOn(AndroidSchedulers.mainThread())
            .debounce(500, TimeUnit.MILLISECONDS)
            .subscribe { _ ->
                XLog.d(TAG, "再生中チェック")
                reConnect()
            }

        // 再生中のプログレス
        val mediaPlayerProgressObs = presenter.mediaPlayerProgress
            .observeOn(AndroidSchedulers.mainThread())
            .distinctUntilChanged {
                // 値に変化があったときのみ（％で）
                oldStatus, newStatus ->
                viewAdapter.calculatePercentage(oldStatus.duration, oldStatus.currentPosition) ==
                viewAdapter.calculatePercentage(newStatus.duration, newStatus.currentPosition)
            }
            .subscribe { /* UIの更新はDBの更新に合わせるためここは何もしない */}
        // 更に5秒おきの処理（DB更新のため）
        val fiveSecondIntervalObs = Observable.interval(5, TimeUnit.SECONDS)
            .flatMap { presenter.mediaPlayerProgress.take(1) } // 最新の進捗を取得
            .distinctUntilChanged {
                // 値に変化があったときのみ（秒で）
                oldStatus, newStatus ->
                oldStatus.currentPosition / 1000 ==
                newStatus.currentPosition / 1000
            }
            .observeOn(AndroidSchedulers.mainThread())
            .subscribe { status ->
                mediaPlayerService?.let {
                    if (it.exoPlayer.isPlaying) {
                        val playbackSec: Int = status.currentPosition / 1000
                        val duration: Int = status.duration / 1000
                        val percent =
                            viewAdapter.calculatePercentage(status.duration, status.currentPosition)
                        XLog.d(TAG, "進捗更新[${status.id}]:$percent% pSec=$playbackSec")
                        updatePlayingProgress(status.id, percent, playbackSec, duration)
                    }
                }
            }

        // 再生済み削除ボタンの有効無効（複合条件の完了チェック）
        val possibleRemoveAllPlayedObs = Observable.combineLatest(
            presenter.isPlaying,
            presenter.playedCount) { v1, v2 -> !v1 && v2 != 0 }
            .observeOn(AndroidSchedulers.mainThread())
            .subscribe{ possible ->
                XLog.d(TAG, "再生済み削除ボタン:$possible")
                mainView.removeBtn.visibility = if (possible) View.VISIBLE else View.GONE
            }

        // 全ての subscribe の破棄を登録
        disposeBag.addAll(
            backBtnObs, removeBtnObs, menuBtnObs, playingCheckObs,
            mediaPlayerProgressObs, fiveSecondIntervalObs, possibleRemoveAllPlayedObs)
    }

    // オブザーバーの設定（プレイヤー用）
    private fun setupObserversForPlayer() {

        // 巻き戻しボタン
        val rewindBtnObs = RxView.clicks(mainView.rewindBtn)
            .subscribe {
                rewindSound()
            }
        // 再生ボタン
        val playBtnObs = RxView.clicks(mainView.playBtn)
            .subscribe {
                playSound()
            }
        // 停止ボタン
        val pauseBtnObs = RxView.clicks(mainView.pauseBtn)
            .subscribe {
                pauseSound()
            }
        // 早送りしボタン
        val forwardBtnObs = RxView.clicks(mainView.forwardBtn)
            .subscribe {
                forwardSound()
            }

        // シークバー
        mainView.seekbar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser && isBound) {
                    mediaPlayerService?.seekTo(progress)
                }
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })


        // 全ての subscribe の破棄を登録
        disposeBag.addAll(rewindBtnObs, playBtnObs, pauseBtnObs, forwardBtnObs)
    }

    // ダウンロードの進捗表示他
    @SuppressLint("SetTextI18n")
    private fun updatePlayingProgress(id: String, percent: Int, playbackSec: Int, duration: Int) {
        viewAdapter.getItemPosition(id)?.let { pos ->
            // DB更新
            val db = XRadiSnaDB.instance
            if (db.dlUpdatePlaybackSecs(id, playbackSec, duration)) {
                // UI更新
                // viewAdapter.notifyDataSetChangedItem(pos)
                // チラつくので、直接更新にする
                val vh = mainView.recyclerView?.findViewHolderForAdapterPosition(pos) as? PlaylistListViewHolder
                vh?.let {
                    vh.statusLabel.text = "$percent%"
                }

            }
        }
    }

    // カードリストをリロード
    private fun reloadCardData() {
        viewAdapter.loadData(presenter.downloadDataSortPattern)
        val count = viewAdapter.itemCount
        XLog.d(TAG, "カードリストリロード: $count")
        viewAdapter.notifyItemRangeChanged(0, count)
        // スワイプリフレッシュを消す
        if (mainView.swRefresh.isRefreshing) {
            mainView.swRefresh.isRefreshing = false
        }
    }

    // 再生済みを削除ダイアログ表示
    private fun showRemovePlayed() {
        MaterialDialog.Builder(this)
            .title(R.string.NOTICE)
            .content(resources.getString(R.string.played_remove))
            .positiveText(resources.getString(R.string.YES))
            .onPositive { /*dlg*/ _, _ ->
                removePlayed()
            }
            .negativeText(resources.getString(R.string.NO))
            .build()
            .show()
    }

    // 再生済みを全て削除
    private fun removePlayed() {
        XLog.d(TAG, "再生済みを一括削除")
        presenter.deleteAllPlayed(this) {
            viewAdapter.forceLoadData(presenter.downloadDataSortPattern)
            presenter.isPlaying.onNext(false)
            checkPlayedCount()
            updateList = true
        }
    }

    // 再生済みの件数を取得
    private fun checkPlayedCount() {
        val db = XRadiSnaDB.instance
        val count = db.dlNumberOfPlayedData()
        presenter.playedCount.onNext(count)
    }

    // ソートメニュー表示
    private fun selectSortPattern() {
        val items = arrayOf(
            resources.getString(R.string.sort_ptn_1),
            resources.getString(R.string.sort_ptn_2),
            resources.getString(R.string.sort_ptn_3),
            resources.getString(R.string.sort_ptn_4),
            resources.getString(R.string.sort_ptn_5),
            resources.getString(R.string.sort_ptn_6)
        )
        var pattern = presenter.downloadDataSortPattern   // デフォルトパタン
        MaterialAlertDialogBuilder(this, R.style.CustomMaterialDialog)
            .setTitle(resources.getString(R.string.SORT_PTN))
            .setSingleChoiceItems(items, pattern) { dialog, which ->
                pattern = which
                XLog.d(TAG, "ソートパタン:${items[pattern]}")
                changeSortPattern(pattern)
                dialog?.dismiss()
            }
            .show()
    }

    // ソート順を変更
    private fun changeSortPattern(pattern: Int) {
        presenter.downloadDataSortPattern = pattern
        reloadCardData()
        mainView.toTopCard()
    }

    // ダウンロードアイテムを視聴
    private fun downloadItemPlay(id: String) {
        val db = XRadiSnaDB.instance
        val item = db.dlGetItem(id)
        item?.also {
            XLog.d(TAG, "視聴開始:title=${it.title}")
            val fileName = App.makeDlFileName(it.stationId, it.startDt)
            // 視聴
            playSoundFile(fileName, item)
            // 一覧リストを更新
            viewAdapter.setPlayingUuid(item.uuid)
        } ?: run {
            XLog.d(TAG, "視聴エラー:id=$id")
        }
    }

    // 再生
    @SuppressLint("SetTextI18n")
    private fun playSoundFile(fileName: String, item: DownloadItem) {
        val uri = RadikoDownloader.getAudioFileUri(this, fileName)
        uri?.let {
            playingItem = item
            if (App.externalPlayer) {
                XLog.d(TAG, "外部プレイヤーで再生:$fileName")
                val intent = Intent(Intent.ACTION_VIEW)
                intent.setDataAndType(uri, "audio/m4a")
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                startActivity(intent)
                // 外部プレイヤーは再生開始で再生済み
                val db = XRadiSnaDB.instance
                if (db.dlUpdatePlaybackSecs(item.uuid, 0, 0)) {
                    db.dlUpdateMediaStorePlayed(item.uuid, 1)
                    viewAdapter.getItemPosition(item.uuid)?.let {position ->
                        viewAdapter.notifyDataSetChangedItem(position)
                    }
                }
            }
            else {
                XLog.d(TAG, "らじすなで再生:$fileName")
                animateBottomToTopConstraint(mainView.playFrame)
                presenter.isPlaying.onNext(true)
                checkPlayedCount()
                mainView.playInfoLabel.text = itemToPlayInfo(item)
                val audioPath = getString(R.string.audio_path)
                val audioFilePath = File(filesDir, "$audioPath/$fileName").absolutePath
                playSound(audioFilePath, item)
            }
        }
    }

    // カードのメニュー処理（コピー or 削除）
    private fun showItemOperationDialog(id: String) {
        val db = XRadiSnaDB.instance
        val item = db.dlGetItem(id)
        item?.let {
            XLog.d(TAG, "カードの処理POPUP:title=${it.title}")
            val bottomSheetDialog = PlayBottomSheetDialog(this, it)
            bottomSheetDialog.setOnDataPassListener(this)
            bottomSheetDialog.show()
        }
    }
    // カードのメニュー処理からの通知
    override fun onDataPass(mode: Int, item: DownloadItem) {
        if (mode == 0) {
            // カード削除
            confirmDeletion(item.uuid)
        } else {
            // カードの音声ファイルをメディアストアにコピー
            confirmCopySoundFile(item.uuid)
        }
    }

    // 削除の確認
    private fun confirmDeletion(id: String) {
        val db = XRadiSnaDB.instance
        db.dlGetItem(id)?.let {item ->
            if (presenter.showConfirmDeleteDialog) {
                val msg = "「${item.title}」\n${resources.getString(R.string.delete_suffix)}"
                MaterialDialog.Builder(this)
                    .title(R.string.NOTICE)
                    .content(msg)
                    .positiveText(resources.getString(R.string.DELETE))
                    .onPositive { /*dlg*/ _, _ ->
                        deleteDownloadList(id)
                    }
                    .negativeText(resources.getString(R.string.CANCEL))
                    .checkBoxPrompt(resources.getString(R.string.delete_confirmed), false) { _, on ->
                        XLog.d(TAG, "削除確認✓:$on")
                        presenter.showConfirmDeleteDialog = !on
                    }
                    .build()
                    .show()
            } else {
                deleteDownloadList(id)
            }
        }
    }

    // ダウンロードリストから削除
    private fun deleteDownloadList(id: String) {
        val db = XRadiSnaDB.instance
        db.dlGetItem(id)?.let {item ->
            XLog.d(TAG, "カードの削除:title=${item.title}")
            val fileName = App.makeDlFileName(item.stationId, item.startDt)
            if (RadikoDownloader.isFileExists(this, fileName)) {
                if (RadikoDownloader.deleteFile(this, fileName)) {
                    XLog.d(TAG, "ファイル削除: $fileName")
                }
            }
            // リストアイテムと対象DBデータを削除
            viewAdapter.getItemPosition(id)?.let { pps ->
                // リストアイテム削除
                viewAdapter.removeData(pps) { deleteId ->
                    // DB更新（Downloadテーブルから削除）
                    db.dlRemove(deleteId)
                    // DB更新（Bookingテーブルに対象が存在する場合、ステータスを０に戻す）
                    if (db.bkExist(item.stationId, item.startDt)) {
                        db.bkGetUuid(item.stationId, item.startDt)?.let {
                            db.bkUpdateStatus(it, 0)
                            XLog.d(TAG, "Bookingテーブル STA=0")
                        }
                    }
                    mainView.bImage.visibility = if (db.dlNumberOfData == 0) View.VISIBLE else View.GONE
                }
                updateList = true
            }
        }
    }

    // コピーの確認
    private fun confirmCopySoundFile(id: String) {
        val db = XRadiSnaDB.instance
        db.dlGetItem(id)?.let {item ->
            if (presenter.showConfirmCopyDialog) {
                val msg = "「${item.title}」\n${resources.getString(R.string.copy_suffix)}"
                MaterialDialog.Builder(this)
                    .title(R.string.NOTICE)
                    .content(msg)
                    .positiveText(resources.getString(R.string.COPY))
                    .onPositive { /*dlg*/ _, _ ->
                        copySoundFile(item)
                    }
                    .negativeText(resources.getString(R.string.CANCEL))
                    .checkBoxPrompt(resources.getString(R.string.copy_confirmed), false) { _, on ->
                        XLog.d(TAG, "コピー確認✓:$on")
                        presenter.showConfirmCopyDialog = !on
                    }
                    .build()
                    .show()
            } else {
                copySoundFile(item)
            }
        }
    }

    // ダウンロードリストの音声をメディアストアにコピー
    private fun copySoundFile(downloadItem: DownloadItem) {
        val uri = presenter.copyFileToMediaStore(this, downloadItem)
        if (uri != null) {
            shortMessage(this, R.string.toast_media_copied)
            val db = XRadiSnaDB.instance
            db.dlUpdateMediaStoreCopied(downloadItem.uuid, 1)
            viewAdapter.getItemPosition(downloadItem.uuid)?.let {position ->
                viewAdapter.notifyDataSetChangedItem(position)
            }
        } else {
            shortMessage(this, R.string.toast_media_copy_err)
        }
    }

    private fun itemToPlayInfo(item: DownloadItem) : String {
        return "${item.title}　${item.bcDate}　${item.bcTime} ${item.pfm}"
    }

    override fun finish() {
        if (updateList) {
            val intent = Intent()
            intent.putExtra("CHANGE_LIST", true)
            setResult(RESULT_OK, intent)
        }
        super.finish()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) { // APIレベル34以上
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, R.anim.left_in, R.anim.right_out)
        } else { // APIレベル34未満
            @Suppress("DEPRECATION")
            overridePendingTransition(R.anim.left_in, R.anim.right_out)
        }
    }

    // ■■■■■■■■　プレイヤー関連　■■■■■■■■

    private var mediaPlayerService: MediaPlayerService? = null
    private var isBound = false
    private var timer: Timer? = null
    private var timerTask: TimerTask? = null

    // onStart にてコネクション開始
    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val binder = service as MediaPlayerService.MediaPlayerBinder
            mediaPlayerService = binder.getService()
            isBound = true
            XLog.d(TAG, "MP コネクト")
            observePlayingSound()
            observeMediaPlayerPrepared()
            observeMediaPlayerCompleted()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            XLog.d(TAG, "MP ディスコネクト")
            isBound = false
        }
    }

    // 再生中の場合は再接続
    private fun reConnect() {
        // 再生中をチェック（少し遅延して）
        Handler(Looper.getMainLooper()).postDelayed({
            mediaPlayerService?.let {
                if (it.exoPlayer.isPlaying) {
                    XLog.d(TAG, "再生中: ${it.playingUuid}")
                    animateBottomToTopConstraint(mainView.playFrame)
                    presenter.isPlaying.onNext(true)
                    checkPlayedCount()
                    val db = XRadiSnaDB.instance
                    val item = it.playingUuid?.let { it1 -> db.dlGetItem(it1) }
                    item?.let {
                        mainView.playInfoLabel.text = itemToPlayInfo(item)
                        viewAdapter.setPlayingUuid(item.uuid)
                    }
                }
            }
        }, 500)
    }

    private fun playSound(audioPath: String, item: DownloadItem) {
        val startPoster = getPlaybackSec(item.played, item.playbackSec)
        XLog.d(TAG, "MP Play: ${item.title}　- startPoster=$startPoster")
        val db = XRadiSnaDB.instance
        db.dlUpdateMediaStorePlayed(item.uuid, 0)   // 再生済を落とす
        mediaPlayerService?.let {
            if (it.exoPlayer.isPlaying) {
                XLog.d(TAG, "再生中: ${it.playingTitle}")
                it.dbUpdatePlaybackSecs()       // 再生中の再生位置をDBに保存
                it.playingSound.onNext(false)
                it.exoPlayer.stop()
                it.exoPlayer.clearMediaItems()
            }
        }
        startService(Intent(this, MediaPlayerService::class.java).apply {
            action = "PLAY"
            putExtra("FILE_PATH", audioPath)
            putExtra("START_POSITION", max(0, max(0, startPoster)))
            putExtra("UUID", item.uuid)
            putExtra("N_MODE", App.currentNotificationMode)
        })
    }

    // Play開始秒を算出
    private fun getPlaybackSec(played: Int, playbackSec: Int): Int {
        return if (played == 1) {
            // -1 は終了した直後
            if (playbackSec < 0) {
                0
            } else {
                playbackSec
            }
        } else {
            playbackSec
        }
    }

    private fun playSound() {
        XLog.d(TAG, "MP Play Resume")
        startService(Intent(this, MediaPlayerService::class.java).apply {
            action = "CONTINUE"
        })
    }

    private fun pauseSound() {
        XLog.d(TAG, "MP Pause")
        startService(Intent(this, MediaPlayerService::class.java).apply {
            action = "PAUSE"
        })
    }

    private fun rewindSound() {
        XLog.d(TAG, "MP Rewind")
        startService(Intent(this, MediaPlayerService::class.java).apply {
            action = "REWIND"
        })
    }

    private fun forwardSound() {
        XLog.d(TAG, "MP Forward")
        startService(Intent(this, MediaPlayerService::class.java).apply {
            action = "FORWARD"
        })
    }

    // 再生中を通知を監視
    private fun observePlayingSound() {
        mediaPlayerService?.let {
            disposeBag.add(it.playingSound.subscribe { isPlaying ->
                mainView.playBtn.visibility = if (isPlaying) View.GONE else View.VISIBLE
                mainView.pauseBtn.visibility = if (isPlaying) View.VISIBLE else View.GONE
                if (!isPlaying) {
                    XLog.d(TAG, "Playing Stop!: ${it.playingTitle} - ${it.getCurrentPosition()}")
                    it.playingUuid?.let { uuid ->
                        // DB更新はService側に変更 v1.0.0 R6
                        viewAdapter.getItemPosition(uuid)?.let {position ->
                            viewAdapter.notifyDataSetChangedItem(position)
                        }
                    }
                }
            })
        }
    }

    // メディアプレイヤーの準備完了を監視
    private fun observeMediaPlayerPrepared() {
        mediaPlayerService?.let {
            disposeBag.add(it.mediaPlayerPrepared.subscribe { isPrepared ->
                if (isPrepared) {
                    initializeSeekBar()  // MediaPlayer の準備完了時に呼び出される
                }
            })
        }
    }

    // 再生終了を監視
    private fun observeMediaPlayerCompleted() {
        mediaPlayerService?.let {
            disposeBag.add(it.mediaPlayerCompleted.subscribe { isCompleted ->
                if (isCompleted) {
                    XLog.d(TAG, "再生終了: ${playingItem?.title}")
                    viewAdapter.resetPlayingUuid()
                    it.playingSound.onNext(false)
                    animateTopToBottomConstraint(mainView.playFrame)
                    presenter.isPlaying.onNext(false)
                    checkPlayedCount()
                }
            })
        }
    }

    private fun initializeSeekBar() {
        mediaPlayerService?.let {
            startSeekBarUpdate()
        }
    }

    private fun startSeekBarUpdate() {
        if (timerTask != null) {
            XLog.d(TAG, "MP TimerTask is already running")
            return
        }
        XLog.d(TAG, "MP startSeekBarUpdate")
        timer = Timer()
        timerTask = object : TimerTask() {
            override fun run() {
                runOnUiThread {
                    mediaPlayerService?.let {
                        val duration = it.getDuration()
                        val currentPosition = it.getCurrentPosition()
                        mainView.seekbar.max = duration
                        mainView.seekbar.progress = currentPosition
                        mainView.playTime.text = formatTime(currentPosition)
                        mainView.remainingTime.text = formatTime(duration - currentPosition)
                        // UIにプログレスを通知
                        it.playingUuid?.let { id ->
                            presenter.mediaPlayerProgress.onNext(
                                PlProgress( id,
                                    it.exoPlayer.currentPosition.toInt(),
                                    it.exoPlayer.duration.toInt())
                            )
                        }
                    }
                }
            }
        }
        timer?.schedule(timerTask, 0, 1000)
    }

    private fun stopSeekBarUpdate() {
        XLog.d(TAG, "MP stopSeekBarUpdate")
        timerTask?.cancel()
        timer?.cancel()
        timer = null
        timerTask = null
    }

    @SuppressLint("DefaultLocale")
    private fun formatTime(milliseconds: Int): String {
        val seconds = (milliseconds / 1000) % 60
        val minutes = (milliseconds / (1000 * 60)) % 60
        val hours = milliseconds / (1000 * 60 * 60)
        return String.format("%02d:%02d:%02d", hours, minutes, seconds)
    }

}