package com.blackblast.agent

import android.app.Application
import com.blackblast.agent.data.DatabaseProvider
import com.blackblast.agent.engine.EngineSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AgentApplication : Application() {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        EngineSession.reportSink = { report ->
            DatabaseProvider.get(this@AgentApplication).sessionReportDao().insert(report)
        }
        appScope.launch {
            DatabaseProvider.get(this@AgentApplication).let { db ->
                com.blackblast.agent.data.ProfileRepository(db).ensureDefault()
            }
        }
    }
}
