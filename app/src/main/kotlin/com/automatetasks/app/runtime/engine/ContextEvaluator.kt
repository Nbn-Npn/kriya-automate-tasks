package com.automatetasks.app.runtime.engine

import com.automatetasks.app.core.model.AstParameterKeys
import com.automatetasks.app.core.model.ConstraintSpec
import com.automatetasks.app.core.model.LogicOperator
import com.automatetasks.app.core.model.PowerTier
import com.automatetasks.app.core.variable.ScopedVariableEngine
import java.util.Calendar

data class EvaluationReport(
    val passed: Boolean,
    val evaluatedConstraintIds: List<String>,
    val skippedHighPowerCount: Int,
)

class ContextEvaluator(
    private val variableEngine: ScopedVariableEngine,
) {

    fun evaluate(
        constraints: List<ConstraintSpec>,
        ruleId: String? = null,
        customProbe: ((ConstraintSpec) -> Boolean)? = null,
    ): EvaluationReport {
        if (constraints.isEmpty()) {
            return EvaluationReport(
                passed = true,
                evaluatedConstraintIds = emptyList(),
                skippedHighPowerCount = 0,
            )
        }

        // Kotlin's sortedBy is stable, preserving relative order within each PowerTier.
        val sorted = constraints.sortedBy { it.powerTier.ordinal }
        val evaluatedIds = ArrayList<String>(sorted.size)
        var accumulator = true

        for (index in sorted.indices) {
            val constraint = sorted[index]
            val rawResult = customProbe?.invoke(constraint) ?: evaluateDefault(constraint, ruleId)
            val effectiveValue = if (constraint.negated) !rawResult else rawResult
            evaluatedIds.add(constraint.id)

            accumulator = if (index == 0) {
                if (constraint.operator == LogicOperator.NOT) !effectiveValue else effectiveValue
            } else {
                when (constraint.operator) {
                    LogicOperator.AND -> accumulator && effectiveValue
                    LogicOperator.OR -> accumulator || effectiveValue
                    LogicOperator.XOR -> accumulator xor effectiveValue
                    LogicOperator.NOT -> accumulator && !effectiveValue
                }
            }

            if (!accumulator && index < sorted.lastIndex) {
                val remaining = sorted.subList(index + 1, sorted.size)
                val canFlipToTrue = remaining.any {
                    it.operator == LogicOperator.OR || it.operator == LogicOperator.XOR
                }
                if (!canFlipToTrue) {
                    val skippedHighPowerCount = remaining.count {
                        it.powerTier == PowerTier.TIER_2_LOW || it.powerTier == PowerTier.TIER_3_HIGH
                    }
                    return EvaluationReport(
                        passed = false,
                        evaluatedConstraintIds = evaluatedIds,
                        skippedHighPowerCount = skippedHighPowerCount,
                    )
                }
            }
        }

        return EvaluationReport(
            passed = accumulator,
            evaluatedConstraintIds = evaluatedIds,
            skippedHighPowerCount = 0,
        )
    }

    private fun evaluateDefault(constraint: ConstraintSpec, ruleId: String?): Boolean {
        val params = constraint.parameters
        return when (constraint.blockTypeKey) {
            "cnd_time_window" -> evaluateTimeWindow(params, ruleId)
            "cnd_battery_above" -> evaluateBatteryThreshold(params, ruleId, requireAbove = true)
            "cnd_battery_below" -> evaluateBatteryThreshold(params, ruleId, requireAbove = false)
            "cnd_charging" -> evaluateChargingState(params, ruleId)
            "cnd_wifi_connected", "cnd_wifi_ssid_exact" -> evaluateWifiSsid(params, ruleId)
            "cnd_app_foreground" -> evaluateForegroundPackage(params, ruleId)
            "flw_if_condition" -> evaluateExpressionParam(params, ruleId)
            else -> {
                if (params.containsKey(AstParameterKeys.BRANCH_EXPRESSION)) {
                    evaluateExpressionParam(params, ruleId)
                } else if (params.containsKey("startHour") || params.containsKey("endHour")) {
                    evaluateTimeWindow(params, ruleId)
                } else if (params.containsKey(AstParameterKeys.PACKAGE_NAME)) {
                    evaluateForegroundPackage(params, ruleId)
                } else {
                    true
                }
            }
        }
    }

    private fun evaluateTimeWindow(params: Map<String, String>, ruleId: String?): Boolean {
        val startHour = resolveParam(params, "startHour", "start_hour", ruleId)?.toIntOrNull()
        val endHour = resolveParam(params, "endHour", "end_hour", ruleId)?.toIntOrNull()
        if (startHour == null || endHour == null) return false

        val normalizedStart = startHour.coerceIn(0, 23)
        val normalizedEnd = endHour.coerceIn(0, 23)
        val currentHour = resolveParam(params, "currentHour", "hour", ruleId)?.toIntOrNull()
            ?: Calendar.getInstance().get(Calendar.HOUR_OF_DAY)

        return if (normalizedStart <= normalizedEnd) {
            currentHour in normalizedStart..normalizedEnd
        } else {
            // Handles overnight windows such as startHour=22, endHour=6.
            currentHour >= normalizedStart || currentHour <= normalizedEnd
        }
    }

    private fun evaluateBatteryThreshold(
        params: Map<String, String>,
        ruleId: String?,
        requireAbove: Boolean,
    ): Boolean {
        val threshold = resolveParam(params, "threshold", "percentage", ruleId)?.toIntOrNull()
            ?: resolveParam(params, "level", "value", ruleId)?.toIntOrNull()
            ?: resolveParam(params, "minBattery", "min_battery", ruleId)?.toIntOrNull()
            ?: return false

        val currentBattery = getSystemString(ScopedVariableEngine.SYS_BATTERY, ruleId)
            ?.toIntOrNull()
            ?: return false

        return if (requireAbove) {
            currentBattery >= threshold
        } else {
            currentBattery < threshold
        }
    }

    private fun evaluateChargingState(params: Map<String, String>, ruleId: String?): Boolean {
        val expected = resolveParam(params, "expected", "charging", ruleId)
            ?.let(::parseBooleanFlag)
            ?: true
        val actualRaw = getSystemString(ScopedVariableEngine.SYS_CHARGING, ruleId) ?: return false
        val actual = parseBooleanFlag(actualRaw) ?: return false
        return actual == expected
    }

    private fun evaluateWifiSsid(params: Map<String, String>, ruleId: String?): Boolean {
        val currentSsid = getSystemString(ScopedVariableEngine.SYS_WIFI_SSID, ruleId).orEmpty()
        val expectedSsid = resolveParam(params, "ssid", "pattern", ruleId)
            ?: resolveParam(params, "value", "wifiSsid", ruleId)

        return if (expectedSsid.isNullOrBlank()) {
            currentSsid.isNotBlank()
        } else {
            currentSsid == expectedSsid
        }
    }

    private fun evaluateForegroundPackage(params: Map<String, String>, ruleId: String?): Boolean {
        val currentPkg = getSystemString(ScopedVariableEngine.SYS_FOREGROUND_PKG, ruleId).orEmpty()
        val expectedPkg = resolveParam(params, AstParameterKeys.PACKAGE_NAME, "package", ruleId)
            ?: resolveParam(params, "value", "pkg", ruleId)

        return if (expectedPkg.isNullOrBlank()) {
            currentPkg.isNotBlank()
        } else {
            currentPkg == expectedPkg
        }
    }

    private fun evaluateExpressionParam(params: Map<String, String>, ruleId: String?): Boolean {
        val rawExpr = params[AstParameterKeys.BRANCH_EXPRESSION]?.trim().orEmpty()
        if (rawExpr.isEmpty()) return false
        return evaluateComparisonExpression(rawExpr, ruleId)
    }

    private fun evaluateComparisonExpression(rawExpr: String, ruleId: String?): Boolean {
        val operators = listOf("==", "!=", ">=", "<=", ">", "<", " contains ")
        for (op in operators) {
            val idx = rawExpr.indexOf(op)
            if (idx <= 0) continue

            val leftToken = rawExpr.substring(0, idx).trim()
            val rightToken = rawExpr.substring(idx + op.length).trim()
            val leftValue = resolveOperand(leftToken, ruleId)
            val rightValue = resolveOperand(rightToken, ruleId)

            return when (op) {
                "==" -> compareEquality(leftValue, rightValue)
                "!=" -> !compareEquality(leftValue, rightValue)
                ">=" -> compareNumbers(leftValue, rightValue) { a, b -> a >= b }
                "<=" -> compareNumbers(leftValue, rightValue) { a, b -> a <= b }
                ">" -> compareNumbers(leftValue, rightValue) { a, b -> a > b }
                "<" -> compareNumbers(leftValue, rightValue) { a, b -> a < b }
                " contains " -> leftValue.contains(rightValue, ignoreCase = false)
                else -> false
            }
        }

        val resolved = resolveOperand(rawExpr, ruleId)
        return parseBooleanFlag(resolved) ?: (resolved.isNotBlank() && resolved != "0")
    }

    private fun resolveOperand(token: String, ruleId: String?): String {
        val unquoted = stripQuotes(token)
        if (unquoted.contains("{{")) {
            return variableEngine.interpolate(unquoted, ruleId)
        }
        val directVar = variableEngine.getVariable(unquoted, ruleId)?.value
        if (directVar != null) {
            return directVar.toString()
        }
        return unquoted
    }

    private fun compareEquality(left: String, right: String): Boolean {
        val leftNum = left.toDoubleOrNull()
        val rightNum = right.toDoubleOrNull()
        if (leftNum != null && rightNum != null) {
            return leftNum == rightNum
        }
        return left == right
    }

    private inline fun compareNumbers(
        left: String,
        right: String,
        predicate: (Double, Double) -> Boolean,
    ): Boolean {
        val leftNum = left.toDoubleOrNull() ?: return false
        val rightNum = right.toDoubleOrNull() ?: return false
        return predicate(leftNum, rightNum)
    }

    private fun resolveParam(
        params: Map<String, String>,
        primaryKey: String,
        fallbackKey: String,
        ruleId: String?,
    ): String? {
        val raw = params[primaryKey] ?: params[fallbackKey] ?: return null
        val interpolated = variableEngine.interpolate(raw, ruleId).trim()
        return interpolated.ifEmpty { null }
    }

    private fun getSystemString(key: String, ruleId: String?): String? =
        variableEngine.getVariable(key, ruleId)?.value?.toString()

    private fun parseBooleanFlag(raw: String): Boolean? = when (raw.trim().lowercase()) {
        "true", "1", "yes", "on" -> true
        "false", "0", "no", "off" -> false
        else -> null
    }

    private fun stripQuotes(value: String): String {
        val trimmed = value.trim()
        if (trimmed.length >= 2) {
            val first = trimmed.first()
            val last = trimmed.last()
            if ((first == '"' && last == '"') || (first == '\'' && last == '\'')) {
                return trimmed.substring(1, trimmed.length - 1)
            }
        }
        return trimmed
    }
}
