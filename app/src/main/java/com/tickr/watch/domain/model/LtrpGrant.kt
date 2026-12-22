package com.tickr.watch.domain.model

import kotlinx.serialization.Serializable

/**
 * One annual LTRP grant.
 *
 * @property year grant year; each grant contributes one installment to next year's payment
 *   while it falls within the active seven-year period (see `LtrpCalculator`).
 * @property amount total amount granted that year, in USD.
 * @property grantPrice MELI share price at the moment of the grant, used to convert the
 *   equity half of the grant into a number of shares.
 */
@Serializable
data class LtrpGrant(
    val year: Int,
    val amount: Double,
    val grantPrice: Double,
)
