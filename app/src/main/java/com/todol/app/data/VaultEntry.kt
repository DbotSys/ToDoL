package com.todol.app.data

enum class VaultType(val label: String, val emoji: String) {
    PASSWORD("סיסמה", "🔑"),
    SUBSCRIPTION("הרשמה / מנוי", "📝"),
    CODE("קוד / מספר", "🔢"),
    NOTE("הערה", "📄"),
}

/** One line of an entry, e.g. "שם משתמש" = "daniel". Secret values stay hidden until revealed. */
data class VaultField(val label: String, val value: String, val secret: Boolean = false)

data class VaultEntry(
    val id: Long = System.currentTimeMillis(),
    val type: VaultType = VaultType.PASSWORD,
    val title: String,
    val fields: List<VaultField> = emptyList(),
    val notes: String = "",
    val pinned: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

/** Starting fields for a new entry of this type (the user can add, rename and remove fields). */
fun VaultType.template(): List<VaultField> = when (this) {
    VaultType.PASSWORD -> listOf(
        VaultField("אתר / אפליקציה", ""),
        VaultField("שם משתמש / אימייל", ""),
        VaultField("סיסמה", "", secret = true),
    )
    VaultType.SUBSCRIPTION -> listOf(
        VaultField("שירות / אתר", ""),
        VaultField("אימייל / שם משתמש", ""),
        VaultField("סיסמה", "", secret = true),
        VaultField("תאריך הרשמה", ""),
        VaultField("חידוש / מחיר", ""),
    )
    VaultType.CODE -> listOf(
        VaultField("קוד", "", secret = true),
        VaultField("למה זה?", ""),
    )
    VaultType.NOTE -> emptyList()
}
