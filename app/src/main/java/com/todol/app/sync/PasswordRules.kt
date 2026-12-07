package com.todol.app.sync

/** Rules for the account password. It protects the vault, so it has to be hard to guess. */
object PasswordRules {
    const val MIN_LENGTH = 10

    private val COMMON = setOf(
        "1234567890", "0123456789", "12345678910", "0987654321", "1111111111", "0000000000",
        "password", "password1", "password12", "password123", "passw0rd123", "qwertyuiop", "qwerty12345",
        "qwerty123456", "1q2w3e4r5t", "iloveyou12", "abcdefghij", "abcd123456", "asdfghjkl1", "letmein123",
        "welcome123", "admin12345", "israel1234", "israel12345",
    )

    /** A message in Hebrew explaining what is wrong, or null when the password is acceptable. */
    fun problem(password: String, username: String): String? {
        if (password.length < MIN_LENGTH) return "הסיסמה צריכה להכיל לפחות $MIN_LENGTH תווים"
        val lower = password.lowercase()
        val user = username.trim().lowercase()
        if (user.length >= 3 && lower.contains(user)) return "הסיסמה לא יכולה להכיל את שם המשתמש"
        if (lower in COMMON) return "זאת סיסמה נפוצה מאוד, בחר סיסמה אחרת"
        if (password.toSet().size <= 3) return "הסיסמה חוזרת על עצמה, הוסף עוד תווים שונים"
        if (password.all { it.isDigit() }) return "הוסף גם אותיות לסיסמה, לא רק ספרות"
        return null
    }

    /** 0 (weak) .. 4 (strong), just for the indicator under the field. */
    fun strength(password: String): Int {
        if (password.isEmpty()) return 0
        var classes = 0
        if (password.any { it.isLowerCase() }) classes++
        if (password.any { it.isUpperCase() }) classes++
        if (password.any { it.isDigit() }) classes++
        if (password.any { !it.isLetterOrDigit() }) classes++
        if (password.any { it.code > 0x590 && it.code < 0x5FF }) classes++ // Hebrew letters count as another alphabet
        val bits = password.length * (1 + classes)
        return when {
            password.length < MIN_LENGTH -> 0
            bits < 40 -> 1
            bits < 60 -> 2
            bits < 90 -> 3
            else -> 4
        }
    }
}
