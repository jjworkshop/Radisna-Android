package com.jjworkshop.android.radiosnap.playlist.popup

import android.annotation.SuppressLint
import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.jakewharton.rxbinding2.view.RxView
import com.jjworkshop.android.radiosnap.App
import com.jjworkshop.android.radiosnap.R
import com.jjworkshop.android.radiosnap.XLog
import com.jjworkshop.android.radiosnap.common.model.DownloadItem
import com.jjworkshop.android.radiosnap.main.CropTransformation
import com.squareup.picasso.Picasso
import io.reactivex.disposables.CompositeDisposable

@SuppressLint("InflateParams", "MissingInflatedId")
class PlayBottomSheetDialog(context: Context, private val item: DownloadItem) {

    companion object {
        const val TAG = "PlayActivity_POP"
    }

    private val dialog = BottomSheetDialog(context)
    private val view: View by lazy { LayoutInflater.from(context).inflate(R.layout.play_bottom_sheet, null)}
    private val titleLabel: TextView by lazy { view.findViewById(R.id.plm_title) }
    private val closeBtn: ImageButton by lazy { view.findViewById(R.id.plm_close_btn) }
    private val bannerImg: ImageView by lazy { view.findViewById(R.id.plm_banner) }
    private val stationLabel: TextView by lazy { view.findViewById(R.id.plm_station_name) }
    private val dateTimeLabel: TextView by lazy { view.findViewById(R.id.plm_date_time) }
    private val pfmLabel: TextView by lazy { view.findViewById(R.id.plm_pfm) }
    private val copyButton: TextView by lazy { view.findViewById(R.id.plm_copy_btn) }
    private val deleteBtn: TextView by lazy { view.findViewById(R.id.plm_delete_btn) }
    
    private var disposeBag = CompositeDisposable()
    
    // データ返却リスナーのインターフェース
    private var onDataPasslistener: OnDataPassListener? = null
    interface OnDataPassListener {
        fun onDataPass(mode: Int, item: DownloadItem)
    }

    init {
        dialog.setContentView(view)
        // 初期表示設定
        setDetailsInfo(item)
        // オブザーバーの設定
        setupObservers()
    }

    // オブザーバーの設定
    private fun setupObservers() {

        val closeBtnObs = RxView.clicks(closeBtn)
            .subscribe {
                dialog.dismiss()
            }
        val deleteBtnObs = RxView.clicks(deleteBtn)
            .subscribe {
                XLog.d(TAG,"削除通知")
                onDataPasslistener?.onDataPass(0, item)
                dialog.dismiss()
            }
        val copyButtonObs = RxView.clicks(copyButton)
            .subscribe {
                XLog.d(TAG,"コピー通知")
                onDataPasslistener?.onDataPass(1, item)
                dialog.dismiss()
            }

        // 全ての subscribe の破棄を登録
        disposeBag.addAll(closeBtnObs, deleteBtnObs, copyButtonObs)
    }

    // 番組情報をダイアログに設定
    @SuppressLint("SetTextI18n")
    private fun setDetailsInfo(downloadItem: DownloadItem) {
        titleLabel.text = downloadItem.title
        stationLabel.text = App.getStationNameById(dialog.context, downloadItem.stationId)
        dateTimeLabel.text = "${downloadItem.bcDate} ${downloadItem.bcTime}"
        pfmLabel.text = downloadItem.pfm
        Picasso.get()
            .load(downloadItem.imgUrl)
            .placeholder(R.drawable.img_loading)
            .error(R.drawable.img_noimage)
            .transform(CropTransformation())
            .into(bannerImg)
    }

    fun show() {
        dialog.show()
    }

    fun setOnDataPassListener(listener: OnDataPassListener) {
        this.onDataPasslistener = listener
    }

}