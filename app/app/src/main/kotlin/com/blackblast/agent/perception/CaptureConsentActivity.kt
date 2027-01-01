package com.blackblast.agent.perception

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Bundle

/**
 * Transparent consent flow: asks the user for screen capture permission and
 * starts [ScreenReaderService] with the granted projection data.
 */
class CaptureConsentActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        try {
            startActivityForResult(manager.createScreenCaptureIntent(), REQUEST_CODE)
        } catch (e: Exception) {
            EngineSessionBridge.log("درخواست دید بازی ممکن نشد: ${e.message}")
            finish()
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_CODE) {
            if (resultCode == RESULT_OK && data != null) {
                ScreenReaderService.start(applicationContext, data)
                EngineSessionBridge.log("اجازهٔ دید بازی داده شد.")
            } else {
                EngineSessionBridge.log("اجازهٔ دید بازی داده نشد.")
            }
        }
        finish()
    }

    private object EngineSessionBridge {
        fun log(message: String) {
            com.blackblast.agent.engine.EngineSession.submitEvent(message)
        }
    }

    companion object {
        private const val REQUEST_CODE = 4401
    }
}
