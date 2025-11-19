package com.jjworkshop.android.radiosnap.common.model

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.jjworkshop.android.radiosnap.XLog

/**
 * Created by Hiro on 2025/02/20.
 */
class XRadiSnaDBHelper(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DATABASE_VERSION) {


    companion object {
        const val TAG = "XRadiSnaDBHelper"
        private const val DATABASE_VERSION = 3
        private const val DB_NAME = "RadiSnaDB.db"
    }

    override fun onCreate(db: SQLiteDatabase) {
        XLog.d(TAG, "onCreate")
        var sql: String
        try {
            // タイムテーブル: TimeTable プレフィックス tt
            sql = "create table IF NOT EXISTS TimeTable(stationId text primary key," +
                    "todayStr text, jsonStr text);"
            db.execSQL(sql)
            // ダウンロード予約: Booking プレフィックス bk
            sql = "create table IF NOT EXISTS Booking(" +
                    "uuid text, stationId text, startDt text, endDt text, title text," +
                    "bcDate text, bcTime text, url text, pfm text, imgUrl text, status int," +
                    "seqNo int," +          // Added seqNo column v1.0.3-R16
                    "primary key (uuid));"
            db.execSQL(sql)
            // ダウンロードファイル: Download プレフィックス df
            sql = "create table IF NOT EXISTS Download(" +
                    "uuid text, stationId text, stationName text, startDt text, title text," +
                    "bcDate text, bcTime text, pfm text, imgUrl text, playbackSec int," +
                    "duration int, played int, copied int, primary key (uuid));"
            db.execSQL(sql)
            XLog.d(TAG, " onCreate finished!")
        } catch (e: Exception) {
            XLog.d(TAG, " onCreate tables creates error:\n${e}")
        }
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // データベーススキーマに変更が生じた場合は、ここに処理を記述
        XLog.d(TAG, " onUpgrade old_ver:$oldVersion new_ver:$newVersion")
        if (oldVersion < newVersion) {
            // v2 から v3 にテーブルを更新
            if (newVersion == 3)    updateVer2toVer3(db)
        }
    }

    private fun updateVer2toVer3(db: SQLiteDatabase) {
        XLog.d(XRadiSnaDB.TAG, "V2 → V3 データコンバート")
        // 一時テーブルを作成してデータをコピー
        db.execSQL("CREATE TEMPORARY TABLE Booking_backup AS SELECT * FROM Booking;")
        // Bookingテーブルを削除して再作成
        db.execSQL("DROP TABLE IF EXISTS Booking;")
        db.execSQL("CREATE TABLE Booking(" +
                "uuid text, stationId text, startDt text, endDt text, title text," +
                "bcDate text, bcTime text, url text, pfm text, imgUrl text, status int," +
                "seqNo int," +  // seqNoカラムを追加
                "primary key (uuid));")
        // 一時テーブルからデータをコピーし直す
        db.execSQL("INSERT INTO Booking (uuid, stationId, startDt, endDt, title, bcDate, bcTime, url, pfm, imgUrl, status) " +
                "SELECT uuid, stationId, startDt, endDt, title, bcDate, bcTime, url, pfm, imgUrl, status FROM Booking_backup;")
        // 一時テーブルを削除
        db.execSQL("DROP TABLE Booking_backup;")
        // uuid順にseqNoを更新
        val cursor = db.rawQuery("SELECT uuid FROM Booking ORDER BY uuid;", null)
        var seqNo = 0
        if (cursor.moveToFirst()) {
            do {
                val uuid = cursor.getString(cursor.getColumnIndexOrThrow("uuid"))
                db.execSQL("UPDATE Booking SET seqNo = $seqNo WHERE uuid = '$uuid';")
                seqNo++
            } while (cursor.moveToNext())
        }
        cursor.close()
    }

}
