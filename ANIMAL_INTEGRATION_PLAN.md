# Animal Farm Integration System - Complete Working Plan

## Overview
When a user logs in, the app automatically fetches all animals from the server for every farm they have access to and caches them locally. When a tag is scanned, the app instantly looks up the matching animal from cache and pre-fills all animal information. Users can browse all animals by farm in the Animals tab.

---

## File Structure - DataManager Folder

```
app/src/main/java/com/example/DataManager/
├── DataSyncManager.kt                 (Existing - coordinates all sync operations)
├── ScanSyncManager.kt                 (Existing - handles pending scan retries)
├── AnimalDataManager.kt               (NEW - all animal-related operations)
├── AnimalSyncManager.kt               (NEW - fetches animals from API and caches)
├── AnimalLookupService.kt             (NEW - queries local SQLite for animals)
└── AnimalModels.kt                    (NEW - data classes for animal data)
```

---

## System Architecture

### 1. Data Layers

```
API Server (buffalo.vet)
    ↓
    GET /api/animals?bunr_uuid={uuid}
    ↓
AnimalSyncManager (fetches + parses)
    ↓
    INSERT INTO animals + animal_tags tables
    ↓
SQLite Local Cache (user-scoped)
    ↓
AnimalLookupService (queries)
    ↓
MainActivity / AnimalInfo.kt (displays)
```

### 2. Flow Diagram

```
USER LOGIN
    ↓
PHASE 1: OTA Check
    ↓
PHASE 2: Data Sync Starts (Parallel Operations)
├─ GET /auth/me
├─ GET /persons/get-user-persons → cache farms
├─ GET /medicine/get-medicines-list
├─ GET /medicine/search-medicine-type
└─ AnimalSyncManager.syncAllAnimals() [NEW]
   ├─ Get farm UUIDs from local farms table
   ├─ For each farm: GET /api/animals?bunr_uuid={uuid}
   ├─ Parse animal_tags[] array
   └─ INSERT INTO animals + animal_tags
     │
     └─ Database now has all animals indexed by tag_id
         (Instant lookups available)
    ↓
PHASE 3: Startup Complete
    ↓
USER SCANS TAG
    ↓
AnimalLookupService.findByTagId("900024101600921")
    ↓
    Query: SELECT * FROM animals
           INNER JOIN animal_tags
           WHERE tag_id = "900024101600921"
           AND user_email = "{logged_in_user}"
    ↓
Found? → Pre-fill ScannedTag with:
    - sex
    - date_of_birth
    - species_common_name
    - owner_name
    - farm_name
    - external_tag
    ↓
Open AddTagDialog (fields pre-filled)
    ↓
User confirms/edits
    ↓
INSERT INTO scans (with animal_uuid, animal_db_id)
    ↓
POST /scan-tags/bulk-scan → Server
```

---

## Database Schema

### Animals Table (Rebuilt)

```
CREATE TABLE animals (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    animal_uuid TEXT UNIQUE NOT NULL,
    animal_api_id INTEGER NOT NULL,
    farm_id INTEGER NOT NULL,
    owner_id INTEGER,
    owner_name TEXT,
    farm_name TEXT,
    date_of_birth TEXT,
    sex TEXT,
    species_id INTEGER,
    species_common_name TEXT,
    species_scientific_name TEXT,
    isolation_status TEXT,
    external_tag TEXT,
    cached_at INTEGER NOT NULL,
    user_email TEXT NOT NULL
)
```

**Indexed by**: `(animal_uuid, user_email)` for O(1) lookups

### Animal Tags Table (New)

```
CREATE TABLE animal_tags (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    animal_db_id INTEGER NOT NULL,
    tag_id TEXT NOT NULL,
    tag_type TEXT,
    body_placement TEXT,
    assigned_date TEXT,
    user_email TEXT NOT NULL,
    UNIQUE(tag_id, user_email),
    FOREIGN KEY(animal_db_id) REFERENCES animals(id)
)
```

**Indexed by**: `(tag_id, user_email)` for O(1) tag lookups
**Indexed by**: `animal_db_id` for JOIN performance

### Scans Table (Modified)

```
ALTER TABLE scans ADD COLUMN animal_uuid TEXT;
ALTER TABLE scans ADD COLUMN animal_db_id INTEGER;
```

**Purpose**: Link each scan to animal record for rich display in tables

---

## File Responsibilities

### AnimalModels.kt

Defines all data classes for animal operations:

```kotlin
data class AnimalRecord(
    val id: Long,
    val animalUuid: String,
    val animalApiId: Long,
    val farmId: Long,
    val ownerName: String?,
    val farmName: String?,
    val dateOfBirth: String?,
    val sex: String?,
    val speciesCommonName: String?,
    val externalTag: String?,
    val isolationStatus: String?,
    val tags: List<TagRecord>
)

data class TagRecord(
    val tagId: String,
    val tagType: String,
    val bodyPlacement: String?,
    val assignedDate: String?
)

data class AnimalApiResponse(
    val status: Int,
    val data: List<AnimalData>
)

data class AnimalData(
    val animal_id: Long,
    val uuid: String,
    val farm_id: Long,
    val date_of_birth: String?,
    val sex: String?,
    val species: SpeciesData,
    val owner: OwnerData,
    val farm: FarmData,
    val animal_tags: List<ApiTagData>,
    val external_tags: List<ExternalTagData>
)
```

### AnimalSyncManager.kt

Orchestrates fetching animals from API and caching to SQLite:

**Responsibilities**:
- Called once at startup (Phase 2) from `DataSyncManager.syncAll()`
- Retrieves all farm UUIDs from local `farms` table
- For each farm UUID: calls `GET /api/animals?bunr_uuid={uuid}`
- Parses each animal's data and nested `animal_tags[]` array
- Calls `AnimalDataManager.cacheAnimals()` to persist to SQLite
- Logs progress and handles errors silently (non-blocking)

**Key Method**:
```kotlin
suspend fun syncAnimalsForAllFarms(
    context: Context,
    userEmail: String
)
```

### AnimalDataManager.kt

Manages all SQLite operations for animals:

**Responsibilities**:
- `cacheAnimals(animals, userEmail)` — INSERT/REPLACE into animals + animal_tags tables
- `clearAnimalsForUser(userEmail)` — DELETE all animals for a user (on logout)
- Database migration logic (DB version 23 → 24)

**Internal use only** — not called directly from UI or MainActivity

### AnimalLookupService.kt

Query layer for reading animal data from SQLite:

**Responsibilities**:
- `findByTagId(tagId, userEmail): AnimalRecord?` — O(1) lookup, used in `addTag()`
- `getAnimalsForFarm(farmId, userEmail): List<AnimalRecord>` — For Animals tab in MyScansScreen
- `getAnimalByUuid(animalUuid, userEmail): AnimalRecord?` — For scan history

**Usage**:
```kotlin
// In MainActivity.addTag()
val animal = AnimalLookupService.findByTagId(tagId, userEmail)
```

---

## Execution Flow (Step by Step)

### Step 1: User Logs In

```
MainActivity.onCreate()
  ↓
setContent { MainUI() }
  ↓
LaunchedEffect(userLoggedIn)
  ↓
Phase 1: OtaUpdateManager.checkForUpdate()
  ↓
Phase 2: DataSyncManager.syncAll()
  ├─ syncUserProfile()
  ├─ syncPersonsAndFarms()  → Populates farms table
  ├─ syncMedicines()
  ├─ syncMedicineTypes()
  └─ AnimalSyncManager.syncAnimalsForAllFarms() [NEW]
```

### Step 2: AnimalSyncManager Fetches Animals

```
AnimalSyncManager.syncAnimalsForAllFarms(context, userEmail)
  ↓
farms = db.getAllFarmsForUser(userEmail)
  ↓
For each farm:
  ├─ GET /api/animals?bunr_uuid={farm.uuid}
  ├─ Parse response → AnimalData objects
  └─ AnimalDataManager.cacheAnimals(animals, userEmail)
     ├─ INSERT INTO animals (with animal_uuid, farm_id, user_email)
     └─ INSERT INTO animal_tags (with tag_id, animal_db_id, user_email)
  ↓
Log: "Cached 1523 animals for user@example.com"
```

### Step 3: Data Ready (IndexedDatabase State)

**animals table** (sample rows):
```
id | animal_uuid                          | tag_id          | owner_name | farm_name | user_email
1  | ddd1d3a4-38a7-11f1-88b4-4cd98fb72f1c | 900024101600921 | Max Krings | Farm      | user@example.com
2  | aaaa0000-bbbb-cccc-dddd-eeeeeeeeeeee | 900024101600922 | Max Krings | Farm      | user@example.com
```

**animal_tags table** (indexed lookups):
```
id | animal_db_id | tag_id          | tag_type | user_email
1  | 1            | 900024101600921 | fdx-b    | user@example.com
2  | 2            | 900024101600922 | fdx-b    | user@example.com
```

### Step 4: User Scans Tag

```
ScannerHardware: "900024101600921"
  ↓
MainActivity.addTag("900024101600921")
  ↓
Normalize tag → "900024101600921"
  ↓
AnimalLookupService.findByTagId("900024101600921", userEmail) [NEW]
  ├─ SELECT * FROM animal_tags WHERE tag_id = ? AND user_email = ?
  ├─ Returns: animal_db_id = 1
  ├─ SELECT * FROM animals WHERE id = 1 AND user_email = ?
  └─ Returns: AnimalRecord {sex: "female", dob: "2026-04-01", ...}
  ↓
TagHistoryManager.buildTagFromHistory(..., animal) [MODIFIED]
  ├─ sex = animal.sex (or manual)
  ├─ dob = animal.dateOfBirth (or manual)
  └─ Returns: ScannedTag with pre-filled fields
  ↓
scannedTags.add(newTag)
  ↓
OpenDialog: AddTagDialog(prefilled animal data)
  ├─ sex: "Female" (editable)
  ├─ dob: "2026-04-01" (editable)
  ├─ species: "Cattle" (display-only)
  └─ owner: "Max Krings" (display-only)
  ↓
User confirms/edits
  ↓
INSERT INTO scans (with animal_uuid, animal_db_id)
  ↓
syncTagImmediately() → POST /scan-tags/bulk-scan
```

### Step 5: Browse Animals (MyScansScreen)

```
MyScansScreen.kt - "Animals" Tab
  ↓
LaunchedEffect(farm)
  ├─ AnimalLookupService.getAnimalsForFarm(farmId, userEmail) [NEW]
  ├─ Query: SELECT * FROM animals WHERE farm_id = ? AND user_email = ?
  └─ Returns: List<AnimalRecord>
  ↓
Display Table:
├─ Tag ID (external_tag)
├─ RFID (from animal_tags join)
├─ Sex
├─ DOB
├─ Species
├─ Owner
├─ Farm
└─ Status
```

---

## API Endpoints Used

### New Endpoint (in AuthApi.kt)

```
GET /api/animals?bunr_uuid={farm_uuid}
Headers:
  Authorization: Bearer {token}
  Accept: application/json

Response:
{
  "status": 200,
  "data": [
    {
      "animal_id": 125922,
      "uuid": "ddd1d3a4-38a7-11f1-88b4-4cd98fb72f1c",
      "farm_id": 4300,
      "date_of_birth": "2026-04-01",
      "sex": "female",
      "species": {...},
      "owner": {...},
      "farm": {...},
      "animal_tags": [
        {
          "tag_id": "900024101600921",
          "tag_type": "fdx-b",
          "body_placement": "tail",
          "assigned_date": "2026-04-15"
        }
      ],
      "external_tags": [{"animal_external_tag": "YY"}]
    }
  ]
}
```

---

## User Data Isolation (Security)

**Every table includes `user_email` column**:
- `animals.user_email`
- `animal_tags.user_email`
- `scans.user_email`

**All queries filter by user_email**:
```kotlin
val userEmail = SessionManager(context).getEmail()

// Lookup
SELECT * FROM animal_tags 
WHERE tag_id = ? 
AND user_email = userEmail

// Scan save
INSERT INTO scans (...) 
VALUES (..., user_email)
```

**On logout**: `clearAnimalsForUser(userEmail)` deletes all animals for that user

---

## Performance Characteristics

| Operation | Query | Complexity | Cache |
|-----------|-------|-----------|-------|
| Find animal by tag | INDEX (tag_id, user_email) | O(1) | SQLite memory buffer |
| Get farm animals | INDEX (farm_id, user_email) | O(n) | SQLite memory buffer |
| Save scan | Direct INSERT | O(1) | N/A |
| Browse animals | Full scan | O(n) | UI LazyColumn |

---

## Error Handling

### API Failures (Non-Blocking)

```
AnimalSyncManager.syncAnimalsForAllFarms()
  ├─ Farm 1: Success → Cache 523 animals
  ├─ Farm 2: HTTP 500 → Log error, continue
  ├─ Farm 3: Timeout → Log error, continue
  └─ Farm 4: Success → Cache 412 animals
  
Result: 935 animals cached, user notified of none (silent)
```

### Scan with Missing Animal

```
addTag("900024101600921")
  ├─ AnimalLookupService.findByTagId() → null
  ├─ Tag not in database
  ├─ ScannedTag created with empty fields
  ├─ User must manually enter sex, dob
  └─ OK - scan proceeds normally
```

### User Logout

```
ProfileScreen.logout()
  ├─ SessionManager.logout()
  ├─ AnimalDataManager.clearAnimalsForUser(userEmail)
  │  └─ DELETE FROM animals WHERE user_email = userEmail
  │  └─ DELETE FROM animal_tags WHERE user_email = userEmail
  ├─ All local animal cache cleared
  └─ Other user's data untouched
```

---

## Timeline Sequence

```
T=0s    ├─ User logs in
        │
T=0-10s ├─ Phase 1: OTA check
        │
T=10s   ├─ Phase 2: Parallel sync starts
        │  ├─ GET /auth/me
        │  ├─ GET /persons/get-user-persons
        │  ├─ GET /medicine/get-medicines-list
        │  ├─ GET /medicine/search-medicine-type
        │  └─ AnimalSyncManager.syncAllAnimals() [NEW]
        │     ├─ Farm 1: GET /api/animals?bunr_uuid=... [~500ms]
        │     ├─ Farm 2: GET /api/animals?bunr_uuid=... [~500ms]
        │     ├─ Farm 3: GET /api/animals?bunr_uuid=... [~500ms]
        │     └─ All INSERT operations [~200ms]
        │
T=15s   ├─ Phase 2 complete (all data cached)
        │
T=30s   ├─ Phase 3: Startup complete
        │  └─ startupCompleted = true
        │  └─ Animal data ready for scanning
        │
T=30s+  └─ User can scan tags
           └─ AnimalLookupService queries are instant (~1-2ms)
```

---

## Dependencies and Integration Points

### Modified Existing Classes

1. **DataSyncManager.kt**
   - Add 5th `launch { }` block calling `AnimalSyncManager.syncAnimalsForAllFarms()`

2. **ScanDatabaseHelper.kt**
   - Drop/rebuild `animals` table (DB version 24)
   - Create `animal_tags` table
   - Add 2 columns to `scans` table
   - Add methods used by `AnimalDataManager`

3. **MainActivity.kt** → `addTag()` method
   - Call `AnimalLookupService.findByTagId()` before `TagHistoryManager.buildTagFromHistory()`
   - Pass `animal` parameter to `buildTagFromHistory()`

4. **TagHistoryManager.kt**
   - Accept optional `animal: AnimalRecord?` parameter
   - Pre-fill `sex`, `dob` from animal if present

5. **AnimalInfo.kt** → `AddTagDialog`
   - Display animal fields (species, owner, farm) as read-only chips
   - Pre-fill sex, dob as editable (from animal if available)

6. **MyScansScreen.kt** → "Animals" tab
   - Query `AnimalLookupService.getAnimalsForFarm()` instead of hardcoded data
   - Populate table from actual cached animals

7. **AuthApi.kt**
   - Add `getAnimalsByFarm()` endpoint

---

## Summary: What the System Does

1. **At login** → Automatically caches all animals + tags from all farms to local SQLite
2. **On scan** → Instantly looks up animal from cache and pre-fills all fields in dialog
3. **In browsing** → Shows all animals by farm in a searchable table
4. **On logout** → Clears all animal cache (user-scoped security)
5. **On error** → Gracefully handles API failures without blocking startup
6. **Performance** → All lookups are O(1) via indexed SQLite queries (~1-2ms)
