package com.jjworkshop.android.radiosnap.timetable

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PorterDuff
import android.graphics.Rect
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.jjworkshop.android.radiosnap.App
import com.jjworkshop.android.radiosnap.App.Companion.instance
import com.jjworkshop.android.radiosnap.R
import com.jjworkshop.android.radiosnap.XLog
import com.jjworkshop.android.radiosnap.common.model.BookingItem
import com.jjworkshop.android.radiosnap.common.model.XRadiSnaDB.Companion.TAG
import com.jjworkshop.android.radiosnap.main.CropTransformation
import com.jjworkshop.android.radiosnap.main.ListItemDiffCallback
import com.jjworkshop.android.radiosnap.common.model.TimeTableHelper
import com.squareup.picasso.Picasso
import io.reactivex.subjects.BehaviorSubject
import io.reactivex.subjects.Subject
import java.util.Calendar

// ダウンロードテーブルアイテムホールダークラス
class TimetableListViewHolder(val view: View) : RecyclerView.ViewHolder(view) {

    val cardFrame: ConstraintLayout = view.findViewById(R.id.tt_bg)
    val bannerImageView: ImageView = view.findViewById(R.id.tt_banner)
    val addBtn: ImageButton = view.findViewById(R.id.tt_add_btn)
    val titleLabel: TextView = view.findViewById(R.id.tt_title)
    val dateTimeLabel: TextView = view.findViewById(R.id.tt_date_time)
}

// ListAdapterの比較用　ListItemDiffCallback は MainListAdapterと共通

// 番組アイテム
class ProgramItem(var startDt: String, var endDt: String, var title: String,
                  var bcDate: String, var bcTime: String, var url: String,
                  var pfm: String, var imgUrl: String) {
    // startDt: 番組開始日時（YYYYMMDDHHMMSS）
    // endDt: 番組終了日時
    // title: 番組タイトル
    // bcDate: 放送日　　例: 2月10日（月）
    // bcTime: 放送時間　例: 5時0分 〜 6時30分
    // url: 番組URL　例: https://www.tbsradio.jp/ohayou/
    // pfm: パーソナリティ　例: 片桐千晶
    // imgUrl: 番組バナー　例: https://program-static.cf.radiko.jp/xwef05ul1o.jpg
}

// ダウンロードテーブルビューのアダプタークラス
class TimetableListAdapter(private val context: Context) : ListAdapter<String, TimetableListViewHolder>(
    ListItemDiffCallback()
) {

    private lateinit var addListener: OnAddClickListener
    private lateinit var imageListener: OnImageClickListener
    private val ttHelper: TimeTableHelper? = null
    val dataCount: Subject<Int> = BehaviorSubject.create()
    val isLoading: Subject<Boolean> = BehaviorSubject.create()

    // 追加する番組リスト
    val bookingItemList:MutableList<BookingItem> = mutableListOf()
    fun addBookingItem(item: BookingItem) {
        bookingItemList.add(item)
    }
    fun removeBookingItem(stationId: String, startDt: String) {
        bookingItemList.removeAll { it.stationId == stationId && it.startDt == startDt }
    }
    fun removeAllBookingItem() {
        bookingItemList.removeAll { true }
    }
    fun existBookingItem(stationId: String, startDt: String): Boolean {
        return bookingItemList.any { it.stationId == stationId && it.startDt == startDt }
    }
    val numberOfBookingItem: Int
        get() {
            return bookingItemList.size
        }

    // 番組一覧で現在選択中の放送局
    var currentStationId: String?
        get() {
            val pref = instance!!.getSharedPreferences(App.APP_PREFS, Context.MODE_PRIVATE)
            return pref.getString(App.USER_DEFKEY_CURRENT_STATION_ID, null)
        }
        set(serial) {
            val pref = instance!!.getSharedPreferences(App.APP_PREFS, Context.MODE_PRIVATE)
            val editor = pref.edit()
            editor.putString(App.USER_DEFKEY_CURRENT_STATION_ID, serial)
            editor.apply()
        }

    // 取得した番組で表示対象のデータのリスト
    private var matchList: List<Map<String, Any>>? = null

    // データのロード
    private var oldStationId: String? = null
    private var oldWeekStr: String? = null
    private var oldSearchStr: String? = null
    fun loadData(stationId: String?, weekStr: String? = null, searchStr: String? = null, callback: (Boolean) -> Unit) {
        // 同一の検索条件はスキップ
        if (oldStationId == stationId && oldWeekStr == weekStr && oldSearchStr == searchStr) {
            XLog.d(TimetableActivity.TAG, "番組データロード:スキップ")
            callback(true)
            return
        }
        oldStationId = stationId
        oldWeekStr = weekStr
        oldSearchStr = searchStr
        stationId?.also { it ->
            XLog.d(TimetableActivity.TAG, "番組データロード:$it")
            val ttHelper = TimeTableHelper(it)
            isLoading.onNext(true)
            ttHelper.getTimeTable {
                // 対象データ抽出
                matchList = ttHelper.getFindDataAtWeek(weekStr, searchStr)
                val list = (0 until matchList!!.size).map { it.toString() }
                submitList(null)    // 一旦クリアしないと currentList が更新されない
                submitList(list)
                dataCount.onNext(list.size)
                isLoading.onNext(false)
                callback(true)
            }
        } ?: run{
            submitList(listOf())
            XLog.d(TimetableActivity.TAG, "対象データ無し")
            dataCount.onNext(0)
            callback(false)
        }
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
        XLog.d(TimetableActivity.TAG, "カードリスト更新依頼[pos: $position]")
    }

    // リスト表示
    @SuppressLint("ClickableViewAccessibility", "SetTextI18n")
    override fun onBindViewHolder(holder: TimetableListViewHolder, position: Int) {
        holder.let {
            val index = currentList[position].toInt()
            val program = getProgram(index)
            program?.let { data ->
                // MAPアイテムの辞書データからprogramItemを作成
                makeProgramItemFrom(data)?.let { item ->
                    it.titleLabel.text = item.title
                    it.dateTimeLabel.text = "${item.bcDate} ${item.bcTime}"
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
                            it.dateTimeLabel.setTextColor(ContextCompat.getColor(context, R.color.colorGreenText))
                        }

                    }
                    // ボタンの状態
                    currentStationId?.let { stationId ->
                        val cref = when (existBookingItem(stationId, item.startDt)) {
                            true -> {
                                ContextCompat.getColor(context, R.color.colorGreenText)
                            }
                            else -> {
                                ContextCompat.getColor(context, R.color.colorGrayText)
                            }
                        }
                        it.addBtn.setColorFilter(cref, PorterDuff.Mode.SRC_IN)
                    }
                    // 追加ボタンをタップしたとき
                    it.addBtn.visibility = View.VISIBLE
                    holder.addBtn.setOnClickListener { view ->
                        addListener.onAddClickListener(view, item, position)
                    }
                    // イメージをタップしたとき
                    holder.bannerImageView.setOnClickListener { view ->
                        imageListener.onImageClickListener(view, item)
                    }
                    return
                }
            }
            it.titleLabel.text = App.none_text
            it.dateTimeLabel.text = App.none_text
            it.bannerImageView.setImageResource(R.drawable.img_na)
            val imgColorRef = ContextCompat.getColor(context, R.color.colorOrangeText)
            it.bannerImageView.setColorFilter(imgColorRef, PorterDuff.Mode.SRC_IN)
            it.addBtn.visibility = View.INVISIBLE
       }
    }

    private fun getProgram(index: Int) : Map<String, Any>? {
        matchList?.let {
            if (index in it.indices) {
                return it[index]
            }
        }
        return null
    }

    private fun makeProgramItemFrom(data: Map<String, Any>): ProgramItem? {
        var item: ProgramItem? = null
        try {
            item = ProgramItem(
                startDt = data["ft"] as String,
                endDt = data["to"] as String,
                title = data["title"] as String,
                bcDate = data["day"] as String,
                bcTime = data["from_to"] as String,
                url = data["url"] as String,
                pfm = data["pfm"] as String,
                imgUrl = data["img"] as String,
            )
        }
        catch (e: Exception) {
            XLog.d(TAG, " - makeProgramItemFrom error:\n$e")
        }
        return item
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): TimetableListViewHolder {
        val layoutInflater = LayoutInflater.from(context)
        val view = layoutInflater.inflate(R.layout.list_item_timetable, parent, false)
        return TimetableListViewHolder(view)
    }

    //インターフェースの作成
    interface OnAddClickListener {
        fun onAddClickListener(view: View, item: ProgramItem, position: Int)
    }
    interface OnImageClickListener {
        fun onImageClickListener(view: View, item: ProgramItem)
    }

    // リスナー
    fun setOnAddClickListener(listener: OnAddClickListener) {
        this.addListener = listener
    }
    fun setOnImageClickListener(listener: OnImageClickListener) {
        this.imageListener = listener
    }
}

// RecyclerViewアイテムのスペーサーを調整するクラス
class TimetablePressListDecoration(private val space: Int) : RecyclerView.ItemDecoration() {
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