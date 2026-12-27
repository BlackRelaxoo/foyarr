package io.github.blackrelaxoo.foyarr.testing.fakeproxy

/**
 * Four minutes a real player can play in a unit test: silence and three SRT subtitle tracks whose
 * lines name their second ("Deutsch 42"). The silence is WavPack, which the player leaves out, so it
 * needs no decoder and runs on its own clock. Made with ffmpeg for this repository.
 */
object TalkClip {
    const val RUNTIME_TICKS = 2_400_000_000L

    val bytes: ByteArray get() = TalkClip::class.java.getResourceAsStream("/media/talk.mkv")!!.use { it.readBytes() }

    /** Told as AAC, so that the server lets it play directly. */
    val audio = listOf(FakeJellyfin.Track("Audio", "aac", "ger", channels = 1, isDefault = true))

    /** Indexes 2, 3 and 4: English, German only for signs (forced, every 20 seconds), German. */
    val subtitles = listOf(
        FakeJellyfin.Track("Subtitle", "subrip", "eng"),
        FakeJellyfin.Track("Subtitle", "subrip", "ger", isForced = true),
        FakeJellyfin.Track("Subtitle", "subrip", "ger"),
    )

    /** The same lines as files, as the server hands out subtitles it takes out of the video. */
    fun file(index: Int): String {
        val (name, step) = listOf("English" to 1, "Schild" to 20, "Deutsch" to 1)[index - 2]
        return (0 until 240 step step).withIndex().joinToString("\n") { (i, s) -> "${i + 1}\n${time(s)} --> ${time(s + 1)}\n$name $s\n" }
    }

    /** Puts [item] with this clip into [server]. */
    fun add(server: FakeJellyfin, item: FakeJellyfin.Item) {
        server.items += item.copy(runTimeTicks = RUNTIME_TICKS, audio = audio, subtitles = subtitles)
        server.media[item.name] = bytes
        (2..4).forEach { server.subtitleFiles["${item.id}/$it"] = file(it) }
    }

    private fun time(second: Int) = "00:%02d:%02d,000".format(second / 60, second % 60)
}
