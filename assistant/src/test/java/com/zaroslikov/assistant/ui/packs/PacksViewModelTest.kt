package com.zaroslikov.assistant.ui.packs

import com.zaroslikov.assistant.R
import com.zaroslikov.assistant.data.packs.InstalledPack
import com.zaroslikov.assistant.data.packs.PackError
import com.zaroslikov.assistant.data.packs.PackException
import com.zaroslikov.assistant.data.packs.PackManager
import com.zaroslikov.assistant.data.packs.PackSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PacksViewModelTest {
    private val first = InstalledPack("test", "VAD", 1, 23, null, true)
    private val second = first.copy(version = 2, previousVersion = 1)
    private val source = PackSource.Download("https://example.org/test")
    private val manager = FakeManager()

    @Before fun setUp() = Dispatchers.setMain(StandardTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun builtInPacksNeverOfferManagementActions() {
        val builtIn = listOf(
            first.copy(packId = "silero-vad"),
            first.copy(packId = "ru-asr", kind = "ASR", busy = true),
            first.copy(packId = "ru-tts", kind = "TTS", healthy = false),
            second.copy(packId = "ru-tts-irina", kind = "TTS")
        )
        val demo = first.copy(packId = "demo-vad")
        assertEquals(listOf(demo), PacksState(installed = builtIn + demo).additionalPacks)
    }

    @Test fun onlyDemosOfferManualInstallationFromAssets() {
        val demo = "demo-vad-1.fmpack"
        val state = PacksState(
            bundled = listOf("silero-vad-1.fmpack", "ru-asr-1.fmpack", "ru-tts-1.fmpack", "ru-tts-irina-1.fmpack", demo)
        )
        assertEquals(listOf(demo), state.demos)
    }

    @Test fun refreshIsLocalAndMutationsReloadTheInstalledState() = runTest {
        val vm = PacksViewModel(manager)
        vm.onIntent(PacksIntent.Refresh)
        assertEquals(listOf("test"), vm.idle().bundled)
        assertTrue(manager.requests.isEmpty())
        vm.onIntent(PacksIntent.Install(source))
        assertEquals(listOf(second), vm.idle().installed)
        vm.onIntent(PacksIntent.Rollback(first.packId))
        assertEquals(listOf(first), vm.idle().installed)
        vm.onIntent(PacksIntent.Remove(first.packId))
        assertTrue(vm.idle().installed.isEmpty())
        assertEquals(listOf(source), manager.requests)
    }

    @Test fun cancelBeforeDispatchDoesNotStartDownload() = runTest {
        val vm = PacksViewModel(manager)
        vm.onIntent(PacksIntent.Install(source))
        vm.onIntent(PacksIntent.Cancel)
        assertEquals(R.string.assistant_pack_cancelled, vm.idle().message)
        assertTrue(manager.requests.isEmpty())
    }

    @Test fun cancellationBlocksDuplicatesAndReloadsEvenIfActivationJustFinished() = runTest {
        val vm = PacksViewModel(manager)
        val started = CompletableDeferred<Unit>()
        manager.onInstall = {
            manager.items = listOf(second)
            started.complete(Unit)
            awaitCancellation()
        }
        vm.onIntent(PacksIntent.Install(source))
        started.await()
        assertTrue(vm.state.value.canCancel)
        vm.onIntent(PacksIntent.Install(source))
        vm.onIntent(PacksIntent.Remove(first.packId))
        vm.onIntent(PacksIntent.Cancel)
        val state = vm.idle()
        assertEquals(listOf(source), manager.requests)
        assertEquals(R.string.assistant_pack_cancelled, state.message)
        assertEquals(listOf(second), state.installed)
    }

    @Test fun rejectedSignaturePreservesCurrentVersionAndAllowsRetry() = runTest {
        val vm = PacksViewModel(manager)
        manager.onInstall = { throw PackException(PackError.UNTRUSTED) }
        vm.onIntent(PacksIntent.Install(source))
        val state = vm.idle()
        assertEquals(R.string.assistant_pack_untrusted, state.message)
        assertEquals(listOf(first), state.installed)
        manager.onInstall = { second }
        vm.onIntent(PacksIntent.Install(PackSource.Bundled("test")))
        assertEquals(listOf(second), vm.idle().installed)
    }

    private suspend fun PacksViewModel.idle() = state.first { !it.busy }

    private inner class FakeManager : PackManager {
        var items = listOf(first)
        val requests = mutableListOf<PackSource>()
        var onInstall: suspend () -> InstalledPack = { second }
        override suspend fun list() = items
        override fun bundled() = listOf("test")
        override suspend fun install(source: PackSource): InstalledPack {
            requests += source
            return onInstall().also { items = listOf(it) }
        }
        override suspend fun remove(packId: String) {
            items = items.filterNot { it.packId == packId }
        }
        override suspend fun rollback(packId: String): InstalledPack {
            require(packId == first.packId)
            return first.also { items = listOf(it) }
        }
    }
}
