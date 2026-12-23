package com.zaroslikov.assistant.data.packs

import android.content.ContentResolver
import android.content.Context
import android.content.res.AssetFileDescriptor
import android.os.CancellationSignal
import androidx.core.content.pm.PackageInfoCompat
import com.zaroslikov.assistant.BuildConfig
import com.zaroslikov.assistant.core.PackAccess
import com.zaroslikov.assistant.core.PackFiles
import com.zaroslikov.assistant.core.PackKind
import com.zaroslikov.assistant.speech.VoiceProfile
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import java.security.KeyFactory
import java.security.spec.X509EncodedKeySpec
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

@Module
@InstallIn(SingletonComponent::class)
internal object PackModule {
    @Provides @Singleton
    fun manager(@ApplicationContext context: Context): AndroidPackManager =
        AndroidPackManager(context, context.noBackupFilesDir.resolve("assistant-packs"))

    @Provides fun management(manager: AndroidPackManager): PackManager = manager
    @Provides @Singleton fun access(manager: AndroidPackManager): PackAccess = BundledVoiceAccess(manager)
}

internal class AndroidPackManager(private val context: Context, root: File) : PackManager, PackAccess {
    private val store by lazy {
        val keys = if (BuildConfig.DEBUG) {
            val factory = KeyFactory.getInstance("RSA")
            val bundledKeys = context.assets.list("assistant-keys").orEmpty()
            (voiceKeys.keys + DEMO_KEY).filter { "$it.der" in bundledKeys }.associateWith { keyId ->
                val encoded = context.assets.open("assistant-keys/$keyId.der").use { it.readBytes() }
                factory.generatePublic(X509EncodedKeySpec(encoded))
            }
        } else emptyMap()
        @Suppress("DEPRECATION")
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        PackStore(root, PackContainer(keys), PackageInfoCompat.getLongVersionCode(info), AndroidPackRuntime(context))
    }

    override fun bundled(): List<String> = context.assets.list("assistant-packs").orEmpty()
        .filter { it.endsWith(".fmpack") }.sorted()

    internal suspend fun <T> withBundledVoice(packId: String, kind: PackKind, use: suspend (PackFiles) -> T): T =
        withContext(Dispatchers.IO) {
            store.withBundledPack(packId, kind, open = {
                val name = "$packId-1.fmpack"
                if (name !in bundled()) throw PackException(PackError.NOT_FOUND)
                context.assets.open("assistant-packs/$name")
            }, checkpoint = { coroutineContext.ensureActive() }, use = use)
        }

    override suspend fun install(source: PackSource) = withContext(Dispatchers.IO) {
        val checkpoint = { coroutineContext.ensureActive() }
        when (source) {
            is PackSource.Bundled -> {
                if (source.name !in bundled()) throw PackException(PackError.NOT_FOUND)
                context.assets.open("assistant-packs/" + source.name).use { store.install(it, checkpoint = checkpoint) }
            }
            is PackSource.Local -> {
                if (source.uri.scheme != ContentResolver.SCHEME_CONTENT) throw PackException(PackError.INVALID)
                installDocument { context.contentResolver.openAssetFileDescriptor(source.uri, "r", it) }
            }
            is PackSource.Download -> PackDownload().read(source.url) { stream, size ->
                store.install(stream, size, checkpoint)
            }
        }
    }

    internal suspend fun installDocument(open: (CancellationSignal) -> AssetFileDescriptor?): InstalledPack {
        val owner = currentCoroutineContext()
        val signal = CancellationSignal()
        return abortOnCancel(signal::cancel) {
            val descriptor = open(signal) ?: throw PackException(PackError.IO)
            descriptor.use { asset ->
                asset.createInputStream().use { input ->
                    // После открытия CancellationSignal уже не прерывает чтение из канала провайдера.
                    abortOnCancel(input::close) {
                        store.install(input, asset.length.takeIf { it >= 0 }) { owner.ensureActive() }
                    }
                }
            }
        }
    }

    override suspend fun list() = withContext(Dispatchers.IO) {
        store.list { coroutineContext.ensureActive() }
    }

    override suspend fun remove(packId: String) = withContext(Dispatchers.IO) {
        store.remove(packId)
    }

    override suspend fun rollback(packId: String) = withContext(Dispatchers.IO) {
        store.rollback(packId) { coroutineContext.ensureActive() }
    }

    override suspend fun status(packId: String, kind: PackKind) = withContext(Dispatchers.IO) {
        store.status(packId, kind) { coroutineContext.ensureActive() }
    }

    override suspend fun <T> withPack(packId: String, kind: PackKind, use: suspend (PackFiles) -> T): T =
        withContext(Dispatchers.IO) {
            store.withPack(packId, kind, { coroutineContext.ensureActive() }, use)
        }
}

private const val DEMO_KEY = "stage8-demo"
private val voiceKeys = mapOf(
    "stage10-voice" to setOf(VoiceProfile.ASR_ID, VoiceProfile.VAD_ID),
    "stage11-tts" to setOf(VoiceProfile.TTS_ID),
    "stage11-irina" to setOf(VoiceProfile.FEMALE_TTS_ID)
)

/** Права издателя ограничены его профилем, даже если подпись заголовка верна. */
internal class AndroidPackRuntime(private val context: Context) : PackRuntime {
    override fun testOnly(manifest: PackManifest) = manifest.keyId !in voiceKeys

    override fun compatible(manifest: PackManifest) = manifest.run {
        if (!BuildConfig.DEBUG || schema != 1 || template != "none" || licenseFiles != listOf("license.txt")) {
            return@run false
        }
        when (keyId) {
            DEMO_KEY -> kind == "VAD" && packId == "demo-vad" && format == "demo-v1" &&
                runtime == DEMO_KEY && files.map { it.path } == listOf("model.bin", "license.txt") &&
                files.first().bytes <= 64
            in voiceKeys -> packId in voiceKeys.getValue(keyId) &&
                VoiceProfile.compatible(
                    packId, PackKind.valueOf(kind), format, runtime, files.associate { it.path to it.sha256 }
                )
            else -> false
        }
    }

    override fun smoke(manifest: PackManifest, files: File): Boolean = when (manifest.keyId) {
        DEMO_KEY -> files.resolve("model.bin").readText() == "FERMA-DEMO-VAD-" + manifest.version + "\n"
        in voiceKeys -> VoiceProfile.smoke(manifest.packId, PackKind.valueOf(manifest.kind), files, context.assets)
        else -> false
    }
}
