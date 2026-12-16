package com.cairn.app.domain

/**
 * Pure vCard 3.0 encode/parse for Import/Export Contacts.
 *
 * Deliberately dependency-free so it is unit-testable on the JVM.
 * Supported properties: FN, N, TEL, EMAIL, ADR, NOTE and a Cairn
 * X-CAIRN-FAVORITE flag. PHOTO (and anything else) is skipped on
 * import rather than guessed at.
 */
data class VCardPhone(val number: String, val label: String = "mobile")

data class VCardEmail(val address: String, val label: String = "other")

data class VCardAddress(
    val street: String? = null,
    val city: String? = null,
    val region: String? = null,
    val postalCode: String? = null,
    val country: String? = null,
    val label: String = "home"
)

data class VCardContact(
    val displayName: String,
    val firstName: String? = null,
    val lastName: String? = null,
    val phones: List<VCardPhone> = emptyList(),
    val emails: List<VCardEmail> = emptyList(),
    val addresses: List<VCardAddress> = emptyList(),
    val note: String? = null,
    val isFavorite: Boolean = false
)

object VCard {

    /** Serialize contacts as a .vcf document (CRLF line endings, folded). */
    fun encode(contacts: List<VCardContact>): String {
        val out = StringBuilder()
        for (contact in contacts) {
            val lines = mutableListOf<String>()
            lines += "BEGIN:VCARD"
            lines += "VERSION:3.0"
            lines += "FN:${escape(contact.displayName)}"
            val first = contact.firstName ?: contact.displayName.substringBefore(' ').takeIf { it.isNotBlank() }
            val last = contact.lastName
                ?: contact.displayName.substringAfter(' ', "").takeIf { it.isNotBlank() }
            lines += "N:${escape(last.orEmpty())};${escape(first.orEmpty())};;;"
            for (phone in contact.phones) {
                lines += "TEL;TYPE=${typeForLabel(phone.label)}:${escape(phone.number)}"
            }
            for (email in contact.emails) {
                lines += "EMAIL;TYPE=${typeForLabel(email.label)}:${escape(email.address)}"
            }
            for (address in contact.addresses) {
                // ADR components: PO box;extended;street;city;region;postal;country
                val parts = listOf(
                    "", "",
                    escape(address.street.orEmpty()),
                    escape(address.city.orEmpty()),
                    escape(address.region.orEmpty()),
                    escape(address.postalCode.orEmpty()),
                    escape(address.country.orEmpty())
                )
                lines += "ADR;TYPE=${typeForLabel(address.label)}:${parts.joinToString(";")}"
            }
            contact.note?.takeIf { it.isNotBlank() }?.let { lines += "NOTE:${escape(it)}" }
            if (contact.isFavorite) lines += "X-CAIRN-FAVORITE:1"
            lines += "END:VCARD"
            for (line in lines) out.append(fold(line)).append("\r\n")
        }
        return out.toString()
    }

    /** Parse a .vcf document. Malformed cards / nameless entries are skipped. */
    fun parse(text: String): List<VCardContact> {
        val contacts = mutableListOf<VCardContact>()
        var inCard = false
        var name: String? = null
        var first: String? = null
        var last: String? = null
        var note: String? = null
        var favorite = false
        val phones = mutableListOf<VCardPhone>()
        val emails = mutableListOf<VCardEmail>()
        val addresses = mutableListOf<VCardAddress>()

        fun reset() {
            name = null; first = null; last = null; note = null; favorite = false
            phones.clear(); emails.clear(); addresses.clear()
        }

        for (rawLine in unfold(text)) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            val colon = line.indexOf(':')
            if (colon < 0) continue
            val head = line.substring(0, colon)
            var value = line.substring(colon + 1)
            val segments = head.split(';')
            // Strip group prefix like "item1.TEL" (Apple exports).
            val property = segments.first().substringAfterLast('.').uppercase()
            val params = segments.drop(1).map { it.uppercase() }
            val type = params.firstOrNull { it.startsWith("TYPE=") }
                ?.substringAfter('=')?.substringBefore(',')
                ?: params.firstOrNull { it in KNOWN_TYPES }
            if (params.any { it.contains("QUOTED-PRINTABLE") }) {
                value = decodeQuotedPrintable(value)
            }

            when (property) {
                "BEGIN" -> if (value.equals("VCARD", ignoreCase = true)) {
                    inCard = true; reset()
                }
                "END" -> if (value.equals("VCARD", ignoreCase = true) && inCard) {
                    val display = name?.takeIf { it.isNotBlank() }
                        ?: listOfNotNull(first, last).joinToString(" ").takeIf { it.isNotBlank() }
                    if (display != null) {
                        contacts += VCardContact(
                            displayName = display,
                            firstName = first?.takeIf { it.isNotBlank() },
                            lastName = last?.takeIf { it.isNotBlank() },
                            phones = phones.distinctBy { it.number.filter(Char::isDigit) },
                            emails = emails.distinctBy { it.address.lowercase() },
                            addresses = addresses.toList(),
                            note = note?.takeIf { it.isNotBlank() },
                            isFavorite = favorite
                        )
                    }
                    inCard = false
                }
                "FN" -> if (inCard) name = unescape(value).trim()
                "N" -> if (inCard) {
                    val parts = splitEscaped(value)
                    last = parts.getOrNull(0)?.let(::unescape)?.trim()
                    first = parts.getOrNull(1)?.let(::unescape)?.trim()
                }
                "TEL" -> if (inCard) {
                    val number = unescape(value).trim()
                    if (number.isNotEmpty()) phones += VCardPhone(number, labelForType(type, "mobile"))
                }
                "EMAIL" -> if (inCard) {
                    val address = unescape(value).trim()
                    if (address.isNotEmpty()) emails += VCardEmail(address, labelForType(type, "other"))
                }
                "ADR" -> if (inCard) {
                    val parts = splitEscaped(value).map { unescape(it).trim().takeIf { s -> s.isNotEmpty() } }
                    val address = VCardAddress(
                        street = listOfNotNull(parts.getOrNull(0), parts.getOrNull(1), parts.getOrNull(2))
                            .joinToString(", ").takeIf { it.isNotEmpty() },
                        city = parts.getOrNull(3),
                        region = parts.getOrNull(4),
                        postalCode = parts.getOrNull(5),
                        country = parts.getOrNull(6),
                        label = labelForType(type, "home")
                    )
                    if (listOf(address.street, address.city, address.region, address.postalCode, address.country)
                            .any { it != null }
                    ) addresses += address
                }
                "NOTE" -> if (inCard) note = unescape(value).trim()
                "X-CAIRN-FAVORITE" -> if (inCard) favorite = value.trim() == "1" ||
                    value.trim().equals("true", ignoreCase = true)
                // PHOTO and everything else: intentionally skipped.
                else -> Unit
            }
        }
        return contacts
    }

    private val KNOWN_TYPES = setOf("CELL", "MOBILE", "HOME", "WORK", "OTHER", "INTERNET")

    private fun typeForLabel(label: String): String = when (label.lowercase()) {
        "mobile", "cell" -> "CELL"
        "home" -> "HOME"
        "work" -> "WORK"
        else -> "OTHER"
    }

    private fun labelForType(type: String?, default: String): String = when (type?.uppercase()) {
        "CELL", "MOBILE" -> "mobile"
        "HOME" -> "home"
        "WORK" -> "work"
        "OTHER", "INTERNET" -> "other"
        else -> default
    }

    private fun escape(value: String): String = value
        .replace("\\", "\\\\")
        .replace("\r\n", "\\n")
        .replace("\n", "\\n")
        .replace(",", "\\,")
        .replace(";", "\\;")

    private fun unescape(value: String): String {
        val out = StringBuilder()
        var i = 0
        while (i < value.length) {
            val c = value[i]
            if (c == '\\' && i + 1 < value.length) {
                when (value[i + 1]) {
                    'n', 'N' -> out.append('\n')
                    else -> out.append(value[i + 1])
                }
                i += 2
            } else {
                out.append(c); i++
            }
        }
        return out.toString()
    }

    /** Split on unescaped ';' (structured values like N and ADR). */
    private fun splitEscaped(value: String): List<String> {
        val parts = mutableListOf<String>()
        val current = StringBuilder()
        var i = 0
        while (i < value.length) {
            val c = value[i]
            if (c == '\\' && i + 1 < value.length) {
                current.append(c).append(value[i + 1]); i += 2
            } else if (c == ';') {
                parts += current.toString(); current.clear(); i++
            } else {
                current.append(c); i++
            }
        }
        parts += current.toString()
        return parts
    }

    /** Fold lines longer than 75 chars: CRLF + single space continuation. */
    private fun fold(line: String): String {
        if (line.length <= 75) return line
        val out = StringBuilder()
        var index = 0
        var firstChunk = true
        while (index < line.length) {
            val size = if (firstChunk) 75 else 74
            val end = minOf(index + size, line.length)
            if (!firstChunk) out.append("\r\n ")
            out.append(line, index, end)
            index = end
            firstChunk = false
        }
        return out.toString()
    }

    private fun unfold(text: String): List<String> {
        val lines = mutableListOf<String>()
        for (raw in text.split("\r\n", "\n", "\r")) {
            if ((raw.startsWith(' ') || raw.startsWith('\t')) && lines.isNotEmpty()) {
                lines[lines.lastIndex] = lines.last() + raw.substring(1)
            } else {
                lines += raw
            }
        }
        return lines
    }

    private fun decodeQuotedPrintable(value: String): String {
        val bytes = mutableListOf<Byte>()
        var i = 0
        while (i < value.length) {
            val c = value[i]
            if (c == '=' && i + 2 < value.length) {
                val hex = value.substring(i + 1, i + 3)
                val byte = hex.toIntOrNull(16)
                if (byte != null) {
                    bytes += byte.toByte(); i += 3; continue
                }
            }
            if (c == '_') bytes += ' '.code.toByte() else bytes += c.code.toByte()
            i++
        }
        return String(bytes.toByteArray(), Charsets.UTF_8)
    }
}
