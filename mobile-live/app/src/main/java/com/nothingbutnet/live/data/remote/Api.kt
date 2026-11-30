package com.nothingbutnet.live.data.remote

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.JsonDeserializer
import com.google.gson.annotations.SerializedName
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path

/** [client] asks for a token that lasts 30 days instead of the web's hour, so syncing keeps working. */
data class LoginRequest(val username: String, val password: String, val client: String = "mobile")
data class RegisterRequest(val username: String, val email: String, val password: String)
data class AuthResponse(val token: String?, val error: String?, val message: String?)

/** The server sends ids as plain strings. Some older data has Mongo's {"$oid": "..."} form. */
data class RemoteId(val value: String)
data class RemoteDate(val value: String)

/** POST /api/session. userId has to be the bare id: the API's validation rejects an object. */
data class SessionRequest(
    val userId: String,
    val makes: Int,
    val misses: Int,
    @SerializedName("longest_streak") val longestStreak: Int,
    @SerializedName("average_angle") val averageAngle: Double,
    @SerializedName("average_make_angle") val averageMakeAngle: Double,
    @SerializedName("average_miss_angle") val averageMissAngle: Double,
    @SerializedName("fg_percentage") val fgPercentage: Double,
    @SerializedName("shot_angles") val shotAngles: List<Double>,
    @SerializedName("shots_results") val shotsResults: List<Int>,
    @SerializedName("total_shots") val totalShots: Int,
)

data class RemoteSession(
    @SerializedName("_id") val id: RemoteId?,
    @SerializedName("sessionDate") val date: RemoteDate?,
    val makes: Int? = 0,
    val misses: Int? = 0,
    @SerializedName("shot_angles") val shotAngles: List<Double>? = null,
    @SerializedName(value = "shots_results", alternate = ["shot_results", "shotsResults"])
    val shotsResults: List<Int>? = null,
)

data class SessionResponse(val message: String?, val session: RemoteSession?)

interface Api {
    @POST("api/login")
    suspend fun login(@Body request: LoginRequest): Response<AuthResponse>

    @POST("api/register")
    suspend fun register(@Body request: RegisterRequest): Response<AuthResponse>

    @POST("api/session")
    suspend fun saveSession(@Header("Authorization") auth: String, @Body session: SessionRequest): Response<SessionResponse>

    @GET("api/sessions/{userId}")
    suspend fun sessions(@Header("Authorization") auth: String, @Path("userId") userId: String): Response<List<RemoteSession>>
}

val apiGson: Gson = GsonBuilder()
    .registerTypeAdapter(RemoteId::class.java, JsonDeserializer { json, _, _ ->
        when {
            json.isJsonPrimitive -> RemoteId(json.asString)
            json.isJsonObject && json.asJsonObject.has("\$oid") -> RemoteId(json.asJsonObject["\$oid"].asString)
            else -> null
        }
    })
    .registerTypeAdapter(RemoteDate::class.java, JsonDeserializer { json, _, _ ->
        when {
            json.isJsonPrimitive -> RemoteDate(json.asString)
            json.isJsonObject && json.asJsonObject.has("\$date") -> RemoteDate(json.asJsonObject["\$date"].asString)
            else -> null
        }
    })
    .create()
