package com.wafflehq.lightdeck.domain.routine

import com.wafflehq.homeserver.shared.routine.ConditionDto
import com.wafflehq.homeserver.shared.routine.ConditionGroup
import com.wafflehq.homeserver.shared.routine.ConditionLogic
import com.wafflehq.homeserver.shared.routine.LogicOperator
import com.wafflehq.homeserver.shared.routine.RoutineValidator

sealed interface ConditionRow {
    val path: List<Int>
    val key: String
    val depth: Int get() = path.size - 1

    data class Leaf(override val path: List<Int>, val condition: ConditionDto, val connector: LogicOperator?) : ConditionRow {
        override val key: String get() = "leaf:" + path.joinToString(".")
    }

    data class Open(
        override val path: List<Int>,
        val group: ConditionGroup,
        val connector: LogicOperator?,
        val collapsed: Boolean = false,
    ) : ConditionRow {
        override val key: String get() = "open:" + path.joinToString(".")
    }

    data class Close(override val path: List<Int>) : ConditionRow {
        override val key: String get() = "close:" + path.joinToString(".")
    }
}

object ConditionTree {

    fun root(conditions: List<ConditionDto>): ConditionGroup {
        val single = conditions.singleOrNull()
        return if (single is ConditionGroup && single.operator != LogicOperator.ALL) single else ConditionGroup(LogicOperator.ALL, conditions)
    }

    fun conditions(root: ConditionGroup): List<ConditionDto> = when {
        root.operator == LogicOperator.ALL || root.conditions.isEmpty() -> root.conditions
        else -> listOf(root)
    }

    fun connector(operator: LogicOperator): LogicOperator = if (operator == LogicOperator.ALL) LogicOperator.ALL else LogicOperator.ANY

    fun rows(root: ConditionGroup, collapsed: List<Int>? = null): List<ConditionRow> = buildList { addRows(root, emptyList(), collapsed) }

    private fun MutableList<ConditionRow>.addRows(group: ConditionGroup, path: List<Int>, collapsed: List<Int>?) {
        group.conditions.forEachIndexed { index, child ->
            val childPath = path + index
            val connector = if (index == 0) null else connector(group.operator)
            when {
                child !is ConditionGroup -> add(ConditionRow.Leaf(childPath, child, connector))
                childPath == collapsed -> add(ConditionRow.Open(childPath, child, connector, collapsed = true))
                else -> {
                    add(ConditionRow.Open(childPath, child, connector))
                    addRows(child, childPath, collapsed)
                    add(ConditionRow.Close(childPath))
                }
            }
        }
    }

    fun rebuild(operator: LogicOperator, rows: List<ConditionRow>): ConditionGroup? {
        val stack = ArrayDeque<Pair<LogicOperator, MutableList<ConditionDto>>>()
        stack.addLast(operator to mutableListOf())
        for (row in rows) {
            when (row) {
                is ConditionRow.Leaf -> stack.last().second += row.condition
                is ConditionRow.Open -> if (row.collapsed) stack.last().second += row.group else stack.addLast(row.group.operator to mutableListOf())
                is ConditionRow.Close -> {
                    if (stack.size == 1) return null
                    val (groupOperator, children) = stack.removeLast()
                    stack.last().second += ConditionGroup(groupOperator, children)
                }
            }
        }
        return if (stack.size == 1) ConditionGroup(operator, stack.single().second) else null
    }

    fun get(root: ConditionGroup, path: List<Int>): ConditionDto? {
        var current: ConditionDto = root
        for (index in path) {
            current = (current as? ConditionGroup)?.conditions?.getOrNull(index) ?: return null
        }
        return current
    }

    fun replace(root: ConditionGroup, path: List<Int>, condition: ConditionDto): ConditionGroup =
        update(root, path) { listOf(condition) }

    fun remove(root: ConditionGroup, path: List<Int>): ConditionGroup = update(root, path) { emptyList() }

    fun unwrap(root: ConditionGroup, path: List<Int>): ConditionGroup =
        update(root, path) { node -> (node as? ConditionGroup)?.conditions ?: listOf(node) }

    fun wrap(root: ConditionGroup, path: List<Int>, operator: LogicOperator = LogicOperator.ANY): ConditionGroup =
        update(root, path) { node -> listOf(ConditionGroup(operator, listOf(node))) }

    fun setOperator(root: ConditionGroup, path: List<Int>, operator: LogicOperator): ConditionGroup =
        if (path.isEmpty()) root.copy(operator = operator) else update(root, path) { node -> listOf((node as? ConditionGroup)?.copy(operator = operator) ?: node) }

    fun append(root: ConditionGroup, groupPath: List<Int>, condition: ConditionDto): ConditionGroup {
        if (groupPath.isEmpty()) return root.copy(conditions = root.conditions + condition)
        return update(root, groupPath) { node -> listOf((node as? ConditionGroup)?.let { it.copy(conditions = it.conditions + condition) } ?: node) }
    }

    fun nesting(condition: ConditionDto): Int =
        if (condition is ConditionGroup) 1 + (condition.conditions.maxOfOrNull(::nesting) ?: 0) else 0

    fun fits(root: ConditionGroup): Boolean {
        val stored = if (root.operator == LogicOperator.ALL) root.conditions else listOf(root)
        return stored.all { nesting(it) <= RoutineValidator.MAX_GROUP_DEPTH && ConditionLogic.size(it) <= RoutineValidator.MAX_GROUP_SIZE }
    }

    private fun update(root: ConditionGroup, path: List<Int>, transform: (ConditionDto) -> List<ConditionDto>): ConditionGroup {
        if (path.isEmpty()) return root
        val index = path.first()
        val child = root.conditions.getOrNull(index) ?: return root
        val replacement = if (path.size == 1) {
            transform(child)
        } else {
            listOf((child as? ConditionGroup)?.let { update(it, path.drop(1), transform) } ?: child)
        }
        return root.copy(conditions = root.conditions.subList(0, index) + replacement + root.conditions.subList(index + 1, root.conditions.size))
    }
}
