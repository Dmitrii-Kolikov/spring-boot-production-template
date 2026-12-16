package com.spring.boot.production.template.utils

import org.springframework.core.io.ClassPathResource
import tools.jackson.databind.json.JsonMapper
import tools.jackson.module.kotlin.jsonMapper
import tools.jackson.module.kotlin.readValue
import java.nio.charset.StandardCharsets

class UtilsTest {
    companion object {
        fun jsonMapperMock() = jsonMapper {
            findAndAddModules()
        }

        inline fun <reified T> JsonMapper.readJsonResource(path: String): T {
            return ClassPathResource(path).inputStream.use { stream ->
                this.readValue(stream)
            }
        }

        fun readTextResource(path: String): String {
            return ClassPathResource(path).inputStream.use { stream ->
                String(stream.readAllBytes(), StandardCharsets.UTF_8)
            }
        }
    }
}