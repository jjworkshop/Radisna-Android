package com.jjworkshop.android.radiosnap.timetable

import android.annotation.SuppressLint
import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import androidx.recyclerview.widget.RecyclerView
import com.jjworkshop.android.radiosnap.R
import com.jjworkshop.android.radiosnap.XLog
import com.squareup.picasso.Picasso

class ImageButtonAdapter(private val context: Context, private val clickListener: (String, Int) -> Unit)
    : RecyclerView.Adapter<ImageButtonAdapter.ViewHolder>() {

    // URLと識別コードを保持
    private val imageButtons = mutableListOf<Pair<String, String>>()

    // 現在の選択位置
    private var currentPosition = -1

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val imageButton: ImageButton = view.findViewById(R.id.imageButton)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.image_button_item, parent, false)
        return ViewHolder(view)
    }

    // カードリストのを部分更新を通知
    fun notifyDataSetChangedItem(position: Int) {
        if (currentPosition != -1) {
            notifyItemRangeChanged(currentPosition, 1)
        }
        currentPosition = position
        notifyItemRangeChanged(position, 1)
        XLog.d(TimetableActivity.TAG, "番組ボタン更新依頼[pos: $position]")
    }

    // リスト表示
    @SuppressLint("ResourceAsColor")
    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        if (imageButtons.size == 0) return  // 番兵
        val (imageUrl, stationId) = imageButtons[position % imageButtons.size]
        Picasso.get().load(imageUrl).into(holder.imageButton)
        if (position == currentPosition) {
            holder.imageButton.setBackgroundResource(R.drawable.image_button_bg_on)
        }
        else {
            holder.imageButton.setBackgroundResource(R.drawable.image_button_bg)
        }
        holder.imageButton.contentDescription = stationId
        // クリックリスナーを設定
        holder.imageButton.setOnClickListener {
            clickListener(stationId, position)
        }
    }

    override fun getItemCount(): Int {
        // 大きな数を返すことでエンドレススクロールを実現
        return Int.MAX_VALUE
    }

    // ボタン追加
    fun addImageButton(imageUrl: String, stationId: String) {
        imageButtons.add(Pair(imageUrl, stationId))
    }

    // 指定位置以降にある特定の stationId の位置を検索するメソッド
    fun findPositionAfter(startPosition: Int, targetStationId: String): Int? {
        if (imageButtons.size == 0) return null  // 番兵
        for (i in startPosition until Int.MAX_VALUE) {
            if (imageButtons[i % imageButtons.size].second == targetStationId) {
                return i
            }
        }
        return null
    }
}