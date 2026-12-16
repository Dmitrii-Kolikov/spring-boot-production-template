package com.spring.boot.production.template.utils

import com.spring.boot.production.template.utils.UtilsTest.Companion.jsonMapperMock
import feign.RequestTemplate
import feign.Util
import feign.codec.EncodeException
import feign.codec.Encoder
import tools.jackson.core.JacksonException
import tools.jackson.databind.json.JsonMapper
import java.lang.reflect.Type

class StubEncoderTest: Encoder {
    private val jsonMapper: JsonMapper = jsonMapperMock()

    override fun encode(body: Any, type: Type, template: RequestTemplate) {
        try {
            template.body(jsonMapper.writerFor(jsonMapper.constructType(type)).writeValueAsBytes(body), Util.UTF_8)
        } catch (e: JacksonException) {
            throw EncodeException(e.message, e)
        }
    }
}