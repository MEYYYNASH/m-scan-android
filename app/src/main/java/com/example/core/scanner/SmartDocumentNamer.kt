package com.example.core.scanner

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Suggested filename, category label (EN & KM), and matching library tags generated
 * on-device from quick OCR text or active scanner capture mode.
 */
data class SmartNamingSuggestion(
    val title: String,
    val categoryEn: String,
    val categoryKm: String,
    val suggestedTags: List<String>,
    val isConfidentMatch: Boolean
)

/**
 * Fast zero-latency on-device document classifier & smart namer supporting
 * English and Khmer documents (ID cards, receipts, Cambodian bank slips,
 * invoices, contracts, certificates, medical records, and study notes).
 */
object SmartDocumentNamer {

    private data class VendorRule(
        val label: String,
        val keywords: List<String>
    )

    private val vendorRules = listOf(
        VendorRule("ABA", listOf("aba bank", "aba pay", "abapay", "advanced bank of asia")),
        VendorRule("ACLEDA", listOf("acleda", "អេស៊ីលីដា")),
        VendorRule("Wing", listOf("wing bank", "wingpay", "វីង")),
        VendorRule("Canadia", listOf("canadia bank", "កាណាឌីយ៉ា")),
        VendorRule("ChipMong", listOf("chip mong", "ជីប ម៉ុង")),
        VendorRule("KHQR", listOf("khqr", "bakong", "បាគង")),
        VendorRule("Grab", listOf("grabfood", "grabexpress", "grab ride", "grab")),
        VendorRule("Nham24", listOf("nham24")),
        VendorRule("Foodpanda", listOf("foodpanda")),
        VendorRule("BrownCoffee", listOf("brown coffee")),
        VendorRule("Starbucks", listOf("starbucks")),
        VendorRule("Amazon", listOf("amazon"))
    )

    private val idCardKeywords = listOf(
        "national id", "identity card", "id card", "kingdom of cambodia",
        "អត្តសញ្ញាណប័ណ្ណ", "ព្រះរាជាណាចក្រកម្ពុជា"
    )
    private val passportKeywords = listOf("passport", "លិខិតឆ្លងដែន")
    private val driverLicenseKeywords = listOf("driver license", "driving license", "driver's license", "ប័ណ្ណបើកបរ")

    private val invoiceKeywords = listOf(
        "invoice", "tax invoice", "bill to", "amount due", "due date", "inv-", "inv#",
        "វិក្កយបត្រអាករ"
    )
    private val quotationKeywords = listOf("quotation", "proforma", "estimate", "សម្រង់តម្លៃ")

    private val receiptKeywords = listOf(
        "receipt", "subtotal", "grand total", "total amount", "total:", "total usd", "total khr",
        "payment successful", "transfer successful", "transaction id", "trx id", "paid", "cash",
        "change due", "vat", "វិក្កយបត្រ", "បង់ប្រាក់", "ផ្ទេរប្រាក់", "សរុប", "ប្រាក់អាប់"
    )

    private val contractKeywords = listOf(
        "contract", "agreement", "memorandum", "terms and conditions", "hereinafter",
        "lease agreement", "rental agreement", "employment", "party a", "party b",
        "កិច្ចសន្យា", "កិច្ចព្រមព្រៀង"
    )

    private val certificateKeywords = listOf(
        "certificate", "diploma", "transcript", "hereby certify", "graduation",
        "វិញ្ញាបនបត្រ", "សញ្ញាបត្រ"
    )

    private val studyKeywords = listOf(
        "chapter ", "homework", "assignment", "midterm", "final exam", "university",
        "lecture", "syllabus", "មេរៀន", "កិច្ចការផ្ទះ", "សាកលវិទ្យាល័យ"
    )

    private val medicalKeywords = listOf(
        "hospital", "clinic", "pharmacy", "prescription", "diagnosis", "patient",
        "មន្ទីរពេទ្យ", "គ្លីនិក", "វេជ្ជបញ្ជា"
    )

    fun todayDateStamp(nowMillis: Long = System.currentTimeMillis()): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMillis))

    /**
     * Classifies OCR text + capture context into a clean filename, bilingual category,
     * and suggested tags. Pure and deterministic for unit testing.
     */
    fun suggestFromText(
        ocrText: String,
        pageCount: Int = 1,
        isIdCardMode: Boolean = false,
        dateStamp: String = todayDateStamp()
    ): SmartNamingSuggestion {
        val raw = ocrText.trim()
        val lower = raw.lowercase(Locale.US)

        // 1. Explicit ID Card A4 capture mode always prioritizes ID classification
        if (isIdCardMode) {
            return when {
                containsAny(lower, passportKeywords) -> SmartNamingSuggestion(
                    title = "Passport_$dateStamp",
                    categoryEn = "Passport (A4)",
                    categoryKm = "លិខិតឆ្លងដែន (A4)",
                    suggestedTags = listOf("ID", "Personal"),
                    isConfidentMatch = true
                )
                containsAny(lower, driverLicenseKeywords) -> SmartNamingSuggestion(
                    title = "Driver_License_$dateStamp",
                    categoryEn = "Driver License (A4)",
                    categoryKm = "ប័ណ្ណបើកបរ (A4)",
                    suggestedTags = listOf("ID", "Personal"),
                    isConfidentMatch = true
                )
                else -> SmartNamingSuggestion(
                    title = "ID_Card_$dateStamp",
                    categoryEn = "ID Card (A4)",
                    categoryKm = "អត្តសញ្ញាណប័ណ្ណ (A4)",
                    suggestedTags = listOf("ID", "Personal"),
                    isConfidentMatch = true
                )
            }
        }

        // 2. Identity documents detected via OCR
        if (containsAny(lower, passportKeywords)) {
            return SmartNamingSuggestion(
                title = "Passport_$dateStamp",
                categoryEn = "Passport",
                categoryKm = "លិខិតឆ្លងដែន",
                suggestedTags = listOf("ID", "Personal"),
                isConfidentMatch = true
            )
        }
        if (containsAny(lower, driverLicenseKeywords)) {
            return SmartNamingSuggestion(
                title = "Driver_License_$dateStamp",
                categoryEn = "Driver License",
                categoryKm = "ប័ណ្ណបើកបរ",
                suggestedTags = listOf("ID", "Personal"),
                isConfidentMatch = true
            )
        }
        if (containsAny(lower, idCardKeywords)) {
            return SmartNamingSuggestion(
                title = "ID_Card_$dateStamp",
                categoryEn = "ID Card",
                categoryKm = "អត្តសញ្ញាណប័ណ្ណ",
                suggestedTags = listOf("ID", "Personal"),
                isConfidentMatch = true
            )
        }

        // 3. Invoices & Quotations (check before generic receipt because invoices often include "total")
        if (containsAny(lower, quotationKeywords)) {
            return SmartNamingSuggestion(
                title = "Quotation_$dateStamp",
                categoryEn = "Quotation",
                categoryKm = "សម្រង់តម្លៃ",
                suggestedTags = listOf("Invoice", "Finance"),
                isConfidentMatch = true
            )
        }
        if (containsAny(lower, invoiceKeywords)) {
            return SmartNamingSuggestion(
                title = "Invoice_$dateStamp",
                categoryEn = "Invoice",
                categoryKm = "វិក្កយបត្រពាណិជ្ជកម្ម",
                suggestedTags = listOf("Invoice", "Finance"),
                isConfidentMatch = true
            )
        }

        // 4. Receipts & Bank Payment Slips (with vendor detection)
        val matchedVendor = vendorRules.firstOrNull { rule -> containsAny(lower, rule.keywords) }?.label
        val isReceipt = containsAny(lower, receiptKeywords)
        if (matchedVendor != null && (isReceipt || lower.contains("usd") || lower.contains("khr") || lower.contains("$"))) {
            return SmartNamingSuggestion(
                title = "${matchedVendor}_Receipt_$dateStamp",
                categoryEn = "$matchedVendor Receipt",
                categoryKm = "វិក្កយបត្រ $matchedVendor",
                suggestedTags = listOf("Receipt", "Finance"),
                isConfidentMatch = true
            )
        }
        if (isReceipt) {
            return SmartNamingSuggestion(
                title = "Receipt_$dateStamp",
                categoryEn = "Receipt",
                categoryKm = "វិក្កយបត្រ",
                suggestedTags = listOf("Receipt", "Finance"),
                isConfidentMatch = true
            )
        }

        // 5. Contracts & Agreements
        if (containsAny(lower, contractKeywords)) {
            return SmartNamingSuggestion(
                title = "Contract_$dateStamp",
                categoryEn = "Contract",
                categoryKm = "កិច្ចសន្យា",
                suggestedTags = listOf("Contract", "Work"),
                isConfidentMatch = true
            )
        }

        // 6. Certificates, Medical, & Study Notes
        if (containsAny(lower, certificateKeywords)) {
            return SmartNamingSuggestion(
                title = "Certificate_$dateStamp",
                categoryEn = "Certificate",
                categoryKm = "វិញ្ញាបនបត្រ",
                suggestedTags = listOf("School", "Personal"),
                isConfidentMatch = true
            )
        }
        if (containsAny(lower, medicalKeywords)) {
            return SmartNamingSuggestion(
                title = "Medical_Record_$dateStamp",
                categoryEn = "Medical",
                categoryKm = "ឯកសារពេទ្យ",
                suggestedTags = listOf("Personal"),
                isConfidentMatch = true
            )
        }
        if (containsAny(lower, studyKeywords)) {
            return SmartNamingSuggestion(
                title = "Study_Notes_$dateStamp",
                categoryEn = "Study Notes",
                categoryKm = "ឯកសារសិក្សា",
                suggestedTags = listOf("School"),
                isConfidentMatch = true
            )
        }

        // 7. Clean first-line headline fallback if readable text was detected
        val headline = extractCleanHeadline(raw)
        if (headline != null) {
            return SmartNamingSuggestion(
                title = "${headline}_$dateStamp",
                categoryEn = "Smart Title",
                categoryKm = "ឈ្មោះស្វ័យប្រវត្តិ",
                suggestedTags = emptyList(),
                isConfidentMatch = true
            )
        }

        val prefix = if (pageCount > 1) "MScan_Batch" else "MScan"
        return SmartNamingSuggestion(
            title = "${prefix}_$dateStamp",
            categoryEn = "Document",
            categoryKm = "ឯកសារ",
            suggestedTags = emptyList(),
            isConfidentMatch = false
        )
    }

    private fun containsAny(text: String, keywords: List<String>): Boolean =
        keywords.any { keyword -> text.contains(keyword) }

    private fun extractCleanHeadline(raw: String): String? {
        val candidateLine = raw
            .lineSequence()
            .map { it.trim() }
            .firstOrNull { line ->
                line.length in 4..48 && line.any { ch -> ch.isLetter() }
            } ?: return null

        val sanitized = candidateLine
            .replace(Regex("""[^\p{L}\p{N}\s-]"""), " ")
            .trim()
            .replace(Regex("""\s+"""), "_")
            .take(28)
            .trim('_')

        return sanitized.takeIf { it.length >= 3 }
    }
}
