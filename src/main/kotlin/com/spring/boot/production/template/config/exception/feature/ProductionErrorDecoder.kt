package com.spring.boot.production.template.config.exception.feature

import com.spring.boot.production.template.config.exception.ProductionException
import feign.Response
import feign.codec.ErrorDecoder
import tools.jackson.databind.json.JsonMapper
import java.lang.Exception

class ProductionErrorDecoder(
    private val jsonMapper: JsonMapper
) : ErrorDecoder {

    override fun decode(methodKey: String, response: Response): Exception {
        val bodyBytes = response.body()?.asInputStream()?.use { it.readAllBytes() }
        val body = runCatching { jsonMapper.readValue(bodyBytes, FeatureError::class.java) }.getOrNull()
        return ProductionException(
            description =  body?.let { "${it.code} ${it.message}" } ?: "С переданными параметрами возникла ошибка в FEATURE",
            request = response.request()
        )
    }
}