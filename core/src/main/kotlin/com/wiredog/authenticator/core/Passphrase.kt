package com.wiredog.authenticator.core

import java.security.SecureRandom

/** The backup password made for the user: six words from a 2,048-word list, 66 bits. */
object Passphrase {
    const val WORD_COUNT = 6
    const val MINIMUM_OWN_LENGTH = 12

    fun make(words: List<String>): List<String> {
        require(words.size >= 2048) { "The word list is missing or short" }
        val random = SecureRandom()
        return List(WORD_COUNT) { words[random.nextInt(words.size)] }
    }
}
