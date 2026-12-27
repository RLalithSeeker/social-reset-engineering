package com.socialreset.app.ui

import com.socialreset.app.core.logging.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.rules.TestWatcher
import org.junit.runner.Description

/** viewModelScope runs on Main; [kotlinx.coroutines.test.runTest] then shares this scheduler. */
@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherRule(private val dispatcher: TestDispatcher = StandardTestDispatcher()) : TestWatcher() {
    private val sink = Log.sink

    override fun starting(description: Description) {
        Dispatchers.setMain(dispatcher)
        Log.sink = { _, _, _ -> }
    }

    override fun finished(description: Description) {
        Dispatchers.resetMain()
        Log.sink = sink
    }
}
