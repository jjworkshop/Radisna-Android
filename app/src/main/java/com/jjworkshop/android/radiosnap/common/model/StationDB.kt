package com.jjworkshop.android.radiosnap.common.model

import android.content.Context
import android.content.SharedPreferences

class StationDB: Any() {

    companion object {
        const val TAG = "StationDB"
        private var mySelf: StationDB? = null
        private const val PREF_NAME = "StationPrefs"

        // シングルトン
        val instance: StationDB
            get() {
                if (mySelf == null) {
                    mySelf = StationDB()
                }
                return mySelf as StationDB
            }
    }

    // Preferencesインスタンスを取得する関数
    private fun getPrefs(context: Context): SharedPreferences {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
    }

    // データ件数を取得
    fun stNumberOfData(context: Context): Int {
        return getPrefs(context).all.size
    }

    // すべてのデータを削除
    fun removeAll(context: Context) {
        val editor = getPrefs(context).edit()
        editor.clear()
        editor.apply() // または editor.commit()
    }

    // ステーションデータを保存
    fun storeData(context: Context, stationId: String, name: String) {
        val editor = getPrefs(context).edit()
        editor.putString(stationId, name)
        editor.apply()
    }

    // ステーションデータを取得
    fun getName(context: Context, stationId: String): String? {
        return getPrefs(context).getString(stationId, null)
    }
}