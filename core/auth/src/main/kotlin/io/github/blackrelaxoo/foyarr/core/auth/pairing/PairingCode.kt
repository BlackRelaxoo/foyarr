package io.github.blackrelaxoo.foyarr.core.auth.pairing

import java.security.SecureRandom

/** Six characters without look-alikes: no 0/O and no 1/I/L. */
object PairingCode {
    const val ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ"
    const val LENGTH = 6
    private val random = SecureRandom()

    fun generate(): String = buildString { repeat(LENGTH) { append(ALPHABET[random.nextInt(ALPHABET.length)]) } }

    /** Accepts what a person types: lower case, spaces and dashes are fine. */
    fun normalise(input: String): String = input.uppercase().filterNot { it.isWhitespace() || it == '-' }
}
