package com.jjworkshop.android.radiosnap.common

import android.Manifest
import android.content.pm.PackageManager
import android.location.Location
import android.os.Bundle
import android.os.Looper
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.android.gms.location.*
import com.jjworkshop.android.radiosnap.R
import com.jjworkshop.android.radiosnap.XLog
import io.reactivex.android.schedulers.AndroidSchedulers
import io.reactivex.subjects.BehaviorSubject
import io.reactivex.subjects.Subject
import java.util.ArrayList

open class CommonActivityWithGPS: CommonActivity() {

    companion object {
        const val TAG = "CommonActivityWithGPS"
        const val REQUEST_PERMISSION        = 1000
    }

    // 位置情報関連
    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var locationRequest: LocationRequest
    private lateinit var locationCallback: LocationCallback
    private var nowLocationScanning = false
    protected var myLocationEnabled = false
    // GPS測地可能
    val allowedGps: Subject<Boolean> = BehaviorSubject.create()

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.Theme_RadioSnap)
        super.onCreate(savedInstanceState)

        // GPSパーミッション取得後にセットアップ（可否はどちらでもOK）
        val allowedGpsObs = allowedGps
            .observeOn(AndroidSchedulers.mainThread())
            .subscribe { on ->
                XLog.d(TAG, "setup - GPS: [${on}]")
                setup(savedInstanceState)
            }
        disposeBag.add(allowedGpsObs)

        // パーミッションチェック
        checkPermission()
    }

    // パーミッションのチェック
    private fun checkPermission() {
        val permissions = ArrayList<String>()
        // 既に許可している（GPS）
        if (ContextCompat.checkSelfPermission(this,
                Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            XLog.d(TAG, "GPS許可(Already)")
            allowedGps.onNext(true)
        } else {
            // 拒否していた場合
            permissions.add(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        // 追加のパーミッション
        checkAdditionalPermission(permissions)
        // パーミッション許可リクエスト
        XLog.d(TAG, "permissions: [${permissions.size}]")
        if (permissions.size != 0) {
            ActivityCompat.requestPermissions(this,
                permissions.toTypedArray(), REQUEST_PERMISSION
            )
        }
    }

    // パーミッションリクエスト結果の受け取り
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_PERMISSION) {
            for ((idx, permission) in permissions.withIndex()) {
                if (permission == Manifest.permission.ACCESS_FINE_LOCATION) {
                    // GPS使用が許可された
                    if (grantResults[idx] == PackageManager.PERMISSION_GRANTED) {
                        XLog.d(TAG, "GPS許可(User resulted)")
                        allowedGps.onNext(true)
                    } else {
                        XLog.d(TAG, "GPS利用拒否(User resulted)")
                        allowedGps.onNext(false)
                    }
                }
            }
        }
        onRequestPermissionsResultEx(requestCode, permissions, grantResults)
    }

    // 追加のパーミッションがあればオーバーライド
    open fun checkAdditionalPermission(permissions: ArrayList<String>) {}

    // パーミッションリクエスト結果受け取りの拡張処理（必要ならオーバライド）
    open fun onRequestPermissionsResultEx(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {}

    // 初期セットアップ（必要ならオーバライド）
    open fun setup(savedInstanceState: Bundle?) {
        XLog.d(TAG, "初期セットアップ")
    }

    // 位置情報の取得開始
    protected fun startLocationUpdates() {
        if (nowLocationScanning) return
        nowLocationScanning = true
        XLog.d(TAG, "LOC:Start!!")
        if (ActivityCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) != PackageManager.PERMISSION_GRANTED && ActivityCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_COARSE_LOCATION
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            XLog.d(TAG, "LOC: Permission ERROR!!")
            return
        }
        fusedLocationClient.requestLocationUpdates(locationRequest, locationCallback, Looper.getMainLooper())
    }

    // 位置情報の取得停止
    @Suppress("unused")
    protected fun stopLocationUpdates() {
        if (nowLocationScanning) {
            XLog.d(TAG, "LOC:Stop!!")
            fusedLocationClient.removeLocationUpdates(locationCallback)
            nowLocationScanning = false
        }
    }

    // ■■■■■■■■■■ GPS位置情報関連 ■■■■■■■■■■

    fun setupLocationClient() {
        XLog.d(TAG,"位置情報関連のセットアップ")
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        val locationInterval: Long = 60 * 60  * 1000    // 60分
        val locationFastestInterval: Long = 1000        // 1秒
        val locationMaxWaitTime: Long = 1000 * 15       // 15秒
        locationRequest = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, locationInterval)
            .setWaitForAccurateLocation(false)
            .setMinUpdateIntervalMillis(locationFastestInterval)
            .setMaxUpdateDelayMillis(locationMaxWaitTime)
            .build()
        locationCallback = object : LocationCallback() {
            override fun onLocationResult(p0: LocationResult) {
                // 位置情報取得
                p0.lastLocation?.let {
                    // リザルト処理はサブクラスで実装
                    onLocation(it)
                }
            }
        }
    }

    // 位置情報の取得（必要ならオーバライド）
    open fun onLocation(location: Location) {
        XLog.d(TAG, "現在位置取得: ${location.latitude} : ${location.longitude}")
    }

}