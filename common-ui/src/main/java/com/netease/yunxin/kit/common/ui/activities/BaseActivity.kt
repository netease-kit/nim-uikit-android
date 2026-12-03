/*
 * Copyright (c) 2022 NetEase, Inc. All rights reserved.
 * Use of this source code is governed by a MIT license that can be
 * found in the LICENSE file.
 */

package com.netease.yunxin.kit.common.ui.activities

import android.view.WindowManager
import androidx.annotation.ColorRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.netease.yunxin.kit.common.ui.dialog.LoadingDialog

open class BaseActivity : AppCompatActivity() {

    private var alertDialog: LoadingDialog? = null

    open fun changeStatusBarColor(@ColorRes colorResId: Int) {
        val window = window
        window.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS)
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        window.statusBarColor = ContextCompat.getColor(this, colorResId)
    }

    /**
     * 同时设置状态栏与导航栏颜色（含导航栏分割线、图标明暗、关闭系统对比度保护）。
     *
     * 页面背景色与主题默认不一致时在 onCreate 中调用；lightIcons=false 用于深色背景（图标转白）。
     */
    @JvmOverloads
    open fun changeSystemBarColor(@ColorRes colorResId: Int, lightIcons: Boolean = true) {
        val color = ContextCompat.getColor(this, colorResId)
        val window = window
        window.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS)
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        window.statusBarColor = color
        window.navigationBarColor = color
        val controller = androidx.core.view.WindowCompat.getInsetsController(
            window,
            window.decorView
        )
        controller.isAppearanceLightStatusBars = lightIcons
        controller.isAppearanceLightNavigationBars = lightIcons
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            // 三键导航栏的分割线与页面同色，避免出现一条异色线
            window.navigationBarDividerColor = color
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            // 关闭系统对比度保护（默认会叠一层半透明遮罩，导致导航栏底色与页面不一致）
            window.isNavigationBarContrastEnforced = false
        }
    }

    /**
     * 只设置底部导航栏颜色（状态栏保持页面原样）。
     *
     * 适用于"导航栏需要跟随底部 tab / 底部输入栏配色"的页面。
     */
    @JvmOverloads
    open fun changeNavigationBarColor(@ColorRes colorResId: Int, lightIcons: Boolean = true) {
        val color = ContextCompat.getColor(this, colorResId)
        val window = window
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        window.navigationBarColor = color
        val controller = androidx.core.view.WindowCompat.getInsetsController(
            window,
            window.decorView
        )
        // 部分 Android 12 机型（MIUI/ColorOS 等）只设置导航栏外观时会重置状态栏外观，
        // 导致状态栏图标变白、与浅色状态栏撞色；这里一并显式设置状态栏图标明暗
        controller.isAppearanceLightStatusBars = lightIcons
        controller.isAppearanceLightNavigationBars = lightIcons
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            window.navigationBarDividerColor = color
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
    }

    open fun showLoading() {
        if (alertDialog == null) {
            alertDialog = LoadingDialog(this)
        }
        alertDialog?.show()
    }

    open fun dismissLoading() {
        if (null != alertDialog && alertDialog!!.isShowing) {
            alertDialog!!.dismiss()
        }
    }
}
