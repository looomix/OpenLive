package io.github.looomix.openlive.core.data

import androidx.room.TypeConverter
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/** Room 类型转换：Stream 的请求头 Map 以 JSON 字符串入库。 */
class Converters {

    @TypeConverter
    fun mapToJson(value: Map<String, String>): String =
        Json.encodeToString(mapSerializer, value)

    @TypeConverter
    fun jsonToMap(value: String): Map<String, String> =
        runCatching { Json.decodeFromString(mapSerializer, value) }.getOrDefault(emptyMap())

    private companion object {
        val mapSerializer = MapSerializer(String.serializer(), String.serializer())
    }
}