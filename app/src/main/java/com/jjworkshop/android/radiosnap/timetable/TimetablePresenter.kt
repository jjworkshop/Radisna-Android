package com.jjworkshop.android.radiosnap.timetable

import android.content.Context
import com.jjworkshop.android.radiosnap.App
import com.jjworkshop.android.radiosnap.App.Companion.instance
import io.reactivex.subjects.BehaviorSubject
import io.reactivex.subjects.Subject

class TimetablePresenter : Any() {

    // 処理ステータス

    // 検索フィルターチェック
    val searchFilterCheck: Subject<Boolean> = BehaviorSubject.create()
    // 検索文字
    val searchText: Subject<String> = BehaviorSubject.create()

    // 各処理

    // 番組一覧で現在選択中の曜日
    var currentWeekStr: String?
        get() {
            val pref = instance!!.getSharedPreferences(App.APP_PREFS, Context.MODE_PRIVATE)
            return pref.getString(App.USER_DEFKEY_CURRENT_WEEK, null)
        }
        set(serial) {
            val pref = instance!!.getSharedPreferences(App.APP_PREFS, Context.MODE_PRIVATE)
            val editor = pref.edit()
            if (serial == null) {
                editor.remove(App.USER_DEFKEY_CURRENT_WEEK)
            }
            else {
                editor.putString(App.USER_DEFKEY_CURRENT_WEEK, serial)
            }
            editor.apply()
        }

    // 番組一覧で現在選択中の曜日
    var currentSearchStr: String?
        get() {
            val pref = instance!!.getSharedPreferences(App.APP_PREFS, Context.MODE_PRIVATE)
            return pref.getString(App.USER_DEFKEY_CURRENT_SEARCH_STR, null)
        }
        set(serial) {
            val pref = instance!!.getSharedPreferences(App.APP_PREFS, Context.MODE_PRIVATE)
            val editor = pref.edit()
            if (serial.isNullOrEmpty()) {
                editor.remove(App.USER_DEFKEY_CURRENT_SEARCH_STR)
            }
            else {
                editor.putString(App.USER_DEFKEY_CURRENT_SEARCH_STR, serial)
            }
            editor.apply()
        }

}