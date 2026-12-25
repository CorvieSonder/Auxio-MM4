/*
 * Copyright (c) 2026 Auxio Project
 * SmartRuleAdapter.kt is part of Auxio.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
 
package org.oxycblt.auxio.music.smart

import android.annotation.SuppressLint
import android.content.Context
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.core.view.updatePaddingRelative
import androidx.recyclerview.widget.RecyclerView
import org.oxycblt.auxio.R
import org.oxycblt.auxio.databinding.ItemSmartAddBinding
import org.oxycblt.auxio.databinding.ItemSmartRuleBinding
import org.oxycblt.auxio.util.context
import org.oxycblt.auxio.util.inflater

/** A row of the rule list in [SmartEditorFragment]. */
sealed interface SmartRow {
    /** The path of the rule, see [SmartEditorViewModel]. */
    val path: List<Int>

    /** Whether the rule or a group around it is turned off. */
    val isOff: Boolean

    /** Shows a group or a condition. The rules of a group follow it. */
    data class Rule(
        override val path: List<Int>,
        override val isOff: Boolean,
        val rule: SmartRule,
    ) : SmartRow

    /** Adds rules to the group at [path]. */
    data class Add(override val path: List<Int>, override val isOff: Boolean) : SmartRow
}

/** List the rows for a group and everything in it. */
fun SmartRule.Group.toRows(path: List<Int> = listOf(), isOff: Boolean = false): List<SmartRow> {
    val rows = mutableListOf<SmartRow>()
    val groupOff = isOff || disabled
    rows.add(SmartRow.Rule(path, groupOff, this))
    rules.forEachIndexed { index, rule ->
        val rulePath = path + index
        when (rule) {
            is SmartRule.Group -> rows.addAll(rule.toRows(rulePath, groupOff))
            is SmartRule.Condition ->
                rows.add(SmartRow.Rule(rulePath, groupOff || rule.disabled, rule))
        }
    }
    rows.add(SmartRow.Add(path, groupOff))
    return rows
}

/** Shows [SmartRow]s, indented by how deep they are nested. */
class SmartRuleAdapter(private val listener: Listener) :
    RecyclerView.Adapter<RecyclerView.ViewHolder>() {
    private var rows = listOf<SmartRow>()

    override fun getItemCount() = rows.size

    override fun getItemViewType(position: Int) =
        when (rows[position]) {
            is SmartRow.Rule -> R.layout.item_smart_rule
            is SmartRow.Add -> R.layout.item_smart_add
        }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = parent.context.inflater
        return if (viewType == R.layout.item_smart_rule) {
            RuleViewHolder(ItemSmartRuleBinding.inflate(inflater, parent, false))
        } else {
            AddViewHolder(ItemSmartAddBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = rows[position]) {
            is SmartRow.Rule -> (holder as RuleViewHolder).bind(row, listener)
            is SmartRow.Add -> (holder as AddViewHolder).bind(row, listener)
        }
    }

    /** Replace the shown rows. */
    @SuppressLint("NotifyDataSetChanged")
    fun update(newRows: List<SmartRow>) {
        // The path of every row can change with a single edit, so there is nothing to keep.
        rows = newRows
        notifyDataSetChanged()
    }

    /** A listener for taps in the list. */
    interface Listener {
        /** Called when a rule was tapped. */
        fun onOpenRule(row: SmartRow.Rule)

        /** Called when the menu button of a rule was tapped. */
        fun onOpenRuleMenu(row: SmartRow.Rule, anchor: View)

        /** Called when a condition should be added to a group. */
        fun onAddCondition(row: SmartRow.Add)

        /** Called when a group should be added to a group. */
        fun onAddGroup(row: SmartRow.Add)
    }

    private class RuleViewHolder(private val binding: ItemSmartRuleBinding) :
        RecyclerView.ViewHolder(binding.root) {
        fun bind(row: SmartRow.Rule, listener: Listener) {
            val context = binding.context
            // The rules of a group are one level deeper than the group itself.
            binding.root.indent(row.path.size)
            val description = context.describe(row.rule)
            binding.smartRuleText.text = description
            binding.smartRuleText.setTextAppearance(
                if (row.rule is SmartRule.Group) R.style.TextAppearance_Auxio_TitleMedium
                else R.style.TextAppearance_Auxio_BodyLarge,
            )
            binding.smartRuleOff.isVisible = row.rule.disabled
            binding.root.alpha = if (row.isOff) OFF_ALPHA else 1f
            binding.root.setOnClickListener { listener.onOpenRule(row) }
            // The outermost group always exists.
            binding.smartRuleMenu.isVisible = row.path.isNotEmpty()
            binding.smartRuleMenu.contentDescription =
                context.getString(R.string.desc_smart_rule_menu, description)
            binding.smartRuleMenu.setOnClickListener { listener.onOpenRuleMenu(row, it) }
        }
    }

    private class AddViewHolder(private val binding: ItemSmartAddBinding) :
        RecyclerView.ViewHolder(binding.root) {
        fun bind(row: SmartRow.Add, listener: Listener) {
            binding.root.indent(row.path.size + 1)
            binding.root.alpha = if (row.isOff) OFF_ALPHA else 1f
            binding.smartAddCondition.setOnClickListener { listener.onAddCondition(row) }
            binding.smartAddGroup.setOnClickListener { listener.onAddGroup(row) }
        }
    }

    private companion object {
        const val OFF_ALPHA = 0.5f

        fun View.indent(depth: Int) {
            val step = resources.getDimensionPixelSize(R.dimen.spacing_mid_large)
            val start = resources.getDimensionPixelSize(R.dimen.spacing_medium)
            // Deeply nested rules still need room for their text.
            updatePaddingRelative(start = start + step * depth.coerceAtMost(6))
        }
    }
}

/** Describe a [SmartRule] in one line, such as "Genre is Rock, Pop". */
fun Context.describe(rule: SmartRule): String =
    when (rule) {
        is SmartRule.Group ->
            getString(
                if (rule.mode == SmartRule.Mode.ALL) R.string.lbl_smart_all
                else R.string.lbl_smart_any,
            )
        is SmartRule.Condition -> {
            val field = getString(rule.field.nameRes)
            val operator = getString(rule.operator.nameRes)
            if (rule.values.isEmpty()) {
                getString(R.string.fmt_smart_condition_short, field, operator)
            } else {
                getString(
                    R.string.fmt_smart_condition,
                    field,
                    operator,
                    rule.values.joinToString(", "),
                )
            }
        }
    }

/** The string resource of the name of a [SmartField]. */
val SmartField.nameRes: Int
    get() =
        when (this) {
            SmartField.GENRE -> R.string.lbl_genre
            SmartField.GROUPING -> R.string.lbl_grouping
        }

/** The string resource of the name of a [SmartOperator]. */
val SmartOperator.nameRes: Int
    get() =
        when (this) {
            SmartOperator.IS -> R.string.lbl_op_is
            SmartOperator.IS_NOT -> R.string.lbl_op_is_not
            SmartOperator.CONTAINS -> R.string.lbl_op_contains
            SmartOperator.NOT_CONTAINS -> R.string.lbl_op_not_contains
            SmartOperator.STARTS_WITH -> R.string.lbl_op_starts_with
            SmartOperator.NOT_STARTS_WITH -> R.string.lbl_op_not_starts_with
            SmartOperator.IS_MISSING -> R.string.lbl_op_is_missing
            SmartOperator.IS_PRESENT -> R.string.lbl_op_is_present
        }
