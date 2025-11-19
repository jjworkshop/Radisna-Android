package com.jjworkshop.android.radiosnap.playlist

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PorterDuff
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.jjworkshop.android.radiosnap.App
import com.jjworkshop.android.radiosnap.R
import com.jjworkshop.android.radiosnap.XLog
import com.jjworkshop.android.radiosnap.common.model.DownloadItem
import com.jjworkshop.android.radiosnap.common.model.XRadiSnaDB
import com.jjworkshop.android.radiosnap.main.CropTransformation
import com.jjworkshop.android.radiosnap.main.ListItemDiffCallback
import com.jjworkshop.android.radiosnap.main.MainActivity
import com.jjworkshop.android.radiosnap.main.downloader.RadikoDownloader
import com.squareup.picasso.Picasso
import io.reactivex.subjects.BehaviorSubject
import io.reactivex.subjects.Subject
import kotlin.math.roundToInt

// ダウンロードテーブルアイテムホールダークラス
class PlaylistListViewHolder(val view: View) : RecyclerView.ViewHolder(view) {
    
    val bannerImageView: ImageView = view.findViewById(R.id.dl_banner)
    val playBtn: ImageButton = view.findViewById(R.id.dl_play_btn)
    val playBtnBg: View = view.findViewById(R.id.dl_play_btn_bg)
    val menuBtn: ImageButton = view.findViewById(R.id.dl_menu_btn)
    val stationLabel: TextView = view.findViewById(R.id.dl_station_name)
    val titleLabel: TextView = view.findViewById(R.id.dl_title)
    val dateTimeLabel: TextView = view.findViewById(R.id.dl_date_time)
    val statusLabel: TextView = view.findViewById(R.id.dl_status)
    val copiedLabel: TextView = view.findViewById(R.id.dl_copied)
}

// ListAdapterの比較用　ListItemDiffCallback は MainListAdapterと共通

// ダウンロードテーブルビューのアダプタークラス
class PlaylistListAdapter(private val context: Context) : ListAdapter<String, PlaylistListViewHolder>(
    ListItemDiffCallback()
) {

    private lateinit var playListener: OnPlayClickListener
    private lateinit var deleteListener: OnMenuClickListener
    val dataCount: Subject<Int> = BehaviorSubject.create()

    // 現在再生中UUIDの保存
    private var playingUuid: String? = null
    fun setPlayingUuid(uuid: String) {
        playingUuid?.let {
            getItemPosition(it)?.let {position ->
                notifyDataSetChangedItem(position)
            }
        }
        if (!App.externalPlayer) { playingUuid = uuid }
        getItemPosition(uuid)?.let {position ->
            notifyDataSetChangedItem(position)
        }
    }
    fun resetPlayingUuid() {
        playingUuid = null
    }

    // データのロード
    fun loadData(sortPattern: Int) {
        XLog.d(PlaylistActivity.TAG, "リストデータロード パタン:$sortPattern")
        val db = XRadiSnaDB.instance
        submitList(db.dlGetAll(sortPattern).toMutableList())
        dataCount.onNext(db.dlNumberOfData)
    }

    // 強制データのロード（復元後はこちらを呼ばないとイメージが正しく表示されない）
    fun forceLoadData(sortPattern: Int) {
        XLog.d(MainActivity.TAG, "強制リストデータロード パタン:$sortPattern")
        submitList(emptyList()) // 一度リストを空にする
        Handler(Looper.getMainLooper()).post {
            loadData(sortPattern)
        }
    }

    // データの削除
    fun removeData(position: Int, callback: (String) -> Unit)  {
        XLog.d(PlaylistActivity.TAG, "データ削除: $position")
        currentList.getOrElse(position) { return }       // 番兵
        val deleteId = currentList[position]
        XLog.d(PlaylistActivity.TAG, "データ削除 ID: $deleteId")
        val copy = ArrayList(currentList)
        copy.removeAt(position)
        submitList(copy)
        callback(deleteId)
    }

    // アイテムのpositionを取得
    fun getItemPosition(id: String): Int? {
        val position = currentList.indexOf(id)
        currentList.getOrElse(position) { return null }
        return position
    }

    // カードリストのを部分更新を通知
    fun notifyDataSetChangedItem(position: Int) {
        notifyItemRangeChanged(position, 1)
        XLog.d(PlaylistActivity.TAG, "カードリスト更新依頼[pos: $position]")
    }

    // リスト表示
    @SuppressLint("ClickableViewAccessibility", "SetTextI18n")
    override fun onBindViewHolder(holder: PlaylistListViewHolder, position: Int) {
        holder.let {
            val db = XRadiSnaDB.instance
            val item: DownloadItem? = db.dlGetItem(currentList[position])
            item?.also { _ ->
                // ダウンロード情報
                it.stationLabel.text = App.getStationNameById(context, item.stationName)
                it.titleLabel.text = item.title
                it.dateTimeLabel.text = "${item.bcDate} ${item.bcTime}"
                it.menuBtn.visibility = View.VISIBLE
                it.playBtn.visibility = View.VISIBLE
                it.playBtnBg.visibility = View.VISIBLE
                if (item.imgUrl.isNotEmpty()) {
                    Picasso.get()
                        .load(item.imgUrl)
                        .placeholder(R.drawable.img_loading)
                        .error(R.drawable.img_noimage)
                        .transform(CropTransformation())
                        .into(it.bannerImageView)
                }
                else {
                    it.bannerImageView.setImageResource(R.drawable.img_noimage)
                    val imgColorRef = ContextCompat.getColor(context, R.color.colorLabel)
                    it.bannerImageView.setColorFilter(imgColorRef, PorterDuff.Mode.SRC_IN)
                }
                // メディアファイルの存在チェック
                val fileName = App.makeDlFileName(item.stationId, item.startDt)
                if (RadikoDownloader.isFileExists(context, fileName)) {
                    val iconDraw = ContextCompat.getDrawable(context, R.drawable.ic_play_circle)
                    it.playBtn.setImageDrawable(iconDraw)
                    it.playBtn.isEnabled = true
                }
                else {
                    val iconDraw = ContextCompat.getDrawable(context, R.drawable.ic_broken_file)
                    it.playBtn.setImageDrawable(iconDraw)
                    it.playBtn.isEnabled = false
                }
                // 再生中
                if (item.uuid == playingUuid) {
                    it.playBtn.visibility = View.INVISIBLE
                    it.playBtnBg.visibility = View.INVISIBLE
                    it.menuBtn.visibility = View.INVISIBLE
                    it.titleLabel.setTextColor(ContextCompat.getColor(context, R.color.colorRedText))
                    it.statusLabel.setTextColor(ContextCompat.getColor(context, R.color.colorRedText))
                }
                else {
                    it.titleLabel.setTextColor(ContextCompat.getColor(context, R.color.colorLabel))
                    it.statusLabel.setTextColor(ContextCompat.getColor(context, R.color.colorGreenText))
                }
                // ステータス
                var status = ""
                if (item.played != 0) {
                    status = "played"
                    it.statusLabel.setTextColor(ContextCompat.getColor(context, R.color.colorRedText))
                }
                else {
                    if (item.playbackSec != 0) {
                        status = "${calculatePercentage(item.duration, item.playbackSec)}%"
                    }
                }
                it.statusLabel.text = status
                // コピー済
                var copied = ""
                if (item.copied != 0) {
                    copied = "copied"
                }
                it.copiedLabel.text = copied
                // プレイボタンをタップしたとき
                holder.playBtn.setOnClickListener { view ->
                    playListener.onPlayClickListener(view, item.uuid)
                }
                // 削除ボタンをタップしたとき
                holder.menuBtn.setOnClickListener { view ->
                    deleteListener.onMenuClickListener(view, item.uuid)
                }
            } ?: run {
                it.stationLabel.text = App.none_text
                it.titleLabel.text = App.none_text
                it.dateTimeLabel.text = App.none_text
                it.bannerImageView.setImageResource(R.drawable.img_na)
                val imgColorRef = ContextCompat.getColor(context, R.color.colorOrangeText)
                it.bannerImageView.setColorFilter(imgColorRef, PorterDuff.Mode.SRC_IN)
                it.playBtn.visibility = View.INVISIBLE
                it.playBtnBg.visibility = View.INVISIBLE
            }
        }
    }

    fun calculatePercentage(duration: Int, playbackSec: Int): Int {
        if (duration == 0) {
            return 0 // duration が 0 の場合は 0 を返す（ゼロ除算を避けるため）
        }
        val percentage = (playbackSec.toDouble() / duration.toDouble()) * 100
        return percentage.roundToInt()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PlaylistListViewHolder {
        val layoutInflater = LayoutInflater.from(context)
        val view = layoutInflater.inflate(R.layout.list_item_playlist, parent, false)
        return PlaylistListViewHolder(view)
    }

    //インターフェースの作成
    interface OnPlayClickListener {
        fun onPlayClickListener(view: View, id: String)
    }
    interface OnMenuClickListener {
        fun onMenuClickListener(view: View, id: String)
    }

    // リスナー
    fun setOnPlayClickListener(listener: OnPlayClickListener) {
        this.playListener = listener
    }
    fun setOnMenuClickListener(listener: OnMenuClickListener) {
        this.deleteListener = listener
    }

}

// RecyclerViewアイテムのスペーサーを調整するクラス
class PlaylistPressListDecoration(private val space: Int) : RecyclerView.ItemDecoration() {
    override fun getItemOffsets(
        outRect: Rect,
        view: View,
        parent: RecyclerView,
        state: RecyclerView.State
    ) {
        // XLog.d( TAG,"カードスペース:$space")
        outRect.top = space
        outRect.left = space
        outRect.right = space
        outRect.bottom = space
    }
}