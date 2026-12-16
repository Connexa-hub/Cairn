package com.cairn.app.di

import android.content.Context
import com.cairn.app.data.local.dao.CallLogDao
import com.cairn.app.data.local.dao.ContactDao
import com.cairn.app.data.local.db.CairnDatabase
import com.cairn.app.data.security.DbKeyManager
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideCairnDatabase(@ApplicationContext context: Context, keyManager: DbKeyManager): CairnDatabase =
        CairnDatabase.getInstance(context, keyManager)

    @Provides
    fun provideContactDao(db: CairnDatabase): ContactDao = db.contactDao()

    @Provides
    fun provideCallLogDao(db: CairnDatabase): CallLogDao = db.callLogDao()

    @Provides
    @Singleton
    fun provideOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)   // backups can be large; service may cold-start
        .writeTimeout(90, TimeUnit.SECONDS)
        // Deliberately no logging/analytics interceptors.
        .build()

    @Provides
    @Singleton
    fun provideJson(): Json = Json { ignoreUnknownKeys = true }
}
