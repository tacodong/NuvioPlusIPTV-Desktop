/*
 * Copyright (C) 2026 ghbarker
 * Originally developed for Nuvio + IPTV
 * https://github.com/ghbarker/NuvioPlusIPTV-Desktop
 *
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.nuvio.app.tv

import com.nuvio.app.features.sharing.DesktopSharingKeys
import com.nuvio.app.features.sharing.DesktopSharingValues
import com.nuvio.app.features.sharing.SharingCatalog
import java.io.File
import kotlin.test.*

class WindowsMediaTest {
    @Test fun movingBetweenMediaSectionsRejectsAnObsoleteBrowserAttach() {
        val profile = mediaProfile("test", 1)
        try {
            MediaDesk.browse(profile, music = true, background = true)
            val first = assertNotNull(MediaDesk.room.value)
            assertTrue(first.background)
            MediaDesk.browse(profile, music = true, background = true)
            assertSame(first, MediaDesk.room.value)
            MediaDesk.browse(profile, music = false, background = true)
            val second = assertNotNull(MediaDesk.room.value)
            assertFalse(second.background)
            MediaDesk.attach(first)
            assertEquals(0L, first.attached.value)
            assertSame(second, MediaDesk.room.value)
            MediaDesk.stop()
            MediaDesk.attach(second)
            assertEquals(0L, second.attached.value)
            assertNull(MediaDesk.room.value)
            assertEquals("", MediaDesk.status.value)
        } finally {
            MediaDesk.stop()
        }
    }

    @Test fun webSessionsAreScopedToAccountAndProfile() {
        val profile = mediaProfile("some-account", 1)
        assertEquals(32, profile.length)
        assertTrue(profile.all { it in "0123456789abcdef" })
        assertEquals(profile, mediaProfile("some-account", 1))
        assertNotEquals(profile, mediaProfile("another-account", 1))
        assertNotEquals(profile, mediaProfile("some-account", 2))
    }

    @Test fun localQueueOnlyAcceptsLocalMusic() {
        assertTrue(supportedAudio(File("test.FLAC").absoluteFile))
        assertFalse(supportedAudio(File("test.flac")))
        assertFalse(supportedAudio(File("https://example.org/audio.mp3")))
        assertFalse(supportedAudio(File("test.m3u").absoluteFile))
        assertFalse(supportedAudio(File("test.mp3.exe").absoluteFile))
    }

    @Test fun flatPreservesAudioAndOtherPresetsCombineWithSilenceSkipping() {
        assertNull(MusicTone.Off.filters(false))
        assertNull(MusicTone.Flat.filters(false))
        for (preset in MusicTone.entries) {
            val filter = assertNotNull(preset.filters(true))
            assertTrue("silenceremove" in filter)
            if (preset != MusicTone.Off && preset != MusicTone.Flat) {
                assertTrue("volume=-4dB" in filter)
                assertFalse("silenceremove" in assertNotNull(preset.filters(false)))
            }
        }
        assertEquals(6, MusicTone.entries.size)
        assertEquals(5, MusicTone.entries.map { it.filters(false) }.distinct().size)
        assertTrue(MusicTone.Off in MusicTone.entries)
        assertTrue(MusicTone.Rock in MusicTone.entries)
        assertEquals(listOf(0, 15, 30, 45, 60, 90), musicSleepTimerChoices)
    }

    @Test fun sleepTimerDoesNotArmForAnIdleQueue() {
        assertNull(MediaDesk.current.value)
        MediaDesk.setSleep(15)
        assertEquals(0, MediaDesk.sleepMinutes.value)
        assertFailsWith<IllegalArgumentException> { MediaDesk.setSleep(-1) }
    }

    @Test fun onlyPortableMenuChoicesEnterSharing() {
        val fields = SharingCatalog.fields.filter { it.owner == "native:media_menu" }
        assertEquals(setOf("autoplay", "speed", "skip_silence", "equalizer"), fields.map { it.key }.toSet())
        val saved = mapOf("autoplay" to "false", "speed" to "1.5", "skip_silence" to "true", "equalizer" to "Rock")
        for (field in fields) {
            assertTrue(field.profiled)
            assertTrue(field.canCopy)
            assertTrue(DesktopSharingKeys.relevant("media_menu", DesktopSharingKeys.key(field, 3)))
            // The key and format the Music page itself saves.
            assertEquals("${field.key}_3", DesktopSharingKeys.key(field, 3))
            val type = DesktopSharingValues.type(field)
            val value = saved.getValue(field.key)
            assertEquals(value, DesktopSharingValues.encode(DesktopSharingValues.decode(value, type)!!, type))
        }
    }
}
