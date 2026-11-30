package com.example.nothingbutnetmobile.data.remote.models

import com.example.nothingbutnetmobile.di.NetworkModule
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Test

class LoginRequestTest {

    @Test
    fun `login says it comes from the mobile app`() {
        val json = NetworkModule.provideGson().toJson(LoginRequest("alice", "local-pass"))

        assertEquals(
            JsonParser.parseString("""{"username": "alice", "password": "local-pass", "client": "mobile"}"""),
            JsonParser.parseString(json)
        )
    }
}
