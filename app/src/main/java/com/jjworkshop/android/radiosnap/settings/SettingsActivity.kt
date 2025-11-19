package com.jjworkshop.android.radiosnap.settings

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.animation.AlphaAnimation
import android.view.animation.Animation
import android.widget.ImageView
import android.widget.RadioGroup
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.afollestad.materialdialogs.MaterialDialog
import com.google.android.material.switchmaterial.SwitchMaterial
import com.jakewharton.rxbinding2.view.RxView
import com.jakewharton.rxbinding2.widget.RxCompoundButton
import com.jakewharton.rxbinding2.widget.RxRadioGroup
import com.jjworkshop.android.radiosnap.App
import com.jjworkshop.android.radiosnap.R
import com.jjworkshop.android.radiosnap.XLog
import com.jjworkshop.android.radiosnap.common.CommonActivity
import io.reactivex.android.schedulers.AndroidSchedulers
import java.io.BufferedReader
import java.io.InputStreamReader

class SettingsActivity: CommonActivity() {
    companion object {
        const val TAG = "SettingsActivity"
    }

    private val backBtn: ImageView by lazy { findViewById(R.id.st_header_back) }
    private val cacheClearBtn: TextView by lazy { findViewById(R.id.st_row11_btn) }
    private val pswClearBtn: TextView by lazy { findViewById(R.id.st_row12_btn) }
    private val playlistSwitch: SwitchMaterial by lazy { findViewById(R.id.st_row13_btn) }
    private val themeRadioGroup: RadioGroup by lazy { findViewById(R.id.st_theme) }
    private val playerRadioGroup: RadioGroup by lazy { findViewById(R.id.st_player) }
    private val notificationRadioGroup: RadioGroup by lazy { findViewById(R.id.st_notification) }

    private val backupRestoreRow: TextView by lazy { findViewById(R.id.st_row20_title) }
    private val licenseKeyRow: TextView by lazy { findViewById(R.id.st_row21_title) }
    private val appHelpRow: TextView by lazy { findViewById(R.id.st_row22_title) }
    private val appNewsRow: TextView by lazy { findViewById(R.id.st_row23_title) }
    private val appNewsMarkText: TextView by lazy { findViewById(R.id.st_app_news_mark) }
    private val appVersionRow: TextView by lazy { findViewById(R.id.st_row24_title) }
    private val appVersionText: TextView by lazy { findViewById(R.id.st_app_version_text) }
    private val appUuidText: TextView by lazy { findViewById(R.id.st_app_uuid_text) }

    // ラジオボタンのIDリスト
    private val themeIdTbl = listOf(
        R.id.st_theme_system,
        R.id.st_theme_light,
        R.id.st_theme_night
    )
    private val playerIdTbl = listOf(
        R.id.st_player_inner,
        R.id.st_player_intent
    )
    private val notificationIdTbl = listOf(
        R.id.st_notification_media,
        R.id.st_notification_normal
    )

    // 設定変更をMainActivityに通知
    private var changeSetting = false
    // バージョン部分のタップカウント
    private var tapCount = 0

    // Presenter
    private val presenter = SettingsPresenter(this)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_settings)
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
        // 設定の初期値
        setupInitialValue()
        // オブザーバーの設定
        setupObservers()
    }

    // 設定の初期値
    private fun setupInitialValue() {
        // アプリバージョンを表示
        appVersionText.text = "${App.versionName}-R${App.versionCode}"
        appUuidText.text = "${App.appUUID}"
        // ライセンス情報を表示
        checkLicense()
        // Rx双方向バインドしてないので、初期値で各UIを設定している
        playlistSwitch.isChecked = App.showDownloadListWhenStart
        themeRadioGroup.check(themeIdTbl[App.themeIdx])
        playerRadioGroup.check(playerIdTbl[if (App.externalPlayer) 1 else 0])
        notificationRadioGroup.check(notificationIdTbl[App.notificationMode])
    }

    // ライセンス確認
    @SuppressLint("SetTextI18n")
    private fun checkLicense() {
        val key = App.licenseKey ?: return
        SettingsPresenter.checkLicenseKey(key) { email ->
            if (email != null) {
                // ライセンスキーが有効な場合
                licenseKeyRow.text = "登録ユーザー: $email"
                licenseKeyRow.isEnabled = false
            }
        }
    }

    override fun onStart() {
        super.onStart()
        presenter.bindMediaPlayerService()
    }

    override fun onStop() {
        super.onStop()
        presenter.unbindMediaPlayerService()
    }

    override fun onResume() {
        super.onResume()
        if (App.appNewsLastUpdate != App.appNewsUpdate) {
            appNewsRow.text = getString(R.string.st_row23_title_new)
            appNewsRow.setTextColor(ContextCompat.getColor(this, R.color.colorOrangeText))
            appNewsMarkText.visibility = View.VISIBLE
            blinkText(appNewsMarkText)
        }
        else {
            appNewsRow.text = getString(R.string.st_row23_title)
            appNewsRow.setTextColor(ContextCompat.getColor(this, R.color.colorLabel))
            appNewsMarkText.text = ""
        }
    }

    // オブザーバーの設定
    private fun setupObservers() {

        // 戻るボタン
        val backBtnObs = RxView.clicks(backBtn)
            .subscribe {
                finish()
            }

        // データキャッシュクリアボタン
        val cacheClearBtnObs = RxView.clicks(cacheClearBtn)
            .subscribe {
                val mediaPlayerService = presenter.binder?.getService()
                if (mediaPlayerService?.isPlaying() == true) {
                    // プレイ中は削除できない
                    shortMessage(this, R.string.toast_is_playing)
                }
                else {
                    clearCache()
                }
            }

        // パスワードクリアボタン
        val pswClearBtnObs = RxView.clicks(pswClearBtn)
            .subscribe {
                clearPassword()
            }

        // 起動時にダウンロード一覧を表示スイッチ
        val playlistSwitchObs = RxCompoundButton.checkedChanges(playlistSwitch)
            .subscribe { on ->
                XLog.d(TAG, "起動時にダウンロードを表示:$on")
                App.showDownloadListWhenStart = on
            }

        // テーマ設定のラジオボタン
        val themeRadioGroupObs = RxRadioGroup.checkedChanges(themeRadioGroup)
            .subscribe { resourcesId ->
                val idx = themeIdTbl.indexOf(resourcesId)
                XLog.d(TAG, "テーマ設定:$idx")
                App.themeIdx = idx
                // Themeを変更
                App.changeTheme(idx)
            }

        // プレイヤー設定のラジオボタン
        val playerRadioGroupObs = RxRadioGroup.checkedChanges(playerRadioGroup)
            .subscribe { resourcesId ->
                val idx = playerIdTbl.indexOf(resourcesId)
                XLog.d(TAG, "プレイヤー設定:$idx")
                App.externalPlayer = idx != 0
            }

        // らじすな再生時の通知設定のラジオボタン
        val notificationRadioGroupObs = RxRadioGroup.checkedChanges(notificationRadioGroup)
            .subscribe { resourcesId ->
                val idx = notificationIdTbl.indexOf(resourcesId)
                XLog.d(TAG, "らじすな通知設定:$idx")
                App.notificationMode = idx
            }

        // バックアップと復元
        val backupRestoreRowObs = RxView.clicks(backupRestoreRow)
            .subscribe {
                XLog.d(TAG, "バックアップと復元")
                showCardBackupRestore()
            }

        // ライセンスキー入力
        val licenseKeyRowObs = RxView.clicks(licenseKeyRow)
            .subscribe {
                XLog.d(TAG, "ライセンスキー入力")
                MaterialDialog.Builder(this)
                    .title(R.string.dnl_title)
                    .content(R.string.dnl_content)
                    .inputType(android.text.InputType.TYPE_CLASS_TEXT)
                    .input("ライセンスキーをここにペースト", "") { _, input ->
                        val key = input.toString()
                        SettingsPresenter.checkLicenseKey(key) { email ->
                            if (email != null) {
                                // ライセンスキーが有効な場合
                                App.radikoLoginInfo = key
                                XLog.d(TAG, "KEY: $key EMAIL: $email")
                                App.licenseKey = key
                                checkLicense()
                                changeSetting = true
                            } else {
                                // ライセンスキーが無効な場合
                                shortMessage(this, R.string.toast_license_key_ng)
                            }
                        }
                    }
                    .positiveText(R.string.DONE)
                    .negativeText(R.string.CANCEL)
                    .build()
                    .show()
            }

        // ヘルプ＆サポートタップ
        val appHelpRowObs = RxView.clicks(appHelpRow)
            .subscribe {
                XLog.d(TAG, "使い方の説明")
                presenter.gotoHelpSite(this)
            }

        // アプリニュースタップ
        val appNewsRowObs = RxView.clicks(appNewsRow)
            .subscribe {
                XLog.d(TAG, "アプリニュース")
                App.appNewsLastUpdate = App.appNewsUpdate
                presenter.gotoAppNewsSite(this)
            }

        // アプリバージョンタップ
        val appVersionRowObs = RxView.clicks(appVersionRow)
            .subscribe {
                XLog.d(TAG, "アプリバージョン: $tapCount")
                tapCount++
                if (tapCount >= 5) {
                    tapCount = -1000
                    App.appUUID?.let { App.copyTextToClipboard(this, it) }
                    shortMessage(this, R.string.toast_app_uuid)
                }
            }

        // バックアップ完了
        val finishBackupObs = presenter.finishBackup
            .observeOn(AndroidSchedulers.mainThread())
            .subscribe {
                XLog.d(TAG, "バックアップ完了！")
                shortMessage(this, R.string.card_saved)
            }

        // 全ての subscribe の破棄を登録
        disposeBag.addAll(
            backBtnObs, cacheClearBtnObs, pswClearBtnObs, playlistSwitchObs,
            themeRadioGroupObs, playerRadioGroupObs, notificationRadioGroupObs,
            backupRestoreRowObs, licenseKeyRowObs, appHelpRowObs, appNewsRowObs, appVersionRowObs,
            finishBackupObs)
    }

    private fun clearCache() {
        MaterialDialog.Builder(this)
            .title(R.string.NOTICE)
            .content(resources.getString(R.string.cache_clear))
            .positiveText(resources.getString(R.string.YES))
            .onPositive { /*dlg*/ _, _ ->
                XLog.d(TAG, "キャッシュクリア")
                presenter.deleteCache()
            }
            .negativeText(resources.getString(R.string.NO))
            .build()
            .show()
    }

    private fun clearPassword() {
        MaterialDialog.Builder(this)
            .title(R.string.NOTICE)
            .content(resources.getString(R.string.login_psw_clear))
            .positiveText(resources.getString(R.string.YES))
            .onPositive { /*dlg*/ _, _ ->
                XLog.d(TAG, "パスワードクリア")
                presenter.clearPassword()
                changeSetting = true
            }
            .negativeText(resources.getString(R.string.NO))
            .build()
            .show()
    }

    // テキストを点滅させる
    private fun blinkText(txtView: TextView) {
        val anm: Animation = AlphaAnimation(0.0f, 1.0f)
        anm.duration = 600
        anm.startOffset = 300
        anm.repeatMode = Animation.REVERSE
        anm.repeatCount = Animation.INFINITE
        txtView.startAnimation(anm)
    }

    // 終了処理
    override fun finish() {
        super.finish()
        if (changeSetting) {
            val intent = Intent()
            intent.putExtra("CHANGE_SETTING", true)
            setResult(RESULT_OK, intent)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) { // APIレベル34以上
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, R.anim.left_in, R.anim.right_out)
        } else { // APIレベル34未満
            @Suppress("DEPRECATION")
            overridePendingTransition(R.anim.left_in, R.anim.right_out)
        }
    }

    // ■■■■■■■■■■ バックアップと復元関連 ■■■■■■■■■■

    // SAFファイル書き込み
    private var resultLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result: ActivityResult ->
        if (result.resultCode == RESULT_OK) {
            val resultData = result.data
            if (resultData != null) {
                val uri = resultData.data
                XLog.d(TAG, "URI: ${uri.toString()}")
                presenter.getAllCardDataToJson{
                    try {
                        contentResolver.openOutputStream(uri!!).use { outputStream ->
                            outputStream?.write(it.toByteArray())
                            outputStream?.close()
                            presenter.finishBackup.onNext(true)
                        }
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
            }
        }
    }

    // SAFファイル読み込み
    private var openLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri ?: return@registerForActivityResult
        try {
            contentResolver.takePersistableUriPermission(uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            contentResolver.openInputStream(uri).use { inputStream ->
                val reader = BufferedReader(InputStreamReader(inputStream))
                val jsonStr = reader.readLine()
                inputStream?.close()
                presenter.restore(jsonStr) { count, error ->
                    showRestoredDlg(count, error)
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    // カードのバックアップと復元
    private fun showCardBackupRestore() {
        // ダイアログ表示
        MaterialDialog.Builder(this)
            .content(resources.getString(R.string.backup_restore_info))
            .positiveText(resources.getString(R.string.card_backup))
            .onPositive { /*dlg*/ _, _ ->
                // バックアップ
                showBackupDlg()
            }
            .negativeText(resources.getString(R.string.card_restore))
            .onNegative { /*dlg*/ _, _ ->
                // 復元
                showRestoreDlg()
            }
            .neutralText(resources.getString(R.string.CANCEL))
            .build()
            .show()
    }

    // バックアップファイルダイアログ処理
    private fun showBackupDlg() {
        val cal = App.calendar
        val fileName = "RadioSnap_backup_${App.toSlashYmd(cal, false)}.json"
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT)
        intent.addCategory(Intent.CATEGORY_OPENABLE)
        intent.type = "application/json"
        intent.putExtra(Intent.EXTRA_TITLE, fileName)
        resultLauncher.launch(intent)
    }

    // 復元ファイルダイアログ処理
    private fun showRestoreDlg() {
        openLauncher.launch(arrayOf( "application/json"))
    }

    // 復元完了ダイアログ処理
    private fun showRestoredDlg(count: Int, err: Int) {
        changeSetting = true
        // ダイアログ表示
        val formatText = getText(if (count > 0) R.string.card_restored else R.string.card_restored_err).toString()
        val message = if (count > 0) formatText.format(count, err) else formatText
        MaterialDialog.Builder(this)
            .content(message)
            .neutralText(resources.getString(R.string.DONE))
            .build()
            .show()
    }

}