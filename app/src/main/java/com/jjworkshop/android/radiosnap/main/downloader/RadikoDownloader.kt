package com.jjworkshop.android.radiosnap.main.downloader

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Context.RECEIVER_NOT_EXPORTED
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.arthenica.ffmpegkit.FFmpegKitConfig
import com.jjworkshop.android.radiosnap.App
import com.jjworkshop.android.radiosnap.App.Companion.instance
import com.jjworkshop.android.radiosnap.R
import com.jjworkshop.android.radiosnap.XLog
import com.jjworkshop.android.radiosnap.common.model.BookingItem
import java.io.File
import java.io.FileOutputStream
import java.net.URL
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/**
 * Created by hiro on 2025/02/27.
 *
 * 参考：
 * Python   : https://qiita.com/miyama_daily/items/4f5cd4d4ce6bbe654de3
 * PHP      : https://koukun.jp/?p=316
 *
 */

// ダウンローダー
class RadikoDownloader(private val context: Context) : Any() {

    companion object {
        const val TAG = "RadikoDL"
        const val FINISH_DOWNLOAD = 999         // ダウンロード完了
        const val FINISH_DOWNLOAD_CANCEL = 900  // ダウンロードキャンセル
        const val FINISH_DOWNLOAD_ERR = -1      // ダウンロードエラー
        const val FINISH_LOGIN_ERR = -9         // ログインエラーエラー

        // ファイルの存在チェック
        fun isFileExists(context: Context, fileName: String): Boolean {
            val audioPath = context.getString(R.string.audio_path)
            val file = File(context.filesDir, "$audioPath/$fileName")
            return file.exists()
        }

        // ファイルを削除
        fun deleteFile(context: Context, fileName: String): Boolean {
            val audioPath = context.getString(R.string.audio_path)
            val file = File(context.filesDir, "$audioPath/$fileName")
            return file.delete()
        }

        // ファイルのURIを取得
        fun getAudioFileUri(context: Context, fileName: String): Uri? {
            val audioPath = context.getString(R.string.audio_path)
            val file = File(context.filesDir, "$audioPath/$fileName")
            return if (file.exists()) {
                FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
            } else {
                null
            }
        }
    }

    private var receiver: BroadcastReceiver? = null
    private var isReceiverRegistered = false

    // 番組カバーイメージを一時ファイルとしてダウンロード（ファイルはメタ情報として音声ファイルに保存される）
    private fun getCoverImage(imgUrl: String): String {
        val fileName = App.getFileNameWithExtension(imgUrl)
        val coverImageFile = File(context.cacheDir, fileName)
        if (coverImageFile.exists()) {
            XLog.d(TAG, "カバーIMG[$fileName]　既に存在")
            return coverImageFile.absolutePath
        }
        Thread {
            try {
                URL(imgUrl).openStream().use { input ->
                    FileOutputStream(coverImageFile).use { output ->
                        input.copyTo(output)
                    }
                }
                XLog.d(TAG, "カバーIMG[$fileName]　取得")
            } catch (e: Exception) {
                XLog.d(TAG, "カバーIMG[$fileName]　エラー(${e.message})")
            }
        }.start()
        return coverImageFile.absolutePath
    }

    // FFmpegのコマンド作成（トークンはあとから設定: %token% を置換する）
    private fun createFFmpegCommand(item: BookingItem, saveFile: String): Pair<String, Long> {
        val ft = item.startDt
        val to = item.endDt
        XLog.d(TAG, "FFmpeg[${item.title}]　$ft 〜 $to)")
        val formatter = DateTimeFormatter.ofPattern("yyyyMMddHHmmss")
        val ftDateTime = LocalDateTime.parse(ft, formatter)
        val toDateTime = LocalDateTime.parse(to, formatter)
        val playSeconds = ChronoUnit.SECONDS.between(ftDateTime, toDateTime)
        val audioPath = context.getString(R.string.audio_path)
        val artist = App.getStationNameById(instance!!, item.stationId)
        val album = item.title
        val file = File(context.filesDir, "$audioPath/$saveFile")
        val outputUri = FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
        val outputPath = FFmpegKitConfig.getSafParameterForWrite(context, outputUri)
        val inputUrl = "https://radiko.jp/v2/api/ts/playlist.m3u8?station_id=${item.stationId}&l=15&ft=$ft&to=$to"
        val command = "-headers \"X-RADIKO-AUTHTOKEN: %token%\" -i \"$inputUrl\" " +
                "-i \"${getCoverImage(item.imgUrl)}\" -map 0 -map 1 " +
                "-c copy -metadata artist=\"$artist\" -metadata album=\"$album\" " +
                "-disposition:v attached_pic \"$outputPath\""
        return Pair(command, playSeconds)
    }

    // ダウンロードリクエスト処理
    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    fun downloadRequest(email: String, psw: String, item: BookingItem, saveFile: String) {
        // 保存ディレクトリが存在チェック
        val audioPath = context.getString(R.string.audio_path)
        val directory = File(context.filesDir, audioPath)
        if (!directory.exists()) {
            directory.mkdirs()
            XLog.d(TAG, "保存ディレクトリ作成:($audioPath)")
        }
        // 既存ファイルが既にあるかチェック（ある場合は削除）
        val exist = deleteFile(context, saveFile)
        XLog.d(TAG, "既存ファイル削除($exist)")
        // FFmpegへのコマンド組み立てと番組の再生時間を取得
        val values = createFFmpegCommand(item, saveFile)

        // BroadcastReceiver の登録
        val receiverAction = "com.example.AudioConversionService.COMPLETE}"
        receiver = object : BroadcastReceiver() {
            // サービス完了を受取
            override fun onReceive(context: Context?, intent: Intent?) {
                val success = intent?.getBooleanExtra("success", false) ?: false
                XLog.d(TAG, "サービス完了通知: success=$success")
                if (isReceiverRegistered) {
                    context?.unregisterReceiver(this)
                    isReceiverRegistered = false
                }
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(receiver, IntentFilter(receiverAction), RECEIVER_NOT_EXPORTED)
        }
        else {
            context.registerReceiver(receiver, IntentFilter(receiverAction))
        }
        isReceiverRegistered = true

        // サービスを起動
        val serviceIntent = Intent(context, AudioConversionService::class.java).apply {
            putExtra("ffmpeg_command", values.first)
            putExtra("play_seconds", values.second)
            putExtra("item_id", item.uuid)
            putExtra("email", email)
            putExtra("psw", psw)
            putExtra("title", item.title)
            putExtra("saveFile", saveFile)
            putExtra("receiver_action", receiverAction)
        }
        if (AudioConversionService.isRunning) {
            XLog.d(TAG, "サービス稼働中（Que追加依頼）")
            context.startService(serviceIntent)
        } else {
            XLog.d(TAG, "サービス開始")
            ContextCompat.startForegroundService(context, serviceIntent)
        }
    }

    // サービスのキャンセル
    fun cancelDownload() {
        XLog.d(TAG, "キャンセル")
        val serviceIntent = Intent(context, AudioConversionService::class.java)
        context.stopService(serviceIntent)
        if (isReceiverRegistered) {
            receiver?.let {
                XLog.d(TAG, "unregisterReceiver")
                context.unregisterReceiver(it)
                isReceiverRegistered = false
            }
        }
    }

}