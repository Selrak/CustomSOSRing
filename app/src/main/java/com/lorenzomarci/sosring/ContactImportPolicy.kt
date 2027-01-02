package com.lorenzomarci.sosring

data class ContactPhoneOption(val number: String, val label: String)

object ContactImportPolicy {
    fun uniqueOptions(options: List<ContactPhoneOption>): List<ContactPhoneOption> = options
        .map { it.copy(number = it.number.trim(), label = it.label.trim()) }
        .filter { it.number.count(Char::isDigit) >= 4 }
        .distinctBy { PhoneUtils.normalize(it.number) }

    /** The VIP list with this person added, on one line; null if there is nothing to add. */
    fun addVip(name: String, numbers: List<String>, existing: List<VipContact>): List<VipContact>? {
        val missing = numbers.filterNot { n -> existing.any { it.has(n) } }
        if (missing.isEmpty()) return null
        val wanted = TemporaryAuthorizationPolicy.normalizeName(name)
        val known = existing.firstOrNull { v -> TemporaryAuthorizationPolicy.normalizeName(v.name) == wanted && numbers.any(v::has) }
        return if (known != null) existing.map { if (it == known) it.copy(moreNumbers = it.moreNumbers + missing) else it }
            else existing + VipContact(name.trim(), missing.first(), moreNumbers = missing.drop(1))
    }
}
