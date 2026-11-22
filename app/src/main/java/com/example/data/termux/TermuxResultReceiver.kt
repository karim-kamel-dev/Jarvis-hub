package com.example.data.termux

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

data class TermuxCommandResult(
    val executionId: String,
    val stdout: String,
    val stderr: String,
    val exitCode: Int,
    val errorCode: Int,
    val errorMessage: String,
    val receivedAtMs: Long = System.currentTimeMillis()
)

object TermuxResultBus {
    private val _results = MutableSharedFlow<TermuxCommandResult>(extraBufferCapacity = 32)
    val results: SharedFlow<TermuxCommandResult> = _results.asSharedFlow()

    fun emit(result: TermuxCommandResult) {
        _results.tryEmit(result)
    }
}

class TermuxResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent == null) return
        val executionId = intent.getStringExtra(EXTRA_EXECUTION_ID) ?: "unknown"
        val resultBundle = intent.getBundleExtra(TERMUX_RESULT_BUNDLE)
        val stdout = resultBundle?.getString("stdout") ?: ""
        val stderr = resultBundle?.getString("stderr") ?: ""
        val exitCode = resultBundle?.getInt("exitCode", -1) ?: -1
        val errCode = resultBundle?.getInt("err", 0) ?: 0
        val errMsg = resultBundle?.getString("errmsg") ?: ""

        TermuxResultBus.emit(
            TermuxCommandResult(
                executionId = executionId,
                stdout = stdout,
                stderr = stderr,
                exitCode = exitCode,
                errorCode = errCode,
                errorMessage = errMsg
            )
        )
    }

    companion object {
        const val ACTION_TERMUX_RESULT = "com.example.ACTION_TERMUX_COMMAND_RESULT"
        const val EXTRA_EXECUTION_ID = "jarvis_execution_id"
        const val TERMUX_RESULT_BUNDLE = "result"
    }
}
