package com.jjworkshop.android.radiosnap.main

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.jjworkshop.android.radiosnap.App
import com.jjworkshop.android.radiosnap.R
import com.jjworkshop.android.radiosnap.XLog
import com.jjworkshop.android.radiosnap.common.model.BookingItem
import com.jjworkshop.android.radiosnap.common.model.XRadiSnaDB
import com.jjworkshop.android.radiosnap.main.downloader.RadikoDownloader
import com.squareup.picasso.LruCache
import com.squareup.picasso.Picasso
import com.squareup.picasso.Transformation
import io.reactivex.subjects.BehaviorSubject
import io.reactivex.subjects.Subject
import java.util.Calendar

// bannerイメージの上下左右を少しクリップ（余白があるので）
class CropTransformation : Transformation {
    override fun transform(source: Bitmap): Bitmap {
        val width = source.width
        val height = source.height
        val newWidth = (width * 0.9).toInt() // 5%ずつ左右をクリップ
        val newHeight = (height * 0.9).toInt() // 5%ずつ上下をクリップ
        val result = Bitmap.createBitmap(
            newWidth, newHeight,
            source.config!!
        )
        val canvas = Canvas(result)
        canvas.drawBitmap(source, -width * 0.05f, -height * 0.05f, Paint())
        if (result != source) {
            source.recycle()
        }
        return result
    }
    override fun key(): String {
        return "cropTransformation()"
    }
}
// 番組予約テーブルアイテムホールダークラス
class MainBookingListViewHolder(val view: View) : RecyclerView.ViewHolder(view) {

    val cardFrame: ConstraintLayout = view.findViewById(R.id.bk_bg)
    val bannerImageView: ImageView = view.findViewById(R.id.bk_banner)
    val downloadBtn: ImageButton = view.findViewById(R.id.bk_download_btn)
    val downloadBtnBg: View = view.findViewById(R.id.bk_download_btn_bg)
    val detailBtn: ImageButton = view.findViewById(R.id.bk_detail_btn)
    val stationLabel: TextView = view.findViewById(R.id.bk_station_name)
    val titleLabel: TextView = view.findViewById(R.id.bk_title)
    val dateTimeLabel: TextView = view.findViewById(R.id.bk_date_time)
    val pfmLabel: TextView = view.findViewById(R.id.bk_pfm)
    val loadingProgress: ProgressBar = view.findViewById(R.id.bk_progressBar)
}

// ListAdapterの比較用
class ListItemDiffCallback : DiffUtil.ItemCallback<String>() {
    override fun areItemsTheSame(oldItem: String, newItem: String): Boolean =
        oldItem == newItem
    override fun areContentsTheSame(oldItem: String, newItem: String): Boolean =
        oldItem == newItem
}

// 番組予約テーブルビューのアダプタークラス
class MainBookingListAdapter(private val context: Context) : ListAdapter<String, MainBookingListViewHolder>(ListItemDiffCallback()) {

    private lateinit var downloadListener: OnDownloadClickListener
    private lateinit var detailListener: OnDetailClickListener
    val dataCount: Subject<Int> = BehaviorSubject.create()

    // データのロード
    fun loadData() {
        XLog.d(MainActivity.TAG, "リストデータロード")
        val db = XRadiSnaDB.instance
        submitList(db.bkGetAll().toMutableList())
        dataCount.onNext(db.bkNumberOfData)
    }

    // 強制データのロード（復元後はこちらを呼ばないとイメージが正しく表示されない）
    fun forceLoadData() {
        XLog.d(MainActivity.TAG, "強制リストデータロード")
        submitList(emptyList()) // 一度リストを空にする
        Handler(Looper.getMainLooper()).post {
            loadData()
        }
    }

    // データの削除
    fun removeData(position: Int) {
        XLog.d(MainActivity.TAG, "データ削除: $position")
        currentList.getOrElse(position) { return }       // 番兵
        val deleteId = currentList[position]
        XLog.d(MainActivity.TAG, "データ削除 ID: $deleteId")
        val copy = ArrayList(currentList)
        copy.removeAt(position)
        submitList(copy)
        // DB更新
        val db = XRadiSnaDB.instance
        db.bkRemove(deleteId)
        dataCount.onNext(copy.size)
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
        XLog.d(MainActivity.TAG, "カードリスト更新依頼[pos: $position]")
    }

    // リスト表示
    @SuppressLint("ClickableViewAccessibility", "SetTextI18n")
    override fun onBindViewHolder(holder: MainBookingListViewHolder, position: Int) {
        holder.let {
            val db = XRadiSnaDB.instance
            val item: BookingItem? = db.bkGetItem(currentList[position])
            item?.also { _ ->
                // 番組予約情報
                it.stationLabel.text = App.getStationNameById(context, item.stationId)
                it.titleLabel.text = item.title
                it.dateTimeLabel.text = "${item.bcDate} ${item.bcTime}"
                it.pfmLabel.text = item.pfm
                it.loadingProgress.visibility = View.INVISIBLE
                it.downloadBtn.visibility = View.VISIBLE
                it.downloadBtnBg.visibility = View.VISIBLE
                it.detailBtn.visibility = View.VISIBLE
                // バナーイメージ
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
                // ステータスによるカードカラー
                val colorRef = when (item.status) {
                    0 -> {      // 予約
                        R.color.colorCard
                    }
                    1 -> {      // ダウンロード済
                        R.color.colorCard
                    }
                    2, 8 -> {   // 2=ダウンロードキャンセル, 8=ダウンロード中
                        R.color.colorCardBusy
                    }
                    else -> {   // 9=ダウンロードエラー
                        R.color.colorCardErr
                    }
                }
                it.cardFrame.setBackgroundColor(ContextCompat.getColor(context, colorRef))
                // アイコン変更
                val fileName = App.makeDlFileName(item.stationId, item.startDt)
                if (db.dlExist(item.stationId, item.startDt) != null &&
                    RadikoDownloader.isFileExists(context, fileName)) {
                    // ダウンロード済
                    it.downloadBtn.visibility = View.INVISIBLE
                    it.downloadBtnBg.visibility = View.INVISIBLE
                }
                if (item.status == 9) {
                    // ダウンロードエラー
                    val cref = ContextCompat.getColor(context, R.color.colorErrorText)
                    it.downloadBtn.setColorFilter(cref, PorterDuff.Mode.SRC_IN)
                }
                else {
                    val cref = ContextCompat.getColor(context, R.color.white)
                    it.downloadBtn.setColorFilter(cref, PorterDuff.Mode.SRC_IN)
                }
                if (item.status == 8) {
                    // ダウンロード中
                    it.downloadBtn.visibility = View.INVISIBLE
                    it.downloadBtnBg.visibility = View.INVISIBLE
                    it.detailBtn.visibility = View.INVISIBLE
                }
                // 未来時間データ
                val date = App.calendar
                var dateStr = App.toYMDHMS(App.calendar)
                if (item.endDt >= dateStr) {
                    // 未来
                    it.downloadBtn.visibility = View.INVISIBLE
                    it.downloadBtnBg.visibility = View.INVISIBLE
                    it.dateTimeLabel.setTextColor(ContextCompat.getColor(context, R.color.colorLabel))
                }
                else {
                    // 過去データ
                    date.add(Calendar.DAY_OF_MONTH, -7)
                    dateStr = App.toYMD(date) + "050000"
                    if (item.startDt < dateStr) {
                        // １周間より前
                        it.downloadBtn.visibility = View.INVISIBLE
                        it.downloadBtnBg.visibility = View.INVISIBLE
                        it.dateTimeLabel.setTextColor(ContextCompat.getColor(context, R.color.colorDisableText))
                    }
                    else {
                        // １周間以内
                        if (it.downloadBtn.visibility == View.INVISIBLE) {
                            // ダウンロード済み
                            it.dateTimeLabel.setTextColor(ContextCompat.getColor(context, R.color.colorDarkGreenText))
                        }
                        else {
                            it.dateTimeLabel.setTextColor(ContextCompat.getColor(context, R.color.colorGreenText))
                        }

                    }
                }
                // ダウンロードボタンをタップしたとき
                holder.downloadBtn.setOnClickListener { view ->
                    downloadListener.onDownloadClickListener(view, item.uuid)
                    it.dateTimeLabel.setTextColor(ContextCompat.getColor(context, R.color.colorLabel))
                }
                // メニューボタンをタップしたとき
                holder.detailBtn.setOnClickListener { view ->
                    detailListener.onDetailClickListener(view, item.uuid)
                }
            } ?: run {
                it.stationLabel.text = App.none_text
                it.titleLabel.text = App.none_text
                it.dateTimeLabel.text = App.none_text
                it.pfmLabel.text = App.none_text
                it.bannerImageView.setImageResource(R.drawable.img_na)
                val imgColorRef = ContextCompat.getColor(context, R.color.colorOrangeText)
                it.bannerImageView.setColorFilter(imgColorRef, PorterDuff.Mode.SRC_IN)
                it.loadingProgress.visibility = View.INVISIBLE
                it.downloadBtn.visibility = View.INVISIBLE
                it.downloadBtnBg.visibility = View.INVISIBLE
                it.detailBtn.visibility = View.INVISIBLE
            }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): MainBookingListViewHolder {
        val layoutInflater = LayoutInflater.from(context)
        val view = layoutInflater.inflate(R.layout.list_item_booking, parent, false)
        return MainBookingListViewHolder(view)
    }

    //インターフェースの作成
    interface OnDownloadClickListener {
        fun onDownloadClickListener(view: View, id: String)
    }
    interface OnDetailClickListener {
        fun onDetailClickListener(view: View, id: String)
    }

    // リスナー
    fun setOnDownloadClickListener(listener: OnDownloadClickListener) {
        this.downloadListener = listener
    }
    fun setOnDetailClickListener(listener: OnDetailClickListener) {
        this.detailListener = listener
    }
}

// RecyclerViewアイテムのスペーサーを調整するクラス
class MainPressListDecoration(private val space: Int) : RecyclerView.ItemDecoration() {
    override fun getItemOffsets(
        outRect: Rect,
        view: View,
        parent: RecyclerView,
        state: RecyclerView.State
    ) {
        // XLog.d( MainActivity.TAG,"カードスペース:$space")
        outRect.top = space
        outRect.left = space
        outRect.right = space
        outRect.bottom = space
    }
}