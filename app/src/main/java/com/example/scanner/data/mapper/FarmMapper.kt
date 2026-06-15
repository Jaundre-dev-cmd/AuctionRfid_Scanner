package vet.buffalo.scanner.data.mapper

import android.content.ContentValues
import android.database.Cursor
import vet.buffalo.scanner.screens.FarmItem

/**
 * Converts a database Cursor row into a FarmItem object.
 */
internal fun Cursor.toFarmItem(): FarmItem {
    val idIdx = getColumnIndexOrThrow("id")
    val nameIdx = getColumnIndexOrThrow("name")
    val ownerIdx = getColumnIndexOrThrow("owner")
    val provinceIdx = getColumnIndexOrThrow("province")
    val farmNameIdx = getColumnIndexOrThrow("farm_name")
    val farmNumberIdx = getColumnIndexOrThrow("farm_number")
    val bunrUuidIdx = getColumnIndex("bunr_uuid")

    return FarmItem(
        id = getLong(idIdx),
        name = getString(nameIdx),
        owner = if (isNull(ownerIdx)) null else getString(ownerIdx),
        province = if (isNull(provinceIdx)) null else getString(provinceIdx),
        farmName = if (isNull(farmNameIdx)) null else getString(farmNameIdx),
        farmNumber = if (isNull(farmNumberIdx)) null else getString(farmNumberIdx),
        bunrUuid = if (bunrUuidIdx < 0 || isNull(bunrUuidIdx)) null else getString(bunrUuidIdx)
    )
}

/**
 * Converts a FarmItem into ContentValues for database operations.
 */
internal fun FarmItem.toFarmContentValues(personId: Long, cachedAt: Long): ContentValues {
    return ContentValues().apply {
        put("id", id)
        put("person_id", personId)
        put("name", name)
        putNullable("owner", owner)
        putNullable("province", province)
        putNullable("farm_name", farmName)
        putNullable("farm_number", farmNumber)
        putNullable("bunr_uuid", bunrUuid)
        put("cached_at", cachedAt)
    }
}