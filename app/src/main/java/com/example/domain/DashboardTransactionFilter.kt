package com.example.domain

import androidx.compose.runtime.Immutable
import com.example.core.contacts.PhoneNumberNormalizer
import com.example.core.format.Formatters
import com.example.data.entity.FinancialTransactionEntity

enum class DashboardDateRangePreset(val label: String) {
    ALL("All dates"),
    TODAY("Today"),
    LAST_7_DAYS("Last 7 days"),
    LAST_30_DAYS("Last 30 days"),
    CUSTOM("Custom range")
}

@Immutable
data class DashboardTransactionFilterCriteria(
    val searchQuery: String = "",
    val datePreset: DashboardDateRangePreset = DashboardDateRangePreset.ALL,
    val customStartMillis: Long? = null,
    val customEndMillis: Long? = null,
    val selectedCategory: String? = null
) {
    val hasActiveFilter: Boolean
        get() = searchQuery.isNotBlank() ||
            datePreset != DashboardDateRangePreset.ALL ||
            selectedCategory != null
}

@Immutable
data class FilteredDashboardTransactions(
    val availableCategories: List<String> = emptyList(),
    val matchingTransactions: List<FinancialTransactionEntity> = emptyList(),
    val displayedTransactions: List<FinancialTransactionEntity> = emptyList(),
    val totalActiveCount: Int = 0,
    val filteredStats: MedicinePeriodStats = MedicinePeriodStats(0L, 0L, 0L, 0, 0),
    val isFilteringActive: Boolean = false
)

object DashboardTransactionFilter {

    fun extractCategories(transactions: List<FinancialTransactionEntity>): List<String> {
        val seen = LinkedHashMap<String, String>()
        for (tx in transactions) {
            val trimmed = tx.category.trim()
            if (trimmed.isNotEmpty()) {
                val key = trimmed.lowercase()
                seen.putIfAbsent(key, trimmed)
            }
        }
        return seen.values.sortedBy { it.lowercase() }
    }

    fun resolveDateBounds(
        preset: DashboardDateRangePreset,
        customStartMillis: Long?,
        customEndMillis: Long?,
        referenceNowMillis: Long = System.currentTimeMillis()
    ): Pair<Long, Long>? {
        return when (preset) {
            DashboardDateRangePreset.ALL -> null
            DashboardDateRangePreset.TODAY -> {
                Formatters.startOfDayMillis(referenceNowMillis) to Formatters.endOfDayMillis(referenceNowMillis)
            }
            DashboardDateRangePreset.LAST_7_DAYS -> {
                Formatters.daysAgoFromMillis(referenceNowMillis, 6) to Formatters.endOfDayMillis(referenceNowMillis)
            }
            DashboardDateRangePreset.LAST_30_DAYS -> {
                Formatters.daysAgoFromMillis(referenceNowMillis, 29) to Formatters.endOfDayMillis(referenceNowMillis)
            }
            DashboardDateRangePreset.CUSTOM -> {
                val rawStart = customStartMillis ?: customEndMillis ?: return null
                val rawEnd = customEndMillis ?: customStartMillis ?: return null
                val minTs = minOf(rawStart, rawEnd)
                val maxTs = maxOf(rawStart, rawEnd)
                Formatters.startOfDayMillis(minTs) to Formatters.endOfDayMillis(maxTs)
            }
        }
    }

    fun apply(
        allTransactions: List<FinancialTransactionEntity>,
        fallbackRecentTransactions: List<FinancialTransactionEntity>,
        criteria: DashboardTransactionFilterCriteria,
        defaultRecentLimit: Int = 8,
        referenceNowMillis: Long = System.currentTimeMillis()
    ): FilteredDashboardTransactions {
        val baseSource = if (allTransactions.isNotEmpty()) allTransactions else fallbackRecentTransactions
        val activeSorted = PartyLedgerCalculator.activeTransactions(baseSource)
            .sortedWith(
                compareByDescending<FinancialTransactionEntity> { it.transactionDate }
                    .thenByDescending { it.createdAt }
            )

        val categories = extractCategories(activeSorted)
        val bounds = resolveDateBounds(
            preset = criteria.datePreset,
            customStartMillis = criteria.customStartMillis,
            customEndMillis = criteria.customEndMillis,
            referenceNowMillis = referenceNowMillis
        )
        val cleanCategory = criteria.selectedCategory?.trim()?.takeIf { it.isNotEmpty() }
        val cleanQuery = criteria.searchQuery.trim().lowercase()
        val normPhoneQuery = PhoneNumberNormalizer.normalizedKeyOrEmpty(criteria.searchQuery)

        val matching = activeSorted.filter { tx ->
            val dateMatch = bounds == null || tx.transactionDate in bounds.first..bounds.second
            val categoryMatch = cleanCategory == null ||
                tx.category.trim().equals(cleanCategory, ignoreCase = true)
            val queryMatch = cleanQuery.isEmpty() ||
                tx.partyName.lowercase().contains(cleanQuery) ||
                tx.partyPhone.lowercase().contains(cleanQuery) ||
                tx.referenceNo.lowercase().contains(cleanQuery) ||
                tx.category.lowercase().contains(cleanQuery) ||
                tx.notes.lowercase().contains(cleanQuery) ||
                (normPhoneQuery.isNotEmpty() && PhoneNumberNormalizer.normalizedKeyOrEmpty(tx.partyPhone).contains(normPhoneQuery))
            dateMatch && categoryMatch && queryMatch
        }

        val isFiltering = criteria.hasActiveFilter
        val displayed = if (isFiltering) {
            matching
        } else if (allTransactions.isEmpty() && fallbackRecentTransactions.isNotEmpty()) {
            fallbackRecentTransactions
        } else {
            matching.take(defaultRecentLimit)
        }

        val stats = PartyLedgerCalculator.computeOverallStats(matching)

        return FilteredDashboardTransactions(
            availableCategories = categories,
            matchingTransactions = matching,
            displayedTransactions = displayed,
            totalActiveCount = activeSorted.size,
            filteredStats = stats,
            isFilteringActive = isFiltering
        )
    }

    fun categorySlug(category: String): String {
        return category.trim().lowercase()
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .ifEmpty { "general" }
    }
}
