package com.zaroslikov.fermacompose2.data.worker

import android.content.Context
import androidx.work.WorkerParameters
import org.junit.Test

class FeedWorkerTest {
    @Test fun workManagerCanConstructFeedWorker() {
        FeedWorker::class.java.getConstructor(Context::class.java, WorkerParameters::class.java)
    }
}
