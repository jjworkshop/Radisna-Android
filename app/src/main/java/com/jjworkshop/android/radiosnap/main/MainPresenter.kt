package com.jjworkshop.android.radiosnap.main

import android.content.Context
import android.content.SharedPreferences
import com.github.kittinunf.fuel.Fuel
import com.github.kittinunf.fuel.httpGet
import com.github.kittinunf.fuel.json.responseJson
import com.github.kittinunf.result.Result
import com.google.android.gms.maps.model.LatLng
import com.jjworkshop.android.radiosnap.App
import com.jjworkshop.android.radiosnap.XLog
import com.jjworkshop.android.radiosnap.common.CommonActivityWithGPS
import com.jjworkshop.android.radiosnap.common.model.Region
import com.jjworkshop.android.radiosnap.common.model.StationDB
import com.jjworkshop.android.radiosnap.common.model.StationItem
import com.jjworkshop.android.radiosnap.common.model.StationLocalDB
import com.jjworkshop.android.radiosnap.main.MainActivity.Companion.TAG
import io.reactivex.subjects.BehaviorSubject
import io.reactivex.subjects.Subject
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.concurrent.Semaphore

// ダウンロードプログレス情報
class DlProgress(var id: String, var progress: Int) {
    // Bookingデータの uuid
    // progress 0~100 もしくは RadikoDownloader.FINISH_DOWNLOAD（999）
    // progress マイナス値はエラー
}

class MainPresenter(private val context: Context) : Any() {

    // 処理ステータス

    // オンラインチェック
    val cannotCheckOnline: Subject<Boolean> = BehaviorSubject.create()
    // １回のみのトリガー
    val oneTimeFlg: Subject<Boolean> = BehaviorSubject.create()
    // ダウンローダーのカウンター（セマフォで排他制御する）
    private val semaphore = Semaphore(1)
    val runningCount = BehaviorSubject.createDefault(0)
    // 番組登録からの更新リクエスト（ダウンロード中は更新しないため）
    val reloadRequest: Subject<Boolean> = BehaviorSubject.create()
    // 起動時にダウンロードリストを表示
    val show1StDownloadList: Subject<Boolean> = BehaviorSubject.create()
    // アプリニュースの最新が存在する
    val appNewsExist: Subject<Boolean> = BehaviorSubject.create()
    // specialユーザー
    val specialUser: Subject<Boolean> = BehaviorSubject.create()
    // 各処理

    // １日１度だけ処理する
    fun runOncePerDay(context: Context, task: () -> Unit) {
        val sharedPreferences: SharedPreferences = context.getSharedPreferences(App.APP_PREFS, Context.MODE_PRIVATE)
        val lastRunDate = sharedPreferences.getLong(App.USER_DEFKEY_ONCE_PER_DAY_MODE, 0)
        val currentDate = App.calendar.timeInMillis
        val calendarLastRun = App.calendar.apply { timeInMillis = lastRunDate }
        val calendarCurrent = App.calendar.apply { timeInMillis = currentDate }
        if (calendarLastRun.get(Calendar.YEAR) < calendarCurrent.get(Calendar.YEAR) ||
            calendarLastRun.get(Calendar.DAY_OF_YEAR) < calendarCurrent.get(Calendar.DAY_OF_YEAR)) {
            task()
            sharedPreferences.edit().putLong(App.USER_DEFKEY_ONCE_PER_DAY_MODE, currentDate).apply()
        }
    }

    // ダウンローダーのランニングカウント更新
    fun updateRunningCount(count: Int) {
        semaphore.acquire()
        runningCount.onNext((runningCount.value!! + count).coerceAtLeast(0))
        semaphore.release()
    }

    // ダウンローダーのランニングカウントリセット
    fun resetRunningCount() {
        semaphore.acquire()
        if (runningCount.value!! != 0) runningCount.onNext(0)
        semaphore.release()
    }

    // 現在位置から都道府県情報を取得
    fun getRegionCodeAt(lat: Double, lon: Double, callback: (region: Region?) -> Unit) {
        val url = "${App.API_PATH}getRegionCodeAt.py?lat=$lat&lon=$lon"
        url.httpGet().responseJson { /* request */ _, _ /* response */, result ->
            when (result) {
                // ステータスコード 2xx
                is Result.Success -> {
                    try {
                        val dic = result.value.obj()
                        val rinf  = dic["result"]
                        if (rinf == 0) {
                            val cl = Region(
                                dic["pref_cd"].toString(),
                                dic["pref_name"].toString(),
                                LatLng(lat, lon)
                            )
                            callback(cl)
                            return@responseJson
                        }
                    } catch (e: Exception) {
                        // JSONの内部エラーも先送り
                    }
                }
                // ステータスコード 2xx以外
                is Result.Failure -> {
                    // エラーの場合は先送りに
                }
            }
            callback(null)
        }
    }

    // 放送局データを取得
    fun getStationListAt(context: Context, region: Region, callback: (Boolean) -> Unit) {
        val url = "${App.API_PATH}getStationListAt.py?pcd=${region.pcd}"
        url.httpGet().responseJson { /* request */ _, _ /* response */, result ->
            when (result) {
                // ステータスコード 2xx
                is Result.Success -> {
                    try {
                        val sldb = StationLocalDB.instance
                        val dic = result.value.obj()
                        val rinf = dic["result"]
                        if (rinf == 0) {
                            App.radikoUrl = dic["radiko_url"].toString()
                            val stations = dic["stations"] as JSONArray
                            sldb.removeAll(context)
                            for (i in 0 until stations.length()) {
                                val station = stations.getJSONObject(i)
                                sldb.storeData(
                                    context,
                                    StationItem(
                                        station["id"].toString(),
                                        station["name"].toString(),
                                        station["logo"].toString(),
                                        station["href"].toString()
                                    ))
                            }
                            sldb.storePcd(context, region.pcd)
                            XLog.d(TAG,"対象放送局：${sldb.getAllKeys(context)}")
                            callback(true)
                            return@responseJson
                        }
                    } catch (e: Exception) {
                        // JSONの内部エラーも先送り
                    }
                }
                // ステータスコード 2xx以外
                is Result.Failure -> {
                    // エラーの場合は先送りに
                }
            }
            callback(false)
        }
    }

    // 放送局データを取得
    fun getAllStationAndSave(context: Context, callback: (Int) -> Unit) {
        val sdb = StationDB.instance
        var count = sdb.stNumberOfData(context)
        if (count > 0) {
            XLog.d(TAG, "放送局データ取得済")
            callback(count)
            return
        }
        val url = "${App.API_PATH}getAllStations.py"
        url.httpGet().responseJson { /* request */ _, _ /* response */, result ->
            when (result) {
                // ステータスコード 2xx
                is Result.Success -> {
                    try {
                        val dic = result.value.obj()
                        dic.keys().forEach { key ->
                            val name = dic.getString(key)
                            sdb.storeData(context, key, name)
                            count++
                        }
                        callback(count)
                        return@responseJson
                    } catch (e: Exception) {
                        // JSONの内部エラーも先送り
                    }
                }
                // ステータスコード 2xx以外
                is Result.Failure -> {
                    // エラーの場合は先送りに
                }
            }
            callback(0)
        }
    }

    // アプリニュースの最終投稿日チェック
    fun checkAppNewsDate() {
        appNewsExist.onNext(false)
        val url = "${App.API_PATH}checkLastUpdateNews.py?id=${App.appUUID}"
        XLog.d(TAG, "アプリUUID:　${App.appUUID}")
        url.httpGet().responseJson { /* request */ _, response, result ->
            // ここはUIスレッド
            when (result) {
                is Result.Success -> {
                    // リクエスト成功
                    val dic = result.get().obj() as? JSONObject
                    dic?.let {
                        val rinf = dic["result"] as? Int
                        rinf?.let {
                            val special = dic["special"] as? Int
                            special?.let {
                                specialUser.onNext(special != 0)
                            }
                            val text = dic["text"] as? String
                            text?.let {
                                checkAppNews(text)
                            }
                        }
                    }
                }
                is Result.Failure -> {
                    // リクエスト失敗・エラー
                    XLog.d(
                        TAG, "checkLastUpdateNews.py get url err status:${response.statusCode}"
                    )
                }
            }
        }
    }

    // アプリBLOGの更新チェック
    private fun checkAppNews(text: String) {
        App.appNewsUpdate = text      // 保存しておく
        val currentText = App.appNewsLastUpdate
        XLog.d(TAG, "最新アプリニュース記事日付:$text  current:$currentText" )
        appNewsExist.onNext(text != currentText)
    }
}