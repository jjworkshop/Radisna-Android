package com.jjworkshop.android.radiosnap.main.downloader

import android.app.ActivityManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.IBinder
import android.util.Base64
import androidx.core.app.NotificationCompat
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFmpegSession
import com.arthenica.ffmpegkit.ReturnCode
import com.jjworkshop.android.radiosnap.App
import com.jjworkshop.android.radiosnap.App.Companion.APP_PREFS
import com.jjworkshop.android.radiosnap.App.Companion.DEFAULT_COUPON_COUNT
import com.jjworkshop.android.radiosnap.App.Companion.USER_DEFKEY_DOWNLOAD_COUPON
import com.jjworkshop.android.radiosnap.App.Companion.instance
import com.jjworkshop.android.radiosnap.R
import com.jjworkshop.android.radiosnap.XLog
import com.jjworkshop.android.radiosnap.common.model.XRadiSnaDB
import com.jjworkshop.android.radiosnap.main.DlProgress
import com.jjworkshop.android.radiosnap.main.MainActivity
import com.jjworkshop.android.radiosnap.main.downloader.RadikoDownloader.Companion.FINISH_DOWNLOAD
import com.jjworkshop.android.radiosnap.main.downloader.RadikoDownloader.Companion.FINISH_DOWNLOAD_CANCEL
import com.jjworkshop.android.radiosnap.main.downloader.RadikoDownloader.Companion.FINISH_DOWNLOAD_ERR
import com.jjworkshop.android.radiosnap.main.downloader.RadikoDownloader.Companion.FINISH_LOGIN_ERR
import okhttp3.Call
import okhttp3.Callback
import okhttp3.FormBody
import okhttp3.Headers
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject
import java.io.IOException
import java.util.LinkedList
import java.util.Queue

// LiveDataを管理するためのViewModel
class ProgressViewModel : ViewModel() {
    val progressLiveData = MutableLiveData<DlProgress>()
    fun updateProgress(progress: DlProgress) {
        progressLiveData.postValue(progress)
    }
}
object ViewModelSingleton {
    lateinit var progressViewModel: ProgressViewModel
}

// Serviceを使用してバックグラウンド処理
class AudioConversionService : Service() {

    private val client: OkHttpClient by lazy { OkHttpClient() }
    companion object {
        const val TAG = "RadikoDL_Service"
        const val CHANNEL_ID = "AUDIO_CONVERSION_CHANNEL"
        const val NOTIFICATION_ID = 1
        var isRunning = false
        private const val AUTHKEY = "bcd151073c03b352e1ef2fd66c32209da9ca0afa"
        private const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/80.0.3987.149 Safari/537.36"
        // サービスの稼働チェック
        private const val ACTION_IS_RUNNING = "com.example.MyService.IS_RUNNING"
        fun isRunning(context: Context): Boolean {
            return LocalBroadcastManager.getInstance(context).sendBroadcast(Intent(ACTION_IS_RUNNING))
        }
        // 処理キュー
        val requestQueue: Queue<DownloadRequest> = LinkedList()
        var THREAD_MAX = 3
    }

    // ダウンロードリクエストデータ
    data class DownloadRequest(
        val commandTpl: String,
        val playSeconds: Long,
        val itemId: String,
        val email: String,
        val psw: String,
        val title: String,
        val saveFile: String,
        val receiverAction: String,
        var session: FFmpegSession? = null
    )

    // サービスの稼働チェック用
    private val localBroadcastManager by lazy { LocalBroadcastManager.getInstance(applicationContext) }
    private val broadcastReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) { // no op }
        }
    }

    private val progressViewModel: ProgressViewModel by lazy {
        ViewModelSingleton.progressViewModel
    }

    // ダウンロードトークン
    private var authtoken: String? = null
    private var isCancel = false
    private var isSuccessfulLogin = false
    private var isNoLoginMode = false

    // プログレスカウンタ保存
    private var saveProgress = -1

    override fun onBind(intent: Intent?): IBinder? {
        return null
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (isRunning) {
            // サービスが既に実行中の場合は新しいインスタンスを起動しない
            intent?.let {
                addQueue(it)
            }
            return START_NOT_STICKY
        }
        isSuccessfulLogin = false
        isNoLoginMode = false
        startForeground(NOTIFICATION_ID, createNotification())
        XLog.d(TAG, "startForeground")
        intent?.let {
            addQueue(it)
        }
        isRunning = true
        return START_NOT_STICKY
    }

    // キューに追加
    private fun addQueue(intent: Intent): Boolean {
        val commandTpl = intent.getStringExtra("ffmpeg_command") ?: return false
        val playSeconds = intent.getLongExtra("play_seconds", 0)
        val itemId = intent.getStringExtra("item_id") ?: return false
        val email = intent.getStringExtra("email") ?: return false
        val psw = intent.getStringExtra("psw") ?: return false
        val title = intent.getStringExtra("title") ?: return false
        val saveFile = intent.getStringExtra("saveFile") ?: return false
        val receiverAction = intent.getStringExtra("receiver_action") ?: return false
        requestQueue.add(DownloadRequest(
            commandTpl, playSeconds, itemId, email, psw, title, saveFile, receiverAction))
        XLog.d(TAG, "キューに追加: $title [q=${requestQueue.size}]")
        processQueue()  // リクエストが追加されたら即座にキュー処理を開始
        return true
    }

    // キューから順番にダウンロードを処理（最大3つまで同時実行）
    @Volatile private var activeTasks = 0
    private val executorService = java.util.concurrent.Executors.newFixedThreadPool(THREAD_MAX)
    private fun processQueue() {
        val request: DownloadRequest?
        synchronized(this) {
            // 最大同時実行数またはキューが空の場合は処理を終了
            XLog.d(TAG, "activeTasks: $activeTasks : [q=${requestQueue.size}]")
            if (activeTasks >= THREAD_MAX || requestQueue.isEmpty()) {
                return
            }
            // タスクを開始する前にインクリメント
            activeTasks++
            updateNotification()    // 通知の更新
            // キューからリクエストを取得
            request = requestQueue.poll()
        }
        request?.let {
            executorService.execute {
                try {
                    doDownload(it)
                } finally {
                    synchronized(this) {
                        // タスク終了時にデクリメント
                        activeTasks--
                        XLog.d(TAG, "タスク終了: activeTasks=$activeTasks")
                        updateNotification()    // 通知の更新
                        // 全てのタスクが終了している場合に stopSelf() を呼び出す
                        if (activeTasks == 0 && requestQueue.isEmpty()) {
                            XLog.d(TAG, "全てのタスクが完了！")
                            val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                            notificationManager.cancel(NOTIFICATION_ID) // 通知を消す
                            stopSelf()
                        }
                    }
                }
            }
        }
    }

    // ダウンロード処理
    private fun doDownload(req: DownloadRequest) {
        saveProgress = -1
        XLog.d(TAG, "ダウンロード開始: ${req.itemId} playSec:${req.playSeconds}")
        val latch = java.util.concurrent.CountDownLatch(1) // 同期用のラッチを作成
        login(req.email, req.psw) { login ->
            if (login) {
                XLog.d(TAG, "ログイン成功！！")
                isSuccessfulLogin = true
                val command = req.commandTpl.replace("%token%", authtoken ?: "")
                req.session = FFmpegKit.executeAsync(command, { session ->
                    if (isCancel) {
                        XLog.d(TAG, "ダウンロード中断")
                        cancelSession(session)
                        cancelDownloadedData(req.itemId, req.saveFile)
                        sendProgressToUI(req.itemId, FINISH_DOWNLOAD_CANCEL)
                        latch.countDown()
                        return@executeAsync
                    }
                    val returnCode = session.returnCode
                    if (returnCode.isValueSuccess) {
                        sendProgressToUI(req.itemId, FINISH_DOWNLOAD)
                        storeDownloadedData(req.itemId)
                        val coupon = numberOfDownloadCoupon
                        numberOfDownloadCoupon = coupon - 1
                        XLog.d(TAG, "ダウンロード完了！(coupon=$numberOfDownloadCoupon)")
                        finished(req.receiverAction, true)
                    } else {
                        handleFailure(req.itemId, returnCode, session, req.receiverAction)
                    }
                    latch.countDown()   // 非同期処理が完了
                }, { _ -> }, { statistics ->
                    if (isCancel) {
                        req.session?.let {
                            cancelSession(it)
                        }
                        latch.countDown()
                        return@executeAsync
                    }
                    val elapsedSeconds = statistics.time / 1000
                    if (req.playSeconds != 0L) {
                        val progress = (elapsedSeconds / req.playSeconds * 100).toInt()
                        if (saveProgress != progress) {
                            saveProgress = progress
                            sendProgressToUI(req.itemId, progress)
                            // XLog.d(TAG, "ダウンロード中: $progress %")
                        }
                    }
                })
            } else {
                XLog.d(TAG, "ログイン失敗！！")
                sendProgressToUI(req.itemId, FINISH_LOGIN_ERR)
                storeDownloadedData(req.itemId, false)
                finished(req.receiverAction, false)
                latch.countDown()   // 非同期処理が完了
            }
        }
        try {
            latch.await() // 非同期処理が完了するまで待機
        } catch (e: InterruptedException) {
            XLog.e(TAG, "Latch await interrupted: ${e.message}")
        }
    }

    // FFmpegのセッションキャンセル
    private fun cancelSession(session: FFmpegSession) {
        if (session.state == com.arthenica.ffmpegkit.SessionState.FAILED ||
            session.state == com.arthenica.ffmpegkit.SessionState.COMPLETED) {
            XLog.d(TAG, "セッションは既に終了")
        } else {
            session.cancel()
            XLog.d(TAG, "セッションをキャンセル")
        }
    }

    // プロセス終了の通知と終了
    private fun finished(receiverAction: String?, successful: Boolean) {
        sendBroadcast(Intent(receiverAction).apply {
            putExtra("success", successful)
        })
        XLog.d(TAG, "finished: $receiverAction")
        // 次のキュー
        XLog.d(TAG, "次のタスクを処理")
        processQueue()
    }

    // 通知を設定
    private fun createNotification(): Notification {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Audio Conversion Service",
            NotificationManager.IMPORTANCE_LOW
        )
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(channel)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(applicationContext.getString(R.string.notification_title))
            .setContentText(applicationContext.getString(R.string.notification_content))
            .setSmallIcon(R.mipmap.ic_notification)
            .build()
    }

    // 通知の内容を更新
    private fun updateNotification() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Audio Conversion Service",
            NotificationManager.IMPORTANCE_LOW
        )
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(channel)
        val activeTaskCount: Int
        val remainingQueueCount: Int
        synchronized(this) {
            activeTaskCount = activeTasks
            remainingQueueCount = requestQueue.size
        }
        val notificationContent = "処理中: $activeTaskCount 待機中: $remainingQueueCount"
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(applicationContext.getString(R.string.notification_title))
            .setContentText(notificationContent)
            .setSmallIcon(R.mipmap.ic_notification)
            .build()
        manager.notify(1, notification)
    }

    // プログレスをUIスレッドに通知
    private fun sendProgressToUI(itemId: String, progress: Int) {
        if (isAppInForeground()) {
            progressViewModel.updateProgress(DlProgress(itemId, progress))
        }
    }

    // ダウンロードデータのDB保存
    private fun storeDownloadedData(id: String, added: Boolean = true) {
        val db = XRadiSnaDB.instance
        val item = db.bkGetItem(id)
        item?.let {
            if (added) {
                // Downloadデータ追加
                val uuid = db.dlExist(it.stationId, it.startDt)
                if (uuid == null) {
                    db.dlStoreData(
                        it.stationId, App.getStationNameById(instance!!, it.stationId),
                        it.startDt, it.endDt,
                        it.title, it.bcDate, it.bcTime, it.pfm, it.imgUrl
                    )
                }
                // Bookingテーブルを更新（ダウンロード済）
                db.bkUpdateStatus(it.uuid, 1)
                XLog.d(TAG, "Bookingテーブルを更新:OK")
            } else {
                // Bookingテーブルを更新（エラー）
                db.bkUpdateStatus(it.uuid, 9)
                XLog.d(TAG, "Bookingテーブルを更新:ERR")
                // 途中までのを削除
                RadikoDownloader.deleteFile(instance!!, it.uuid)
            }
            XLog.d(MainActivity.TAG, "ダウンロードデータのDB保存 added:$added")
        }
    }

    // ダウロードキャンセルのDB更新
    private fun cancelDownloadedData(id: String, saveFile: String) {
        // 処理中かどうかを確認
        synchronized(this) {
            if (requestQueue.any { it.itemId == id }) {
                XLog.d(TAG, "キャンセルスキップ: $id はキューに存在")
                return
            }
            if (activeTasks > 0 && requestQueue.none { it.itemId == id }) {
                XLog.d(TAG, "キャンセルスキップ: $id は現在処理中")
                return
            }
        }
        val db = XRadiSnaDB.instance
        val item = db.bkGetItem(id)
        item?.let {
            // Bookingテーブルを更新（キャンセル）
            db.bkUpdateStatus(it.uuid, 2)
            // 途中までの保存ファイルを削除
            val result = RadikoDownloader.deleteFile(instance!!, saveFile)
            XLog.d(TAG, "Bookingテーブルを更新:Cancel - delete:$result")
        }
    }

    // ダウンロードクーポンの数
    private var numberOfDownloadCoupon: Int
        get() {
            val pref = instance!!.getSharedPreferences(APP_PREFS, Context.MODE_PRIVATE)
            return pref.getInt(USER_DEFKEY_DOWNLOAD_COUPON, DEFAULT_COUPON_COUNT)
        }
        set(serial) {
            val pref = instance!!.getSharedPreferences(APP_PREFS, Context.MODE_PRIVATE)
            val editor = pref.edit()
            editor.putInt(USER_DEFKEY_DOWNLOAD_COUPON, serial)
            editor.apply()
        }

    // UIへの通知が可能かどうか確認
    private fun isAppInForeground(): Boolean {
        val activityManager = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val appProcesses = activityManager.runningAppProcesses ?: return false
        val packageName = packageName
        for (appProcess in appProcesses) {
            if (appProcess.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND &&
                appProcess.processName == packageName) {
                return true
            }
        }
        return false
    }

    private fun handleFailure(itemId: String, returnCode: ReturnCode,
                              session: FFmpegSession, receiverAction: String?) {
        if (isCancel) {
            sendProgressToUI(itemId, FINISH_DOWNLOAD_CANCEL)
        } else {
            XLog.d(TAG, "↓ダウンロードエラー ---------")
            XLog.d(TAG, "missed! (${returnCode.value})")
            XLog.d(TAG, "Error: ${session.failStackTrace}")
            XLog.d(TAG, "Output: ${session.output}")
            XLog.d(TAG, "↑ダウンロードエラー ---------")
            sendProgressToUI(itemId, FINISH_DOWNLOAD_ERR)
            storeDownloadedData(itemId, false)
        }
        session.cancel()
        finished(receiverAction, false)
    }

    override fun onCreate() {
        super.onCreate()
        localBroadcastManager.registerReceiver(broadcastReceiver, IntentFilter(ACTION_IS_RUNNING))
    }

    override fun onDestroy() {
        isRunning = false
        XLog.d(TAG, "onDestroy: リソース開放")
        isCancel = true
        // キューに入っているリクエストを全てキャンセル
        if (requestQueue.isNotEmpty()) {
            for (req in requestQueue) {
                sendProgressToUI(req.itemId, FINISH_DOWNLOAD_CANCEL)
                XLog.d(TAG, "onDestroy: REQ-Cancel: ${req.title}")
            }
            requestQueue.clear()
        }
        // 実行中のスレッドを停止
        executorService.shutdownNow()
        // OkHttpクライアントのリソースを解放
        client.connectionPool.evictAll()
        client.dispatcher.executorService.shutdown()
        // BroadcastReceiverの登録解除
        localBroadcastManager.unregisterReceiver(broadcastReceiver)
        super.onDestroy()
    }

    // ログイン
    private fun login(email: String, psw: String, callback: (Boolean) -> Unit) {
        if (isSuccessfulLogin) {
            // 既に初回ダウンロードでログインが成功している（ログインが不要の場合も成功としている）
            XLog.d(TAG, "Already logged in successfully")
            callback(true)
            return
        }
        if (email.isEmpty() && psw.isEmpty()) {
            // R11 ログイン無しで処理可能に！
            isNoLoginMode = true
            // ダウンロードトークン取得
            getAuthToken(null) { token ->
                authtoken = token
                authtoken?.also {
                    XLog.d(TAG, "authtoken(no login): $authtoken")
                    callback(true)
                } ?: run{
                    XLog.d(TAG, "authtoken(no login): auth error-1!")
                    callback(false)
                }
            }
            return
        }
        // radikoセションID取得
        email.getSessionId(psw) { sessionId ->
            sessionId?.also{
                XLog.d(TAG, "sessionId: $sessionId")
                // ダウンロードトークン取得
                getAuthToken(it) { token ->
                    authtoken = token
                    authtoken?.also {
                        XLog.d(TAG, "authtoken(use login): $authtoken")
                        callback(true)
                    } ?: run{
                        XLog.d(TAG, "authtoken(use login): auth error-1!")
                        callback(false)
                    }
                }
            } ?: run{
                XLog.d(TAG, "authtoken: auth error-2!")
                callback(false)
            }
        }
    }

    // radikoセッションID取得（ステップ１: R11-ログイン無しの場合は処理しない）
    private fun String.getSessionId(psw: String, callback: (String?) -> Unit) {
        val userData = FormBody.Builder()
            .add("mail", this)
            .add("pass", psw)
            .build()
        val requestLogin = Request.Builder()
            .url("https://radiko.jp/v4/api/member/login")
            .post(userData)
            .build()
        client.newCall(requestLogin).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                callback(null)
            }
            override fun onResponse(call: Call, response: Response) {
                if (!response.isSuccessful) {
                    callback(null)
                }
                else {
                    val responseLogin = response.body?.string()
                    val sid =
                        responseLogin?.let { JSONObject(it).getString("radiko_session") }
                    response.headers("Set-Cookie")
                    callback(sid)
                }
            }
        })
    }

    // radikoのauthTokenを取得（ステップ２: R11-ログイン無しの場合、[sid]radiko_sessionは不要）
    private fun getAuthToken(sid: String?, callback: (String?) -> Unit) {
        val headers1 = Headers.Builder()
            .add("User-Agent", UA)
            .add("Accept", "*/*")
            .add("x-radiko-user", "dummy_user")
            .add("x-radiko-app", "pc_html5")
            .add("x-radiko-app-version", "0.0.1")
            .add("x-radiko-device", "pc")
            .build()
        val requestAuth1 = Request.Builder()
            .url("https://radiko.jp/v2/api/auth1")
            .headers(headers1)
            .build()
        client.newCall(requestAuth1).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                callback(null)
            }

            override fun onResponse(call: Call, response: Response) {
                val token = response.header("X-Radiko-AUTHTOKEN")
                val length = response.header("X-Radiko-KeyLength")?.toInt() ?: 0
                val offset = response.header("X-Radiko-KeyOffset")?.toInt() ?: 0
                val partialkey = Base64.encodeToString(
                    AUTHKEY.substring(offset, offset + length).toByteArray(),
                    Base64.NO_WRAP
                )
                XLog.d(TAG, "Auth Token: $token")
                XLog.d(TAG, "Encoded Key: $partialkey")
                val headers2 = token?.let {
                    Headers.Builder()
                        .add("User-Agent", UA)
                        .add("Accept", "*/*")
                        .add("x-radiko-user", "dummy_user")
                        .add("X-RADIKO-AUTHTOKEN", it)
                        .add("x-radiko-partialkey", partialkey)
                        .add("X-Radiko-App", "pc_html5")
                        .add("X-Radiko-App-Version", "0.0.1")
                        .add("x-radiko-device", "pc")
                        .build()
                }
                var urlStr = "https://radiko.jp/v2/api/auth2"
                sid?.let {
                    // ログインで処理の場合
                    urlStr += "?radiko_session=$it"
                }
                val requestAuth2 = headers2?.let {
                    Request.Builder()
                        .url(urlStr)
                        .headers(it)
                        .build()
                }
                requestAuth2?.let {
                    client.newCall(it).enqueue(object : Callback {
                        override fun onFailure(call: Call, e: IOException) {
                            callback(null)
                        }

                        override fun onResponse(call: Call, response: Response) {
                            if (!response.isSuccessful) {
                                callback(null)
                                return
                            }
                            callback(token)
                        }
                    })
                }
            }
        })
    }

}