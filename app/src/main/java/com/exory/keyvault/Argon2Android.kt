package com.exory.keyvault

import com.lambdapioneer.argon2kt.Argon2Kt
import com.lambdapioneer.argon2kt.Argon2Mode

fun argon2ktFn(): Argon2Fn {
    val a = Argon2Kt()
    return Argon2Fn { id, pw, salt, t, m, p ->
        a.hash(
            mode = if (id) Argon2Mode.ARGON2_ID else Argon2Mode.ARGON2_D,
            password = pw, salt = salt,
            tCostInIterations = t, mCostInKibibyte = m, parallelism = p
        ).rawHashAsByteArray()
    }
}

