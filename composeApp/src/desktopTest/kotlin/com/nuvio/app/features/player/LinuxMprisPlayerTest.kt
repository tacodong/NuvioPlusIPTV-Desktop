package com.nuvio.app.features.player

import java.io.File
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import org.freedesktop.dbus.connections.impl.DBusConnection
import org.freedesktop.dbus.connections.impl.DBusConnectionBuilder
import org.freedesktop.dbus.interfaces.DBus
import org.freedesktop.dbus.interfaces.Properties
import org.freedesktop.dbus.types.Variant
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LinuxMprisPlayerTest {
    private lateinit var daemon: Process
    private lateinit var address: String
    private lateinit var directory: File
    private lateinit var client: DBusConnection

    @Before
    fun startBus() {
        assumeTrue(System.getProperty("os.name").contains("linux", ignoreCase = true))
        assumeTrue(File("/usr/bin/dbus-daemon").canExecute())
        // Linux Unix socket paths are limited to 107 bytes; CI checkout paths can exceed that.
        directory = Files.createTempDirectory(File("/tmp").toPath(), "nuvio-dbus-").toFile()
        address = "unix:path=${directory.absolutePath}/bus"
        daemon = ProcessBuilder("dbus-daemon", "--session", "--nofork", "--address=$address", "--print-address")
            .redirectErrorStream(true)
            .start()
        val startup = daemon.inputStream.bufferedReader().readLine()
        check(startup?.startsWith("$address,") == true) { "Private D-Bus did not start: $startup" }
        client = DBusConnectionBuilder.forAddress(address).withShared(false).build()
    }

    @After
    fun stopBus() {
        runCatching { client.close() }
        if (::daemon.isInitialized) {
            daemon.destroy()
            daemon.waitFor(5, TimeUnit.SECONDS)
        }
        if (::directory.isInitialized) directory.deleteRecursively()
    }

    @Test
    fun mediaKeysReachThePlayerAndStateIsReadable() {
        val commands = CopyOnWriteArrayList<LinuxMediaCommand>()
        val player = LinuxMprisPlayer(
            onCommand = commands::add,
            connect = { DBusConnectionBuilder.forAddress(address).withShared(false).build() },
        )
        player.start()
        try {
            awaitOwner(true)
            val remote = client.getRemoteObject(LinuxMprisPlayer.BUS_NAME, LinuxMprisPlayer.OBJECT_PATH, MprisPlayer::class.java)
            remote.playPause()
            remote.pause()
            remote.next()
            assertEquals(listOf(LinuxMediaCommand.PlayPause, LinuxMediaCommand.Pause), commands.toList())

            val properties = client.getRemoteObject(LinuxMprisPlayer.BUS_NAME, LinuxMprisPlayer.OBJECT_PATH, Properties::class.java)
            assertEquals("Paused", properties.get(LinuxMprisPlayer.PLAYER_INTERFACE, "PlaybackStatus"))
            player.setPlaying(true)
            assertEquals("Playing", properties.get(LinuxMprisPlayer.PLAYER_INTERFACE, "PlaybackStatus"))

            player.setMetadata("Severance", "S2 E3", null)
            val metadata = properties.GetAll(LinuxMprisPlayer.PLAYER_INTERFACE).getValue("Metadata").value as Map<*, *>
            assertEquals("Severance", (metadata["xesam:title"] as Variant<*>).value)
            assertEquals("Nuvio", properties.get(LinuxMprisPlayer.ROOT_INTERFACE, "Identity"))
        } finally {
            player.close()
        }
        awaitOwner(false)
    }

    private fun Properties.get(iface: String, name: String): Any? =
        Get<Any?>(iface, name).let { if (it is Variant<*>) it.value else it }

    private fun awaitOwner(expected: Boolean) {
        val bus = client.getRemoteObject("org.freedesktop.DBus", "/org/freedesktop/DBus", DBus::class.java)
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (bus.NameHasOwner(LinuxMprisPlayer.BUS_NAME) != expected) {
            assertTrue(System.nanoTime() < deadline, "MPRIS name owner never became $expected")
            Thread.sleep(20)
        }
    }
}
