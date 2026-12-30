package com.gameocr.app.di

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import com.gameocr.app.BuildConfig
import com.gameocr.app.billing.TOKEN_USAGE_DATABASE_NAME
import com.gameocr.app.billing.TokenUsageDao
import com.gameocr.app.billing.TokenUsageDatabase
import com.gameocr.app.data.AndroidKeystoreSettingsSecretCipher
import com.gameocr.app.data.SettingsSecretCipher
import com.gameocr.app.glossary.TranslationGlossaryDao
import com.gameocr.app.glossary.TranslationGlossaryDatabase
import com.gameocr.app.gallery.GalleryTranslationDao
import com.gameocr.app.gallery.GALLERY_TRANSLATION_MIGRATION_1_2
import com.gameocr.app.gallery.GalleryTranslationDatabase
import com.gameocr.app.ocr.OcrEngine
import com.gameocr.app.ocr.RoutingOcrEngine
import com.gameocr.app.network.NetworkPerformanceEventListener
import com.gameocr.app.network.DebugHttpWireLoggingInterceptor
import com.gameocr.app.util.RuntimePerformanceDiagnostics
import com.gameocr.app.translate.RoutingTranslator
import com.gameocr.app.translate.TranslationCache
import com.gameocr.app.translate.TranslationMemoryDao
import com.gameocr.app.translate.TranslationMemoryDatabase
import com.gameocr.app.translate.Translator
import com.gameocr.app.translate.GoogleMlKitTranslationClientFactory
import com.gameocr.app.translate.GoogleMlKitDownloadedLanguageProvider
import com.gameocr.app.translate.MlKitDownloadedLanguageProvider
import com.gameocr.app.translate.MlKitLanguageModelDeleter
import com.gameocr.app.translate.MlKitTranslationClientFactory
import com.gameocr.app.tts.RoutingTtsEngine
import com.gameocr.app.tts.TtsEngine
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Singleton
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideJson(): Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
        // 当 JSON 字段是 null 但 data class 字段是非 null 类型时，回退到字段默认值而不抛错。
        // 防御外部 API（如 deeplx 返回 alternatives:null）的"宽松"响应破坏解析。
        coerceInputValues = true
    }

    @Provides
    @Singleton
    fun provideOkHttp(
        privateCleartextInterceptor: PrivateCleartextInterceptor,
        performanceDiagnostics: RuntimePerformanceDiagnostics,
    ): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .eventListenerFactory(
            NetworkPerformanceEventListener.Factory(performanceDiagnostics)
        )
        // 明文 HTTP 仅允许私有/回环地址 + 用户显式白名单 host。详见拦截器注释。
        .addInterceptor(privateCleartextInterceptor)
        .apply {
            if (BuildConfig.DEV_BUILD) {
                // Complete request/response logs for Debug builds only. The interceptor preserves
                // streaming delivery and redacts credentials before writing to Logcat.
                addInterceptor(DebugHttpWireLoggingInterceptor())
            }
        }
        .build()

    @Provides
    @Singleton
    fun provideTranslationCache(): TranslationCache = TranslationCache(capacity = 256)

    @Provides
    @Singleton
    fun provideTranslationGlossaryDatabase(
        @ApplicationContext context: Context,
    ): TranslationGlossaryDatabase = Room.databaseBuilder(
        context,
        TranslationGlossaryDatabase::class.java,
        "translation-glossary.db",
    ).build()

    @Provides
    fun provideTranslationGlossaryDao(
        database: TranslationGlossaryDatabase,
    ): TranslationGlossaryDao = database.glossaryDao()

    @Provides
    @Singleton
    fun provideTranslationMemoryDatabase(
        @ApplicationContext context: Context,
    ): TranslationMemoryDatabase = Room.databaseBuilder(
        context,
        TranslationMemoryDatabase::class.java,
        "translation-memory.db",
    ).build()

    @Provides
    fun provideTranslationMemoryDao(
        database: TranslationMemoryDatabase,
    ): TranslationMemoryDao = database.translationMemoryDao()

    @Provides
    @Singleton
    fun provideGalleryTranslationDatabase(
        @ApplicationContext context: Context,
    ): GalleryTranslationDatabase = Room.databaseBuilder(
        context,
        GalleryTranslationDatabase::class.java,
        "gallery-translation.db",
    ).addMigrations(GALLERY_TRANSLATION_MIGRATION_1_2).build()

    @Provides
    fun provideGalleryTranslationDao(
        database: GalleryTranslationDatabase,
    ): GalleryTranslationDao = database.galleryTranslationDao()

    /**
     * TRUNCATE journal keeps the whole database in one file, so Android backup (which lists the
     * file in backup_rules / data_extraction_rules) never captures a half-written WAL.
     */
    @Provides
    @Singleton
    fun provideTokenUsageDatabase(
        @ApplicationContext context: Context,
    ): TokenUsageDatabase = Room.databaseBuilder(
        context,
        TokenUsageDatabase::class.java,
        TOKEN_USAGE_DATABASE_NAME,
    ).setJournalMode(RoomDatabase.JournalMode.TRUNCATE).build()

    @Provides
    fun provideTokenUsageDao(
        database: TokenUsageDatabase,
    ): TokenUsageDao = database.tokenUsageDao()
}

@Module
@InstallIn(SingletonComponent::class)
abstract class EngineBindings {

    @Binds
    @Singleton
    abstract fun bindOcrEngine(impl: RoutingOcrEngine): OcrEngine

    @Binds
    @Singleton
    abstract fun bindTranslator(impl: RoutingTranslator): Translator

    @Binds
    abstract fun bindMlKitTranslationClientFactory(
        impl: GoogleMlKitTranslationClientFactory
    ): MlKitTranslationClientFactory

    @Binds
    abstract fun bindMlKitDownloadedLanguageProvider(
        impl: GoogleMlKitDownloadedLanguageProvider
    ): MlKitDownloadedLanguageProvider

    @Binds
    abstract fun bindMlKitLanguageModelDeleter(
        impl: GoogleMlKitDownloadedLanguageProvider
    ): MlKitLanguageModelDeleter

    @Binds
    @Singleton
    abstract fun bindTtsEngine(impl: RoutingTtsEngine): TtsEngine

    @Binds
    @Singleton
    abstract fun bindSettingsSecretCipher(
        impl: AndroidKeystoreSettingsSecretCipher
    ): SettingsSecretCipher
}
