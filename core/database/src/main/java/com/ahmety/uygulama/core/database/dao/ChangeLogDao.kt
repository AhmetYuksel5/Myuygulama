package com.ahmety.uygulama.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.ahmety.uygulama.core.database.entity.ChangeLogEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ChangeLogDao {

    @Insert
    suspend fun insert(change: ChangeLogEntity): Long

    @Query("SELECT COALESCE(MAX(seq), 0) + 1 FROM change_log WHERE deviceId = :deviceId")
    suspend fun nextSeq(deviceId: String): Long

    @Query(
        """
        SELECT * FROM change_log
        WHERE deviceId = :deviceId AND exported = 0
        ORDER BY seq ASC
        LIMIT :limit
        """,
    )
    suspend fun pendingForExport(deviceId: String, limit: Int): List<ChangeLogEntity>

    /** En son gönderilen satır; yeni dosya hangi dosyadan sonra geldiğini buradan yazıyor. */
    @Query("SELECT MAX(seq) FROM change_log WHERE deviceId = :deviceId AND exported = 1")
    suspend fun lastExportedSeq(deviceId: String): Long?

    @Query("UPDATE change_log SET exported = 1 WHERE id IN (:ids)")
    suspend fun markExported(ids: List<Long>)

    /** Gönderim yeri ya da anahtar değişti: bu cihazın geçmişi baştan gidecek. */
    @Query("UPDATE change_log SET exported = 0 WHERE deviceId = :deviceId")
    suspend fun markAllPending(deviceId: String)

    /** Her kaydın yalnız son satırı kalıyor; öncekilerin yerini o almış durumda. */
    @Query(
        """
        DELETE FROM change_log
        WHERE deviceId = :deviceId AND entityType = :entityType AND exported = 0
          AND seq NOT IN (
              SELECT MAX(seq) FROM change_log
              WHERE deviceId = :deviceId AND entityType = :entityType
              GROUP BY entityUuid
          )
        """,
    )
    suspend fun dropSuperseded(deviceId: String, entityType: String)

    /** Tek kaydın [seq]'ten eski, henüz gönderilmemiş satırları. */
    @Query(
        """
        DELETE FROM change_log
        WHERE deviceId = :deviceId AND entityType = :entityType
          AND entityUuid = :entityUuid AND exported = 0 AND seq < :seq
        """,
    )
    suspend fun dropOlder(deviceId: String, entityType: String, entityUuid: String, seq: Long)

    /** Kaydın bu cihazdaki ilk hâli; kaydı burada mı açtığımız buradan anlaşılıyor. */
    @Query(
        """
        SELECT payload FROM change_log
        WHERE deviceId = :deviceId AND entityType = :entityType AND entityUuid = :entityUuid
        ORDER BY seq ASC
        LIMIT 1
        """,
    )
    suspend fun firstPayload(deviceId: String, entityType: String, entityUuid: String): String?

    @Query("SELECT COUNT(*) FROM change_log WHERE exported = 0")
    fun observePendingCount(): Flow<Int>
}
