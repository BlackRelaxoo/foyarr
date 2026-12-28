package io.github.blackrelaxoo.foyarr.core.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The server's messages, in the form Jellyfin 12 writes them. */
class RemoteCommandTest {
    private val film = "af000000000000000000000000000001"
    private val second = "af000000000000000000000000000002"

    private fun command(type: String, data: String) = RemoteCommand.of(ServerMessage.parse("""{"Data":$data,"MessageId":"1","MessageType":"$type"}""")!!)
    private fun general(name: String, arguments: String = "{}") = command("GeneralCommand", """{"Name":"$name","ControllingUserId":"$film","Arguments":$arguments}""")
    private fun state(name: String, more: String = "") = command("Playstate", """{"Command":"$name"$more,"ControllingUserId":"$film"}""")

    @Test
    fun `playback commands`() {
        val expected = mapOf(
            "Pause" to RemoteCommand.Pause, "Unpause" to RemoteCommand.Resume, "PlayPause" to RemoteCommand.TogglePause, "Stop" to RemoteCommand.Stop,
            "NextTrack" to RemoteCommand.Next, "PreviousTrack" to RemoteCommand.Previous, "Rewind" to RemoteCommand.Rewind, "FastForward" to RemoteCommand.FastForward,
        )
        expected.forEach { (name, command) -> assertEquals(command, state(name)) }
        assertEquals(RemoteCommand.Seek(90_000), state("Seek", ""","SeekPositionTicks":900000000"""))
        assertNull("a seek to nowhere", state("Seek", ""","SeekPositionTicks":null"""))
    }

    @Test
    fun `play, with and without everything that may come along`() {
        assertEquals(RemoteCommand.Play(listOf(film)), command("Play", """{"ItemIds":["$film"],"PlayCommand":"PlayNow","ControllingUserId":"$second"}"""))
        assertEquals(
            RemoteCommand.Play(listOf(film, second), startIndex = 1, startMs = 60_000, mediaSourceId = "v2", audioIndex = 2, subtitleIndex = -1),
            command("Play", """{"ItemIds":["AF000000-0000-0000-0000-000000000001","$second"],"StartPositionTicks":600000000,"PlayCommand":"PlayNow","SubtitleStreamIndex":-1,"AudioStreamIndex":2,"MediaSourceId":"v2","StartIndex":1}"""),
        )
        assertEquals(RemoteCommand.Queue(listOf(film), next = true), command("Play", """{"ItemIds":["$film"],"PlayCommand":"PlayNext"}"""))
        assertEquals(RemoteCommand.Queue(listOf(film), next = false), command("Play", """{"ItemIds":["$film"],"PlayCommand":"PlayLast"}"""))
        assertEquals("a start index past the end", 0, (command("Play", """{"ItemIds":["$film"],"PlayCommand":"PlayNow","StartIndex":7}""") as RemoteCommand.Play).startIndex)
        assertNull("nothing to play", command("Play", """{"ItemIds":[],"PlayCommand":"PlayNow"}"""))
    }

    @Test
    fun `everything else, whose arguments all are text`() {
        assertEquals(RemoteCommand.Audio(2), general("SetAudioStreamIndex", """{"Index":"2"}"""))
        assertEquals(RemoteCommand.Subtitle(3), general("SetSubtitleStreamIndex", """{"Index":"3"}"""))
        assertEquals(RemoteCommand.Subtitle(null), general("SetSubtitleStreamIndex", """{"Index":"-1"}"""))
        assertEquals(RemoteCommand.Show(film), general("DisplayContent", """{"ItemName":"Perihel","ItemId":"$film","ItemType":"Movie"}"""))
        assertEquals(RemoteCommand.TypeText("peri"), general("SendString", """{"String":"peri"}"""))
        assertEquals(RemoteCommand.Volume(RemoteCommand.Volume.Change.SET, 42), general("SetVolume", """{"Volume":"42"}"""))
        assertEquals(RemoteCommand.Volume(RemoteCommand.Volume.Change.SET, 100), general("SetVolume", """{"Volume":"140.5"}"""))
        assertEquals(RemoteCommand.Volume(RemoteCommand.Volume.Change.UP), general("VolumeUp"))
        assertEquals(RemoteCommand.Volume(RemoteCommand.Volume.Change.DOWN), general("VolumeDown"))
        assertEquals(RemoteCommand.Volume(RemoteCommand.Volume.Change.MUTE), general("Mute"))
        assertEquals(RemoteCommand.Volume(RemoteCommand.Volume.Change.UNMUTE), general("Unmute"))
        assertEquals(RemoteCommand.Volume(RemoteCommand.Volume.Change.TOGGLE_MUTE), general("ToggleMute"))
        val message = general("DisplayMessage", """{"Header":"Kitchen","Text":" Dinner! ","TimeoutMs":"5000"}""")
        assertEquals(RemoteCommand.Message("Kitchen", "Dinner!", 5_000), message)
        assertFalse("private, also in a log", message.toString().contains("Dinner"))
        assertEquals(RemoteCommand.Message(null, "Dinner!", null), general("DisplayMessage", """{"Text":"Dinner!"}"""))
        assertNull(general("DisplayMessage", """{"Header":"Kitchen","Text":""}"""))
    }

    @Test
    fun `what the app does not know changes nothing`() {
        assertNull(general("SomethingNew", """{"A":"b"}"""))
        assertNull(general("GoHome"))
        assertNull(state("SomethingNew"))
        assertNull(command("UserDataChanged", """{"UserId":"$film"}"""))
        assertNull(command("Playstate", "null"))
        assertNull(ServerMessage.parse("not json"))
        assertNull(ServerMessage.parse("[1]"))
        assertNull(ServerMessage.parse("""{"Data":1}"""))
    }

    @Test
    fun `the volume is only offered where the TV has one to change`() {
        assertTrue(RemoteCommand.supported(volume = true).any { it.serialName == "SetVolume" })
        assertFalse(RemoteCommand.supported(volume = false).any { "Volume" in it.serialName || "ute" in it.serialName })
    }
}
