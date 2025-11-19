package com.jjworkshop.android.radiosnap.common.model

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import com.jjworkshop.android.radiosnap.App
import com.jjworkshop.android.radiosnap.BuildConfig
import com.jjworkshop.android.radiosnap.XLog
import de.huxhorn.sulky.ulid.ULID
import java.util.concurrent.locks.ReentrantReadWriteLock

/**
 * Created by hiro on 2025/02/20.
 */
class XRadiSnaDB: Any() {

    companion object {
        const val TAG = "XRadiSnaDB"
        private var mySelf: XRadiSnaDB? = null

        // シングルトン
        val instance: XRadiSnaDB
            get() {
                if (mySelf == null) {
                    mySelf = XRadiSnaDB()
                }
                return mySelf as XRadiSnaDB
            }
    }

    private var dbHelper: XRadiSnaDBHelper? = null
    private var db: SQLiteDatabase? = null
    private val lock = ReentrantReadWriteLock()

    init {
        dbHelper = XRadiSnaDBHelper(App.instance as Context)
        openDB()
    }

    // DBオープン
    private fun openDB() {
        if (db == null) {
            db = dbHelper?.readableDatabase
        }
    }

    // DBクローズ
    @Suppress("unused")
    fun closeDB() {
        db?.let {
            XLog.d(TAG, "CloseDB!!")
            db?.close()
            db = null
        }
    }

    // トランザクション処理
    fun beginTransaction() { db?.beginTransaction() }
    fun setTransactionSuccessful() { db?.setTransactionSuccessful() }
    fun endTransaction() { db?.endTransaction() }

    // ■■■■■■■■■■ TimeTable ■■■■■■■■■■

    fun ttNumberOfData(stationId: String, todayStr: String): Int {
        XLog.d(TAG, "ttNumberOfData stationId=$stationId")
        lock.readLock().lock()
        var count = 0
        var cur: Cursor? = null
        try {
            val sql = "select count(*) as count from TimeTable where stationId=? and todayStr=?;"
            cur = db?.rawQuery(sql, arrayOf(stationId, todayStr))
            cur?.let {
                while (cur.moveToNext()) {
                    count = Integer.parseInt(cur.getString(0))
                    break
                }
            }
        } finally {
            cur?.close()
            lock.readLock().unlock()
        }
        return count
    }

    // TimeTable アイテム取得
    fun ttGetItem(stationId: String, todayStr: String): TimeTableItem? {
        XLog.d(TAG, "ttGetItem stationId=$stationId")
        lock.readLock().lock()
        var cur: Cursor? = null
        try {
            val sql = "select todayStr,jsonStr from TimeTable where stationId=? and todayStr=?;"
            cur = db?.rawQuery(sql, arrayOf(stationId, todayStr))
            cur?.let {
                while (cur.moveToNext()) {
                    return TimeTableItem(
                    	stationId,
                    	cur.getString(0),
                        cur.getString(1))
                }
            }
        } catch (e: Exception) {
            XLog.d(TAG, " - ttGetItem error:\n$e")
        } finally {
            cur?.close()
            lock.readLock().unlock()
        }
        return null
    }

    // TimeTable 指定放送局の全て削除
    fun ttRemoveStationAll(stationId: String) {
        XLog.d(TAG, "ttRemoveStationAll stationId=$stationId")
        lock.writeLock().lock()
        val whereClause = "stationId='$stationId'"
        try {
            db?.delete("TimeTable", whereClause, null)
        } catch (e: Exception) {
            XLog.d(TAG, " - ttRemoveStationAll error:\n$e")
        } finally {
            lock.writeLock().unlock()
        }
    }

    // TimeTable 指定放送局の全て削除
    fun ttRemoveAll() {
        XLog.d(TAG, "ttRemoveAll")
        lock.writeLock().lock()
        try {
            db?.delete("TimeTable", null, null)
        } catch (e: Exception) {
            XLog.d(TAG, " - ttRemoveAll error:\n$e")
        } finally {
            lock.writeLock().unlock()
        }
    }

    // TimeTable データを保存
    fun ttStoreData(stationId: String,
                    todayStr: String, jsonStr: String) {
        lock.writeLock().lock()
        val values = ContentValues()
        values.put("stationId", stationId)
        values.put("todayStr", todayStr)
        values.put("jsonStr", jsonStr)
        try {
            db?.insert("TimeTable", null, values)
        } catch (e: Exception) {
            XLog.d(TAG, " - ttStoreData insert error:\n$e")
        } finally {
            lock.writeLock().unlock()
        }
    }

    // ■■■■■■■■■■ Booking ■■■■■■■■■■

    // Booking データの件数
    val bkNumberOfData: Int
        get() {
            XLog.d(TAG, "bkNumberOfData")
            var count = 0
            db?.let {
                var cur: Cursor? = null
                try {
                    val sql = "select count(*) as count from Booking"
                    cur = db?.rawQuery(sql, null)
                    cur?.let {
                        while (cur.moveToNext()) {
                            count = Integer.parseInt(cur.getString(0))
                            break
                        }
                    }
                } finally {
                    cur?.close()
                }
            }
            XLog.d(TAG, " -bkNumberOfData: count=$count")
            return count
        }

    // Booking 存在チェック
    @Suppress("unused")
    fun bkExist(stationId: String, startDt: String): Boolean {
        XLog.d(TAG, "bkExist stationId=$stationId startDt=$startDt ")
        var count = 0
        var cur: Cursor? = null
        try {
            val sql = "select count(*) as count from Booking where stationId=? and startDt=?;"
            cur = db?.rawQuery(sql, arrayOf(stationId, startDt))
            cur?.let {
                while (cur.moveToNext()) {
                    count = Integer.parseInt(cur.getString(0))
                    break
                }
            }
        } finally {
            cur?.close()
        }
        return count > 0
    }

    // Booking アイテム取得
    fun bkGetItem(uuid: String): BookingItem? {
        XLog.d(TAG, "bkGetItem uuid=$uuid")
        lock.readLock().lock()
        var cur: Cursor? = null
        try {
            val sql = "select stationId,startDt,endDt,title,bcDate,bcTime,url,pfm,imgUrl,status,seqNo from Booking where uuid=?;"
            cur = db?.rawQuery(sql, arrayOf(uuid))
            cur?.let {
                while (cur.moveToNext()) {
                    return BookingItem(
                        uuid,
                        cur.getInt(10),     // seqNo
						cur.getString(0),
						cur.getString(1),
						cur.getString(2),
						cur.getString(3),
						cur.getString(4),
						cur.getString(5),
						cur.getString(6),
						cur.getString(7),
                        cur.getString(8),
						cur.getInt(9))
                }
            }
        } catch (e: Exception) {
            XLog.d(TAG, " - bkGetItem error:\n$e")
        } finally {
            cur?.close()
            lock.readLock().unlock()
        }
        return null
    }

    fun bkGetUuid(stationId: String, startDt: String): String? {
        XLog.d(TAG, "bkGetUuid stationId=$stationId startDt=$startDt ")
        lock.readLock().lock()
        var cur: Cursor? = null
        try {
            val sql = "select uuid from Booking where stationId=? and startDt=?;"
            cur = db?.rawQuery(sql, arrayOf(stationId, startDt))
            cur?.let {
                while (cur.moveToNext()) {
                    return cur.getString(0)
                }
            }
        } catch (e: Exception) {
            XLog.d(TAG, " - bkGetUuid error:\n$e")
        } finally {
            cur?.close()
            lock.readLock().unlock()
        }
        return null
    }

    // Booking データを削除
    fun bkRemove(uuid: String) {
        if (BuildConfig.DEBUG) {
            XLog.d(TAG, "bkRemove uuid=$uuid like it before:$bkNumberOfData")
        }
        val whereClause = "uuid='$uuid'"
        try {
            db?.delete("Booking", whereClause, null)
        } catch (e: Exception) {
            XLog.d(TAG, " - bkRemove error:\n$e")
        }
        if (BuildConfig.DEBUG) {
            XLog.d(TAG, " - bkRemove like it after:$bkNumberOfData")
        }
    }

    // Booking データをすベテ削除
    fun bkRemoveAll() {
        if (BuildConfig.DEBUG) {
            XLog.d(TAG, "bkRemoveAll like it before:$bkNumberOfData")
        }
        try {
            db?.delete("Booking", null, null)
        } catch (e: Exception) {
            XLog.d(TAG, " - bkRemoveAll error:\n$e")
        }
        if (BuildConfig.DEBUG) {
            XLog.d(TAG, " - bkRemoveAll like it after:$bkNumberOfData")
        }
    }

    // Booking データを新規に追加
    fun bkStoreData(item: BookingItem) {
        // uuid と seqNo は設定されていても無視
        bkStoreData(
            stationId = item.stationId,
            startDt = item.startDt,
            endDt = item.endDt,
            title =item.title,
            bcDate = item.bcDate,
            bcTime = item.bcTime,
            url = item.url,
            pfm = item.pfm,
            imgUrl = item.imgUrl,
            status = 0
        )
    }
    fun bkStoreData(stationId: String,
                    startDt: String, endDt: String, title: String,
                    bcDate: String, bcTime: String, url: String,
                    pfm: String, imgUrl: String, status: Int,
                    seqNo: Int? = null, uuid: String? = null) {
        // UUID から ULIDに変更（カラム名はそのまま）
        val ulid = ULID()
        val ulidString = uuid ?: ulid.nextULID()
        val values = ContentValues()
        val seq = seqNo ?: (getMaxSeqNo() + 1)
        values.put("uuid", ulidString)
        values.put("seqNo", seq)
        values.put("stationId", stationId)
        values.put("startDt", startDt)
        values.put("endDt", endDt)
        values.put("title", title)
        values.put("bcDate", bcDate)
        values.put("bcTime", bcTime)
        values.put("url", url)
        values.put("pfm", pfm)
        values.put("imgUrl", imgUrl)
        values.put("status", status)
        try {
            db?.insert("Booking", null, values)
            XLog.d(TAG, " - bkStoreData uuid=$ulidString")
        } catch (e: Exception) {
            XLog.d(TAG, " - bkStoreData insert error:\n$e")
        }
    }

    // seqNo の最大値を求める
    private fun getMaxSeqNo(): Int {
        var maxSeqNo = 0
        val cursor = db?.rawQuery("select MAX(seqNo) as maxSeqNo from Booking;", null)
        cursor?.let {
            if (it.moveToFirst()) {
                maxSeqNo = cursor.getInt(it.getColumnIndexOrThrow("maxSeqNo"))
            }
            it.close()
        }
        return maxSeqNo
    }


    // Booking 全てのデータIDを取得（uuid順にすると作成した順になる、これを変更するとカード更新時に順番が変わる）
    fun bkGetAll(): List<String> {
        XLog.d(TAG, "bkGetAll")
        val result: MutableList<String> = mutableListOf()
        var cur: Cursor? = null
        try {
            val sql = "select uuid from Booking order by seqNo DESC;"
            cur = db?.rawQuery(sql, null)
            cur?.let {
                while (cur.moveToNext()) {
                    result.add(cur.getString(0))
                }
            }
        } catch (e: Exception) {
            XLog.d(TAG, " - bkGetAll error:\n$e")
        } finally {
            cur?.close()
        }
        XLog.d(TAG, " - bkGetAll count:${result.size}")
        return result.toList()
    }

    // Booking ステータスを更新
    fun bkUpdateStatus(uuid: String, status: Int): Boolean {
        XLog.d(TAG, "bkUpdateStatus status=$status")
        lock.writeLock().lock()
        val values = ContentValues()
        values.put("status", status)
        val whereClause = "uuid='$uuid'"
        try {
            db?.update("Booking", values, whereClause, null)
            return true
        } catch (e: Exception) {
            XLog.d(TAG, " - bkUpdateStatus update error:\n$e")
        } finally {
            lock.writeLock().unlock()
        }
        return false
    }

    // Booking seqNoを更新
    fun bkUpdateSeqNo(uuid: String, seqNo: Int): Boolean {
        XLog.d(TAG, "bkUpdateSeqNo seqNo=$seqNo")
        lock.writeLock().lock()
        val values = ContentValues()
        values.put("seqNo", seqNo)
        val whereClause = "uuid='$uuid'"
        try {
            db?.update("Booking", values, whereClause, null)
            return true
        } catch (e: Exception) {
            XLog.d(TAG, " - bkUpdateSeqNo update error:\n$e")
        } finally {
            lock.writeLock().unlock()
        }
        return false
    }

    // ■■■■■■■■■■ Download ■■■■■■■■■■

    // Download データの件数
    val dlNumberOfData: Int
        get() {
            XLog.d(TAG, "dlNumberOfData")
            var count = 0
            db?.let {
                var cur: Cursor? = null
                try {
                    val sql = "select count(*) as count from Download"
                    cur = db?.rawQuery(sql, null)
                    cur?.let {
                        while (cur.moveToNext()) {
                            count = Integer.parseInt(cur.getString(0))
                            break
                        }
                    }
                } finally {
                    cur?.close()
                }
            }
            XLog.d(TAG, " -dlNumberOfData: count=$count")
            return count
        }

    // 再生済みのデータ件数
    fun dlNumberOfPlayedData(): Int {
        lock.readLock().lock()
        var count = 0
        var cur: Cursor? = null
        try {
            val sql = "select count(*) as count from Download where played=1;"
            cur = db?.rawQuery(sql, null)
            cur?.let {
                while (cur.moveToNext()) {
                    count = Integer.parseInt(cur.getString(0))
                    break
                }
            }
        } finally {
            cur?.close()
            lock.readLock().unlock()
        }
        return count
    }

    // Download 存在チェック
    @Suppress("unused")
    fun dlExist(stationId: String, startDt: String): String? {
        XLog.d(TAG, "dlExist stationId=$stationId startDt=$startDt ")
        lock.readLock().lock()
        var cur: Cursor? = null
        try {
            val sql = "select uuid from Download where stationId=? and startDt=?;"
            cur = db?.rawQuery(sql, arrayOf(stationId, startDt))
            cur?.let {
                while (cur.moveToNext()) {
                    return cur.getString(0)
                }
            }
        } finally {
            cur?.close()
            lock.readLock().unlock()
        }
        return null
    }

    // Download アイテム取得
    fun dlGetItem(uuid: String): DownloadItem? {
        XLog.d(TAG, "dlGetItem uuid=$uuid")
        var cur: Cursor? = null
        try {
            val sql = "select stationId,stationName,startDt,title,bcDate,bcTime,pfm,imgUrl,playbackSec,duration,played,copied from Download where uuid=?;"
            cur = db?.rawQuery(sql, arrayOf(uuid))
            cur?.let {
                while (cur.moveToNext()) {
                    return DownloadItem(
                        uuid,
                        cur.getString(0),
                        cur.getString(1),
                        cur.getString(2),
                        cur.getString(3),
                        cur.getString(4),
                        cur.getString(5),
                        cur.getString(6),
                        cur.getString(7),
                        cur.getInt(8),
                        cur.getInt(9),
                        cur.getInt(10),
                        cur.getInt(11))
                }
            }
        } catch (e: Exception) {
            XLog.d(TAG, " - dlGetItem error:\n$e")
        } finally {
            cur?.close()
        }
        return null
    }

    // Download データを削除
    fun dlRemove(uuid: String) {
        if (BuildConfig.DEBUG) {
            XLog.d(TAG, "dlRemove uuid=$uuid like it before:$dlNumberOfData")
        }
        val whereClause = "uuid='$uuid'"
        try {
            db?.delete("Download", whereClause, null)
        } catch (e: Exception) {
            XLog.d(TAG, " - dlRemove error:\n$e")
        }
        if (BuildConfig.DEBUG) {
            XLog.d(TAG, " - dlRemove like it after:$dlNumberOfData")
        }
    }

    // Download 再生済みデータを全て削除
    fun dlRemoveAllPlayed() {
        lock.writeLock().lock()
        if (BuildConfig.DEBUG) {
            XLog.d(TAG, "dlRemoveAllPlayed like it before:$dlNumberOfData")
        }
        val whereClause = "played=1"
        try {
            db?.delete("Download", whereClause, null)
        } catch (e: Exception) {
            XLog.d(TAG, " - dlRemoveAllPlayed error:\n$e")
        } finally {
            lock.writeLock().unlock()
        }
        if (BuildConfig.DEBUG) {
            XLog.d(TAG, " - dlRemoveAllPlayed like it after:$dlNumberOfData")
        }
    }

    // Download データを保存
    fun dlStoreData(stationId: String, stationName: String,
                    startDt: String, endDt: String, title: String,
                    bcDate: String, bcTime: String,
                    pfm: String, imgUrl: String, playbackSec: Int = 0,
                    duration: Int = 0, played: Int = 0, copied: Int = 0) {
        lock.writeLock().lock()
        val ulid = ULID()
        val ulidString = ulid.nextULID()
        val values = ContentValues()
        values.put("uuid", ulidString)  // UUID から ULIDに変更（カラム名はそのまま）
        values.put("stationId", stationId)
        values.put("stationName", stationName)
        values.put("startDt", startDt)
        values.put("title", title)
        values.put("bcDate", bcDate)
        values.put("bcTime", bcTime)
        values.put("pfm", pfm)
        values.put("imgUrl", imgUrl)
        values.put("playbackSec", playbackSec)
        values.put("duration", duration)
        values.put("played", played)
        values.put("copied", copied)
        try {
            db?.insert("Download", null, values)
        } catch (e: Exception) {
            XLog.d(TAG, " - dlStoreData insert error:\n$e")
        } finally {
            lock.writeLock().unlock()
        }

    }

    // Download 全てのデータIDを取得
    fun dlGetAll(sortPattern: Int): List<String> {
        XLog.d(TAG, "dlGetAll Ptn:$sortPattern")
        lock.readLock().lock()
        val result: MutableList<String> = mutableListOf()
        var cur: Cursor? = null
        try {
            val order = when (sortPattern) {
                0 -> {"startDt ASC, stationId ASC"}
                1 -> {"startDt DESC, stationId ASC"}
                2 -> {"title ASC, startDt ASC"}
                3 -> {"title ASC, startDt DESC"}
                4 -> {"stationId ASC, startDt ASC"}
                5 -> {"stationId ASC, startDt DESC"}
                else -> {"startDt ASC"}
            }
            val sql = "select uuid from Download order by ${order};"
            cur = db?.rawQuery(sql, null)
            cur?.let {
                while (cur.moveToNext()) {
                    result.add(cur.getString(0))
                }
            }
        } catch (e: Exception) {
            XLog.d(TAG, " - dlGetAll error:\n$e")
        } finally {
            cur?.close()
            lock.readLock().unlock()
        }
        XLog.d(TAG, " - dlGetAll count:${result.size}")
        return result.toList()
    }

    // Download 全ての再生済みデータIDを取得
    fun dlGetAllPlayed(): List<String> {
        XLog.d(TAG, "dlGetAllPlayed")
        lock.readLock().lock()
        val result: MutableList<String> = mutableListOf()
        var cur: Cursor? = null
        try {
            val sql = "select uuid from Download where played=1 AND playbackSec <= 0;"
            cur = db?.rawQuery(sql, null)
            cur?.let {
                while (cur.moveToNext()) {
                    result.add(cur.getString(0))
                }
            }
        } catch (e: Exception) {
            XLog.d(TAG, " - dlGetAllPlayed error:\n$e")
        } finally {
            cur?.close()
            lock.readLock().unlock()
        }
        XLog.d(TAG, " - dlGetAllPlayed count:${result.size}")
        return result.toList()
    }

    // Download プレイ時間を更新
    fun dlUpdatePlaybackSecs(uuid: String, playbackSec: Int, duration: Int): Boolean {
        XLog.d(TAG, "dlUpdatePlaybackSecs playbackSec=$playbackSec duration=$duration")
        lock.writeLock().lock()
        val values = ContentValues()
        values.put("playbackSec", playbackSec)
        values.put("duration", duration)
        val whereClause = "uuid='$uuid'"
        try {
            db?.update("Download", values, whereClause, null)
            return true
        } catch (e: Exception) {
            XLog.d(TAG, " - dlUpdatePlaybackSecs update error:\n$e")
        } finally {
            lock.writeLock().unlock()
        }
        return false
    }

    // Download 再生済を更新（Serviceからも書き込み）
    fun dlUpdateMediaStorePlayed(uuid: String, played: Int): Boolean {
        XLog.d(TAG, "dlUpdateMediaStorePlayed played=$played")
        lock.writeLock().lock()
        val values = ContentValues()
        values.put("played", played)
        if (played != 0) {
            // 再生済とした場合は、playbackSec（再生秒）を -1
            values.put("playbackSec", -1)
        }
        val whereClause = "uuid='$uuid'"
        try {
            db?.update("Download", values, whereClause, null)
            return true
        } catch (e: Exception) {
            XLog.d(TAG, " - dlUpdateMediaStorePlayed update error:\n$e")
        } finally {
            lock.writeLock().unlock()
        }
        return false
    }

    // Download メディアファイルコピー済を更新
    fun dlUpdateMediaStoreCopied(uuid: String, copied: Int): Boolean {
        XLog.d(TAG, "dlUpdateMediaStoreCopied copied=$copied")
        val values = ContentValues()
        values.put("copied", copied)
        val whereClause = "uuid='$uuid'"
        try {
            db?.update("Download", values, whereClause, null)
            return true
        } catch (e: Exception) {
            XLog.d(TAG, " - dlUpdateMediaStoreCopied update error:\n$e")
        }
        return false
    }
}