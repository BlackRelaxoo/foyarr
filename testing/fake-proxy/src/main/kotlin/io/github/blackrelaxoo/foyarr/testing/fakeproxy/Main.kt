package io.github.blackrelaxoo.foyarr.testing.fakeproxy

/** Runs the fake proxy for manual tests: `./gradlew :testing:fake-proxy:run --args=CLOUDFLARE_ACCESS`. */
fun main(args: Array<String>) {
    val proxy = FakeProxy(FakeProxy.Mode.valueOf(args.firstOrNull() ?: "CLOUDFLARE_ACCESS"))
    println("Jellyfin (app host): ${proxy.appUrl}")
    println("Login host:          ${proxy.loginUrl}")
    println("Emailed codes are printed here. Press Ctrl+C to stop.")
    var printed = emptyMap<String, String>()
    while (true) {
        Thread.sleep(500)
        if (proxy.sentCodes != printed) {
            printed = HashMap(proxy.sentCodes)
            printed.forEach { (email, code) -> println("Code for $email: $code") }
        }
    }
}
