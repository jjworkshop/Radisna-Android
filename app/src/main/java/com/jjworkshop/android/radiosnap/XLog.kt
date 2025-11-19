package com.jjworkshop.android.radiosnap

import android.os.Debug
import android.util.Log

/**
 * Created by hiro on 2025/02/20.
 */

@Suppress("unused")
object XLog {

    private const val TAG = "XLog"

    @JvmStatic
    fun d(msg: String) {
        if (BuildConfig.DEBUG) {
            Log.d(TAG, msg)
        }
    }

    @JvmStatic
    fun d(tag: String, msg: String) {
        if (BuildConfig.DEBUG) {
            Log.d(tag, msg)
        }
    }

    @JvmStatic
    fun e(msg: String) {
        if (BuildConfig.DEBUG) {
            Log.e(TAG, msg)
        }
    }

    @JvmStatic
    fun e(tag: String, msg: String) {
        if (BuildConfig.DEBUG) {
            Log.e(tag, msg)
        }
    }

    @JvmStatic
    fun i(msg: String) {
        if (BuildConfig.DEBUG) {
            Log.i(TAG, msg)
        }
    }

    @JvmStatic
    fun i(tag: String, msg: String) {
        if (BuildConfig.DEBUG) {
            Log.i(tag, msg)
        }
    }

    @JvmStatic
    fun v(msg: String) {
        if (BuildConfig.DEBUG) {
            Log.v(TAG, msg)
        }
    }

    @JvmStatic
    fun v(tag: String, msg: String) {
        if (BuildConfig.DEBUG) {
            Log.v(tag, msg)
        }
    }

    @JvmStatic
    fun w(msg: String) {
        if (BuildConfig.DEBUG) {
            Log.w(TAG, msg)
        }
    }

    @JvmStatic
    fun w(tag: String, msg: String) {
        if (BuildConfig.DEBUG) {
            Log.w(tag, msg)
        }
    }

    @JvmStatic
    @JvmOverloads
    fun heap(tag: String = TAG) {
        if (BuildConfig.DEBUG) {
            val msg = "heap : Free=" + (Debug.getNativeHeapFreeSize() / 1024).toString() + "kb" +
                    ", Allocated=" + (Debug.getNativeHeapAllocatedSize() / 1024).toString() + "kb" +
                    ", Size=" + (Debug.getNativeHeapSize() / 1024).toString() + "kb"
            Log.v(tag, msg)
        }
    }
}
