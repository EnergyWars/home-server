package com.wafflehq.lightdeck.domain.routine

import com.wafflehq.homeserver.shared.routine.Comparison
import com.wafflehq.homeserver.shared.heating.ConditionResult
import com.wafflehq.homeserver.shared.routine.ConditionDto
import com.wafflehq.homeserver.shared.routine.ConditionGroup
import com.wafflehq.homeserver.shared.routine.ConditionLogic
import com.wafflehq.homeserver.shared.routine.ContactCondition
import com.wafflehq.homeserver.shared.routine.DayPhase
import com.wafflehq.homeserver.shared.routine.DayPhaseCondition
import com.wafflehq.homeserver.shared.routine.LogicOperator
import com.wafflehq.homeserver.shared.routine.RoutineValidator
import com.wafflehq.homeserver.shared.routine.TemperatureCondition
import com.wafflehq.homeserver.shared.routine.TemperatureSource
import com.wafflehq.homeserver.shared.routine.TimeWindowCondition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConditionTreeTest {

    private val morning = TimeWindowCondition("07:00", "12:00")
    private val night = TimeWindowCondition("23:00", "01:00")
    private val below24 = TemperatureCondition(TemperatureSource.BLE_SENSOR, "sensor", Comparison.BELOW, 24.0)
    private val below10 = TemperatureCondition(TemperatureSource.BLE_SENSOR, "sensor", Comparison.BELOW, 10.0)
    private val windowClosed = ContactCondition("window", open = false)
    private val dark = DayPhaseCondition(DayPhase.DARK)

    private val example = ConditionGroup(
        LogicOperator.ALL,
        listOf(
            ConditionGroup(LogicOperator.ANY, listOf(ConditionGroup(LogicOperator.ALL, listOf(morning, below24)), below10, night)),
            windowClosed,
        ),
    )

    @Test
    fun `root reads stored conditions`() {
        assertEquals(ConditionGroup(LogicOperator.ALL, listOf(dark, windowClosed)), ConditionTree.root(listOf(dark, windowClosed)))
        assertEquals(ConditionGroup(LogicOperator.ALL), ConditionTree.root(emptyList()))
        val anyRoot = ConditionGroup(LogicOperator.ANY, listOf(dark, windowClosed))
        assertEquals(anyRoot, ConditionTree.root(listOf(anyRoot)))
        val allGroup = ConditionGroup(LogicOperator.ALL, listOf(dark))
        assertEquals(ConditionGroup(LogicOperator.ALL, listOf(allGroup)), ConditionTree.root(listOf(allGroup)))
    }

    @Test
    fun `conditions store root operator by wrapping`() {
        assertEquals(listOf(dark, windowClosed), ConditionTree.conditions(ConditionGroup(LogicOperator.ALL, listOf(dark, windowClosed))))
        val none = ConditionGroup(LogicOperator.NONE, listOf(dark))
        assertEquals(listOf(none), ConditionTree.conditions(none))
        assertEquals(emptyList<ConditionDto>(), ConditionTree.conditions(ConditionGroup(LogicOperator.ANY)))
        listOf(LogicOperator.ALL, LogicOperator.ANY, LogicOperator.NONE).forEach { operator ->
            val root = ConditionGroup(operator, listOf(dark, windowClosed))
            assertEquals(root, ConditionTree.root(ConditionTree.conditions(root)))
        }
    }

    @Test
    fun `rows show brackets and connectors`() {
        val rows = ConditionTree.rows(example)

        assertEquals(
            listOf(
                ConditionRow.Open(listOf(0), example.conditions[0] as ConditionGroup, null),
                ConditionRow.Open(listOf(0, 0), ConditionGroup(LogicOperator.ALL, listOf(morning, below24)), null),
                ConditionRow.Leaf(listOf(0, 0, 0), morning, null),
                ConditionRow.Leaf(listOf(0, 0, 1), below24, LogicOperator.ALL),
                ConditionRow.Close(listOf(0, 0)),
                ConditionRow.Leaf(listOf(0, 1), below10, LogicOperator.ANY),
                ConditionRow.Leaf(listOf(0, 2), night, LogicOperator.ANY),
                ConditionRow.Close(listOf(0)),
                ConditionRow.Leaf(listOf(1), windowClosed, LogicOperator.ALL),
            ),
            rows,
        )
        assertEquals(listOf(0, 1, 2, 2, 1, 1, 1, 0, 0), rows.map { it.depth })
        assertEquals(rows.size, rows.map { it.key }.toSet().size)
        assertEquals(listOf("open:0", "leaf:0.0.0", "close:0.0"), listOf(rows[0].key, rows[2].key, rows[4].key))
    }

    @Test
    fun `none group joins children with or`() {
        val rows = ConditionTree.rows(ConditionGroup(LogicOperator.NONE, listOf(dark, windowClosed)))

        assertEquals(LogicOperator.ANY, (rows[1] as ConditionRow.Leaf).connector)
        assertEquals(LogicOperator.ALL, ConditionTree.connector(LogicOperator.ALL))
        assertEquals(LogicOperator.ANY, ConditionTree.connector(LogicOperator.NONE))
    }

    @Test
    fun `collapsed group is a single row`() {
        val rows = ConditionTree.rows(example, collapsed = listOf(0))

        assertEquals(2, rows.size)
        assertEquals(ConditionRow.Open(listOf(0), example.conditions[0] as ConditionGroup, null, collapsed = true), rows[0])
    }

    @Test
    fun `rebuild restores the tree`() {
        assertEquals(example, ConditionTree.rebuild(LogicOperator.ALL, ConditionTree.rows(example)))
        assertEquals(example, ConditionTree.rebuild(LogicOperator.ALL, ConditionTree.rows(example, collapsed = listOf(0, 0))))
        assertEquals(ConditionGroup(LogicOperator.ANY), ConditionTree.rebuild(LogicOperator.ANY, emptyList()))
    }

    @Test
    fun `moving a leaf into brackets nests it`() {
        val rows = ConditionTree.rows(example).toMutableList()
        val window = rows.removeAt(8)
        rows.add(4, window)

        val rebuilt = ConditionTree.rebuild(LogicOperator.ALL, rows)

        val inner = ConditionGroup(LogicOperator.ALL, listOf(morning, below24, windowClosed))
        assertEquals(ConditionGroup(LogicOperator.ALL, listOf(ConditionGroup(LogicOperator.ANY, listOf(inner, below10, night)))), rebuilt)
    }

    @Test
    fun `moving a leaf after the closing bracket takes it out`() {
        val rows = ConditionTree.rows(example).toMutableList()
        val nightRow = rows.removeAt(6)
        rows.add(7, nightRow)

        val rebuilt = ConditionTree.rebuild(LogicOperator.ALL, rows)

        val outer = ConditionGroup(LogicOperator.ANY, listOf(ConditionGroup(LogicOperator.ALL, listOf(morning, below24)), below10))
        assertEquals(ConditionGroup(LogicOperator.ALL, listOf(outer, night, windowClosed)), rebuilt)
    }

    @Test
    fun `moving a collapsed group moves its content`() {
        val rows = ConditionTree.rows(example, collapsed = listOf(0, 0)).toMutableList()
        val group = rows.removeAt(1)
        rows.add(rows.size, group)

        val rebuilt = ConditionTree.rebuild(LogicOperator.ALL, rows)

        val inner = ConditionGroup(LogicOperator.ALL, listOf(morning, below24))
        assertEquals(ConditionGroup(LogicOperator.ALL, listOf(ConditionGroup(LogicOperator.ANY, listOf(below10, night)), windowClosed, inner)), rebuilt)
    }

    @Test
    fun `unbalanced rows are rejected`() {
        val rows = ConditionTree.rows(example)

        assertNull(ConditionTree.rebuild(LogicOperator.ALL, listOf(rows[7]) + rows.filterIndexed { index, _ -> index != 7 }))
        assertNull(ConditionTree.rebuild(LogicOperator.ALL, rows.take(3)))
    }

    @Test
    fun `get finds nodes by path`() {
        assertEquals(example, ConditionTree.get(example, emptyList()))
        assertEquals(below24, ConditionTree.get(example, listOf(0, 0, 1)))
        assertNull(ConditionTree.get(example, listOf(5)))
        assertNull(ConditionTree.get(example, listOf(1, 0)))
    }

    @Test
    fun `replace and remove work on nested paths`() {
        val replaced = ConditionTree.replace(example, listOf(0, 0, 1), dark)
        assertEquals(dark, ConditionTree.get(replaced, listOf(0, 0, 1)))

        val removed = ConditionTree.remove(example, listOf(0, 1))
        assertEquals(listOf(ConditionGroup(LogicOperator.ALL, listOf(morning, below24)), night), (ConditionTree.get(removed, listOf(0)) as ConditionGroup).conditions)

        assertEquals(example, ConditionTree.remove(example, emptyList()))
        assertEquals(example, ConditionTree.remove(example, listOf(9)))
        assertEquals(example, ConditionTree.remove(example, listOf(1, 0)))
    }

    @Test
    fun `wrap and unwrap brackets`() {
        val wrapped = ConditionTree.wrap(example, listOf(1))
        assertEquals(ConditionGroup(LogicOperator.ANY, listOf(windowClosed)), ConditionTree.get(wrapped, listOf(1)))
        assertEquals(ConditionGroup(LogicOperator.ALL, listOf(dark)), ConditionTree.get(ConditionTree.wrap(example, listOf(1), LogicOperator.ALL).let { ConditionTree.replace(it, listOf(1, 0), dark) }, listOf(1)))

        val unwrapped = ConditionTree.unwrap(example, listOf(0, 0))
        assertEquals(listOf(morning, below24, below10, night), (ConditionTree.get(unwrapped, listOf(0)) as ConditionGroup).conditions)
        assertEquals(example, ConditionTree.unwrap(example, listOf(1)))
    }

    @Test
    fun `set operator and append`() {
        assertEquals(LogicOperator.ANY, ConditionTree.setOperator(example, emptyList(), LogicOperator.ANY).operator)
        val none = ConditionTree.setOperator(example, listOf(0, 0), LogicOperator.NONE)
        assertEquals(LogicOperator.NONE, (ConditionTree.get(none, listOf(0, 0)) as ConditionGroup).operator)
        assertEquals(example, ConditionTree.setOperator(example, listOf(1), LogicOperator.ANY))

        assertEquals(dark, ConditionTree.get(ConditionTree.append(example, emptyList(), dark), listOf(2)))
        assertEquals(dark, ConditionTree.get(ConditionTree.append(example, listOf(0, 0), dark), listOf(0, 0, 2)))
        assertEquals(example, ConditionTree.append(example, listOf(1), dark))
    }

    @Test
    fun `fits respects validator limits`() {
        assertEquals(0, ConditionTree.nesting(dark))
        assertEquals(2, ConditionTree.nesting(example.conditions[0]))
        assertTrue(ConditionTree.fits(example))

        var deep: ConditionDto = dark
        repeat(RoutineValidator.MAX_GROUP_DEPTH) { deep = ConditionGroup(LogicOperator.ALL, listOf(deep)) }
        assertTrue(ConditionTree.fits(ConditionGroup(LogicOperator.ALL, listOf(deep))))
        assertFalse(ConditionTree.fits(ConditionGroup(LogicOperator.ANY, listOf(deep))))
        assertFalse(ConditionTree.fits(ConditionGroup(LogicOperator.ALL, listOf(ConditionGroup(LogicOperator.ALL, listOf(deep))))))

        val large = ConditionGroup(LogicOperator.ANY, List(RoutineValidator.MAX_GROUP_SIZE) { dark })
        assertFalse(ConditionTree.fits(ConditionGroup(LogicOperator.ALL, listOf(large))))
        assertTrue(ConditionTree.fits(ConditionGroup(LogicOperator.ALL, List(RoutineValidator.MAX_GROUP_SIZE) { dark })))
    }

    @Test
    fun `example formula evaluates like the user expects`() {
        val stored = ConditionTree.conditions(example)
        val values = mapOf<ConditionDto, Boolean>(morning to false, below24 to true, below10 to false, night to true, windowClosed to true)
        fun evaluate(condition: ConditionDto): ConditionResult = when (condition) {
            is ConditionGroup -> ConditionLogic.evaluate(condition) { evaluate(it) }
            else -> if (values.getValue(condition)) ConditionResult.MET else ConditionResult.NOT_MET
        }

        assertEquals(ConditionResult.MET, ConditionLogic.evaluate(ConditionGroup(LogicOperator.ALL, stored)) { evaluate(it) })
        assertNull(RoutineValidator.conditionIssue(stored[0]))
    }
}
