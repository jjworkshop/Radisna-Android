package com.jjworkshop.android.radiosnap

import android.annotation.SuppressLint
import android.app.Application
import android.content.*
import android.graphics.Point
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import androidx.appcompat.app.AppCompatDelegate
import com.jjworkshop.android.radiosnap.common.model.Region
import com.jjworkshop.android.radiosnap.common.model.StationDB
import java.text.SimpleDateFormat
import java.util.*

/**
 * Created by hiro on 2025/02/20.
 */
class App : Application() {

    // アプリ起動時
    override fun onCreate() {
        // Singleton
        super.onCreate()
        XLog.d("App", "** Create **")
        instance = this
        // テーマを適用
        changeTheme(themeIdx)
    }

    // アプリ終了時処理
    override fun onTerminate() {
        super.onTerminate()
        XLog.d("App", "** Terminate **")
    }

    companion object {

        @get:Synchronized
        var instance: App? = null
            private set

        @JvmStatic
        fun getInstance(): Context {
            return instance as Context
        }

        @Deprecated(
            "以下の行を参考に、自分のサーバのURLとAPI_PATHを設定してください。'JJW_DOMAIN' と 'API_PATH' を修正しないとアプリは動作しません。修正済みなら@Deprecatedを削除してください。",
            level = DeprecationLevel.ERROR
        )
        // TODO: 自分のサーバに設定を変更
        private const val JJW_DOMAIN = "https://hogehoge.com"
        const val API_PATH = "$JJW_DOMAIN/API/"

        // 初期のダウンロードクーポン数
        const val DEFAULT_COUPON_COUNT = 30
        // １日に１度追加するクーポンの数
        const val DAILY_COUPON = 2
        // クーポンの最大数
        const val MAX_COUPON = 99

        // 設定なし文字列
        var none_text = ""

        // 最新のアプリニュース更新日付
        var appNewsUpdate: String = ""

        // 現在起動中のメディア再生時の通知モード（変更するにはアプリ再起動）
        var currentNotificationMode = 0

        // DEFINE
        internal const val IS_ALREADY_PREF = "IS_ALREADY_PREF"      // true は初回起動ではない
        const val APP_PREFS = "RadioSnapPrefs"                      // アプリの設定保存
        private const val USER_DEFKEY_CONFIRM = "Confirm"           // アプリの利用規定確認ダイアログ表示
        private const val USER_APP_UUID = "AppUuid"                 // アプリの固有UUID
        private const val USER_DEFKEY_REWARD = "Reward"             // リワード確認ダイアログ表示
        private const val USER_DEFKEY_TOOLTIP_MODE = "TooltipMode"  // ツールチップの表示
        private const val USER_DEFKEY_THEME_IDX = "ThemeIdx"        // テーマのインデックス（0=システム,1=ライト,2=ナイト）
        private const val USER_DEFKEY_WAKEUP_CNT = "WakeupCnt"      // アプリの起動回数
        private const val USER_DEFKEY_LAST_W_CHECK_TIME = "LastWCheckTime"  // 最後にカード情報をチェックした時間（system m-sec）
        private const val USER_DEFKEY_RADIKO_LOGIN = "anyInfo"      // radikoログイン情報（id tab psw）
        private const val USER_DEFKEY_EXTERNAL_PLAYER = "ExPlayer"  // リワード確認ダイアログ表示
        private const val USER_DEFKEY_LAUNCH_DL_LIST = "LaunchDL"   // 起動時にダウンロードリストを表示
        private const val USER_DEFKEY_APP_NEWS = "AppNews"          // アプリニュースの最終更新日時
        const val USER_DEFKEY_DOWNLOAD_COUPON = "DCP"               // ダウンロードクーポン数
        private const val USER_DEFKEY_PREFERENTIAL_MODE = "PM"      // 優待モード
        const val USER_DEFKEY_ONCE_PER_DAY_MODE = "OncePerDay"      // 位置日一度
        const val USER_DEFKEY_DL_SORT_PATTERN = "DLSortPt"          // ダウンロードデータを表示する並び順
        const val USER_DEFKEY_DL_DEL_CONFIRM = "DlDelConfirm"       // ダウンロード削除確認ダイアログ表示
        const val USER_DEFKEY_DL_COPY_CONFIRM = "DlCpyConfirm"      // ダウンロードコピー確認ダイアログ表示
        const val USER_DEFKEY_CURRENT_STATION_ID = "CurrentSID"     // 番組一覧で現在選択中の放送局
        const val USER_DEFKEY_CURRENT_WEEK = "CurrentWeek"          // 番組一覧で現在選択中の曜日
        const val USER_DEFKEY_CURRENT_SEARCH_STR = "CurrentSStr"    // 番組一覧で現在選択中の検索文字
        private const val USER_DEFKEY_NOTIFICATION_MODE = "NModeM"  // 通知モード
        private const val USER_DEFKEY_LICENSE_KEY = "L_Kay"         // ラインセンスキー

        // 画面サイズを保存
        internal var windowSize: Point? = null

        // Region情報を保存
        // この値が null の場合は場所からの情報が拾えていない
        // StationLocalDB データは直近の情報を持つキャッシュとなってる
        internal  var region: Region? = null

        // radiko のリンク
        internal  var radikoUrl: String? = null

        // 放送局名を取得（StationDBの全放送局データより）
        fun getStationNameById(context: Context, id: String): String {
            val sdb = StationDB.instance
            val name = sdb.getName(context, id)
            name?.let {
                return it
            }
            return id
        }

        // 設定関連

        // テーマを変更
        fun changeTheme(idx: Int) {
            when (idx) {
                1 -> {  // ライトモード
                    AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
                }
                2 -> {  // ナイトモード
                    AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
                }
                else -> {   // システム依存モード
                    AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
                }
            }
        }

        // 初回起動時のツールチップ表示
        var isAlreadyShowTooltip: Boolean
            get() {
                val pref = instance!!.getSharedPreferences(APP_PREFS, Context.MODE_PRIVATE)
                return pref.getBoolean(USER_DEFKEY_TOOLTIP_MODE, false)
            }
            set(on) {
                val pref = instance!!.getSharedPreferences(APP_PREFS, Context.MODE_PRIVATE)
                val editor = pref.edit()
                editor.putBoolean(USER_DEFKEY_TOOLTIP_MODE, on)
                editor.apply()
            }

        // アプリの固有ID
        val appUUID: String
            get() {
                val pref = instance!!.getSharedPreferences(APP_PREFS, Context.MODE_PRIVATE)
                var uuid = pref.getString(USER_APP_UUID, null) ?: ""
                if (uuid.isEmpty()) {
                    uuid = UUID.randomUUID().toString()
                    val editor = pref.edit()
                    editor.putString(USER_APP_UUID, uuid)
                    editor.apply()
                }
                return uuid
            }

        // 最後にカード情報をチェックした時間（ System.currentTimeMillis() ）
        var lastWeatherCheckTime: Long
            get() {
                val pref = instance!!.getSharedPreferences(APP_PREFS, Context.MODE_PRIVATE)
                return pref.getLong(USER_DEFKEY_LAST_W_CHECK_TIME, 0)
            }
            set(serial) {
                val pref = instance!!.getSharedPreferences(APP_PREFS, Context.MODE_PRIVATE)
                val editor = pref.edit()
                editor.putLong(USER_DEFKEY_LAST_W_CHECK_TIME, serial)
                editor.apply()
            }

        // radiko ログイン情報
        var radikoLoginInfo: String?
            get() {
                val pref = instance!!.getSharedPreferences(APP_PREFS, Context.MODE_PRIVATE)
                val info = pref.getString(USER_DEFKEY_RADIKO_LOGIN, null)
                info?.let {
                    val bytes = Base64.getDecoder().decode(it)
                    return String(bytes)
                }
                return null
            }
            set(serial) {
                val pref = instance!!.getSharedPreferences(APP_PREFS, Context.MODE_PRIVATE)
                val editor = pref.edit()
                val bytes = serial?.toByteArray()
                bytes?.also {
                    editor.putString(USER_DEFKEY_RADIKO_LOGIN, Base64.getEncoder().encodeToString(bytes))
                }?: run{
                    editor.putString(USER_DEFKEY_RADIKO_LOGIN, null)
                }
                editor.apply()
            }

        // ダウンロードクーポンの数
        var numberOfDownloadCoupon: Int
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

        // 通知モード（0=メディアスタイル, 1=通常）
        var notificationMode: Int
            get() {
                val pref = instance!!.getSharedPreferences(APP_PREFS, Context.MODE_PRIVATE)
                return Integer.min(Integer.max(pref.getInt(USER_DEFKEY_NOTIFICATION_MODE, 0), 0), 1)
            }
            set(serial) {
                val pref = instance!!.getSharedPreferences(APP_PREFS, Context.MODE_PRIVATE)
                val editor = pref.edit()
                editor.putInt(USER_DEFKEY_NOTIFICATION_MODE, serial)
                editor.apply()
            }

        // ライセンスキー
        var licenseKey: String?
            get() {
                val pref = instance!!.getSharedPreferences(APP_PREFS, Context.MODE_PRIVATE)
                return pref.getString(USER_DEFKEY_LICENSE_KEY, null)
            }
            set(serial) {
                val pref = instance!!.getSharedPreferences(APP_PREFS, Context.MODE_PRIVATE)
                val editor = pref.edit()
                editor.putString(USER_DEFKEY_LICENSE_KEY, serial)
                editor.apply()
            }

        // 以下Applicationの共通処理

        // アプリのバーション取得
        val versionName: String
            get() {
                return BuildConfig.VERSION_NAME
            }


        // アプリのバーションコード取得
        val versionCode: Int
            get() {
                return BuildConfig.VERSION_CODE
            }

        // ブラウザでURLを開く
        fun openUrlToBrowser(context: Context, url: String) {
            val uri = Uri.parse(url)
            val intent = Intent(Intent.ACTION_VIEW, uri)
            context.startActivity(intent)
        }

        // ネットワーク状態チェック（0=接続中、マイナス値は接続していない）
        private val networkConnection: Int
            get() {
                var result = 0
                val cm =
                    instance!!.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
                val network = cm.activeNetwork
                network?.let {
                    val nc = cm.getNetworkCapabilities(network)
                    nc?.let {
                        if (nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                            XLog.d("APP network connection WiFi")
                            result = -2
                        } else if (nc.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) {
                            XLog.d("APP network connection Mobile")
                            result = -1
                        }
                    }
                }
                if (result == 0) {
                    XLog.d("APP network is not connection!!")
                }
                return result
            }
        val isOnline: Boolean
            get() {
                return networkConnection != 0
            }

        // アプリの利用規定ダイアログを表示するか？
        var showConfirmDialog: Boolean
            get() {
                val pref = instance!!.getSharedPreferences(APP_PREFS, Context.MODE_PRIVATE)
                return pref.getBoolean(USER_DEFKEY_CONFIRM, true)
            }
            set(on) {
                val pref =
                    instance!!.getSharedPreferences(APP_PREFS, Context.MODE_PRIVATE)
                val editor = pref.edit()
                editor.putBoolean(USER_DEFKEY_CONFIRM, on)
                editor.apply()
            }

        // 優待モード
        var preferentialMode: Boolean
            get() {
                val pref = instance!!.getSharedPreferences(APP_PREFS, Context.MODE_PRIVATE)
                return pref.getBoolean(USER_DEFKEY_PREFERENTIAL_MODE, false)
            }
            set(on) {
                val pref =
                    instance!!.getSharedPreferences(APP_PREFS, Context.MODE_PRIVATE)
                val editor = pref.edit()
                editor.putBoolean(USER_DEFKEY_PREFERENTIAL_MODE, on)
                editor.apply()
            }

        // レビュー訴求ダイアログを表示するか？
        var showRatingDialog: Boolean
            get() {
                val cycle = 10
                val pref = instance!!.getSharedPreferences(APP_PREFS, Context.MODE_PRIVATE)
                val count = pref.getInt(USER_DEFKEY_WAKEUP_CNT, 0) + 1
                if (count < 0) {
                    XLog.d("App", "レビュー訴求しない")
                    return false
                }
                val editor = pref.edit()
                editor.putInt(USER_DEFKEY_WAKEUP_CNT, if (count >= cycle) 0 else count)
                editor.apply()
                XLog.d("App", "レビュー訴求[$count]")
                return count == cycle
            }
            set(on) {
                val pref = instance!!.getSharedPreferences(APP_PREFS, Context.MODE_PRIVATE)
                val editor = pref.edit()
                editor.putInt(USER_DEFKEY_WAKEUP_CNT, if (on) 0 else -99)
                editor.apply()
                XLog.d("App", "レビュー訴求[${if (on) "後で" else "もうしない"}]")
            }

        // 外部のプレイヤーを利用（Intent利用）
        var externalPlayer: Boolean
            get() {
                val pref = instance!!.getSharedPreferences(APP_PREFS, Context.MODE_PRIVATE)
                return pref.getBoolean(USER_DEFKEY_EXTERNAL_PLAYER, false)
            }
            set(on) {
                val pref =
                    instance!!.getSharedPreferences(APP_PREFS, Context.MODE_PRIVATE)
                val editor = pref.edit()
                editor.putBoolean(USER_DEFKEY_EXTERNAL_PLAYER, on)
                editor.apply()
            }

        // 起動時にダウンロード一覧表示するかどうかチェック＆セット
        var showDownloadListWhenStart: Boolean
            get() {
                val pref = instance!!.getSharedPreferences(APP_PREFS, Context.MODE_PRIVATE)
                return pref.getBoolean(USER_DEFKEY_LAUNCH_DL_LIST, false)
            }
            set(on) {
                val pref = instance!!.getSharedPreferences(APP_PREFS, Context.MODE_PRIVATE)
                val editor = pref.edit()
                editor.putBoolean(USER_DEFKEY_LAUNCH_DL_LIST, on)
                editor.apply()
            }

        // テーマの番号
        var themeIdx: Int
            get() {
                val pref = instance!!.getSharedPreferences(APP_PREFS, Context.MODE_PRIVATE)
                return Integer.min(Integer.max(pref.getInt(USER_DEFKEY_THEME_IDX, 0), 0), 2)
            }
            set(idx) {
                val pref = instance!!.getSharedPreferences(APP_PREFS, Context.MODE_PRIVATE)
                val editor = pref.edit()
                editor.putInt(USER_DEFKEY_THEME_IDX, idx)
                editor.apply()
            }

        // アプリニュース最終更新日
        var appNewsLastUpdate: String?
            get() {
                val pref = instance!!.getSharedPreferences(APP_PREFS, Context.MODE_PRIVATE)
                return pref.getString(USER_DEFKEY_APP_NEWS, "")
            }
            set(text) {
                val pref = instance!!.getSharedPreferences(APP_PREFS, Context.MODE_PRIVATE)
                val editor = pref.edit()
                editor.putString(USER_DEFKEY_APP_NEWS, text)
                editor.apply()
            }

        // URL表記のファイル名から、ファイル名（拡張子付き）で取り出す
        fun getFileNameWithExtension(url: String): String {
            return url.substringAfterLast("/")
        }

        // 文字列をクリップボードにコピー
        fun copyTextToClipboard(context: Context, text: String) {
            val item = ClipData.Item(text)
            val mimeType = arrayOfNulls<String>(1)
            mimeType[0] = ClipDescription.MIMETYPE_TEXT_PLAIN
            val cd = ClipData(ClipDescription("text_data", mimeType), item)
            val cm = context.getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(cd)
        }

        // 数字文字か？
        fun isNumericStr(text: String): Boolean {
            return try {
                Integer.parseInt(text)
                true
            } catch (e: NumberFormatException) {
                false
            }
        }

        // カレンダーオブジェクトの取得（アプリで統一）
        val calendar: Calendar
            get() {
                return Calendar.getInstance()
            }

        // 本日の日付を取得（時分秒は０）
        fun getTodayWithoutTime(): Calendar {
            val today = calendar
            today.set(Calendar.HOUR_OF_DAY, 0)
            today.set(Calendar.MINUTE, 0)
            today.set(Calendar.SECOND, 0)
            today.set(Calendar.MILLISECOND, 0)
            return today
        }

        fun makeCalendar(yy: Int, mm: Int, dd: Int, HH: Int, MM: Int): Calendar {
            val cal = calendar
            cal.set(yy, mm - 1, dd, HH, MM, 0)
            return cal
        }

        // 曜日のショート表記（日本語のみ）:
        private fun toShortEE(week: Int): String {
            val weakName = arrayOf("日", "月", "火", "水", "木", "金", "土")
            return weakName[week]
        }

        // ローカル日付フォーマット（年月日、曜日）
        @SuppressLint("SimpleDateFormat")
        fun toYmdE(cal: Calendar?): String {
            return if (cal != null) {
                val sdf = SimpleDateFormat("yyyy年M月d日")
                val jpWeek = toShortEE(cal.get(Calendar.DAY_OF_WEEK) - 1)
                sdf.format(cal.time) + "($jpWeek)"
            } else ""
        }

        // ローカル日付フォーマット（月日、曜日）
        @SuppressLint("SimpleDateFormat")
        fun toMdE(cal: Calendar?): String {
            return if (cal != null) {
                val sdf = SimpleDateFormat("M月d日")
                val jpWeek = toShortEE(cal.get(Calendar.DAY_OF_WEEK) - 1)
                sdf.format(cal.time) + "($jpWeek)"
            } else ""
        }

        // ローカル日付フォーマット（年月日）
        @SuppressLint("SimpleDateFormat")
        fun toYmd(cal: Calendar?): String {
            return if (cal != null) {
                val sdf = SimpleDateFormat("yyyy年M月d日")
                sdf.format(cal.time)
            }
            else ""
        }

        // ローカル日付フォーマット（YYYYMMDD）
        @SuppressLint("SimpleDateFormat")
        fun toYMD(cal: Calendar?): String {
            return if (cal != null) {
                val sdf = SimpleDateFormat("yyyyMMdd")
                sdf.format(cal.time)
            }
            else ""
        }

        // ローカル日付フォーマット（YYYYMMDDHHMMSS）
        @SuppressLint("SimpleDateFormat")
        fun toYMDHMS(cal: Calendar?): String {
            return if (cal != null) {
                val sdf = SimpleDateFormat("yyyyMMddHHmmss")
                sdf.format(cal.time)
            }
            else ""
        }

        // ローカル日付フォーマット（YYYY/MM/DD）
        @SuppressLint("SimpleDateFormat")
        fun toSlashYmd(cal: Calendar?, withSlash: Boolean = true): String {
            val pattern = if (withSlash) {
                "yyyy/MM/dd"
            } else {
                "yyyyMMdd"
            }
            val sdf = SimpleDateFormat(pattern)
            return if (cal != null) {
                sdf.format(cal.time)
            } else ""
        }

        // ローカル日付フォーマット（年月日時分秒）
        @SuppressLint("SimpleDateFormat")
        fun toYmdHms(cal: Calendar?): String {
            return if (cal != null) {
                val sdf = SimpleDateFormat("yyyy年M月d日 HH:mm:ss")
                sdf.format(cal.time)
            } else ""
        }

        // 指定フォーマットの日付データをCalendarに
        @SuppressLint("SimpleDateFormat")
        fun toCalendar(pattern: String, dateTimeStr: String): Calendar? {
            val sdf = SimpleDateFormat(pattern)
            try {
                val cal = calendar
                cal.time = sdf.parse(dateTimeStr)!!
                return cal
            } catch (_: Exception) {
            }
            return null
        }

        // レーベンシュタイン距離計算（２つの文字のマッチ率計算用）
        private fun levenshteinDistance(s1: String, s2: String): Int {
            val dp = Array(s1.length + 1) { IntArray(s2.length + 1) }
            for (i in 0..s1.length) {
                for (j in 0..s2.length) {
                    if (i == 0) {
                        dp[i][j] = j
                    } else if (j == 0) {
                        dp[i][j] = i
                    } else {
                        dp[i][j] = minOf(
                            dp[i - 1][j] + 1,
                            dp[i][j - 1] + 1,
                            dp[i - 1][j - 1] + if (s1[i - 1] == s2[j - 1]) 0 else 1
                        )
                    }
                }
            }
            return dp[s1.length][s2.length]
        }

        // ２つの文字のマッチ率計算（％）
        fun matchPercentage(s1: String, s2: String): Double {
            val maxLength = maxOf(s1.length, s2.length)
            if (maxLength == 0) return 100.0
            val distance = levenshteinDistance(s1, s2)
            return ((maxLength - distance) / maxLength.toDouble()) * 100
        }

        // ダウンロードファイル名の組み立て
        fun makeDlFileName(stationId: String, startDt: String): String {
            // startDt 例: "2025010123000"
            return "$stationId-$startDt.m4a"
        }
    }
}
