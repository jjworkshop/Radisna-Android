package com.jjworkshop.android.radiosnap.common.model

import androidx.annotation.Keep
import com.google.android.gms.maps.model.LatLng

// 現在地情報（DBには保存しない）
class Region(var pcd: String, var name: String, var latLon: LatLng) {
    // pcd: 都道府県コード（'1','2' ... '47'）
    // name: 名称
    // latLon: 座標
}

// 放送局アイテム（DBには保存しない）
@Keep
class StationItem(var id: String, var name: String, var logoImgUrl: String, var url: String) {
    // id: 放送局ID
    // name: 名称
    // logoImgUrl: ロゴイメージURL（png）
    // url: ホームページ
}

// タイムテーブルアイテム（キャッシュ扱いで、stationId毎に本日の取得データ１件のみ）
@Keep
class TimeTableItem(var stationId: String, var todayStr: String, var jsonStr: String) {
    // stationId: 放送局ID 例：TBS       PrimaryKey
    // todayStr: 本日日付（YYYYMMDD） 例: 20240220
    // jsonStr: getTimeTable.py のリザルト（result=0 の場合のみ）
}

// ダウンロード予約アイテム
@Keep
class BookingItem(var uuid: String, var seqNo: Int,
                  var stationId: String,var startDt: String, var endDt: String, var title: String,
                  var bcDate: String, var bcTime: String, var url: String,
                  var pfm: String, var imgUrl: String, var status: Int) {
    // uuid: プライマリーキー
    // seqNo: データシーケンス
    // stationId: 放送局ID 例：TBS
    // startDt: 番組開始日時（YYYYMMDDHHMMSS）
    // endDt: 番組終了日時
    // title: 番組タイトル
    // bcDate: 放送日　　例: 2月10日（月）
    // bcTime: 放送時間　例: 5時0分 〜 6時30分
    // url: 番組URL　例: https://www.tbsradio.jp/ohayou/
    // pfm: パーソナリティ　例: 片桐千晶
    // imgUrl: 番組バナー　例: https://program-static.cf.radiko.jp/xwef05ul1o.jpg
    // status: 状態（0=予約、1=ダウンロード済、2=ダウンロードキャンセル
    //              8=ダウンロード中、9=ダウンロードエラー、テンポラリとして -1 は削除依頼[DBには残らない]）
    fun copy(): BookingItem {
        return BookingItem(uuid, seqNo, stationId, startDt, endDt, title, bcDate, bcTime, url, pfm, imgUrl, status)
    }
}

// ダウンロードファイルアイテム
@Keep
class DownloadItem(var uuid: String, var stationId: String, var stationName: String,
                   var startDt: String, var title: String,
                   var bcDate: String, var bcTime: String, var pfm: String, var imgUrl: String,
                   var playbackSec: Int = 0, var duration: Int = 0, var played: Int = 0, var copied: Int = 0) {
    // uuid: プライマリーキー
    // stationId: 放送局ID 例：TBS
    // stationName: 放送局名 例：TBSラジオ
    // startDt: 番組開始日時（YYYYMMDDHHMMSS）
    // title: 番組タイトル
    // bcDate: 放送日　　例: 2月10日（月）
    // bcTime: 放送時間　例: 5時0分 〜 6時30分
    // pfm: パーソナリティ　例: 片桐千晶
    // imgUrl: 番組バナー　例: https://program-static.cf.radiko.jp/xwef05ul1o.jpg
    // playbackSec: 再生秒
    // duration: 番組の長さ（秒）
    // played: 再生済=1
    // copied: メディアストアにコピー済=1
}


