package com.tickr.watch.data.remote

/** Yahoo-level failure: the envelope carried an error or no result. */
class YahooException(
    val code: String?,
    message: String,
) : Exception(message)
