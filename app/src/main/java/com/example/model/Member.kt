package com.example.model

data class Member(
    val id: String,
    val name: String,
    val designation: String,
    val phone: String,
    val depot: String,
    val code: String = "",
    val area: String = "",
    val isActive: Boolean = true,
    val createdAtMs: Long = System.currentTimeMillis(),
    val passwordHash: String = "",
    val isDefaultPassword: Boolean = true,
    val email: String = "",
    val address: String = "",
    val joiningDate: String = "",
    val profilePhotoPath: String = "",
    val salesAmount: Double = 0.0,
    val memberCategory: String = CATEGORY_SALES
) {
    val resolvedCategory: String
        get() = normalizeCategory(memberCategory)

    val isSalesMember: Boolean
        get() = resolvedCategory == CATEGORY_SALES

    val isDistributionMember: Boolean
        get() = resolvedCategory == CATEGORY_DISTRIBUTION

    companion object {
        const val CATEGORY_SALES = "sales"
        const val CATEGORY_DISTRIBUTION = "distribution"

        fun normalizeCategory(raw: String?): String {
            return if (raw?.trim().equals(CATEGORY_DISTRIBUTION, ignoreCase = true)) {
                CATEGORY_DISTRIBUTION
            } else {
                CATEGORY_SALES
            }
        }
    }
}
