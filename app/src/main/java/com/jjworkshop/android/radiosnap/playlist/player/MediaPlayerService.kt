package com.jjworkshop.android.radiosnap.playlist.player

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadataRetriever
import android.os.Binder
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.core.app.NotificationCompat
import androidx.media.session.MediaButtonReceiver
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.jjworkshop.android.radiosnap.R
import com.jjworkshop.android.radiosnap.XLog
import com.jjworkshop.android.radiosnap.common.model.DownloadItem
import com.jjworkshop.android.radiosnap.common.model.XRadiSnaDB
import io.reactivex.subjects.BehaviorSubject
import io.reactivex.subjects.Subject
import java.io.File

class MediaPlayerService : Service() {

    // 再生中をチェック
    fun isPlaying(): Boolean {
        return exoPlayer.isPlaying
    }

    companion object {
        const val TAG = "Playlist-MPService"
        const val CHANNEL_ID = "MEDIA_PLAYBACK_CHANNEL"
        const val NOTIFICATION_ID = 2
    }

    lateinit var exoPlayer: ExoPlayer
    private val binder = MediaPlayerBinder()
    private lateinit var mediaSession: MediaSessionCompat
    private lateinit var audioManager: AudioManager
    private lateinit var audioFocusRequest: AudioFocusRequest
    private lateinit var handler: Handler
    private lateinit var progressRunnable: Runnable
    private var sourceFilePath: String? = null
    private var downloadItem: DownloadItem? = null
    private var uuid: String? = null
    private var notificationMode = 0 // 0=MediaStyle 1=通常通知（TIDO: あとで設定に変更）
    private var notificationBuilder: NotificationCompat.Builder? = null
    private var isProgressWatching = false
    val playingSound: Subject<Boolean> = BehaviorSubject.create()
    val mediaPlayerPrepared: Subject<Boolean> = BehaviorSubject.create()
    val mediaPlayerCompleted: Subject<Boolean> = BehaviorSubject.create()

    val playingUuid: String? get() { return uuid }
    val playingTitle: String? get() { return downloadItem?.title }

    inner class MediaPlayerBinder : Binder() {
        fun getService(): MediaPlayerService = this@MediaPlayerService
    }

    override fun onCreate() {
        super.onCreate()
        exoPlayer = ExoPlayer.Builder(this).build()
        exoPlayer.addListener(playerListener)
        // 以下イヤホンでのコントロール用
        val mediaButtonIntent = Intent(Intent.ACTION_MEDIA_BUTTON)
        val pendingIntent = PendingIntent.getBroadcast(
            this,
            0,
            mediaButtonIntent,
            PendingIntent.FLAG_IMMUTABLE
        )
        // メディアセッションを作成
        mediaSession = MediaSessionCompat(this, "MediaPlayerService", null, pendingIntent)
        mediaSession.setCallback(mediaSessionCallback)
        mediaSession.isActive = true

        // 通知の更新処理用
        handler = Handler(Looper.getMainLooper())
        progressRunnable = object : Runnable {
            override fun run() {
                updateNotificationProgress()
                handler.postDelayed(this, 1000) // 1秒ごとに更新
            }
        }

        // AudioManagerの初期化
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()

        audioFocusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(audioAttributes)
            .setOnAudioFocusChangeListener { focusChange ->
                when (focusChange) {
                    AudioManager.AUDIOFOCUS_LOSS -> {
                        // 他のアプリがオーディオフォーカスを取得した場合
                        if (exoPlayer.isPlaying) {
                            playPause()
                            XLog.d(TAG, "AF_PAUSE")
                        }
                    }
                    AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                        // 一時的に音声が停止される場合
                        if (exoPlayer.isPlaying) {
                            playPause()
                            XLog.d(TAG, "AF_PAUSE_T")
                        }
                    }
                    AudioManager.AUDIOFOCUS_GAIN -> {
                        // オーディオフォーカスが再取得された場合
                        if (!exoPlayer.isPlaying) {
                            play()
                            XLog.d(TAG, "AF_PLAY")
                        }
                    }
                }
            }
            .build()
        // オーディオフォーカスをリクエスト
        val result = audioManager.requestAudioFocus(audioFocusRequest)
        XLog.d(TAG, "REQ-AudioFocus: ${result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED}")

    }

    // 通知：　更新開始
    private fun startUpdatingProgress() {
        if (!isProgressWatching) {
            XLog.d(TAG, "通知更新START!!")
            handler.post(progressRunnable)
            isProgressWatching = true
        }
    }

    // 通知：　更新停止
    private fun stopUpdatingProgress() {
        if (isProgressWatching) {
            XLog.d(TAG, "通知更新STOP!!")
            handler.removeCallbacks(progressRunnable)
            isProgressWatching = false
        }
    }

    // 通知：　更新処理
    private fun updateNotificationProgress() {
        sourceFilePath?.let {filePath ->
            val file = File(filePath)
            if (!file.exists()) {
                XLog.d(TAG, "ファイルが存在しないため通知更新スキップ: $filePath")
                return
            }
            XLog.d(TAG, "通知更新...")
            val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val notification = createNotification(
                getAlbumTitle(filePath) ?: "No Title",
                getAlbumArtist(filePath) ?: "",
                getAlbumArt(filePath)
            )
            notificationManager.notify(NOTIFICATION_ID, notification)
            // メディアセッションのプログレスを定期更新
            updatePlaybackState()
        }
    }

    // メディアプレイヤーからのコールバック（イアフォンの通知もここ）
    private val mediaSessionCallback = object : MediaSessionCompat.Callback() {
        override fun onPlay() {
            super.onPlay()
            if (!exoPlayer.isPlaying) {
                play()
                XLog.d(TAG, "M_PLAY")
            }
        }
        override fun onPause() {
            super.onPause()
            if (exoPlayer.isPlaying) {
                playPause()
                XLog.d(TAG, "M_PAUSE")
            }
        }
        override fun onStop() {
            super.onStop()
            if (exoPlayer.isPlaying) {
                playStop()
                XLog.d(TAG, "M_STOP")
            }
        }
        override fun onSeekTo(pos: Long) {
            super.onSeekTo(pos)
            exoPlayer.seekTo(pos)
        }
    }

    // イヤホンが終了したときに再生を止める
    private val audioNoisyFilter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
    private val audioNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            playPause()
            XLog.d(TAG, "Y_OUT_PAUSE")
        }
    }

    // メディアプレイヤーからの応答（リスナー）
    private val playerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_READY -> {
                    mediaPlayerPrepared.onNext(true)
                    // イヤホンすっぽ抜け対応
                    registerReceiver(audioNoisyReceiver, audioNoisyFilter)
                }
                Player.STATE_ENDED -> {
                    // イヤホンすっぽ抜け対応停止
                    unregisterReceiver(audioNoisyReceiver)
                    // ステータスを played に更新（UIからこちらに移動）
                    downloadItem?.let {
                        val db = XRadiSnaDB.instance
                        // 終了
                        db.dlUpdateMediaStorePlayed(it.uuid, 1)
                        XLog.d(TAG, "UpdateMediaStorePlayed: ${it.uuid}")
                    }
                    // 完了を通知
                    mediaPlayerCompleted.onNext(true)
                    // 通知を消してService停止
                    XLog.d(TAG, "STATE_ENDED")
                    stopServiceAndRemoveNotification()
                }
                Player.STATE_BUFFERING -> { }
                Player.STATE_IDLE -> { }
            }
        }
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            updatePlaybackState()   // これは通知のボタン更新用
        }
    }

    // ボタン操作に応答して状態変更（UI及びイアフォンから）& 定期更新
    private fun updatePlaybackState() {
        val playbackState = if (exoPlayer.isPlaying) {
            PlaybackStateCompat.STATE_PLAYING
        } else {
            PlaybackStateCompat.STATE_PAUSED
        }
        val playbackStateCompat = PlaybackStateCompat.Builder()
            .setActions(
                PlaybackStateCompat.ACTION_PLAY or
                        PlaybackStateCompat.ACTION_PAUSE or
                        PlaybackStateCompat.ACTION_STOP or
                        PlaybackStateCompat.ACTION_SEEK_TO
            )
            .setState(playbackState, exoPlayer.currentPosition, 1.0f)
            .build()

        // これがないとメディアプレイヤーのSeekBarが更新されない（これで、すげーはまった…）
        val mediaMetadata = MediaMetadataCompat.Builder()
            .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, exoPlayer.duration)
            .build()
        mediaSession.setMetadata(mediaMetadata)

        mediaSession.setPlaybackState(playbackStateCompat)
        XLog.d(TAG, "mediaSession: pos=${exoPlayer.currentPosition} duration=${exoPlayer.duration}")
    }

    // Serviceの開始（UIからの各ボタン押下毎に処理される）
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        MediaButtonReceiver.handleIntent(mediaSession, intent) // イヤホン用
        val path = intent?.getStringExtra("FILE_PATH")
        val id = intent?.getStringExtra("UUID")
        val nMode = intent?.getIntExtra("N_MODE", -1)
        path?.let {
            val startPosition = intent.getIntExtra("START_POSITION", 0)
            XLog.d(TAG, "onStartCommand: startPos=$startPosition")
            // PLAY 以外の操作では "FILE_PATH"や"UUID" 等は流れてこないからここで再生情報を保存する
            if (id != null)     {
                uuid = id
                val db = XRadiSnaDB.instance
                downloadItem = db.dlGetItem(id)
            }
            sourceFilePath = it
            if (nMode != null && nMode != -1)  notificationMode = nMode
            initializeExoPlayer(it, startPosition)
        }
        when (intent?.action) {
            "PLAY" -> {
                play()
                XLog.d(TAG, "PLAY")
            }
            "CONTINUE" -> {
                play()
                XLog.d(TAG, "CONTINUE")
            }
            "PAUSE" -> {
                playPause()
                XLog.d(TAG, "PAUSE")
            }
            "STOP" -> {
                playStop()
                XLog.d(TAG, "STOP")
            }
            "FORWARD" -> {
                forward()
            }
            "REWIND" -> {
                rewind()
            }
        }
        XLog.d(TAG, "onStartCommand: Last")
        return START_STICKY
    }

    // 再生（とコンテニュー）
    private fun play() {
        exoPlayer.play()
        updatePlaybackState()
        playingSound.onNext(true)
        startUpdatingProgress()
        dbUpdatePlaybackSecs()
    }

    // 再生のポーズ
    private fun playPause() {
        exoPlayer.pause()
        updatePlaybackState()
        playingSound.onNext(false)
        startUpdatingProgress()
        dbUpdatePlaybackSecs()
    }

    // 再生先送り
    private fun forward() {
        exoPlayer.seekTo(exoPlayer.currentPosition + 10000)
        updatePlaybackState()
        startUpdatingProgress()
        dbUpdatePlaybackSecs()
    }

    // 再生巻き戻し
    private fun rewind() {
        exoPlayer.seekTo(exoPlayer.currentPosition - 10000)
        updatePlaybackState()
        startUpdatingProgress()
        dbUpdatePlaybackSecs()
    }

    // 再生ストップ
    private fun playStop() {
        exoPlayer.stop()
        updatePlaybackState()
        playingSound.onNext(false)
        stopUpdatingProgress()
        dbUpdatePlaybackSecs()
        stopSelf()
    }

    // 再生時間をDB更新（UIからこちらに移動、再生切替時はUIから呼ぶ R10）
    fun dbUpdatePlaybackSecs() {
        downloadItem?.let {
            val db = XRadiSnaDB.instance
            var playbackSec = (exoPlayer.currentPosition / 1000).toInt()
            val duration = (exoPlayer.duration / 1000).toInt()
            val item = db.dlGetItem(it.uuid)
            if (item?.played != 0) { playbackSec = -1 }
            XLog.d(TAG, "DB_UpdatePlaybackSecs: ${item?.title} - pbSec=$playbackSec")
            db.dlUpdatePlaybackSecs(it.uuid, playbackSec, duration)
        }
    }

    // 再生（PLAY）開始毎に呼ばれるイニシャライザ
    private fun initializeExoPlayer(filePath: String, startPosition: Int) {
        exoPlayer.setMediaItem(MediaItem.fromUri(filePath))
        exoPlayer.prepare()
        exoPlayer.seekTo((startPosition * 1000).toLong())
        exoPlayer.play()

        val albumArt = getAlbumArt(filePath)
        val albumTitle = getAlbumTitle(filePath) ?: "No Title"
        val albumArtist = getAlbumArtist(filePath) ?: ""

        // 通知を表示し、フォアグラウンドサービスとして開始
        startForeground(NOTIFICATION_ID, createNotification(albumTitle, albumArtist, albumArt))
    }

    // 通知を作成
    private fun createNotification(albumTitle: String, albumArtist: String, albumArt: Bitmap?): Notification {
        XLog.d(TAG, "createNotification: ${exoPlayer.isPlaying}")
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Media Play Service",
            NotificationManager.IMPORTANCE_LOW
        )
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(channel)
        notificationBuilder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(albumTitle)
            .setContentText(albumArtist)
            .setSmallIcon(R.mipmap.ic_notification_mp)
            .setLargeIcon(albumArt)
            .setProgress(exoPlayer.duration.toInt(), exoPlayer.currentPosition.toInt(), false)
            .addAction(getPlayPauseAction())
        if (notificationMode == 0) {
            // メディアスタイル
            notificationBuilder?.let {
                //it.addAction(getForwardAction())
                //it.addAction(getRewindAction())
                it.setStyle(androidx.media.app.NotificationCompat.MediaStyle()
                    .setMediaSession(mediaSession.sessionToken)
                    .setShowActionsInCompactView(0))
            }
        }

        return notificationBuilder!!.build()
    }

    // 通知のボタンアクション
    private fun getPlayPauseAction(): NotificationCompat.Action {
        return if (exoPlayer.isPlaying) {
            NotificationCompat.Action(
                R.drawable.ic_ctl_pause, "PAUSE", getPendingIntent("PAUSE")
            )
        } else {
            NotificationCompat.Action(
                R.drawable.ic_ctl_play, "PLAY", getPendingIntent("PLAY")
            )
        }
    }
    private fun getForwardAction(): NotificationCompat.Action {
        return NotificationCompat.Action(
            R.drawable.ic_ctl_forward, "FORWARD", getPendingIntent("FORWARD")
        )
    }
    private fun getRewindAction(): NotificationCompat.Action {
        return NotificationCompat.Action(
            R.drawable.ic_ctl_rewind, "REWIND", getPendingIntent("REWIND")
        )
    }

    // アクションのPendingIntentを取得
    private fun getPendingIntent(action: String): PendingIntent {
        val intent = Intent(this, MediaPlayerService::class.java).apply {
            this.action = action
        }
        return PendingIntent.getService(
            this,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE)
    }

    // アルバムタイトルを取得
    private fun getAlbumTitle(filePath: String): String? {
        downloadItem?.let {
            return it.title
        }
        // 以下文字化けの可能性ありだけど、念の為残しておく
        val retriever = MediaMetadataRetriever()
        retriever.setDataSource(filePath)
        return retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
    }

    // アルバムのアーティストを取得
    private fun getAlbumArtist(filePath: String): String? {
        downloadItem?.let {
            return it.stationName
        }
        // 以下文字化けの可能性ありだけど、念の為残しておく
        val retriever = MediaMetadataRetriever()
        retriever.setDataSource(filePath)
        return retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
    }

    // アルバムアートを取得
    private fun getAlbumArt(filePath: String): Bitmap? {
        val retriever = MediaMetadataRetriever()
        retriever.setDataSource(filePath)
        val albumArtData = retriever.embeddedPicture
        retriever.release()
        return if (albumArtData != null) {
            BitmapFactory.decodeByteArray(albumArtData, 0, albumArtData.size)
        } else {
            null
        }
    }

    // 通知を消してService停止
    private fun stopServiceAndRemoveNotification() {
        stopUpdatingProgress()  // 通知停止
        stopForeground(STOP_FOREGROUND_REMOVE) // 通知を取り除く
        stopSelf() // サービスを停止
    }

    override fun onDestroy() {
        XLog.d(TAG, "onDestroy")
        exoPlayer.release()
        mediaSession.release()
        audioManager.abandonAudioFocusRequest(audioFocusRequest)
        // 通知を消してService停止
        stopServiceAndRemoveNotification()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder {
        return binder
    }

    fun getCurrentPosition(): Int {
        return exoPlayer.currentPosition.toInt()
    }

    fun getDuration(): Int {
        return exoPlayer.duration.toInt()
    }

    fun seekTo(position: Int) {
        exoPlayer.seekTo(position.toLong())
    }
}