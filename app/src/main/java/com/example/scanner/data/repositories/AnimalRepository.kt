package vet.buffalo.scanner.data.repositories

import vet.buffalo.scanner.data.AnimalRecord
import vet.buffalo.scanner.data.ScanDatabaseHelper
import vet.buffalo.scanner.data.dao.AnimalDao

/**
 * Repository for the locally cached server animal records.
 */
class AnimalRepository(
    private val dbHelper: ScanDatabaseHelper
) {
    fun getAllAnimals(): List<AnimalRecord> {
        return AnimalDao(dbHelper.readableDatabase).getAllAnimals()
    }

    fun getAnimalsForFarm(farmId: String): List<AnimalRecord> {
        return AnimalDao(dbHelper.readableDatabase).getAnimalsForFarm(farmId)
    }

    fun findAnimalByRfidTag(tagId: String): AnimalRecord? {
        return AnimalDao(dbHelper.readableDatabase).findAnimalByRfidTag(tagId)
    }

    fun findAnimalByVisualTag(visualTag: String): AnimalRecord? {
        return AnimalDao(dbHelper.readableDatabase).findAnimalByVisualTag(visualTag)
    }

    fun upsertAnimal(animal: AnimalRecord) {
        dbHelper.writableDatabase.inTransaction {
            AnimalDao(it).upsertAnimal(animal)
        }
    }

    fun deleteAnimalsForFarm(farmId: String) {
        dbHelper.writableDatabase.inTransaction {
            AnimalDao(it).deleteAnimalsForFarm(farmId)
        }
    }

    fun replaceAllAnimals(animals: List<AnimalRecord>) {
        dbHelper.writableDatabase.inTransaction {
            AnimalDao(it).replaceAllAnimals(animals)
        }
    }
}
