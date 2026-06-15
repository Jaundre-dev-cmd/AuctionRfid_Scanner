package vet.buffalo.scanner.data.dao

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import vet.buffalo.scanner.api.Medicine
import vet.buffalo.scanner.api.MedicineType
import vet.buffalo.scanner.data.DatabaseConstants.TABLE_MEDICINES
import vet.buffalo.scanner.data.DatabaseConstants.TABLE_MEDICINE_TYPES
import vet.buffalo.scanner.data.mapper.putNullable

internal class MedicineDao(
    private val db: SQLiteDatabase
) {
    fun cacheMedicines(medicines: List<Medicine>) {
        if (medicines.isEmpty()) return

        db.delete(TABLE_MEDICINES, null, null)
        val now = System.currentTimeMillis()

        medicines.forEach { medicine ->
            db.insert(
                TABLE_MEDICINES,
                null,
                ContentValues().apply {
                    put("id", medicine.id)
                    put("name", medicine.name)
                    putNullable("medicine_type_id", medicine.medicineTypeId)
                    put("cached_at", now)
                }
            )
        }
    }

    fun getCachedMedicines(medicineTypeId: Long? = null): List<Medicine> {
        val result = mutableListOf<Medicine>()
        val query: String
        val args: Array<String>?

        if (medicineTypeId != null) {
            query = "SELECT id, name, medicine_type_id FROM $TABLE_MEDICINES WHERE medicine_type_id = ? ORDER BY name ASC"
            args = arrayOf(medicineTypeId.toString())
        } else {
            query = "SELECT id, name, medicine_type_id FROM $TABLE_MEDICINES ORDER BY name ASC"
            args = null
        }

        db.rawQuery(query, args).use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow("id")
            val nameIdx = cursor.getColumnIndexOrThrow("name")
            val typeIdx = cursor.getColumnIndex("medicine_type_id")

            while (cursor.moveToNext()) {
                result.add(
                    Medicine(
                        id = cursor.getLong(idIdx),
                        name = cursor.getString(nameIdx),
                        medicineTypeId = if (typeIdx >= 0 && !cursor.isNull(typeIdx)) cursor.getLong(typeIdx) else null
                    )
                )
            }
        }

        return result
    }

    fun cacheMedicineTypes(types: List<MedicineType>) {
        if (types.isEmpty()) return

        db.delete(TABLE_MEDICINE_TYPES, null, null)
        val now = System.currentTimeMillis()

        types.forEach { type ->
            db.insert(
                TABLE_MEDICINE_TYPES,
                null,
                ContentValues().apply {
                    put("id", type.id)
                    put("name", type.name)
                    put("type_label", type.type)
                    put("is_controlled", if (type.isControlled) 1 else 0)
                    put("is_vaccine", if (type.isVaccine) 1 else 0)
                    put("cached_at", now)
                }
            )
        }
    }

    fun getCachedMedicineTypes(): List<MedicineType> {
        val result = mutableListOf<MedicineType>()

        db.rawQuery(
            "SELECT id, name, type_label, is_controlled, is_vaccine FROM $TABLE_MEDICINE_TYPES ORDER BY name ASC",
            null
        ).use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow("id")
            val nameIdx = cursor.getColumnIndexOrThrow("name")
            val labelIdx = cursor.getColumnIndexOrThrow("type_label")
            val controlledIdx = cursor.getColumnIndexOrThrow("is_controlled")
            val vaccineIdx = cursor.getColumnIndexOrThrow("is_vaccine")

            while (cursor.moveToNext()) {
                result.add(
                    MedicineType(
                        id = cursor.getLong(idIdx),
                        name = cursor.getString(nameIdx),
                        type = cursor.getString(labelIdx),
                        isControlled = cursor.getInt(controlledIdx) == 1,
                        isVaccine = cursor.getInt(vaccineIdx) == 1
                    )
                )
            }
        }

        return result
    }

    fun hasCachedMedicines(): Boolean {
        db.rawQuery("SELECT COUNT(*) FROM $TABLE_MEDICINES", null).use { cursor ->
            cursor.moveToFirst()
            return cursor.getInt(0) > 0
        }
    }
}
