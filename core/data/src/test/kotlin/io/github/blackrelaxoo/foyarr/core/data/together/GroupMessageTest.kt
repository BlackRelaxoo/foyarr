package io.github.blackrelaxoo.foyarr.core.data.together

import io.github.blackrelaxoo.foyarr.core.data.remote.ServerMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** SyncPlay's messages as Jellyfin writes them, and the server's clock seen from here. */
class GroupMessageTest {
    private fun read(type: String, data: String) = GroupMessage.of(ServerMessage.parse("""{"Data":$data,"MessageId":"1","MessageType":"$type"}""")!!)
    private fun update(type: String, data: String) = read("SyncPlayGroupUpdate", """{"GroupId":"$GROUP","Data":$data,"Type":"$type"}""")

    @Test
    fun `reads a command with its moment and place`() {
        val command = read(
            "SyncPlayCommand",
            """{"GroupId":"$GROUP","PlaylistItemId":"0A000000-0000-0000-0000-000000000001","When":"2026-12-28T10:00:00.1234567Z","PositionTicks":615000000,"Command":"Unpause","EmittedAt":"2026-12-28T10:00:00Z"}""",
        ) as GroupMessage.Command
        assertEquals(GroupMessage.Action.PLAY, command.action)
        assertEquals(61_500, command.positionMs)
        assertEquals(1_798_452_000_123, command.atMs)
        assertEquals("0a000000000000000000000000000001", command.entryId)
    }

    @Test
    fun `reads who is in a group and what it plays`() {
        val joined = update("GroupJoined", """{"GroupId":"$GROUP","GroupName":"Sam's group","State":"Paused","Participants":["sam","alex"],"LastUpdatedAt":"2026-12-28T10:00:00Z"}""")
        assertEquals(GroupMessage.Joined(GroupInfo(GROUP.replace("-", ""), "Sam's group", GroupState.PAUSED, listOf("sam", "alex"))), joined)
        val queue = update(
            "PlayQueue",
            """{"Reason":"NewPlaylist","LastUpdate":"2026-12-28T10:00:00Z","Playlist":[{"ItemId":"$ITEM","PlaylistItemId":"$ENTRY"}],"PlayingItemIndex":0,"StartPositionTicks":50000000,"IsPlaying":false,"ShuffleMode":"Sorted","RepeatMode":"RepeatNone"}""",
        ) as GroupMessage.Queue
        assertEquals(GroupItem(ITEM, ENTRY), queue.current)
        assertEquals(5_000, queue.startMs)
        assertTrue(queue.begins)
        val added = update("PlayQueue", """{"Reason":"Queue","LastUpdate":"2026-12-28T10:00:00Z","Playlist":[],"PlayingItemIndex":-1,"StartPositionTicks":0}""") as GroupMessage.Queue
        assertFalse(added.begins)
        assertNull(added.current)
        assertEquals(GroupMessage.MemberLeft("alex"), update("UserLeft", "\"alex\""))
        assertEquals(GroupMessage.State(GroupState.WAITING), update("StateUpdate", """{"State":"Waiting","Reason":"Buffer"}"""))
        assertEquals(GroupMessage.Left, update("NotInGroup", "\"\""))
        assertEquals(GroupMessage.Denied, update("LibraryAccessDenied", "\"\""))
    }

    @Test
    fun `what it does not know is nothing, not an error`() {
        assertNull(read("SyncPlayCommand", """{"Command":"Dance","When":"2026-12-28T10:00:00Z"}"""))
        assertNull(read("SyncPlayCommand", """{"Command":"Pause","When":"yesterday"}"""))
        assertNull(update("Applause", "{}"))
        assertNull(read("LibraryChanged", "{}"))
    }

    @Test
    fun `the quickest answer says best what time it is there`() {
        var local = 1_000L
        val clock = ServerClock { local }
        assertFalse(clock.known)
        // 40 ms there, 40 ms back, the server 5 000 ms ahead.
        clock.add(1_000, ServerTime(6_040, 6_050), 1_090)
        assertEquals(40, clock.pingMs)
        local = 2_000
        assertEquals(7_000, clock.now())
        // A slow way there and a quick one back would shift it by a second, so it does not count.
        clock.add(2_000, ServerTime(9_000, 9_000), 4_010)
        assertEquals(7_000, clock.now())
        // A quicker one does.
        clock.add(4_000, ServerTime(9_015, 9_015), 4_010)
        assertEquals(2_000 + 5_010, clock.now())
    }

    private companion object {
        const val GROUP = "9a000000-0000-0000-0000-000000000009"
        const val ITEM = "a1000000000000000000000000000001"
        const val ENTRY = "0b000000000000000000000000000002"
    }
}
