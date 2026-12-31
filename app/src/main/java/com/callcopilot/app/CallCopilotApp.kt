package com.callcopilot.app

import android.app.Application
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader

class CallCopilotApp : Application() {
    override fun onCreate() {
        super.onCreate()
        PDFBoxResourceLoader.init(this)
    }
}
