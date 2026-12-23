package com.zaroslikov.fermacompose2


import android.app.Application
import android.util.Log
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.yandex.mobile.ads.common.YandexAds
import dagger.hilt.android.HiltAndroidApp
import io.appmetrica.analytics.AppMetrica
import io.appmetrica.analytics.AppMetricaConfig
import ru.rustore.sdk.appupdate.manager.factory.RuStoreAppUpdateManagerFactory
import ru.rustore.sdk.appupdate.model.UpdateAvailability
import javax.inject.Inject
import com.zaroslikov.domain.repository.FeedRepository
import com.zaroslikov.fermacompose2.data.worker.FeedWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.launchIn

@HiltAndroidApp
class InventoryApplication : Application(), Configuration.Provider {
    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject lateinit var feed: FeedRepository
    private val background = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        feed.upcoming()
            .onStart { feed.refresh() }
            .onEach { FeedWorker.enqueue(this, it) }
            .retryWhen { error, attempt ->
                Log.e("FeedWorker", "Не удалось запланировать выдачу", error)
                delay(5_000L * (attempt + 1).coerceAtMost(12))
                true
            }
            .launchIn(background)
        val config =
            AppMetricaConfig.newConfigBuilder("7bc20e66-fc56-4002-ac33-4cc15dd28213").build()
        AppMetrica.activate(this, config)
        YandexAds.initialize(this) {}
//        container = AppDataContainer(this)
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()
}

