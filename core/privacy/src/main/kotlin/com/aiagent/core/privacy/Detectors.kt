package com.aiagent.core.privacy

import java.math.BigInteger

internal class Detector(
    val kind: String,
    pattern: String,
    val group: Int = 0,
    /** Also look for values split over two lines, which is common in files. */
    val wraps: Boolean = false,
    val accept: (String) -> Boolean = { true },
) {
    val regex = Regex(pattern)
}

/** Order is priority: when two patterns overlap, the earlier one wins. */
internal object Detectors {
    private const val NOT_A_NAME =
        "(?:and|but|or|from|i|im|please|can|could|the|a|an|is|was|my|me|to|in|at|on|with|who|for|he|she|they|we|you|not|has|have)"

    val all =
        listOf(
            // Secrets
            Detector("SECRET", """-----BEGIN [A-Z ]*PRIVATE KEY-----[\s\S]+?(?:-----END [A-Z ]*PRIVATE KEY-----|$)"""),
            Detector("SECRET", """://([^\s/:@]+:[^\s/@]+)@""", group = 1),
            Detector(
                "SECRET",
                """\b(?:sk-[A-Za-z0-9_\-]{16,}|[rs]k_(?:live|test)_[A-Za-z0-9]{10,}|AIza[A-Za-z0-9_\-]{30,}|""" +
                    """gh[pousr]_[A-Za-z0-9]{20,}|github_pat_[A-Za-z0-9_]{20,}|glpat-[A-Za-z0-9_\-]{16,}|""" +
                    """AKIA[A-Z0-9]{16}|xox[baprs]-[A-Za-z0-9\-]{10,}|""" +
                    """eyJ[A-Za-z0-9_\-]{10,}\.[A-Za-z0-9_\-]{10,}\.[A-Za-z0-9_\-]+)""",
            ),
            Detector(
                "SECRET",
                """(?i)\b(?:password|passwd|passcode|pass|pwd|pin|mpin|otp|cvv|cvc|secret|token|api[ _\-]?key)\b""" +
                    """["']?\s*(?:is\b|=|:)+\s*["']?([^\s"']{3,})""",
                group = 1,
            ),
            // Contact
            Detector("EMAIL", """[A-Za-z0-9._%+\-]+@[A-Za-z0-9\-]+(?:\.[A-Za-z0-9\-]+)*\.[A-Za-z]{2,}"""),
            Detector("UPI", """\b[A-Za-z0-9._\-]{2,}@[A-Za-z]{2,}\b"""),
            // Money
            Detector("IBAN", """\b[A-Z]{2}[0-9]{2}(?: ?[A-Z0-9]{4}){2,7}(?: ?[A-Z0-9]{1,3})?\b""", wraps = true, accept = ::validIban),
            Detector("CARD", """(?<![0-9])[0-9](?:[ \-]?[0-9]){12,18}(?![0-9])""", wraps = true, accept = ::validCard),
            Detector(
                "ACCOUNT",
                """(?i)\b(?:a/c|acct|acc|account)\b[^0-9\n]{0,20}([0-9][0-9 \-]{4,20}[0-9])""",
                group = 1,
            ),
            Detector("BANKCODE", """(?i)\b[A-Z]{4}0[A-Z0-9]{6}\b""", accept = { v -> v.count(Char::isDigit) >= 4 }),
            // Government and vehicle IDs
            Detector("ID", """(?<![0-9])[2-9][0-9]{3}[ \-]?[0-9]{4}[ \-]?[0-9]{4}(?![0-9])""", wraps = true),
            Detector("ID", """(?i)\b[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][A-Z0-9]Z[A-Z0-9]\b"""),
            Detector("ID", """(?i)\b[A-Z]{5}[0-9]{4}[A-Z]\b"""),
            Detector("ID", """(?<![0-9])[0-9]{3}-[0-9]{2}-[0-9]{4}(?![0-9])"""),
            Detector(
                "ID",
                """(?i)\b(?:passport|licen[cs]e|voter id|aadhaar|aadhar|ssn)\b[^0-9\n]{0,20}?\b([A-Z]{0,3}[0-9][A-Z0-9\-]{4,17})\b""",
                group = 1,
            ),
            Detector("VEHICLE", """(?i)\b[A-Z]{2}[ \-]?[0-9]{1,2}[ \-]?[A-Z]{1,3}[ \-]?[0-9]{4}\b"""),
            // Location and network
            Detector("LOCATION", """-?[0-9]{1,3}\.[0-9]{4,}\s*,\s*-?[0-9]{1,3}\.[0-9]{4,}"""),
            Detector("IP", """(?<![0-9.])(?:[0-9]{1,3}\.){3}[0-9]{1,3}(?![0-9.])""", accept = ::validIp),
            Detector("IP", """(?i)\b(?:[0-9a-f]{1,4}:){4,7}[0-9a-f]{1,4}\b"""),
            Detector(
                "ADDRESS",
                """(?i)\b(?:address(?: is|\s*[:=])|i live at|i stay at|deliver to)\s*([^\n;]{4,120}?)(?=\. |\.?$|\n|;|\?)""",
                group = 1,
            ),
            // Personal
            Detector(
                "DOB",
                """(?i)\b(?:dob|d\.o\.b\.?|date of birth|birthday|born)\b\W{0,3}(?:is |on )?""" +
                    """([0-9]{1,4}(?:st|nd|rd|th)?[/. \-][A-Za-z0-9]{1,9}[/., \-]{1,2}[0-9]{1,4})""",
                group = 1,
            ),
            Detector(
                "PHONE",
                """(?<![A-Za-z0-9_.])(?:\+ ?)?\(?[0-9](?:[ ().\-]{0,2}[0-9]){7,14}(?![A-Za-z0-9_])""",
                accept = ::validPhone,
            ),
            Detector(
                "NAME",
                """(?i:\b(?:my (?:full )?name is|my name's|call me|(?:full |first |last )?name\s*[:=]))\s*""" +
                    """(\p{L}[\p{L}'’\-]+(?: (?!(?i:$NOT_A_NAME)\b)\p{L}[\p{L}'’\-]+){0,2})""",
                group = 1,
            ),
            Detector(
                "NAME",
                """\b(?:Mr|Mrs|Ms|Miss|Dr|Prof|Shri|Smt)\.? (\p{Lu}[\p{L}'’\-]+(?: \p{Lu}[\p{L}'’\-]+){0,2})""",
                group = 1,
            ),
            Detector(
                "NAME",
                """(?i:\bmy (?:wife|husband|son|daughter|brother|sister|mother|father|mom|dad|friend|boss|manager|""" +
                    """client|colleague|partner|girlfriend|boyfriend|doctor)(?:'s name is| is called| named|,)?) """ +
                    """(\p{Lu}[\p{L}'’\-]+(?: \p{Lu}[\p{L}'’\-]+){0,2})""",
                group = 1,
            ),
        )

    private fun digits(value: String) = value.filter { it in '0'..'9' }

    private fun validCard(value: String): Boolean {
        val sum =
            digits(value).reversed().foldIndexed(0) { index, total, char ->
                val digit = (char - '0') * (if (index % 2 == 1) 2 else 1)
                total + if (digit > 9) digit - 9 else digit
            }
        return sum % 10 == 0
    }

    private fun validIban(value: String): Boolean {
        val compact = value.replace(" ", "")
        if (compact.length !in 15..34) return false
        val numeric = (compact.drop(4) + compact.take(4)).map { Character.getNumericValue(it) }.joinToString("")
        return BigInteger(numeric).mod(BigInteger.valueOf(97)).toInt() == 1
    }

    private fun validIp(value: String) = value.split('.').all { it.toInt() <= 255 }

    private fun validPhone(value: String): Boolean {
        val digits = digits(value)
        return when {
            Regex("""[0-9]{4}-[0-9]{2}-[0-9]{2}.*|[0-9]{1,2}[.\-][0-9]{1,2}[.\-][0-9]{4}.*""").matches(value) -> false
            Regex("""[0-9]+\.[0-9]+""").matches(value) -> false
            digits.endsWith("00000") -> false
            value.startsWith("+") -> digits.length in 8..15
            else -> digits.length in 10..15
        }
    }
}
