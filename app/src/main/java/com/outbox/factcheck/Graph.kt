package com.outbox.factcheck

import android.content.Context
import android.graphics.Bitmap
import com.outbox.factcheck.data.Repository
import com.outbox.factcheck.data.Settings
import com.outbox.factcheck.storage.SafStorage
import kotlinx.coroutines.flow.MutableStateFlow

/** Live state of a running scan, for the dashboard. In-process only. */
data class ScanState(
    val running: Boolean = false,
    val phase: String = "",
    val currentName: String = "",
    val currentPass: String = "",
    val fileFraction: Float = 0f,
    val index: Int = 0,
    val total: Int = 0,
    val flagged: Int = 0,
    val cleared: Int = 0,
    val errors: Int = 0,
    val preview: Bitmap? = null,
    val startedAt: Long = 0,
    val lastFinishedAt: Long = 0,
    val lastSummary: String = ""
)

object Graph {
    lateinit var settings: Settings; private set
    lateinit var repo: Repository; private set
    lateinit var storage: SafStorage; private set
    val scan = MutableStateFlow(ScanState())

    fun init(context: Context) {
        val app = context.applicationContext
        settings = Settings(app)
        repo = Repository(app)
        storage = SafStorage(app)
    }
}
