package com.aiagent.core.model

object PasswordRules {
    const val MIN_LENGTH = 10

    /** Null if [password] is fine. */
    fun problem(
        password: String,
        repeated: String,
    ): String? =
        when {
            password.length < MIN_LENGTH -> "Use at least $MIN_LENGTH characters."
            password != repeated -> "The two passwords are not the same."
            else -> null
        }

    /** Null if [email] can receive the recovery code. It must not be the account that holds the chats. */
    fun backupEmailProblem(
        email: String,
        storageEmail: String,
    ): String? =
        when {
            !Regex("""[^\s@,;?&]+@[^\s@,;?&]+\.[^\s@,;?&]+""").matches(email.trim()) -> "Enter a full email address."
            mailbox(email) == mailbox(storageEmail) -> "Use a different email than the account that keeps your chats."
            else -> null
        }

    /** a.b+x@gmail.com and ab@gmail.com are one mailbox. */
    private fun mailbox(email: String): String {
        val clean = email.trim().lowercase()
        val domain = clean.substringAfterLast('@').let { if (it == "googlemail.com") "gmail.com" else it }
        val name = clean.substringBeforeLast('@').substringBefore('+')
        return "${if (domain == "gmail.com") name.replace(".", "") else name}@$domain"
    }
}
