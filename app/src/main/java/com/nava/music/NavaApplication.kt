package com.nava.music

import android.app.Application
import com.nava.music.di.AppContainer

class NavaApplication : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
