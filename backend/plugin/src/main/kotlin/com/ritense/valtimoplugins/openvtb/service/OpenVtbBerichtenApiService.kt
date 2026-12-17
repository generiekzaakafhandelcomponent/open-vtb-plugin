package com.ritense.valtimoplugins.openvtb.service

import com.fasterxml.jackson.annotation.JsonInclude
import com.ritense.valtimoplugins.openvtb.client.apis.BerichtenApi
import com.ritense.valtimoplugins.openvtb.client.models.Bericht
import com.ritense.valtimoplugins.openvtb.client.models.PaginatedBerichtList
import com.ritense.valtimoplugins.openvtb.client.models.PatchedBerichtGeopendOp
import io.github.oshai.kotlinlogging.KotlinLogging
import org.springframework.http.HttpHeaders
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter
import org.springframework.web.client.RestClient
import tools.jackson.databind.DeserializationFeature
import tools.jackson.databind.cfg.DateTimeFeature
import tools.jackson.databind.cfg.EnumFeature
import tools.jackson.databind.json.JsonMapper
import java.net.URI
import java.time.OffsetDateTime
import java.util.UUID

/**
 * Service for the Open VTB Berichten API (see `open-vtb-berichten-api.yaml`).
 *
 * The transport layer is the OpenAPI-generated [BerichtenApi]. A [BerichtenApi] instance
 * is bound to a single `baseUrl` and token, so one is built per call from the plugin's
 * configuration. The token is sent as `Authorization: Token <token>` as described by the
 * `tokenAuth` security scheme.
 */
class OpenVtbBerichtenApiService {
    fun getBerichten(
        baseUrl: URI,
        token: String,
        page: Int? = null,
        pageSize: Int? = null,
    ): PaginatedBerichtList = api(baseUrl, token).berichtenList(page, pageSize)

    fun getBericht(
        baseUrl: URI,
        token: String,
        uuid: UUID,
    ): Bericht = api(baseUrl, token).berichtenRetrieve(uuid)

    fun createBericht(
        baseUrl: URI,
        token: String,
        bericht: Bericht,
    ): Bericht = api(baseUrl, token).berichtenCreate(bericht)

    fun markGeopend(
        baseUrl: URI,
        token: String,
        uuid: UUID,
        geopendOp: OffsetDateTime,
    ): Bericht = api(baseUrl, token).berichtenPartialUpdate(uuid, PatchedBerichtGeopendOp(geopendOp))

    private fun api(
        baseUrl: URI,
        token: String,
    ): BerichtenApi =
        BerichtenApi(
            RestClient
                .builder()
                .baseUrl(baseUrl.toString())
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Token $token")
                .messageConverters { converters ->
                    converters.removeIf { it is JacksonJsonHttpMessageConverter }
                    converters.add(JacksonJsonHttpMessageConverter(objectMapper))
                }.requestInterceptor { request, body, execution ->
                    logger.debug { "${request.method} ${request.uri} body=${String(body)}" }
                    execution.execute(request, body)
                }.build(),
        )

    companion object {
        private val logger = KotlinLogging.logger {}

        /**
         * ObjectMapper for the generated client:
         * - serializes `java.time` types (e.g. [OffsetDateTime]) as ISO-8601 strings instead of
         *   numeric timestamps, as required by the Open VTB Berichten API;
         * - omits null fields so read-only fields (`url`, `urn`, `uuid`) and unset optional fields
         *   are not sent in create/update request bodies;
         * - reads an empty string as `null` for enums, because the API represents an unset
         *   `handelingsPerspectief` as `""` rather than omitting it or sending `null`. The generated
         *   enums reject unknown values in their `@JsonCreator`, so this also reads unknown values as `null`.
         *
         * Registers the modules on the classpath (Kotlin) and ignores unknown properties, as Spring's
         * Jackson 2 builder did, so response deserialization keeps working.
         */
        private val objectMapper: JsonMapper =
            JsonMapper
                .builder()
                .findAndAddModules()
                .disable(DateTimeFeature.WRITE_DATES_AS_TIMESTAMPS)
                .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .changeDefaultPropertyInclusion {
                    JsonInclude.Value.construct(JsonInclude.Include.NON_NULL, JsonInclude.Include.USE_DEFAULTS)
                }.enable(EnumFeature.READ_UNKNOWN_ENUM_VALUES_AS_NULL)
                .build()
    }
}
