package vet.buffalo.scanner.data.mapper

import android.database.Cursor
import vet.buffalo.scanner.screens.PersonItem

/**
 * Converts a database Cursor row into a PersonItem object.
 */
internal fun Cursor.toPersonItem(): PersonItem {
    val idIdx = getColumnIndexOrThrow("id")
    val nameIdx = getColumnIndexOrThrow("name")
    val emailIdx = getColumnIndexOrThrow("email")
    val phoneIdx = getColumnIndexOrThrow("phone")
    val roleIdx = getColumnIndexOrThrow("role")

    return PersonItem(
        id = getLong(idIdx),
        name = getString(nameIdx),
        email = if (isNull(emailIdx)) null else getString(emailIdx),
        phone = if (isNull(phoneIdx)) null else getString(phoneIdx),
        role = if (isNull(roleIdx)) null else getString(roleIdx)
    )
}