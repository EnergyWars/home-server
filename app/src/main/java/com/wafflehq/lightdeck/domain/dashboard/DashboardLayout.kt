package com.wafflehq.lightdeck.domain.dashboard

enum class DashboardCard { CLIMATE, WINDOWS, LIGHTS, VALVE }

data class DashboardEntry(val card: DashboardCard, val visible: Boolean = true)

object DashboardItem {
    const val ALL_LIGHTS = "lights:all"
    const val THERMOSTAT_CLIMATE = "climate:thermostat"

    fun room(groupId: String) = "room:$groupId"

    fun window(address: String) = "window:$address"

    fun climate(address: String) = "climate:$address"
}

data class DashboardLayout(
    val entries: List<DashboardEntry> = DEFAULT_ORDER.map { DashboardEntry(it) },
    val hiddenItems: Set<String> = emptySet(),
) {

    val visibleCards: List<DashboardCard> get() = entries.filter { it.visible }.map { it.card }

    fun moveUp(card: DashboardCard): DashboardLayout = move(card, -1)

    fun moveDown(card: DashboardCard): DashboardLayout = move(card, 1)

    fun withVisibility(card: DashboardCard, visible: Boolean): DashboardLayout =
        copy(entries = entries.map { if (it.card == card) it.copy(visible = visible) else it })

    fun isShown(card: DashboardCard): Boolean = card in visibleCards

    fun isShown(item: String): Boolean = item !in hiddenItems

    fun withItem(item: String, shown: Boolean): DashboardLayout =
        copy(hiddenItems = if (shown) hiddenItems - item else hiddenItems + item)

    fun encode(): String {
        val cards = entries.joinToString(SEPARATOR) { it.card.name + (if (it.visible) "" else HIDDEN_SUFFIX) }
        return if (hiddenItems.isEmpty()) cards else cards + SECTION + hiddenItems.sorted().joinToString(ITEM_SEPARATOR)
    }

    private fun move(card: DashboardCard, offset: Int): DashboardLayout {
        val from = entries.indexOfFirst { it.card == card }
        val to = from + offset
        if (from < 0 || to !in entries.indices) return this
        val moved = entries.toMutableList()
        moved[from] = entries[to]
        moved[to] = entries[from]
        return copy(entries = moved)
    }

    companion object {
        private val DEFAULT_ORDER = listOf(DashboardCard.CLIMATE, DashboardCard.WINDOWS, DashboardCard.LIGHTS, DashboardCard.VALVE)
        private const val SEPARATOR = ","
        private const val HIDDEN_SUFFIX = ":hidden"
        private const val SECTION = ";"
        private const val ITEM_SEPARATOR = "|"

        fun decode(raw: String?): DashboardLayout {
            val sections = raw.orEmpty().split(SECTION, limit = 2)
            val stored = sections[0].split(SEPARATOR).mapNotNull { token ->
                val name = token.removeSuffix(HIDDEN_SUFFIX)
                DashboardCard.entries.firstOrNull { it.name == name }?.let { DashboardEntry(it, !token.endsWith(HIDDEN_SUFFIX)) }
            }.distinctBy { it.card }
            val missing = DashboardCard.entries.filter { card -> stored.none { it.card == card } }
            val hidden = sections.getOrNull(1).orEmpty().split(ITEM_SEPARATOR).filter { it.isNotBlank() }.toSet()
            return DashboardLayout(stored + missing.map { DashboardEntry(it) }, hidden)
        }
    }
}
