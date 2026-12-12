package com.music.juki.playback

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaSessionAuthorizationTest {

    @Test
    fun `own app and system media controllers are allowed`() {
        assertTrue(isControllerAllowed("com.music.juki", "com.music.juki", false, false, false))
        assertTrue(isControllerAllowed("com.android.systemui", "com.music.juki", false, false, false))
        assertTrue(isControllerAllowed("com.google.android.projection.gearhead", "com.music.juki", false, false, false))
    }

    @Test
    fun `automotive and trusted controllers keep working`() {
        assertTrue(isControllerAllowed("vendor.car", "com.music.juki", false, true, false))
        assertTrue(isControllerAllowed("vendor.companion", "com.music.juki", false, false, true))
        assertTrue(isControllerAllowed("vendor.trusted", "com.music.juki", true, false, false))
    }

    @Test
    fun `an unknown third-party app is rejected`() {
        assertFalse(isControllerAllowed("com.example.malware", "com.music.juki", false, false, false))
    }
}
