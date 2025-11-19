package com.jjworkshop.android.radiosnap.settings

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import com.github.kittinunf.fuel.httpGet
import com.github.kittinunf.fuel.json.responseJson
import com.github.kittinunf.result.Result
import com.google.android.gms.maps.model.LatLng
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.jjworkshop.android.radiosnap.App
import com.jjworkshop.android.radiosnap.XLog
import com.jjworkshop.android.radiosnap.common.model.BookingItem
import com.jjworkshop.android.radiosnap.common.model.Region
import com.jjworkshop.android.radiosnap.common.model.XRadiSnaDB
import com.jjworkshop.android.radiosnap.playlist.player.MediaPlayerService
import io.reactivex.subjects.BehaviorSubject
import io.reactivex.subjects.Subject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar

class SettingsPresenter(val context: Context): Any() {

    companion object {
        const val TAG = "SettingsPresenter"

        // ライセンスキーをチェック
        fun checkLicenseKey(licenseKey: String, callback: (email: String?) -> Unit) {
            val url = "${App.API_PATH}checkLicenseKey.py?id=$licenseKey"
            url.httpGet().responseJson { /* request */ _, _ /* response */, result ->
                when (result) {
                    // ステータスコード 2xx
                    is Result.Success -> {
                        try {
                            val dic = result.value.obj()
                            val email  = dic["email"] as? String
                            if (!email.isNullOrEmpty()) {
                                callback(email)
                                return@responseJson
                            }
                        } catch (e: Exception) {
                            // JSONの内部エラー
                        }
                    }
                    // ステータスコード 2xx以外
                    is Result.Failure -> {
                        // エラー
                    }
                }
                callback(null)
            }
        }
    }

    // MediaPlayerService の稼働状態確認のため
    var binder: MediaPlayerService.MediaPlayerBinder? = null
    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            binder = service as? MediaPlayerService.MediaPlayerBinder
        }
        override fun onServiceDisconnected(name: ComponentName?) {
            binder = null
        }
    }
    fun bindMediaPlayerService() {
        val intent = Intent(context, MediaPlayerService::class.java)
        context.bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
    }
    fun unbindMediaPlayerService() {
        context.unbindService(serviceConnection)
    }

    // キャッシュ削除
    fun deleteCache() {
        val db = XRadiSnaDB.instance
        db.ttRemoveAll()
        // ダウンロードの再生ステータスもクリア
        val list = db.dlGetAll(0)
        for (uuid in list) {
            db.dlUpdatePlaybackSecs(uuid, 0,0)
            db.dlUpdateMediaStorePlayed(uuid, 0)
        }
        // ダウンロード件数が０の場合は、files/Audio 内のファイルを全て削除
        if (list.isEmpty()) {
            val audioDir = File(context.filesDir, "Audio")
            if (audioDir.exists() && audioDir.isDirectory) {
                audioDir.listFiles()?.forEach { file ->
                    if (file.isFile) {
                        XLog.d(TAG, "delete file: ${file.name}")
                        file.delete()
                    }
                }
            }
        }
    }

    // パスワードクリア
    fun clearPassword() {
        App.radikoLoginInfo = null
    }

    // 使い方の説明のサイトへ
    fun gotoHelpSite(context: Context) {
        val urlStr = "https://jjworkshop.com/app/manual/radiosnap_x.html?${htmlParameter()}"
        App.openUrlToBrowser(context, urlStr)
    }

    // アプリのニュースサイトへ
    fun gotoAppNewsSite(context: Context) {
        val urlStr = "https://jjworkshop.com/blog/archives/radiosnap_x/?${htmlParameter()}"
        App.openUrlToBrowser(context, urlStr)
    }

    // HTMLにパラメタを付与する文字列を作成
    @SuppressLint("SimpleDateFormat")
    private fun htmlParameter() : String {
        val sdf = SimpleDateFormat("yyyyMMDDHH")
        val cal = Calendar.getInstance()
        sdf.format(cal.time)
        return sdf.format(cal.time)
    }

    // ■■■■■■■■■■ バックアップと復元関連 ■■■■■■■■■■

    // バックアップが完了通知
    val finishBackup: Subject<Boolean> = BehaviorSubject.create()

    // 全カードデータをJSONで取得
    fun getAllCardDataToJson(callback: (jsonStr: String) -> Unit) {
        val handler = Handler(Looper.getMainLooper())
        Thread {
            val db = XRadiSnaDB.instance
            val items = mutableListOf<BookingItem>()
            val list = db.bkGetAll()
            for (id in list) {
                db.bkGetItem(id)?.let {
                    items.add(it)
                }
            }
            val gson = Gson()
            handler.post {
                callback(gson.toJson(items))
            }
        }.start()
    }

    // ドキュメントファイル（JSONデータ）からカードデータ復元
    fun restore(jsonStr: String, callback: (count: Int, err: Int) -> Unit) {
        val handler = Handler(Looper.getMainLooper())
        Thread {

            val db = XRadiSnaDB.instance
            var items: List<BookingItem>? = null
            val gson = Gson()
            val collectionType = object : TypeToken<Collection<BookingItem?>?>() {}.type
            try {
                items = gson.fromJson<List<BookingItem>>(jsonStr, collectionType)
            }
            catch (ex: Exception) {
                XLog.d(TAG, "json err: $ex")
            }
            var count = 0
            var error = 0
            if (items?.isNotEmpty() == true) {
                for (item in items) {
                    // IDが無い場合はスキップ
                    if (item.uuid.isEmpty()) {
                        error++
                        continue
                    }
                    try {
                        db.bkStoreData(item)
                        count++
                        if (count == 1) {
                            // １件でも書き込めたら元データを削除して最初のデータを再度書き込み
                            db.bkRemoveAll()
                            db.bkStoreData(item)
                        }
                    }
                    catch (ex: Exception) {
                        XLog.d(TAG, "item err: $ex")
                        error++
                    }
                }
            }
            handler.post {
                callback(count, error)
            }
        }.start()
    }
}