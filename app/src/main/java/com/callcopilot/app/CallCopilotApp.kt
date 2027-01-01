package com.callcopilot.app

import android.app.Application
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader

class CallCopilotApp : Application() {
    lateinit var copilotEngine: CopilotEngine
        private set

    override fun onCreate() {
        super.onCreate()
        PDFBoxResourceLoader.init(this)
        copilotEngine = CopilotEngine(this)
    }
}
