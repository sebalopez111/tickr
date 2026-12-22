package com.tickr.watch.data.remote

import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

/** Yahoo Finance chart endpoint. No auth, no crumb required for `v8/finance/chart`. */
interface YahooFinanceApi {

    @GET("v8/finance/chart/{symbol}")
    suspend fun chart(
        @Path("symbol") symbol: String,
        @Query("range") range: String,
        @Query("interval") interval: String,
    ): ChartResponseDto
}
