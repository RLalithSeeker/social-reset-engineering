package com.socialreset.app.network

import java.util.concurrent.TimeUnit
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient

/** A relay on a free host sleeps when nobody needs it, and answers the first call only once it is awake again. */
internal object RelayHttp {
    private const val WAKING_SECONDS = 75L

    /** A phone without a connection still notices that at once: only waiting for the answer takes longer. */
    val client: OkHttpClient by lazy {
        OkHttpClient.Builder().readTimeout(WAKING_SECONDS, TimeUnit.SECONDS)
            // The usual five minutes would turn the radio on once more, long after the app was left.
            .connectionPool(ConnectionPool(2, 15, TimeUnit.SECONDS)).build()
    }
}
