package com.jjworkshop.android.radiosnap.timetable.popup

import android.annotation.SuppressLint
import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PorterDuff
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ImageButton
import android.widget.ProgressBar
import android.widget.TextView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.ContextCompat
import com.afollestad.materialdialogs.MaterialDialog
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.jakewharton.rxbinding2.view.RxView
import com.jjworkshop.android.radiosnap.App
import com.jjworkshop.android.radiosnap.R
import com.jjworkshop.android.radiosnap.XLog
import com.jjworkshop.android.radiosnap.main.MainActivity
import com.jjworkshop.android.radiosnap.main.MainActivity.Companion
import com.jjworkshop.android.radiosnap.timetable.ProgramItem
import com.jjworkshop.android.radiosnap.timetable.TimetableActivity
import io.reactivex.android.schedulers.AndroidSchedulers
import io.reactivex.disposables.CompositeDisposable
import io.reactivex.subjects.BehaviorSubject
import io.reactivex.subjects.Subject
import java.util.concurrent.TimeUnit

@SuppressLint("InflateParams")
class ProgramInfoBottomSheetDialog (context: Context, private val item: ProgramItem) {

    companion object {
        const val TAG = "TimetableActivity_POP"
    }

    private val dialog = BottomSheetDialog(context)
    private val view: View by lazy { LayoutInflater.from(context).inflate(R.layout.program_info_bottom_sheet, null)}
    private val titleLabel: TextView by lazy { view.findViewById(R.id. pbs_title) }
    private val backBtn: ImageButton by lazy { view.findViewById(R.id.pbs_back_btn) }
    private val nextBtn: ImageButton by lazy { view.findViewById(R.id.pbs_next_btn) }
    private val closeBtn: ImageButton by lazy { view.findViewById(R.id.pbs_close_btn) }
    private val webView: WebView by lazy { view.findViewById(R.id.pbs_web_view) }
    private val progress: ProgressBar by lazy { view.findViewById(R.id.pbs_progress) }
    private val loading: ConstraintLayout by lazy { view.findViewById(R.id.now_loading) }

    private var disposeBag = CompositeDisposable()
    private val activity = context as TimetableActivity
    val errorPageUrl = "file:///android_asset/error_page.html"
    val errPageShow: Subject<Boolean> = BehaviorSubject.create()

    // キャンセルリスナーのインターフェース
    var onCancelListener: SearchManager.OnCancelListener? = null
    interface OnCancelListener {
        fun onCancel()
    }
    // Dismissリスナーのインターフェース
    var onDismissListener: OnDismissListener? = null
    interface OnDismissListener {
        fun onDismiss()
    }

    init {
        dialog.setContentView(view)
        // 外側をタップしてキャンセル可能にする
        dialog.setCanceledOnTouchOutside(true)
        dialog.setOnShowListener {
            // 画面の高さを取得
            val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            val windowMetrics = windowManager.currentWindowMetrics
            val screenHeight = windowMetrics.bounds.height()
            // WebView の高さを画面に合わせて設定
            val webViewHeight = (screenHeight / 7) * 5
            val layoutParams = webView.layoutParams
            layoutParams.height = webViewHeight
            webView.layoutParams = layoutParams
            // WebViewと干渉するので、スワイプダウンを無効にする
            val bottomSheet = dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            bottomSheet?.let {
                val behavior = BottomSheetBehavior.from(it)
                behavior.isDraggable = false
            }
        }
        // 初期表示設定
        setDetailsInfo(item)
        // オブザーバーの設定
        setupObservers()
    }

    // オブザーバーの設定
    private fun setupObservers() {
        // WEB-前へボタン
        val backBtnObs = RxView.clicks(backBtn)
            .subscribe {
                webView.goBack()
            }

        // WEB-次へボタン
        val nextBtnObs = RxView.clicks(nextBtn)
            .subscribe {
                webView.goForward()
            }
        // 閉じるボタン
        val closeBtnObs = RxView.clicks(closeBtn)
            .subscribe {
                dialog.dismiss()
            }
        // エラーページ表示
        val errPageShowObs = errPageShow
            .observeOn(AndroidSchedulers.mainThread())
            .distinctUntilChanged()
            .subscribe { err ->
                if (err) {
                    // webView.loadUrl(errorPageUrl)
                    // エラーでWebViewで表示できない
                    pageLoadErr()
                }
            }

        // 全ての subscribe の破棄を登録
        disposeBag.addAll(backBtnObs, nextBtnObs, closeBtnObs, errPageShowObs)
    }

    // 番組情報をダイアログに設定
    @SuppressLint("SetJavaScriptEnabled")
    private fun setDetailsInfo(item: ProgramItem) {
        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = true
        titleLabel.text = item.title
        webView.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                // loading.visibility = View.VISIBLE
                progress.visibility = View.VISIBLE
                progress.progress = 0
                setAttrGoForward(false)
                setAttrGoBack(false)
            }
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                loading.visibility = View.GONE
                progress.visibility = View.GONE
                setAttrGoForward(webView.canGoForward())
                setAttrGoBack(webView.canGoBack())
            }
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url.toString()
                return if (url.startsWith("https://") or url.startsWith("http://")) {
                    false // リンク許可
                } else {
                    if (url.startsWith("mailto:")) {
                        // メールクライアント起動
                        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse(url))
                        activity.startActivity(intent)
                    }
                    XLog.d(TAG, "url:$url")
                    true // HTTPS/HTTP 以外のリンクは無効
                }
            }
            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                super.onReceivedError(view, request, error)
                if (request?.isForMainFrame == true && request.url.toString() != errorPageUrl) {
                    errPageShow.onNext(true)
                }
            }
            override fun onReceivedHttpError(view: WebView?, request: WebResourceRequest?, errorResponse: WebResourceResponse?) {
                super.onReceivedHttpError(view, request, errorResponse)
                if (request?.isForMainFrame == true && request.url.toString() != errorPageUrl) {
                    errPageShow.onNext(true)
                }
            }
        }
        webView.webChromeClient = object : WebChromeClient() {
            override fun onReceivedTitle(view: WebView?, title: String?) {
                super.onReceivedTitle(view, title)
                title?.let {
                    titleLabel.text = it
                }
            }
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                super.onProgressChanged(view, newProgress)
                progress.progress = newProgress
            }
        }
        webView.loadUrl(item.url)
    }

    // 戻る、進むのアトリビュート設定
    private fun setAttrGoBack(enable: Boolean) {
        // 戻る
        backBtn.isEnabled = enable
        val color = if (enable) R.color.colorLabel else R.color.colorButtonDisableBG
        backBtn.setColorFilter(ContextCompat.getColor(activity, color), PorterDuff.Mode.SRC_IN)
    }
    private fun setAttrGoForward(enable: Boolean) {
        // 進む
        nextBtn.isEnabled = enable
        val color = if (enable) R.color.colorLabel else R.color.colorButtonDisableBG
        nextBtn.setColorFilter(ContextCompat.getColor(activity, color), PorterDuff.Mode.SRC_IN)
    }

    // セキュリティエラーでWebViewで表示できない
    private fun pageLoadErr() {
        Handler(Looper.getMainLooper()).postDelayed({
            dialog.dismiss()
        }, 1000)
        MaterialDialog.Builder(activity)
            .title(R.string.NOTICE)
            .content(activity.resources.getString(R.string.page_load_ERR))
            .positiveText(activity.resources.getString(R.string.YES))
            .onPositive { /*dlg*/ _, _ ->
                // ブラウザで表示
                App.openUrlToBrowser(activity, item.url)
            }
            .negativeText(activity.resources.getString(R.string.NO))
            .build()
            .show()
    }

    fun show() {
        dialog.show()
    }
}