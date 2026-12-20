package ca.bralten.actshift.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import ca.bralten.actshift.data.local.entity.ChecklistDailyLogEntity
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

@Dao
interface ChecklistDailyLogDao {
  @Query("SELECT * FROM checklist_daily_logs WHERE logicalDate = :logicalDate ORDER BY id ASC")
  fun observeByLogicalDate(logicalDate: LocalDate): Flow<List<ChecklistDailyLogEntity>>

  @Query(
    """
    SELECT * FROM checklist_daily_logs
    WHERE logicalDate BETWEEN :startDate AND :endDate
    ORDER BY logicalDate ASC, itemId ASC
    """,
  )
  fun observeRange(
    startDate: LocalDate,
    endDate: LocalDate,
  ): Flow<List<ChecklistDailyLogEntity>>

  @Query("SELECT * FROM checklist_daily_logs ORDER BY logicalDate ASC, itemId ASC")
  fun observeAll(): Flow<List<ChecklistDailyLogEntity>>

  @Query(
    """
    SELECT * FROM checklist_daily_logs
    WHERE itemId = :itemId AND logicalDate = :logicalDate
    LIMIT 1
    """,
  )
  suspend fun getByItemAndDate(
    itemId: Long,
    logicalDate: LocalDate,
  ): ChecklistDailyLogEntity?

  @Query(
    """
    SELECT * FROM checklist_daily_logs
    WHERE logicalDate BETWEEN :startDate AND :endDate
    ORDER BY logicalDate ASC, itemId ASC
    """,
  )
  suspend fun getLogsInRange(
    startDate: LocalDate,
    endDate: LocalDate,
  ): List<ChecklistDailyLogEntity>

  @Query("SELECT * FROM checklist_daily_logs ORDER BY logicalDate ASC, itemId ASC")
  suspend fun getAllLogs(): List<ChecklistDailyLogEntity>

  @Insert(onConflict = OnConflictStrategy.IGNORE)
  suspend fun insertIgnore(log: ChecklistDailyLogEntity): Long

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(log: ChecklistDailyLogEntity): Long

  @Query("DELETE FROM checklist_daily_logs WHERE itemId = :itemId AND logicalDate = :logicalDate")
  suspend fun deleteByItemAndDate(
    itemId: Long,
    logicalDate: LocalDate,
  )
}
