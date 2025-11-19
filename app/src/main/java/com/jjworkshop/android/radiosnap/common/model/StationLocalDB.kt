package com.jjworkshop.android.radiosnap.common.model

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONObject

class StationLocalDB: Any() {

    companion object {
        const val TAG = "StationLocalDB"
        private var mySelf: StationLocalDB? = null
        var pcd_key = "_PCD_"
        private const val PREF_NAME = "StationLocalPrefs"

        // シングルトン
        val instance: StationLocalDB
            get() {
                if (mySelf == null) {
                    mySelf = StationLocalDB()
                }
                return mySelf as StationLocalDB
            }
    }

    // Preferencesインスタンスを取得する関数
    private fun getPrefs(context: Context): SharedPreferences {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
    }

    // すべてのデータを削除
    fun removeAll(context: Context) {
        val editor = getPrefs(context).edit()
        editor.clear()
        editor.apply() // または editor.commit()
    }

    // 都道府県コードを保存
    fun storePcd(context: Context, pcd: String) {
        val editor = getPrefs(context).edit()
        editor.putString(pcd_key, pcd)
        editor.apply()
    }

    // 都道府県コードを取得
    fun getPcd(context: Context): String? {
        return getPrefs(context).getString(pcd_key, null)
    }

    // ステーションローカルデータを保存
    fun storeData(context: Context, item: StationItem) {
        val editor = getPrefs(context).edit()
        val json = JSONObject().apply {
            put("name", item.name)
            put("logoImgUrl", item.logoImgUrl)
            put("url", item.url)
        }.toString()
        editor.putString(item.id, json)
        editor.apply()
    }

    // ステーションローカルデータを取得
    fun getData(context: Context, id: String): StationItem? {
        val jsonString = getPrefs(context).getString(id, null) ?: return null
        return try {
            val json = JSONObject(jsonString)
            StationItem(id,
                        json.getString("name"),
                        json.getString("logoImgUrl"),
                        json.getString("url"))
        } catch (e: Exception) {
            null
        }
    }

    // 全ての放送局コードを取得
    fun getAllKeys(context: Context): Set<String> {
        return getPrefs(context).all.keys.filter { !it.endsWith(pcd_key) }.toSet()
    }
}