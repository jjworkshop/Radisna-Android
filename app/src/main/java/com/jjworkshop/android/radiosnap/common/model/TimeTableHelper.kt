package com.jjworkshop.android.radiosnap.common.model

import com.github.kittinunf.fuel.httpGet
import com.github.kittinunf.fuel.json.responseJson
import com.github.kittinunf.result.Result
import com.jjworkshop.android.radiosnap.App
import com.jjworkshop.android.radiosnap.XLog
import org.json.JSONArray
import org.json.JSONObject

class TimeTableHelper(val stationId: String) : Any() {

    companion object {
        const val TAG = "TimeTableHelper"
    }

    // 番組データ
    private var programsDic: Map<String, Any>? = null
    private var today = App.toYMD(App.calendar)
    val timeTableDate: String
        get() {
            return today
        }

    // 保持しているデータの、ソートした日付（"YYYYMMDD"）リストを取得
    fun getDateList(): List<String> {
        programsDic?.let {dic ->
            val dateIndex = dic.keys.sorted()
            return dateIndex
        }
        return listOf()
    }

    // 日付（必須）と検索文字にmatchしたデータを取得
    fun getFindDataAtDate(dataStr: String?, searchStr: String?): List<Map<String, Any>> {
        val resultList = mutableListOf<Map<String, Any>>()
        if (dataStr == null) return resultList  // 番兵
        programsDic?.let { dic ->
            val dateData = dic[dataStr]
            if (dateData is List<*>) {
                val filteredData = dateData.filterIsInstance<Map<String, Any>>()
                if (searchStr == null) return filteredData
                // 検索条件有り
                for (item in filteredData) {
                    val title = item["title"] as? String ?: ""
                    val pfm = item["pfm"] as? String ?: ""
                    val tags = item["tags"] as? String ?: ""
                    if (title.contains(searchStr) || pfm.contains(searchStr) || tags.contains(searchStr)) {
                        resultList.add(item)
                    }
                }
            }
        }
        // 開始日時でソートする
        return resultList.sortedBy { it["ft"] as String }
    }

    // 指定曜日（省略すると全曜日）と検索文字にmatchしたデータを取得
    fun getFindDataAtWeek(weekStr: String?, searchStr: String?): List<Map<String, Any>> {
        val resultList = mutableListOf<Map<String, Any>>()
        programsDic?.let { dic ->
            for ((_, value) in dic) {
                if (value is List<*>) {
                    val filteredData = value.filterIsInstance<Map<String, Any>>()
                    for (item in filteredData) {
                        val day = item["day"] as? String ?: ""
                        val title = item["title"] as? String ?: ""
                        val pfm = item["pfm"] as? String ?: ""
                        val tags = item["tags"] as? String ?: ""
                        // Extract the weekday part from the day string
                        val weekday = day.substringAfter("(").substringBefore(")")
                        val weekMatch = weekStr == null || weekday == weekStr
                        val searchMatch = searchStr == null || title.contains(searchStr) ||
                                pfm.contains(searchStr) || tags.contains(searchStr)
                        if (weekStr == null && searchStr == null) {
                            resultList.add(item)
                        } else if (weekStr != null && searchStr == null && weekMatch) {
                            resultList.add(item)
                        } else if (weekStr != null && searchStr != null && weekMatch && searchMatch) {
                            resultList.add(item)
                        } else if (weekStr == null && searchStr != null && searchMatch) {
                            resultList.add(item)
                        }
                    }
                }
            }
        }
        // 開始日時でソートする
        return resultList.sortedBy { it["ft"] as String }
    }

    // タイトルを検索し、指定した検索文字と指定した％でマッチした同一番組開始時刻のデータを取得
    fun getMatchingData(searchStr: String, startTimeStr: String, accuracy: Int = 80): List<Map<String, Any>> {
        // 指定した％でタイトルが一致するキーを収集
        programsDic?.let {dic ->
            val matchingKeys = dic.filter { (_, value) ->
                (value as? List<*>)?.any { item ->
                    (item as? Map<*, *>)?.get("title")?.let { title ->
                        App.matchPercentage(title as String, searchStr) >= accuracy
                    } == true
                } == true
            }.keys.sorted().toTypedArray()
            // ftの時間部分の時間が一致するデータを収集
            val resultList = mutableListOf<Map<String, Any>>()
            for (key in matchingKeys) {
                val value = dic[key]
                if (value is List<*>) {
                    for (item in value) {
                        if (item is Map<*, *>) {
                            val itemFt = item["ft"] as? String
                            if (itemFt != null && itemFt.takeLast(6) == startTimeStr) {
                                val itemMap = item.mapKeys { it.key as String }
                                    .mapValues { it.value as Any }
                                resultList.add(itemMap)
                            }
                        }
                    }
                }
            }
            // 開始日時でソートする
            return resultList.sortedBy { it["ft"] as String }
        }
        return listOf()
    }

    // 放送局の番組データを取得（getTimeTable.py を利用）
    fun getTimeTable(callback: (Boolean) -> Unit) {
        today = App.toYMD(App.calendar)
        XLog.d(TAG, "番組データを取得:$stationId  today:$today")
        // キャッシュがある場合はそれを利用
        if (getCache()) {
            callback(true)
            return
        }
        val url = "${App.API_PATH}getTimeTable.py?id=$stationId"
        url.httpGet().responseJson { /* request */ _, _ /* response */, result ->
            when (result) {
                // ステータスコード 2xx
                is Result.Success -> {
                    try {
                        val dic = result.value.obj()
                        val rinf = dic["result"]
                        if (rinf == 0) {
                            val data = dic["time_table"]
                            val jsonStr = data.toString()
                           // パースして辞書に保存
                            getProgramsByDate(jsonStr)
                            // キャッシュに保存
                            saveCache(jsonStr)
                            callback(true)
                            return@responseJson
                        }
                    } catch (e: Exception) {
                        // エラー
                        programsDic = null
                    }
                }
                // ステータスコード 2xx以外
                is Result.Failure -> {
                    // エラー
                    programsDic = null
                }
            }
            callback(false)
        }
    }

    // 放送局の番組データを取得（日付毎）
    private fun getProgramsByDate(jsonStr: String) {
        val jsonObject = JSONObject(jsonStr)
        programsDic = jsonObject.toMap()
        // キーを取得してソートし、配列に変換
        val dateIndex = programsDic!!.keys.sorted().toTypedArray()
        XLog.d(TAG,"DATE_LIST: ${dateIndex.joinToString(", ")}")
    }

    // キャッシュの読込
    // キャッシュは当日の分のみ有効、それ以外は削除してキャッシュ無しとする
    private fun getCache(): Boolean {
        val db = XRadiSnaDB.instance
        if (db.ttNumberOfData(stationId, today) != 0) {
            // キャッシュ有り
            XLog.d(TAG, "キャッシュ有り: $stationId - $today")
            val item = db.ttGetItem(stationId, today)
            item?.let {
                // パースして辞書に保存
                getProgramsByDate(item.jsonStr)
                return true
            }
        }
        // キャッシュ無し
        XLog.d(TAG, "キャッシュ無し: $stationId - $today")
        db.ttRemoveStationAll(stationId)
        return false
    }

    // キャッシュ保存
    private fun saveCache(programsJson: String) {
        val db = XRadiSnaDB.instance
        db.ttStoreData(stationId, today, programsJson)
        XLog.d(TAG, "キャッシュ保存: $stationId - $today")
    }

    // 以下JSON関連の変換処理

    // JSONObjectをKotlinのMap<String, Any>に変換
    private fun JSONObject.toMap(): Map<String, Any> {
        val map = mutableMapOf<String, Any>()
        val keys = keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val value = get(key)
            map[key] = when (value) {
                is JSONArray -> value.toList()
                is JSONObject -> value.toMap()
                else -> value
            }
        }
        return map
    }

    // JSONArrayをKotlinのList<Any>に変換
    private fun JSONArray.toList(): List<Any> {
        val list = mutableListOf<Any>()
        for (i in 0 until length()) {
            val value = get(i)
            list.add(
                when (value) {
                    is JSONArray -> value.toList()
                    is JSONObject -> value.toMap()
                    else -> value
                }
            )
        }
        return list
    }
}