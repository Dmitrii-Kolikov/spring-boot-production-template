# 🛠️ spring-boot-production-template

> 🌐 **[Читать на русском (Russian version)](README.ru.md)**

---
## ⏰ Timezone Handling (DateTime Architecture)

The project implements an end-to-end isolated UTC channel. The core principle is **"Store and transmit in UTC — display in the user's local timezone"**.

### ⚙️ Timezone Specification
* **Backend Isolation**: Configured via `spring.jpa.properties.hibernate.jdbc.time_zone=UTC` so Hibernate communicates with the database strictly in UTC.
* **Strict Data Typing**: `LocalDateTime` is prohibited; timestamps use `OffsetDateTime` or `Instant` generated on the backend (`OffsetDateTime.now(ZoneOffset.UTC)`).
* **Universal Storage**: Stored in PostgreSQL as `TIMESTAMPTZ` for direct B-Tree index comparisons without conversion overhead.
* **Display Localization**: Database clients adjust display time per session (e.g., `SET TIME ZONE 'Asia/Yekaterinburg'`) without affecting backend logic.

### 🔄 Data Lifecycle (Data Flow)
Example of a user in Vladivostok (UTC+10) creating an event at `23:00` local time:
1. **Frontend**: Converts `23:00` to UTC and sends `"2026-07-01T13:00:00Z"` via ISO-8601.
2. **Backend**: Deserializes into `OffsetDateTime` / `Instant` (`2026-07-01T13:00:00.000Z`).
3. **Data Layer**: JDBC passes the value 1:1 to the database.
4. **DBMS**: Writes canonical **`13:00:00`** to disk.
5. **Data Inspection**: Sessions in Moscow or Yekaterinburg display local offsets (`+03` or `+05`) while physical data remains untouched.

---
## 📥 REST Layer: Logging, Masking & Validation

Incoming REST traffic is handled by **`RestLoggingFilter`** (`OncePerRequestFilter`).

### ⚙️ Logger & Validation
* **Async & Coroutines Support**: Logs immediate request calls (`Rest request call`) and defers response logging (`Rest response call`) after coroutine execution.
* **PII Masking**: Dynamically resolves endpoints and masks sensitive fields based on `@MaskedFields`.
* **Separated Log Blocks**: Requests and responses use structured blocks tracked via a correlation `REST_ID`.
* **JSON Schema Validation**: Enforces `@Valid` on both incoming `RequestDTO` parameters and outgoing `ResponseDTO` return types. Requires a `@RestControllerAdvice` handler for exception intercepting.

---
## 🏗️ Database Layer: Transaction Management & Explicit Flush

The project uses manual buffer flushing (*Explicit Flush*) instead of implicit transaction commits.

### 🛑 Why We Write Code This Way
1. **Connection Pool Protection**: Long-running integration calls execute outside `@Transactional` boundaries, opening transactions strictly for database writes.
2. **Accurate Metrics**: `DbCompactLogging` measures exact SQL execution times before explicit flushes occur.

### 🛠️ Developer Guidelines
* **INSERT**: Use `repository.saveAndFlush(newEntity)`.
* **UPDATE**: Mutate managed entities in-place and call `repository.flush()`.
* **Small Batches (≤ 20 records)**: Use `repository.saveAll(...)` followed by a single `repository.flush()`.
* **Large Batches (> 20 records)**: Use Smart Chunking (`.chunked(50)`) inside short-lived `@Transactional` methods to avoid long-held row locks.
* **Prohibition of `.copy()`**: Never use Kotlin data class `.copy()` on updates, as it detaches entities from the Hibernate persistence context and triggers extra `SELECT` queries.

### 📝 Code Examples

#### 1. Standard Update (Single UPDATE)
```kotlin
val position = positionsRepository.findByIdOrNull(id)
if (position != null) {
    // 1. Mutate existing entity fields in-place
    position.toUpdatePositionFromIndividualUpdate(rq, regionCode, rs)

    // 2. Explicit flush to DB + accurate execution time metric via aspect logger
    positionsRepository.flush()
}
```

#### 2. Small Batch Processing (Batch up to 20 records)
```kotlin
val employeesToSave = mutableListOf<EmployeeEntity>()

rs.employee.forEach { dto ->
    val existingEmployee = existingEmployeesMap[dto.employeeNumber]
    if (existingEmployee != null) {
        existingEmployee.toUpdateEmployeeFromIndividualUpdate(individualId, dto) // Mutate in-place
    } else {
        employeesToSave.add(rs.toSaveEmployeeFromIndividualUpdate(dto)) // Create new entity
    }
}

// Pass new records to saveAll if present
if (employeesToSave.isNotEmpty()) {
    employeeRepository.saveAll(employeesToSave)
}

// Single flush for the entire batch to save resources and keep logs clean
employeeRepository.flush()
```

#### 3. Adaptive Batch Processing for Large Datasets (Batch over 20 records)

**Caller-side chunking logic (outside any active transaction):**
```kotlin
employeeList.chunked(50).forEach { batchList ->
    employeeService.saveSingleBatch(batchList)
}
```

**Service implementation (Fetch -> Modify -> Flush pattern):**
```kotlin

@Transactional
override fun saveSingleBatch(employees: List<EmployeeDto>) {
    if (employees.isEmpty()) return

    // Collect all IDs from the incoming DTO chunk
    val ids = employees.mapNotNull { it.id }

    // 1. Fetch: Load entities in a single IN query (now Managed)
    val employeesFromDb = employeeRepository.findByAllId(ids)

    // Build a lookup map for personalNumber
    val personalNumberMap = employees.associateBy({ it.id }, { it.personalNumber })

    // 2. Modify: Iterate over DB entities and mutate fields in-place (no .copy())
    employeesFromDb.forEach { entity ->
        val personalNumber = personalNumberMap[entity.id]
        if (personalNumber != null) {
            entity.personalNumber = personalNumber
        }
    }

    // 3. Flush: Explicitly push changes to the database
    employeeRepository.flush()
}
```
---
## 📡 Integration Logs: Custom Feign Client Logger

External HTTP calls use `CustomFeignClientLogger` to merge requests and responses into a single compact block (`Integration call`).

### ⚙️ Requirements & Configuration
* **PII Data Masking**: Masks sensitive fields based on `@MaskedFields` on Feign client methods.
* **Payload Filtering**: Strips extraneous fields when `isRestShortLogs` is enabled.
* **Jackson & Schema Settings**: Requires `spring.jackson.deserialization.fail-on-unknown-properties: false` and strict JSON schema definitions (`"additionalProperties": false`).

```yaml
  spring:
    jackson:
      deserialization:
        fail-on-unknown-properties: false
  ```
* **Запрет лишних полей**: Чтобы логи Feign-клиентов гарантированно были сокращенными и не содержали избыточных данных от внешних систем, в JSON-схемах **обязательно** нужно указывать параметр:
  ```json
  "additionalProperties": false
  ```