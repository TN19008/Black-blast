package com.blackblast.agent

import android.app.Application
import com.blackblast.agent.data.DatabaseProvider
import com.blackblast.agent.engine.EngineSession
import com.blackblast.agent.log.AppLogger
import com.blackblast.agent.log.LogCategory
import com.blackblast.agent.log.LogLevel
import android.provider.Settings as SysSettings
import android.content.pm.PackageManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AgentApplication : Application() {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        AppLogger.init(this, BuildConfig.VERSION_NAME)
        EngineSession.reportSink = { report ->
            DatabaseProvider.get(this@AgentApplication).sessionReportDao().insert(report)
        }
        AppLogger.log(LogLevel.INFO, LogCategory.STARTUP, "AgentApplication", "onCreate", "SUCCESS",
            "برنامه راه‌اندازی شد — شناسه اجرا: ${AppLogger.sessionId}")
        AppLogger.log(LogLevel.INFO, LogCategory.PERMISSIONS, "AgentApplication", "checkAtStartup", "CHECKED",
            "مجوز نمایش روی سایر برنامه‌ها: " +
                if (SysSettings.canDrawOverlays(this)) "فعال" else "غیرفعال")
        appScope.launch {
            DatabaseProvider.get(this@AgentApplication).let { db ->
                com.blackblast.agent.data.ProfileRepository(db).ensureDefault()
            }
        }
    }
}
