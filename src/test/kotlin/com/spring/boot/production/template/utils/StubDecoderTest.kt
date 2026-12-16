package com.spring.boot.production.template.utils

import com.spring.boot.production.template.utils.UtilsTest.Companion.jsonMapperMock
import feign.Response
import feign.codec.Decoder
import tools.jackson.databind.json.JsonMapper
import java.lang.reflect.Type

class StubDecoderTest: Decoder {
    private val jsonMapper: JsonMapper = jsonMapperMock()

    override fun decode(response: Response, type: Type): Any? {
        return jsonMapper.readValue(response.body().asInputStream().use { it.readAllBytes() }, jsonMapper.constructType(type))
    }
}