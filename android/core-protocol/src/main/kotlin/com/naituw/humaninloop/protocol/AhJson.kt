@file:OptIn(ExperimentalSerializationApi::class)

package com.naituw.humaninloop.protocol

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

/**
 * Shared JSON configuration for wire protocol v1.
 *
 * - `ignoreUnknownKeys = true`: allows forward-compatible fields (and Mac-to-Mac fields) without failing.
 * - `explicitNulls = false`: omits absent optional fields instead of emitting `null`.
 * - `encodeDefaults = false`: omits `@OmitFalse` / `@OmitZero` / `@OmitEmpty` defaults; fields that must
 *   always appear on the wire are marked with `@EncodeDefault(EncodeDefault.Mode.ALWAYS)`.
 */
val AhJson: Json = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    encodeDefaults = false
}

/**
 * Marker interface for typed wire protocol v1 message bodies.
 */
interface WireMessage {
    val wireType: String
}

/**
 * Encodes a [WireMessage] into a [JsonElement] tree using [AhJson].
 */
fun <T> AhJsonTree(serializer: KSerializer<T>, value: T): JsonElement =
    AhJson.encodeToJsonElement(serializer, value)

/**
 * Decodes a [JsonElement] tree into a typed value using [AhJson].
 */
fun <T> AhJsonDecode(serializer: KSerializer<T>, element: JsonElement): T =
    AhJson.decodeFromJsonElement(serializer, element)
