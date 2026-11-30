package com.nothingbutnet.live.di

import android.content.Context
import androidx.room.Room
import com.nothingbutnet.live.BuildConfig
import com.nothingbutnet.live.data.SessionRepository
import com.nothingbutnet.live.data.auth.AuthRepository
import com.nothingbutnet.live.data.auth.KeystoreTokenStore
import com.nothingbutnet.live.data.local.AppDatabase
import com.nothingbutnet.live.data.local.SessionDao
import com.nothingbutnet.live.data.remote.Api
import com.nothingbutnet.live.data.remote.apiGson
import dagger.Lazy
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun appScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, "nbn.db").build()

    @Provides
    fun sessionDao(db: AppDatabase): SessionDao = db.sessions()

    // The render.com server sleeps when idle and takes about 45 s to wake, hence the read timeout.
    @Provides
    @Singleton
    fun http(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(75, TimeUnit.SECONDS)
        .build()

    // The HTTP client is only built when something is actually sent, so it costs nothing at startup.
    @Provides
    @Singleton
    fun api(http: Lazy<OkHttpClient>): Api = Retrofit.Builder()
        .baseUrl(BuildConfig.API_URL)
        .callFactory { http.get().newCall(it) }
        .addConverterFactory(GsonConverterFactory.create(apiGson))
        .build()
        .create(Api::class.java)

    @Provides
    @Singleton
    fun auth(api: Api, store: KeystoreTokenStore, scope: CoroutineScope): AuthRepository =
        AuthRepository(api, store, Dispatchers.IO, scope)

    @Provides
    @Singleton
    fun sessionRepository(dao: SessionDao, api: Api, auth: AuthRepository): SessionRepository =
        SessionRepository(dao, api, auth, Dispatchers.IO)
}
