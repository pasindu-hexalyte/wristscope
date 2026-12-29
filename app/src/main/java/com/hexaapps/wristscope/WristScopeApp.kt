package com.hexaapps.wristscope

import android.app.Application

class WristScopeApp : Application() {
    /** Replaceable so UI tests can supply their own sensor sources. */
    lateinit var container: AppContainer

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
