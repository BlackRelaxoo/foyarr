package io.github.blackrelaxoo.foyarr.core.network

import java.io.IOException
import okhttp3.ResponseBody

/** The whole body as text; an [IOException] when it is larger than [limit] bytes, so no server can fill the memory. */
fun ResponseBody.text(limit: Long = 1024L * 1024): String {
    if (source().request(limit + 1)) throw IOException("The answer is too large")
    return string()
}
