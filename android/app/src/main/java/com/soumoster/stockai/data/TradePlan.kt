package com.soumoster.stockai.data

import kotlin.math.abs
import kotlin.math.floor

/** Never plan to buy more than this share of a typical day's trading. */
const val MAX_PARTICIPATION = 0.02

private const val RUPEES_PER_CRORE = 1e7

/** Price levels for buying at the last close, from compute_trade_plan in model.py. */
data class TradePlan(
    val entry: Double,
    val stop: Double,
    val target: Double,
    /** The stop sits just under support; otherwise it is 1.5 typical daily ranges below entry. */
    val stopAtSupport: Boolean,
    /** The target is the resistance; otherwise it is 3 typical daily ranges above entry. */
    val targetAtResistance: Boolean,
) {
    val riskPerShare: Double get() = entry - stop
    val rewardPerShare: Double get() = target - entry
    val rewardRisk: Double get() = rewardPerShare / riskPerShare
}

/** Null in rankings made before the nightly job recorded the stop and target. */
val Stock.plan: TradePlan?
    get() {
        if (price == null || stop == null || target == null) return null
        if (stop <= 0 || stop >= price || target <= price) return null
        fun same(a: Double, b: Double?) = b != null && abs(a / b - 1) < 1e-6
        return TradePlan(
            entry = price,
            stop = stop,
            target = target,
            stopAtSupport = same(stop, support?.times(0.995)),
            targetAtResistance = same(target, resistance),
        )
    }

/** Ten digits: more than anyone will type by accident. */
const val MAX_CAPITAL = 9_999_999_999

/** What the user is willing to put at stake. Defaults match the web app. */
data class Sizing(val capital: Long = 1_000_000, val riskPercent: Double = 1.0)

/** What stops the position from being any bigger. */
enum class SizeLimit { RISK, CAPITAL, LIQUIDITY }

data class Position(
    val shares: Long,
    val cost: Double,
    /** Lost if the shares are sold at the stop price. */
    val loss: Double,
    val limit: SizeLimit,
)

/**
 * Port of `position_size` in model.py: as many shares as lose [Sizing.riskPercent] of the capital
 * at the stop, but no more than the capital buys or the market can absorb. TradePlanTest
 * checks it against the Python output.
 */
fun positionSize(sizing: Sizing, entry: Double, stop: Double, tradedValueCr: Double?): Position? {
    val riskPerShare = entry - stop
    if (riskPerShare <= 0 || entry <= 0 || sizing.capital <= 0) return null
    val capital = sizing.capital.toDouble()

    var shares = floorDivide(capital * sizing.riskPercent / 100.0, riskPerShare)
    var limit = SizeLimit.RISK
    val affordable = floorDivide(capital, entry)
    if (shares > affordable) {
        shares = affordable
        limit = SizeLimit.CAPITAL
    }
    if (tradedValueCr != null && tradedValueCr > 0) {
        val absorbable = floorDivide(tradedValueCr * RUPEES_PER_CRORE * MAX_PARTICIPATION, entry)
        if (shares > absorbable) {
            shares = absorbable
            limit = SizeLimit.LIQUIDITY
        }
    }
    return Position(shares, shares * entry, shares * riskPerShare, limit)
}

/** Python's `a // b` for positive numbers. Plain division can round up to the next whole number. */
private fun floorDivide(a: Double, b: Double): Long {
    val quotient = (a - a % b) / b
    val whole = floor(quotient)
    return (if (quotient - whole > 0.5) whole + 1 else whole).toLong()
}
