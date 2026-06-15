package vet.buffalo.scanner.data.mapper

import android.content.ContentValues

internal fun ContentValues.putNullable(key: String, value: String?) {
    if (value != null) put(key, value) else putNull(key)
}

internal fun ContentValues.putNullable(key: String, value: Double?) {
    if (value != null) put(key, value) else putNull(key)
}

internal fun ContentValues.putNullable(key: String, value: Long?) {
    if (value != null) put(key, value) else putNull(key)
}

internal fun ContentValues.putNullableInt(key: String, value: Int?) {
    if (value != null) put(key, value) else putNull(key)
}

internal fun ContentValues.putNullableBool(key: String, value: Boolean?) {
    if (value != null) put(key, if (value) 1 else 0) else putNull(key)
}
