package com.jjworkshop.android.radiosnap.playlist

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import com.jjworkshop.android.radiosnap.App
import com.jjworkshop.android.radiosnap.App.Companion.instance
import com.jjworkshop.android.radiosnap.R
import com.jjworkshop.android.radiosnap.XLog
import com.jjworkshop.android.radiosnap.common.model.DownloadItem
import com.jjworkshop.android.radiosnap.common.model.XRadiSnaDB
import com.jjworkshop.android.radiosnap.main.downloader.RadikoDownloader
import com.jjworkshop.android.radiosnap.playlist.PlaylistActivity.Companion.TAG
import io.reactivex.subjects.BehaviorSubject
import io.reactivex.subjects.Subject
import java.io.File

// 再生時のプログレス情報
class PlProgress(var id: String, var currentPosition: Int, var duration: Int) {
    // Downloadデータの uuid
    // currentPosition: 再生している位置（mm秒
    // duration: 番組の長さ（mm秒）
}

class PlaylistPresenter : Any() {

    // 処理ステータス

    // 再生中をチェック
    val playingCheck: Subject<Boolean> = BehaviorSubject.create()
    // 再生中のプログレス通知
    val mediaPlayerProgress: Subject<PlProgress> = BehaviorSubject.create()
    // 再生中
    val isPlaying: Subject<Boolean> = BehaviorSubject.create()
    val playedCount: Subject<Int> = BehaviorSubject.create()

    // 各処理

    // ソートパタン
    var downloadDataSortPattern: Int
        get() {
            val pref = instance!!.getSharedPreferences(App.APP_PREFS, Context.MODE_PRIVATE)
            return pref.getInt(App.USER_DEFKEY_DL_SORT_PATTERN, 0)
        }
        set(serial) {
            val pref = instance!!.getSharedPreferences(App.APP_PREFS, Context.MODE_PRIVATE)
            val editor = pref.edit()
            editor.putInt(App.USER_DEFKEY_DL_SORT_PATTERN, serial)
            editor.apply()
        }

    // 削除の確認
    var showConfirmDeleteDialog: Boolean
        get() {
            val pref = instance!!.getSharedPreferences(App.APP_PREFS, Context.MODE_PRIVATE)
            return pref.getBoolean(App.USER_DEFKEY_DL_DEL_CONFIRM, true)
        }
        set(on) {
            val pref =
                instance!!.getSharedPreferences(App.APP_PREFS, Context.MODE_PRIVATE)
            val editor = pref.edit()
            editor.putBoolean(App.USER_DEFKEY_DL_DEL_CONFIRM, on)
            editor.apply()
        }

    // コピーの確認
    var showConfirmCopyDialog: Boolean
        get() {
            val pref = instance!!.getSharedPreferences(App.APP_PREFS, Context.MODE_PRIVATE)
            return pref.getBoolean(App.USER_DEFKEY_DL_COPY_CONFIRM, true)
        }
        set(on) {
            val pref =
                instance!!.getSharedPreferences(App.APP_PREFS, Context.MODE_PRIVATE)
            val editor = pref.edit()
            editor.putBoolean(App.USER_DEFKEY_DL_COPY_CONFIRM, on)
            editor.apply()
        }

    // メディアストアにコピー
    fun copyFileToMediaStore(context: Context, item: DownloadItem): Uri? {
        val audioPath = context.getString(R.string.audio_path)
        val appName = context.getString(R.string.app_name)
        val fileName = App.makeDlFileName(item.stationId, item.startDt)
        val file = File(context.filesDir, "$audioPath/$fileName")
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, "audio/m4a")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/$appName")
        }
        val resolver: ContentResolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
        uri?.let {
            resolver.openOutputStream(it)?.use { outputStream ->
                file.inputStream().use { inputStream ->
                    inputStream.copyTo(outputStream)
                }
            }
        }
        return uri
    }

    // 再生済みをまとめて削除
    fun deleteAllPlayed(context: Context, callback: () -> Unit) {
        val dbm = XRadiSnaDB.instance
        // 再生済み一覧を取得してファイルを削除 （v1.1.4 で追加）
        val list = dbm.dlGetAllPlayed()
        for (uuid in list) {
            val item = dbm.dlGetItem(uuid)
            item?.let {
                val fileName = App.makeDlFileName(it.stationId, it.startDt)
                if (RadikoDownloader.deleteFile(context, fileName)) {
                    XLog.d(TAG, "削除ファイル[${it.title}]:${fileName}")
                }
            }
        }
        // DBから削除
        Thread {
            val db = XRadiSnaDB.instance
            db.beginTransaction()
            try {
                db.dlRemoveAllPlayed()
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
            Handler(Looper.getMainLooper()).post {
                // メインスレッドで処理
                callback()
            }
        }.start()
    }
}