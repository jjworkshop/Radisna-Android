package com.jjworkshop.android.radiosnap.main.maintenance

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PorterDuff
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.jjworkshop.android.radiosnap.App
import com.jjworkshop.android.radiosnap.R
import com.jjworkshop.android.radiosnap.XLog
import com.jjworkshop.android.radiosnap.common.model.BookingItem
import com.jjworkshop.android.radiosnap.common.model.XRadiSnaDB
import com.jjworkshop.android.radiosnap.main.CropTransformation
import com.jjworkshop.android.radiosnap.main.ListItemDiffCallback
import com.jjworkshop.android.radiosnap.main.downloader.RadikoDownloader
import com.jjworkshop.android.radiosnap.main.maintenance.MainMaintenanceActivity.Companion.TAG
import com.squareup.picasso.Picasso
import io.reactivex.subjects.BehaviorSubject
import io.reactivex.subjects.Subject
import java.util.Calendar
import java.util.Collections

// 番組予約テーブルアイテムホールダークラス
class MainMaintenanceListViewHolder(val view: View) : RecyclerView.ViewHolder(view) {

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

class ItemMoveCallback(private val adapter: ItemTouchHelperAdapter) : ItemTouchHelper.Callback() {
    override fun getMovementFlags(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder): Int {
        val dragFlags = ItemTouchHelper.UP or ItemTouchHelper.DOWN
        return makeMovementFlags(dragFlags, 0)
    }
    override fun onMove(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder): Boolean {
        val fromPosition = viewHolder.bindingAdapterPosition
        val toPosition = target.bindingAdapterPosition
        adapter.onItemMove(fromPosition, toPosition)
        return true
    }
    override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {
        // スワイプは無視
    }
    override fun isLongPressDragEnabled(): Boolean {
        return false
    }
    override fun onSelectedChanged(viewHolder: RecyclerView.ViewHolder?, actionState: Int) {
        if (actionState == ItemTouchHelper.ACTION_STATE_DRAG) {
            viewHolder?.itemView?.alpha = 0.7f // ドラッグ中のアイテムを少し半透明にするなどの視覚効果
        }
        super.onSelectedChanged(viewHolder, actionState)
    }
    override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
        super.clearView(recyclerView, viewHolder)
        viewHolder.itemView.alpha = 1.0f // ドラッグ終了時に元に戻す
        // ドラッグ＆ドロップ完了時の追加処理
        if (adapter is MainMaintenanceListAdapter) {
            adapter.onDragAndDropComplete()
        }
    }
}

// ItemTouchHelperAdapterインターフェースの定義
interface ItemTouchHelperAdapter {
    fun onItemMove(fromPosition: Int, toPosition: Int): Boolean
}

// 番組予約テーブルビューのアダプタークラス
class MainMaintenanceListAdapter(private val context: Context) :
    ListAdapter<String, MainMaintenanceListViewHolder>(ListItemDiffCallback()), ItemTouchHelperAdapter {
    var itemTouchHelper: ItemTouchHelper? = null

    // 初期のリストを保存
    private var originalList: List<String>? = null
    // リストの更新フラグ（変更したときに true）
    var isDirty = false
    val listChanged: Subject<Boolean> = BehaviorSubject.create()

    override fun onItemMove(fromPosition: Int, toPosition: Int): Boolean {
        val currentList = currentList.toMutableList()
        Collections.swap(currentList, fromPosition, toPosition)
        submitList(currentList)
        // XLog.d(TAG, "スワップ[$fromPosition->$toPosition]:$currentList")
        return true
    }

    // ドラッグ＆ドロップ完了時の処理
    fun onDragAndDropComplete() {
        isDirty = originalList != currentList
        listChanged.onNext(isDirty)
        XLog.d(TAG, "ドラッグ＆ドロップ完了[dirty=$isDirty]")
        debugPrint("ORG:", originalList)
        debugPrint("CHG:", currentList)
    }

    private fun debugPrint(tag: String, list: List<String>?) {
        val db = XRadiSnaDB.instance
        for (id in list ?: listOf()) {
            val item = db.bkGetItem(id)
            item?.let {
                XLog.d(TAG, "$tag-KEY: ${it.uuid} - ${it.title}")
            }
        }
    }

    // データのロード
    fun loadData() {
        XLog.d(TAG, "リストデータロード")
        val db = XRadiSnaDB.instance
        val list = db.bkGetAll().toMutableList()
        submitList(list)
        if (originalList == null) { originalList = list }
    }

    // リスト表示
    @SuppressLint("ClickableViewAccessibility", "SetTextI18n")
    override fun onBindViewHolder(holder: MainMaintenanceListViewHolder, position: Int) {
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
                it.detailBtn.visibility = View.INVISIBLE
                // タップを透過させる
                it.downloadBtn.isClickable = false
                it.downloadBtn.isFocusable = false
                it.downloadBtnBg.isClickable = false
                it.downloadBtnBg.isFocusable = false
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
                // Dragマーク
                val iconDraw = ContextCompat.getDrawable(context, R.drawable.ic_sort)
                it.downloadBtn.setImageDrawable(iconDraw)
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
                if (item.status == 9) {
                    // ダウンロードエラー
                    val cref = ContextCompat.getColor(context, R.color.colorErrorText)
                    it.downloadBtn.setColorFilter(cref, PorterDuff.Mode.SRC_IN)
                }
                else {
                    val cref = ContextCompat.getColor(context, R.color.white)
                    it.downloadBtn.setColorFilter(cref, PorterDuff.Mode.SRC_IN)
                }
                // 未来時間データ
                val date = App.calendar
                var dateStr = App.toYMDHMS(App.calendar)
                if (item.endDt >= dateStr) {
                    // 未来
                    it.dateTimeLabel.setTextColor(ContextCompat.getColor(context, R.color.colorLabel))
                }
                else {
                    // 過去データ
                    date.add(Calendar.DAY_OF_MONTH, -7)
                    dateStr = App.toYMD(date) + "050000"
                    if (item.startDt < dateStr) {
                        // １周間より前
                        it.dateTimeLabel.setTextColor(ContextCompat.getColor(context, R.color.colorDisableText))
                    }
                    else {
                        // １周間以内
                        val fileName = App.makeDlFileName(item.stationId, item.startDt)
                        if (db.dlExist(item.stationId, item.startDt) != null &&
                            RadikoDownloader.isFileExists(context, fileName)) {
                            // ダウンロード済
                            it.dateTimeLabel.setTextColor(ContextCompat.getColor(context, R.color.colorDarkGreenText))
                        }
                        else {
                            it.dateTimeLabel.setTextColor(ContextCompat.getColor(context, R.color.colorGreenText))
                        }
                    }
                }
                holder.bannerImageView.setOnTouchListener { _, event ->
                    if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                        itemTouchHelper?.startDrag(holder)
                    }
                    false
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

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): MainMaintenanceListViewHolder {
        val layoutInflater = LayoutInflater.from(context)
        val view = layoutInflater.inflate(R.layout.list_item_booking, parent, false)
        return MainMaintenanceListViewHolder(view)
    }
}