package com.exory.keyvault

import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import java.security.MessageDigest

/** Real Argon2 on the JVM (the app uses a native library that only runs on Android). */
val argon2 = Argon2Fn { id, pw, salt, t, m, p ->
    val prm = Argon2Parameters.Builder(if (id) Argon2Parameters.ARGON2_id else Argon2Parameters.ARGON2_d)
        .withVersion(Argon2Parameters.ARGON2_VERSION_13)
        .withSalt(salt).withIterations(t).withMemoryAsKB(m).withParallelism(p).build()
    ByteArray(32).also { out -> Argon2BytesGenerator().apply { init(prm) }.generateBytes(pw, out) }
}

/** Cheap stand-in so fuzzers are not slowed down by the KDF. Never use outside tests. */
val fastKdf = Argon2Fn { _, pw, salt, _, _, _ ->
    MessageDigest.getInstance("SHA-256").apply { update(pw); update(salt) }.digest()
}
