package com.exory.keyvault

fun strengthBits(p: String): Double {
    if (p.isEmpty()) return 0.0
    var pool = 0
    if (p.any { it.isLowerCase() }) pool += 26
    if (p.any { it.isUpperCase() }) pool += 26
    if (p.any { it.isDigit() }) pool += 10
    if (p.any { !it.isLetterOrDigit() }) pool += 32
    if (pool == 0) pool = 10
    return p.length * (Math.log(pool.toDouble()) / Math.log(2.0))
}

class HealthReport(
    val total: Int,
    val reused: List<List<Entry>>,
    val weak: List<Entry>,
    val common: List<Entry>,
    val old: List<Entry>,
    val empty: List<Entry>
) {
    val flagged: Int
        get() = (reused.flatten() + weak + common + empty).map { it.id }.toSet().size
    val score: Int
        get() = if (total == 0) 100 else ((total - flagged) * 100) / total
    val clean: Boolean
        get() = reused.isEmpty() && weak.isEmpty() && common.isEmpty() && old.isEmpty() && empty.isEmpty()
}

object Health {
    private val COMMON = setOf(
        "123456","password","12345678","qwerty","123456789","12345","1234","111111","1234567","dragon","123123","baseball","abc123","football","monkey","letmein","696969","shadow","master","666666","qwertyuiop","123321","mustang","1234567890","michael","654321","superman","1qaz2wsx","7777777","121212","000000","qazwsx","123qwe","killer","trustno1","jordan","jennifer","zxcvbnm","asdfgh","hunter","buster","soccer","harley","batman","andrew","tigger","sunshine","iloveyou","2000","charlie","robert","thomas","hockey","ranger","daniel","starwars","112233","george","computer","michelle","jessica","pepper","zxcvbn","555555","11111111","131313","freedom","777777","pass","maggie","159753","aaaaaa","ginger","princess","joshua","cheese","amanda","summer","love","ashley","nicole","chelsea","biteme","matthew","access","yankees","987654321","dallas","austin","thunder","taylor","matrix","admin","welcome","login","passw0rd","password1","qwerty123","admin123","letmein1","iloveyou1","p@ssw0rd","abcd1234","12341234","qwerty12","password123","123456a","a123456","1q2w3e4r","1q2w3e","qwe123","asdf1234","123abc","12qwaszx","654321a","gwerty","samsung","indonesia","rahasia","sayang","bismillah","admin1234","12345678910","1234qwer"
    )

    fun isCommon(p: String): Boolean = p.lowercase() in COMMON

    fun analyze(entries: List<Entry>, nowMs: Long, oldDays: Int = 365): HealthReport {
        val withPass = entries.filter { it.pass.isNotEmpty() }
        val reused = withPass.groupBy { it.pass }.values.filter { it.size > 1 }
            .map { g -> g.sortedBy { it.title.lowercase() } }.sortedByDescending { it.size }
        val common = withPass.filter { isCommon(it.pass) }.sortedBy { it.title.lowercase() }
        val weak = withPass.filter { strengthBits(it.pass) < 40 && !isCommon(it.pass) }.sortedBy { it.title.lowercase() }
        val limit = oldDays * 86_400_000L
        val old = withPass.filter { it.modified > 0 && nowMs - it.modified > limit }.sortedBy { it.modified }
        val empty = entries.filter { it.pass.isEmpty() }.sortedBy { it.title.lowercase() }
        return HealthReport(entries.size, reused, weak, common, old, empty)
    }
}
