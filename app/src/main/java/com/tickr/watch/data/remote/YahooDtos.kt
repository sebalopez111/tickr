package com.tickr.watch.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * DTOs for Yahoo Finance `v8/finance/chart` responses.
 *
 * All fields are nullable with defaults because Yahoo evolves the payload without notice:
 * unknown keys are ignored (see `yahooJson`) and missing values never break parsing.
 */

@Serializable
data class ChartResponseDto(val chart: ChartEnvelopeDto)

@Serializable
data class ChartEnvelopeDto(
    val result: List<ChartResultDto>? = null,
    val error: ChartErrorDto? = null,
)

@Serializable
data class ChartErrorDto(
    val code: String? = null,
    val description: String? = null,
)

@Serializable
data class ChartResultDto(
    val meta: ChartMetaDto,
    val timestamp: List<Long>? = null,
    val indicators: IndicatorsDto? = null,
)

@Serializable
data class ChartMetaDto(
    val currency: String? = null,
    val symbol: String? = null,
    val instrumentType: String? = null,
    val regularMarketPrice: Double? = null,
    @SerialName("chartPreviousClose")
    val chartPreviousClose: Double? = null,
    val previousClose: Double? = null,
    val regularMarketTime: Long? = null,
    val marketState: String? = null,
    val longName: String? = null,
    val shortName: String? = null,
    val dataGranularity: String? = null,
    val range: String? = null,
)

@Serializable
data class IndicatorsDto(val quote: List<QuoteBarsDto>? = null)

@Serializable
data class QuoteBarsDto(
    val open: List<Double?>? = null,
    val high: List<Double?>? = null,
    val low: List<Double?>? = null,
    val close: List<Double?>? = null,
    val volume: List<Long?>? = null,
)
